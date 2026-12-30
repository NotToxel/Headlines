package uk.headlines.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.MediaMetadataRetriever;
import android.net.Network;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.HttpURLConnection;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.HashSet;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import uk.headlines.app.SourceCatalog.Source;

final class Bulletins {
    private static final long MAX_AUDIO_BYTES = 64L * 1024 * 1024;
    private static final Set<File> CLEANED_DIRECTORIES = new HashSet<>();
    private static final long MAX_AUDIO_NANOS = TimeUnit.SECONDS.toNanos(60);

    record Storage(long savedBytes, long estimatedBytes, int unknownSources) { }

    // Keep dates separate. The fallback "updated" sort key may be a local download time.
    record EditionTimes(long published, long modified, long downloaded, long checked, long pinned) {
        static long publication(String identity) {
            if (identity == null) return 0;
            int separator = identity.lastIndexOf('|');
            if (separator < 0) return 0;
            try {
                return Math.max(0, Long.parseLong(identity.substring(separator + 1)));
            } catch (NumberFormatException invalid) {
                return 0;
            }
        }

        static boolean relative(long time, long now) {
            return time > 0 && time <= now && now - time < TimeUnit.DAYS.toMillis(1);
        }
    }

    static final class Episode {
        final Source source;
        final File audio;
        final long updated;
        final EditionTimes times;
        final long savedAt;
        final int seconds;
        final String editionKey;

        final String listeningId;

        Episode(Source source, File audio, long updated, int seconds) {
            this(source, audio, updated, seconds, null);
        }

        Episode(Source source, File audio, long updated, int seconds, String identity) {
            this(source, audio, updated, seconds, identity, 0, 0);
        }

        Episode(Source source, File audio, long updated, int seconds, String identity, long modified, long checked) {
            listeningId = listeningId(identity, updated);
            this.source = source;
            this.audio = audio;
            this.updated = updated;
            this.seconds = seconds;
            savedAt = audio.lastModified();
            times = new EditionTimes(EditionTimes.publication(identity), modified, savedAt, checked, 0);
            editionKey = updated + ":" + audio.length() + ":" + savedAt;
        }
    }

    static String listeningId(String identity, long updated) {
        return identity == null || identity.equals("|0") || identity.isEmpty()
            ? "date:" + updated : "feed:" + identity;
    }

    static final class Result {
        final Episode episode;
        final boolean savedCopy;
        final boolean downloaded;

        Result(Episode episode, boolean savedCopy) {
            this(episode, savedCopy, false);
        }

        Result(Episode episode, boolean savedCopy, boolean downloaded) {
            this.episode = episode;
            this.savedCopy = savedCopy;
            this.downloaded = downloaded;
        }
    }

    static final class FeedAudio {
        final String url;
        final long published;
        String chapters = "";
        String transcript = "";
        String description = "";
        final String identity;

        FeedAudio(String url, long published, String guid) {
            this.url = url;
            this.published = published;
            this.identity = guid + "|" + published;
        }

        boolean supersedes(FeedAudio current) {
            // Keep publisher order for ties and when the leading item is undated.
            return current == null || (current.published > 0 && published > current.published);
        }
    }

