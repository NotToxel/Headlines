package uk.headlines.app;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class SourceCatalog {
    private static SourceCatalog instance;
    enum Format { RSS, AUDIO, PAGE }

    static final class Source {
        final String id;
        final String title;
        final String description;
        final String provider;
        final String summary;
        final List<String> tags;
        final int seconds;
        final Format format;
        final String url;
        final String pattern;
        final String artwork;
        final String artworkBackground;

        boolean bundledArtwork() { return artwork.startsWith("asset:"); }
        final boolean edgeExamples;
        final boolean scanAds;
        final boolean sponsorBreaks;
        final String region;
        final String area;
        final String newsType;
        final String cadence;
        final boolean worldNews;

        Source(JSONObject item) throws JSONException {
            id = item.getString("id");
            title = item.getString("title");
            description = item.getString("description");
            provider = item.optString("provider", title);
            summary = item.optString("summary", description);
            var assigned = new ArrayList<String>();
            JSONArray labels = item.optJSONArray("tags");
            if (labels != null) {
                for (int i = 0; i < labels.length(); i++) assigned.add(labels.getString(i));
            }
            tags = java.util.Collections.unmodifiableList(assigned);
            seconds = item.optInt("seconds");
            format = Format.valueOf(item.getString("format"));
            url = item.getString("url");
            pattern = item.optString("pattern");
            artwork = item.optString("artwork");
            artworkBackground = item.optString("artworkBackground");
            edgeExamples = item.optBoolean("edgeExamples");
            scanAds = item.optBoolean("scanAds", true);
            sponsorBreaks = item.optBoolean("sponsorBreaks");
            region = item.optString("region");
            area = item.optString("area");
            newsType = item.optString("newsType", "Custom feed");
            cadence = item.optString("cadence");
            worldNews = item.optBoolean("worldNews");
        }
    }

    private final Map<String, Source> sources = new LinkedHashMap<>();
    private final List<Source> starter = new ArrayList<>();
    private final SharedPreferences preferences;

    static synchronized SourceCatalog get(Context context) {
        if (instance == null) instance = new SourceCatalog(context.getApplicationContext());
        return instance;
    }

    private SourceCatalog(Context context) {
        preferences = context.getSharedPreferences("source_catalog", Context.MODE_PRIVATE);
        try (InputStream input = context.getResources().openRawResource(R.raw.sources)) {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            byte[] bytes = new byte[8192];
            for (int count; (count = input.read(bytes)) != -1;) buffer.write(bytes, 0, count);
            JSONObject catalog = new JSONObject(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            JSONArray bundled = catalog.getJSONArray("sources");
            for (int i = 0; i < bundled.length(); i++) {
                JSONObject item = bundled.getJSONObject(i);
                Source source = new Source(item);
                sources.put(source.id, source);
            }
            JSONArray initial = catalog.getJSONArray("starter");
            for (int i = 0; i < initial.length(); i++) {
                Source source = find(initial.getString(i));
                if (source != null && !starter.contains(source)) starter.add(source);
            }
            JSONArray custom = new JSONArray(preferences.getString("custom", "[]"));
            for (int i = 0; i < custom.length(); i++) {
                Source source = new Source(custom.getJSONObject(i));
                sources.put(source.id, source);
            }
            // Older installs used an implicit queue until the user first edited it.
            // Persist that choice once so catalogue changes cannot repopulate an empty Home.
            if (!preferences.contains("selected")) {
                try {
                    var info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
                    setSelected(initialSelection(starter, info.firstInstallTime, info.lastUpdateTime));
                } catch (android.content.pm.PackageManager.NameNotFoundException unavailable) {
                    setSelected(new ArrayList<>());
                }
            }
        } catch (IOException | JSONException failure) {
            throw new IllegalStateException("Could not read the source catalogue", failure);
        }
    }

    static <T> List<T> initialSelection(List<T> starter, long installed, long updated) {
        return installed > 0 && updated > installed ? new ArrayList<>(starter) : new ArrayList<>();
    }

    List<Source> starter() { return new ArrayList<>(starter); }

    List<Source> all() { return new ArrayList<>(sources.values()); }

    Source find(String id) { return sources.get(id); }

    List<Source> selected() {
        String saved = preferences.getString("selected", null);
        if (saved == null) return new ArrayList<>();
        try {
            List<Source> selected = new ArrayList<>();
            JSONArray ids = new JSONArray(saved);
            for (int i = 0; i < ids.length(); i++) {
                Source source = find(ids.getString(i));
                if (source != null && !selected.contains(source)) selected.add(source);
            }
            return selected;
        } catch (JSONException failure) {
            return new ArrayList<>();
        }
    }

    void setSelected(List<Source> selected) {
        JSONArray ids = new JSONArray();
        for (Source source : selected) ids.put(source.id);
        preferences.edit().putString("selected", ids.toString()).apply();
    }

    Source add(String title, String address, Format format, String artwork) {
        if (title.isEmpty()) throw new IllegalArgumentException("Enter a source name.");
        URI url;
        try {
            url = URI.create(address);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException("Enter a valid HTTPS address.");
        }
        if (!"https".equalsIgnoreCase(url.getScheme()) || url.getHost() == null || url.getUserInfo() != null) {
            throw new IllegalArgumentException("Enter a public HTTPS feed or audio address.");
        }
        if (!artwork.isEmpty()) {
            URI cover;
            try {
                cover = URI.create(artwork);
            } catch (IllegalArgumentException invalid) {
                throw new IllegalArgumentException("Enter a valid HTTPS artwork address.");
            }
            if (!"https".equalsIgnoreCase(cover.getScheme()) || cover.getHost() == null || cover.getUserInfo() != null) {
                throw new IllegalArgumentException("Enter a valid HTTPS artwork address.");
            }
        }
        for (Source source : sources.values()) {
            if (URI.create(source.url).equals(url)) return source;
        }
        try {
            JSONArray custom = new JSONArray(preferences.getString("custom", "[]"));
            JSONObject item = new JSONObject().put("id", "CUSTOM_" + UUID.randomUUID())
                .put("title", title).put("url", url.toASCIIString()).put("format", format.name())
                .put("artwork", artwork)
                .put("description", format == Format.RSS ? "Custom podcast feed" : "Custom audio bulletin");
            Source source = new Source(item);
            custom.put(item);
            preferences.edit().putString("custom", custom.toString()).apply();
            sources.put(source.id, source);
            return source;
        } catch (JSONException failure) {
            throw new IllegalStateException("Could not store the source", failure);
        }
    }
}
