package uk.headlines.app;

import android.app.Application;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.AtomicFile;
import android.util.LruCache;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import uk.headlines.app.SourceCatalog.Source;

final class Artwork {
    private record Downloaded(Bitmap bitmap, byte[] bytes) { }
    private record Covers(Bitmap full, Bitmap thumbnail) { }

    private static Artwork instance;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService downloads = Executors.newFixedThreadPool(3);
    private final LruCache<String, Bitmap> images = new LruCache<>(12 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final LruCache<String, Bitmap> thumbnails = new LruCache<>(8 * 1024 * 1024) {
        @Override protected int sizeOf(String key, Bitmap bitmap) { return bitmap.getAllocationByteCount(); }
    };
    private final Map<String, ArtworkRequest<Covers>> pending = new HashMap<>();
    private final LruCache<String, Long> retryAfter = new LruCache<>(128);
    private final Application application;

    static synchronized Artwork get(Context context) {
        if (instance == null) instance = new Artwork((Application) context.getApplicationContext());
        return instance;
    }

    private Artwork(Application application) { this.application = application; }

    Bitmap cached(Source source) { return cached(source, false); }

    Bitmap cached(Source source, boolean thumbnail) {
        return (thumbnail ? thumbnails : images).get(source.id);
    }

    void load(Source source, Consumer<Bitmap> callback) {
        load(source, false, callback);
    }

    // Requests and callbacks belong to the main thread. Workers only claim queued jobs.
    Runnable load(Source source, boolean thumbnail, Consumer<Bitmap> callback) {
        Bitmap cached = cached(source, thumbnail);
        Long retry = retryAfter.get(source.id + (thumbnail ? ":thumb" : ":full"));
        if (cached != null || (retry != null && retry > SystemClock.elapsedRealtime())) {
            callback.accept(cached);
            return () -> {};
        }
        ArtworkRequest<Covers> request = pending.computeIfAbsent(source.id, id -> new ArtworkRequest<>());
        Consumer<Covers> listener = covers -> {
            if (covers == null && thumbnail) {
                // A shared full-size fetch can fail offline while the preview is still available.
                load(source, true, callback);
            } else if (covers != null && !thumbnail && covers.full() == null) {
                // A player joined after thumbnail decoding began. Reuse the original on disk.
                load(source, false, callback);
            } else callback.accept(covers == null ? null : thumbnail ? covers.thumbnail() : covers.full());
        };
        if (request.add(listener, thumbnail)) downloads.execute(() -> {
            ArtworkRequest.Size size = request.start();
            if (size == null) return;
            Covers covers = covers(source, size);
            main.post(() -> {
                pending.remove(source.id);
                if (covers != null) {
                    if (covers.full() != null) images.put(source.id, covers.full());
                    thumbnails.put(source.id, covers.thumbnail());
                } else retryAfter.put(source.id + (size == ArtworkRequest.Size.THUMBNAIL ? ":thumb" : ":full"),
                    SystemClock.elapsedRealtime() + 120_000);
                request.finish(covers);
            });
        });
        return () -> {
            if (request.remove(listener)) pending.remove(source.id, request);
        };
    }

    private Covers covers(Source source, ArtworkRequest.Size size) {
        // Prefer bundled covers over both generations of URL and thumbnail caches.
        if (source.bundledArtwork()) return bundledCover(source);
        ThumbnailStore store = new ThumbnailStore(application.getNoBackupFilesDir());
        ThumbnailStore.Encoder<Bitmap> png = (bitmap, out) -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        boolean needFull = size == ArtworkRequest.Size.FULL;
        Bitmap full = needFull ? fetch(source, size) : null;
        if (needFull && full == null) return null;
        Bitmap preview = store.load(source.id, file -> BitmapFactory.decodeFile(file.getAbsolutePath()),
            () -> thumbnail(needFull ? full : fetch(source, size)), png);
        return preview == null ? null : new Covers(full, preview);
    }

    private Covers bundledCover(Source source) {
        String path = source.artwork.substring("asset:".length());
        try (InputStream stream = application.getAssets().open(path)) {
            Bitmap logo = BitmapFactory.decodeStream(stream);
            if (logo == null) return null;
            Bitmap full = logo;
            if (!source.artworkBackground.isEmpty()) {
                // Leave room for the rounded corners on launcher and compact player tiles.
                full = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888);
                Canvas canvas = new Canvas(full);
                canvas.drawColor(Color.parseColor(source.artworkBackground));
                float scale = 416f / Math.max(logo.getWidth(), logo.getHeight());
                float x = logo.getWidth() * scale / 2;
                float y = logo.getHeight() * scale / 2;
                canvas.drawBitmap(logo, null, new RectF(256 - x, 256 - y, 256 + x, 256 + y),
                    new Paint(Paint.FILTER_BITMAP_FLAG));
            }
            return new Covers(full, thumbnail(full));
        } catch (IOException | IllegalArgumentException failure) {
            android.util.Log.w("Headlines", "Cannot load bundled cover " + path, failure);
            return null;
        }
    }