    // Revalidate the parsed feed independently of its audio. Even an unchanged feed
    // can point to a rolling MP3, so always check the audio response too.
    private record FeedSnapshot(FeedAudio item, String etag, long modified) {}
    private static final java.util.Map<String, FeedSnapshot> feeds =
        java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>() {
            @Override protected boolean removeEldestEntry(java.util.Map.Entry<String, FeedSnapshot> eldest) {
                return size() > 48;
            }
        });

    static boolean sameStrongAudio(String oldTag, String newTag, long saved, long incoming) {
        return saved > 0 && saved == incoming && oldTag != null && oldTag.length() > 2
            && oldTag.startsWith("\"") && oldTag.endsWith("\"") && oldTag.equals(newTag);
    }

    private final File directory;
    private final SharedPreferences preferences;
    private final Network network;
    private final Context context;
    private DownloadAnalysis analysis;

    Bulletins(Context context) {
        this(context, null);
    }

    Bulletins(Context context, Network network) {
        this.context = context.getApplicationContext();
        directory = context.getFilesDir();
        cleanInterruptedDownloads(directory);
        preferences = context.getSharedPreferences("bulletins", Context.MODE_PRIVATE);
        this.network = network;
    }

    private static synchronized void cleanInterruptedDownloads(File directory) {
        if (CLEANED_DIRECTORIES.contains(directory)) return;
        File[] partials = directory.listFiles((dir, name) -> name.endsWith(".part"));
        if (partials == null) return;
        for (File partial : partials) {
            if (partial.isFile() && !partial.delete()) {
                android.util.Log.w("Headlines", "Could not remove an interrupted download");
            }
        }
        CLEANED_DIRECTORIES.add(directory);
    }

    Storage storage(List<Source> selected) {
        long saved = 0;
        File[] audio = directory.listFiles((dir, name) -> name.endsWith(".mp3"));
        if (audio != null) {
            for (File file : audio) if (file.isFile()) saved += file.length();
        }
        long estimate = 0;
        int unknown = 0;
        for (Source source : selected) {
            long bytes = preferences.getLong(source.id + ".length", 0);
            if (bytes <= 0) bytes = new File(directory, source.id + ".mp3").length();
            if (bytes > 0) estimate += bytes;
            else unknown++;
        }
        return new Storage(saved, estimate, unknown);
    }

    int averageSeconds(Source source) {
        return Math.round(preferences.getFloat(source.id + ".average", source.seconds));
    }

    long savedUpdate(Source source) {
        return preferences.getLong(source.id + ".updated", 0);
    }

    boolean remove(SavedDownload item) {
        String id = item.id();
        synchronized (id.intern()) {
            synchronized (preferences) {
                if (!item.remove(directory)) return false;
                preferences.edit().remove(id + ".scans").remove(id + ".checked").remove(id + ".description").remove(id + ".modified").remove(id + ".reading").remove(id + ".chapters").remove(id + ".transcript")
                    .remove(id + ".url").remove(id + ".episode").remove(id + ".etag")
                    .remove(id + ".updated").remove(id + ".length").remove(id + ".seconds").apply();
                context.getSharedPreferences("ad_corrections", Context.MODE_PRIVATE).edit()
                    .remove(id).remove(id + ".edition").apply();
                AudioProfileCache.remove(context.getCacheDir(), id);
                return true;
            }
        }
    }

    boolean rescan(SavedDownload item, Source source, Consumer<AudioProfile.Progress> progress,
            java.util.function.IntConsumer candidates) throws IOException {
        synchronized (source.id.intern()) {
            Episode edition = saved(source);
            if (edition == null || !item.matches(edition.audio)) return false;
            boolean scanAds = DownloadAnalysis.scanAds(context, source);
            AudioProfile result = downloadAnalysis().scan(edition, duration(edition.audio), scanAds, progress, candidates);
            if (result == null) return false;
            return storeAnalysis(edition, result, scanAds);
        }
    }

    ScanHistory.Summary scanSummary(Source source) {
        return ScanHistory.summary(preferences.getString(source.id + ".scans", ""));
    }

    private boolean cacheAnalysis(Episode edition, AudioProfile profile, boolean scanAds) {
        String id = edition.source.id;
        if (!AudioProfileCache.write(context.getCacheDir(), id, DownloadAnalysis.key(edition, scanAds), profile)) return false;
        String key = id + ".scans";
        String updated = ScanHistory.record(preferences.getString(key, ""), edition.listeningId,
            scanAds, profile.ads.stream().anyMatch(ad -> ad.matchedPattern), !profile.ads.isEmpty(),
            profile.edges.introEnd() > 0, profile.edges.outroStart() > 0);
        preferences.edit().putString(key, updated).apply();
        return true;
    }

    boolean storeAnalysis(Episode edition, AudioProfile profile, boolean scanAds) {
        synchronized (preferences) {
            Episode current = savedEdition(edition.source);
            if (current == null || !current.editionKey.equals(edition.editionKey)) return false;
            return cacheAnalysis(edition, profile, scanAds);
        }
    }

    PinnedAudio.Pin pinCandidate(Source source) {
        synchronized (source.id.intern()) {
            Episode current = saved(source);
            if (current == null) return null;
            var item = new SavedDownload(source.id, current.audio.length(), current.savedAt);
            return new PinnedAudio.Pin(item, current.listeningId, source.title, source.provider);
        }
    }

    boolean pinSaved(Source source, PinnedAudio.Pin selected, long byteLimit) throws IOException {
        if (!source.id.equals(selected.item().id())) return false;
        return new PinnedAudio(directory, byteLimit).pinIfCurrent(selected, () -> pinCandidate(source));
    }

    Episode saved(Source source) {
        // Read the file and its metadata together while a replacement is committed.
        synchronized (preferences) {
            return savedEdition(source);
        }
    }

    record OpenedEdition(Episode episode, FileInputStream stream) { }

    OpenedEdition openSaved(Episode queued) throws IOException {
        synchronized (preferences) {
            Episode saved = savedEdition(queued.source);
            Episode edition = saved == null ? queued : saved;
            return new OpenedEdition(edition, new FileInputStream(edition.audio));
        }
    }

    private Episode savedEdition(Source source) {
        File audio = new File(directory, source.id + ".mp3");
        long length = audio.length();
        if (length == 0 || length != preferences.getLong(source.id + ".length", length)) return null;
        return new Episode(source, audio, preferences.getLong(source.id + ".updated", audio.lastModified()),
            preferences.getInt(source.id + ".seconds", source.seconds),
            preferences.getString(source.id + ".episode", null),
            preferences.getLong(source.id + ".modified", 0), preferences.getLong(source.id + ".checked", 0));
    }

    Result refresh(Source source) {
        return refresh(source, false, new DownloadCancellation());
    }

    Result refresh(Source source, boolean repair, DownloadCancellation cancellation) {
        return refresh(source, repair, cancellation, true);
    }

    Result refreshForPlayback(Source source, boolean repair, DownloadCancellation cancellation) {
        // The player publishes early findings and caches the full scan while listening.
        return refresh(source, repair, cancellation, false);
    }

    private Result refresh(Source source, boolean repair, DownloadCancellation cancellation, boolean scan) {
        synchronized (source.id.intern()) {
            try {
                cancellation.check();
                String key = source.id + ".checked";
                if (!scan && !repair && EditionPosition.recentlyChecked(
                        preferences.getLong(key, 0), System.currentTimeMillis())) {
                    Episode recent = saved(source);
                    if (recent != null) return new Result(recent, false);
                }
                Result result = fetch(source, repair, cancellation, scan);
                if (!result.savedCopy && result.episode != null) {
                    preferences.edit().putLong(key, System.currentTimeMillis()).apply();
                }
                return result;
            } catch (IOException | RuntimeException failure) {
                if (cancellation.isCancelled() || Thread.currentThread().isInterrupted()) return new Result(null, false);
                android.util.Log.w("Headlines", "Could not refresh " + source.id, failure);
                return new Result(repair ? null : saved(source), true);
            }
        }
    }

    private Result fetch(Source source, boolean repair, DownloadCancellation cancellation, boolean scan) throws IOException {
        Episode previous = repair ? null : saved(source);
        FeedAudio feed = source.format == SourceCatalog.Format.RSS ? latestFeedAudio(source.url, cancellation, repair) : null;
        String url;
        switch (source.format) {
            case PAGE: url = latestPageAudio(source, cancellation); break;
            case AUDIO: url = source.url; break;
            case RSS: url = feed.url; break;
            default: throw new AssertionError(source.format);
        }
        boolean sameUrl = url.equals(preferences.getString(source.id + ".url", ""));
        String oldIdentity = preferences.getString(source.id + ".episode", "");
        boolean sameEdition = feed == null || feed.identity.equals(oldIdentity);
        if (previous != null && feed != null && feed.published > 0 && feed.published < previous.updated
                && oldIdentity.endsWith("|" + previous.updated)) {
            return new Result(previous, true);
        }

        HttpURLConnection connection = open(url, cancellation);
        File staging = new File(directory, source.id + ".part");
        try {
            // A rolling link can serve different audio even when the feed hasn't changed.
            // updated may be a publication or local download time, never use it as a validator.
            if (previous != null && sameUrl && sameEdition) {
                String etag = preferences.getString(source.id + ".etag", "");
                long modified = preferences.getLong(source.id + ".modified", 0);
                if (etag.isEmpty() && modified > 0) connection.setIfModifiedSince(modified);
                if (!etag.isEmpty()) connection.setRequestProperty("If-None-Match", etag);
            }

            int status = connection.getResponseCode();
            if (status == HttpURLConnection.HTTP_NOT_MODIFIED && previous != null && sameUrl && sameEdition) {
                saveLinks(previous, feed);
                return new Result(previous, false);
            }
            String type = connection.getContentType();
            if (status != HttpURLConnection.HTTP_OK || !downloadableAudioType(type)) {
                throw new IOException("Expected audio, received HTTP " + status);
            }
            long expected = connection.getContentLengthLong();
            // Some origins ignore conditional requests but return an identical strong validator.
            if (previous != null && sameUrl && sameEdition && sameStrongAudio(
                    preferences.getString(source.id + ".etag", ""), connection.getHeaderField("ETag"),
                    previous.audio.length(), expected)) {
                saveLinks(previous, feed);
                return new Result(previous, false);
            }
            if (expected > MAX_AUDIO_BYTES) throw new IOException("Audio exceeds the download limit");

            try (InputStream input = connection.getInputStream();
                    FileOutputStream output = new FileOutputStream(staging)) {
                long start = System.nanoTime();
                long size = 0;
                byte[] buffer = new byte[32_768];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    cancellation.check();
                    size += count;
                    if (size > MAX_AUDIO_BYTES || System.nanoTime() - start > MAX_AUDIO_NANOS) {
                        throw new IOException("Audio exceeds the download limit");
                    }
                    output.write(buffer, 0, count);
                }
                output.getFD().sync();
            }
            long received = staging.length();
            if (received == 0 || (expected >= 0 && received != expected)) {
                throw new IOException("Incomplete bulletin");
            }

            cancellation.check();
            if (previous != null && sameEdition && sameAudio(previous.audio, staging, cancellation)) {
                preferences.edit().putString(source.id + ".url", url)
                    .putLong(source.id + ".modified", connection.getLastModified())
                    .putString(source.id + ".etag", connection.getHeaderField("ETag")).apply();
                saveLinks(previous, feed);
                return new Result(previous, false);
            }
            int duration = duration(staging);
            int seconds = Math.max(1, Math.round(duration / 1000f));
            cancellation.check();
            long modified = connection.getLastModified();
            long updated = feed != null && feed.published > 0 ? feed.published
                : modified > 0 ? modified : System.currentTimeMillis();
            Episode staged = new Episode(source, staging, updated, seconds);
            boolean scanAds = scan && DownloadAnalysis.scanAds(context, source);
            AudioProfile profile = scan ? downloadAnalysis().scan(staged, duration, scanAds) : null;
            File audio = new File(directory, source.id + ".mp3");
            synchronized (preferences) {
                cancellation.check();
                Files.move(staging.toPath(), audio.toPath(), StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
                Episode edition = new Episode(source, audio, updated, seconds, feed == null ? null : feed.identity, modified, 0);
                if (profile != null) cacheAnalysis(edition, profile, scanAds);
                float lastAverage = preferences.getFloat(source.id + ".average", seconds);
                float average = previous != null && previous.updated == updated ? lastAverage
                    : lastAverage * 0.8f + seconds * 0.2f;
                preferences.edit().putString(source.id + ".url", url)
                    .putString(source.id + ".episode", feed == null ? null : feed.identity)
                    .putLong(source.id + ".modified", connection.getLastModified())
                    .putString(source.id + ".etag", connection.getHeaderField("ETag"))
                    .putLong(source.id + ".updated", updated)
                    .putLong(source.id + ".length", received)
                    .putInt(source.id + ".seconds", seconds)
                    .putFloat(source.id + ".average", average)
                    .apply();
                saveLinks(edition, feed);
                return new Result(edition, false, true);
            }
        } finally {
            if (staging.exists()) staging.delete();
            close(connection, cancellation);
        }
    }

    static boolean sameAudio(File saved, File incoming, DownloadCancellation cancellation) throws IOException {
        if (saved.length() != incoming.length()) return false;
        try (var left = new java.io.DataInputStream(new FileInputStream(saved));
             var right = new FileInputStream(incoming)) {
            byte[] a = new byte[32_768], b = new byte[a.length];
            int count;
            while ((count = right.read(b)) != -1) {
                cancellation.check();
                left.readFully(a, 0, count);
                if (!Arrays.equals(a, b)) return false;
            }
            return left.read() == -1;
        }
    }

    private synchronized DownloadAnalysis downloadAnalysis() {
        if (analysis == null) analysis = new DownloadAnalysis(context);
        return analysis;
    }

    private String latestPageAudio(Source source, DownloadCancellation cancellation) throws IOException {
        HttpURLConnection connection = open(source.url, cancellation);
        try (InputStream input = connection.getInputStream()) {
            ByteArrayOutputStream page = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int count;
            while (page.size() < 1_500_000 && (count = input.read(buffer)) != -1) {
                cancellation.check();
                page.write(buffer, 0, count);
            }
            Matcher match = Pattern.compile(source.pattern).matcher(new String(page.toByteArray(), StandardCharsets.UTF_8));
            if (!match.find()) throw new IOException("Download link missing");
            String url = match.group(1);
            return url.startsWith("//") ? "https:" + url : url;
        } finally {
            close(connection, cancellation);
        }
    }

    String previewAddress(Source source, DownloadCancellation request) throws IOException {
        Episode local = saved(source);
        if (local != null) return local.audio.getAbsolutePath();
        String address = switch (source.format) {
            case RSS -> latestFeedAudio(source.url, request).url;
            case AUDIO -> source.url;
            case PAGE -> latestPageAudio(source, request);
        };
        if (!address.startsWith("https://")) throw new IOException("Expected HTTPS audio");
        return address;
    }

    record Links(String key, String chapters, String transcript, String description) {
        Links(String key, String chapters, String transcript) { this(key, chapters, transcript, ""); }
    }

    Links links(Episode episode) {
        String id = episode.source.id;
        String key = id + ":" + episode.editionKey;
        if (!key.equals(preferences.getString(id + ".reading", ""))) return null;
        String chapters = preferences.getString(id + ".chapters", "");
        String transcript = preferences.getString(id + ".transcript", "");
        String description = preferences.getString(id + ".description", "");
        // Preserve the speech cache key when a description is the only metadata.
        if (chapters.isEmpty() && transcript.isEmpty()) key = "edition:" + key;
        return new Links(key, chapters, transcript, description);
    }

    private void saveLinks(Episode episode, FeedAudio feed) {
        if (feed == null) return;
        String id = episode.source.id;
        preferences.edit().putString(id + ".reading", id + ":" + episode.editionKey)
            .putString(id + ".description", feed.description)
            .putString(id + ".chapters", feed.chapters)
            .putString(id + ".transcript", feed.transcript).apply();
    }

    FeedAudio latestFeedAudio(String url, DownloadCancellation cancellation) throws IOException {
        return latestFeedAudio(url, cancellation, false);
    }

    private FeedAudio latestFeedAudio(String url, DownloadCancellation cancellation, boolean repair) throws IOException {
        FeedSnapshot cached = repair ? null : feeds.get(url);
        HttpURLConnection connection = open(url, cancellation);
        try {
            if (cached != null) {
                if (cached.etag() != null) connection.setRequestProperty("If-None-Match", cached.etag());
                else connection.setIfModifiedSince(cached.modified());
                if (connection.getResponseCode() == HttpURLConnection.HTTP_NOT_MODIFIED) return cached.item();
            }
            FeedAudio latest;
            try (InputStream input = new java.io.BufferedInputStream(connection.getInputStream(), 32768)) {
                latest = parseFeed(input, cancellation);
            }
            String etag = connection.getHeaderField("ETag");
            long modified = connection.getLastModified();
            String cache = connection.getHeaderField("Cache-Control");
            if (cacheableFeed(etag, modified, cache)) {
                feeds.put(url, new FeedSnapshot(latest, etag == null || etag.isEmpty() ? null : etag, modified));
            } else feeds.remove(url);
            return latest;
        } finally {
            close(connection, cancellation);
        }
    }

    static boolean cacheableFeed(String etag, long modified, String cache) {
        return (modified > 0 || (etag != null && !etag.isEmpty()))
            && (cache == null || !cache.toLowerCase(Locale.ROOT).contains("no-store"));
    }

    private FeedAudio parseFeed(InputStream input, DownloadCancellation cancellation) throws IOException {
        try {
            XmlPullParser parser = Xml.newPullParser();
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false);
            parser.setInput(input, null);
            int itemDepth = 0;
            String enclosure = null;
            String guid = "";
            long published = 0;
            String chapters = "";
            String transcript = "";
            StringBuilder description = new StringBuilder();
            int descriptionDepth = 0;
            FeedAudio latest = null;
            for (int event = parser.next(); event != XmlPullParser.END_DOCUMENT; event = parser.next()) {
                cancellation.check();
                if (event == XmlPullParser.START_TAG) {
                    String tag = parser.getName();
                    if (itemDepth == 0 && "item".equals(tag)) {
                        itemDepth = parser.getDepth();
                        description.setLength(0);
                        enclosure = null;
                        chapters = "";
                        transcript = "";
                        guid = "";
                        published = 0;
                    } else if (itemDepth > 0 && parser.getDepth() == itemDepth + 1) {
                        if ("description".equals(tag)) {
                            descriptionDepth = parser.getDepth();
                        } else if ("chapters".equals(tag) || "transcript".equals(tag)) {
                            String link = parser.getAttributeValue(null, "url");
                            String mime = parser.getAttributeValue(null, "type");
                            if (mime != null) mime = mime.split(";", 2)[0].trim().toLowerCase(java.util.Locale.ROOT);
                            if (link != null && link.length() <= 4096 && link.startsWith("https://")) {
                                if ("chapters".equals(tag) && "application/json+chapters".equals(mime)) chapters = link;
                                if ("transcript".equals(tag) && ("text/vtt".equals(mime)
                                        || "application/x-subrip".equals(mime)
                                        || ("text/plain".equals(mime) && transcript.isEmpty()))) transcript = link;
                            }
                        } else if ("enclosure".equals(tag)) {
                            String type = parser.getAttributeValue(null, "type");
                            String address = parser.getAttributeValue(null, "url");
                            if (type != null && type.startsWith("audio/") && address != null) {
                                if (address.startsWith("https://")) enclosure = address;
                                else if (address.startsWith("http://")) enclosure = "https://" + address.substring(7);
                            }
                        } else if ("pubDate".equals(tag)) {
                            published = publicationTime(parser.nextText());
                        } else if ("guid".equals(tag)) {
                            guid = parser.nextText().trim();
                        }
                    }
                } else if (descriptionDepth > 0 && event == XmlPullParser.TEXT && description.length() < 4096) {
                    String text = parser.getText();
                    description.append(text, 0, Math.min(text.length(), 4096 - description.length())).append(' ');
                } else if (event == XmlPullParser.END_TAG && parser.getDepth() == descriptionDepth) {
                    descriptionDepth = 0;
                } else if (event == XmlPullParser.END_TAG && parser.getDepth() == itemDepth) {
                    if (enclosure != null) {
                        FeedAudio item = new FeedAudio(enclosure, published, guid);
                        item.description = android.text.Html.fromHtml(description.toString(),
                            android.text.Html.FROM_HTML_MODE_COMPACT).toString().replaceAll("\\s+", " ").trim();
                        item.chapters = chapters;
                        item.transcript = transcript;
                        if (item.supersedes(latest)) latest = item;
                    }
                    itemDepth = 0;
                }
            }
            if (latest == null) throw new IOException("RSS feed has no audio episode");
            return latest;
        } catch (XmlPullParserException failure) {
            throw new IOException("Invalid RSS feed", failure);
        }
    }

    private static long publicationTime(String date) {
        try {
            return ZonedDateTime.parse(date.trim(), DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant().toEpochMilli();
        } catch (DateTimeParseException failure) {
            try {
                return new SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss z", Locale.US).parse(date.trim()).getTime();
            } catch (ParseException invalid) {
                return 0;
            }
        }
    }

    static boolean downloadableAudioType(String contentType) {
        if (contentType == null) return false;
        int separator = contentType.indexOf(';');
        String mime = (separator == -1 ? contentType : contentType.substring(0, separator))
            .trim().toLowerCase(Locale.ROOT);
        return mime.startsWith("audio/") || mime.equals("application/octet-stream") || mime.equals("binary/octet-stream");
    }

    private static int duration(File file) throws IOException {
        MediaMetadataRetriever metadata = new MediaMetadataRetriever();
        try {
            metadata.setDataSource(file.getAbsolutePath());
            if (!"yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    || "yes".equals(metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO))) {
                throw new IOException("Downloaded file is not an audio edition");
            }
            String value = metadata.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (value == null) throw new IOException("MP3 duration missing");
            int milliseconds = Integer.parseInt(value);
            if (milliseconds <= 0) throw new IOException("Empty bulletin");
            return milliseconds;
        } finally {
            metadata.release();
        }
    }

    private HttpURLConnection open(String url, DownloadCancellation cancellation) throws IOException {
        URL address = new URL(url);
        HttpURLConnection connection = (HttpURLConnection) (network == null
            ? address.openConnection() : network.openConnection(address));
        connection.setConnectTimeout(8_000);
        connection.setReadTimeout(10_000);
        connection.setUseCaches(false);
        connection.setRequestProperty("Cache-Control", "no-cache");
        cancellation.track(connection);
        return connection;
    }

    private void close(HttpURLConnection connection, DownloadCancellation cancellation) {
        try {
            connection.disconnect();
        } finally {
            cancellation.untrack(connection);
        }
    }
}
