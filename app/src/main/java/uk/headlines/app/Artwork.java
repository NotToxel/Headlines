package uk.headlines.app;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import uk.headlines.app.SourceCatalog.Source;

final class Artwork {
    private static Artwork instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService downloads = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> images = new LruCache<>(18);
    private final Map<String, List<Consumer<Bitmap>>> pending = new HashMap<>();
    private final Set<String> unavailable = new HashSet<>();
    private final File directory;

    static synchronized Artwork get(Context context) {
        if (instance == null) instance = new Artwork(context.getApplicationContext());
        return instance;
    }

    private Artwork(Context context) { directory = context.getCacheDir(); }

    Bitmap cached(Source source) { return images.get(source.id); }

    void load(Source source, Consumer<Bitmap> callback) {
        Bitmap cached = cached(source);
        if (cached != null || unavailable.contains(source.id)) {
            callback.accept(cached);
            return;
        }
        List<Consumer<Bitmap>> callbacks = pending.get(source.id);
        if (callbacks != null) {
            callbacks.add(callback);
            return;
        }
        List<Consumer<Bitmap>> waiting = new ArrayList<>();
        waiting.add(callback);
        pending.put(source.id, waiting);
        downloads.execute(() -> {
            Bitmap image = fetch(source);
            main.post(() -> {
                if (image != null) images.put(source.id, image);
                else unavailable.add(source.id);
                for (Consumer<Bitmap> listener : pending.remove(source.id)) listener.accept(image);
            });
        });
    }

    private Bitmap fetch(Source source) {
        try {
            File local = new File(directory, "art_" + source.id + ".png");
            if (local.isFile()) {
                Bitmap cached = BitmapFactory.decodeFile(local.getAbsolutePath());
                if (cached != null) return cached;
            }
            String url = source.artwork;
            if (url.isEmpty() && source.format == SourceCatalog.Format.RSS) url = feedImage(source.url);
            if (url == null || url.isEmpty()) return null;
            if (url.startsWith("http://")) url = "https://" + url.substring(7);
            if (!url.startsWith("https://")) return null;
            byte[] image = download(url);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(image, 0, image.length, options);
            options.inJustDecodeBounds = false;
            options.inSampleSize = 1;
            while (Math.max(options.outWidth, options.outHeight) / options.inSampleSize > 768) options.inSampleSize *= 2;
            Bitmap bitmap = BitmapFactory.decodeByteArray(image, 0, image.length, options);
            if (bitmap == null) return null;
            try (var output = Files.newOutputStream(local.toPath())) {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, output);
            }
            return bitmap;
        } catch (Exception failure) {
            android.util.Log.d("Headlines", "Artwork unavailable for " + source.id, failure);
            return null;
        }
    }

    private static String feedImage(String url) throws Exception {
        HttpURLConnection connection = open(url);
        try (InputStream input = connection.getInputStream()) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(input, null);
            int imageDepth = -1;
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("item".equals(tag)) return null;
                    if ("image".equals(tag)) {
                        String href = parser.getAttributeValue(null, "href");
                        if (href != null) return href;
                        imageDepth = parser.getDepth();
                    }
                    if ("url".equals(tag) && parser.getDepth() == imageDepth + 1) return parser.nextText().trim();
                } else if (event == XmlPullParser.END_TAG && parser.getDepth() == imageDepth) imageDepth = -1;
            }
            return null;
        } finally {
            connection.disconnect();
        }
    }

    private static byte[] download(String url) throws IOException {
        HttpURLConnection connection = open(url);
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            for (int count; (count = input.read(buffer)) != -1;) {
                if (output.size() + count > 6_000_000) throw new IOException("Artwork is too large");
                output.write(buffer, 0, count);
            }
            return output.toByteArray();
        } finally {
            connection.disconnect();
        }
    }

    private static HttpURLConnection open(String url) throws IOException {
        HttpURLConnection connection = (HttpURLConnection) new URL(url).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        return connection;
    }
}