    private static Bitmap thumbnail(Bitmap full) {
        if (full == null) return null;
        int longest = Math.max(full.getWidth(), full.getHeight());
        if (longest <= 192) return full;
        return Bitmap.createScaledBitmap(full, Math.max(1, full.getWidth() * 192 / longest),
            Math.max(1, full.getHeight() * 192 / longest), true);
    }

    private Bitmap fetch(Source source, ArtworkRequest.Size size) {
        try {
            File directory = application.getCacheDir();
            File local = new File(directory, "art_" + source.id + ".img");
            Bitmap cached = decode(local, size);
            if (cached == null) cached = decode(new File(directory, "art_" + source.id + ".png"), size);
            if (cached != null) return cached;
            Downloaded downloaded = image(source.artwork, size);
            if (downloaded == null && source.format == SourceCatalog.Format.RSS) {
                for (String candidate : feedImages(source.url)) {
                    downloaded = image(candidate, size);
                    if (downloaded != null) break;
                }
            }
            if (downloaded == null) return null;
            store(local, downloaded.bytes());
            return downloaded.bitmap();
        } catch (Exception failure) {
            android.util.Log.d("Headlines", "Artwork unavailable for " + source.id, failure);
            return null;
        }
    }

    private static Bitmap decode(File file, ArtworkRequest.Size size) {
        if (!file.isFile()) return null;
        BitmapFactory.Options options = new BitmapFactory.Options();
        options.inJustDecodeBounds = true;
        BitmapFactory.decodeFile(file.getAbsolutePath(), options);
        return BitmapFactory.decodeFile(file.getAbsolutePath(), sized(options, size));
    }

    private static void store(File target, byte[] bytes) {
        AtomicFile file = new AtomicFile(target);
        FileOutputStream output = null;
        try {
            output = file.startWrite();
            output.write(bytes);
            file.finishWrite(output);
        } catch (IOException failure) {
            file.failWrite(output);
        }
    }

    private static BitmapFactory.Options sized(BitmapFactory.Options options, ArtworkRequest.Size size) {
        options.inJustDecodeBounds = false;
        options.inSampleSize = size.sampleSize(Math.max(options.outWidth, options.outHeight));
        return options;
    }

    private static Downloaded image(String url, ArtworkRequest.Size size) {
        if (url == null || url.isBlank()) return null;
        if (url.startsWith("http://")) url = "https://" + url.substring(7);
        if (!url.startsWith("https://")) return null;
        try {
            byte[] bytes = download(url);
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(bytes, 0, bytes.length, options);
            Bitmap bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.length, sized(options, size));
            return bitmap == null ? null : new Downloaded(bitmap, bytes);
        } catch (IOException failure) {
            return null;
        }
    }

    private static List<String> feedImages(String url) throws Exception {
        HttpURLConnection connection = open(url);
        try (InputStream input = connection.getInputStream()) {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true);
            parser.setInput(input, null);
            int imageDepth = -1;
            int itemDepth = -1;
            var candidates = new java.util.LinkedHashSet<String>();
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if ("item".equals(tag) || "entry".equals(tag)) {
                        if (!candidates.isEmpty()) break;
                        itemDepth = parser.getDepth();
                    }
                    String candidate = null;
                    if ("image".equals(tag)) {
                        candidate = parser.getAttributeValue(null, "href");
                        imageDepth = parser.getDepth();
                    } else if ("thumbnail".equals(tag)) {
                        candidate = parser.getAttributeValue(null, "url");
                    } else if ("logo".equals(tag) || ("url".equals(tag) && parser.getDepth() == imageDepth + 1)) {
                        candidate = parser.nextText().trim();
                    }
                    if (candidate != null && !candidate.isBlank()) {
                        candidates.add(new URL(connection.getURL(), candidate).toExternalForm());
                    }
                    if (candidates.size() >= 4) break;
                } else if (event == XmlPullParser.END_TAG) {
                    if (parser.getDepth() == itemDepth) break;
                    if (parser.getDepth() == imageDepth) imageDepth = -1;
                }
            }
            return new ArrayList<>(candidates);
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
        connection.setRequestProperty("User-Agent", "Headlines/1.0");
        return connection;
    }
}
