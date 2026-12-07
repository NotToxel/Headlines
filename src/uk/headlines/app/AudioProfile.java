package uk.headlines.app;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Measures decoded PCM without modifying the publisher's download. */
final class AudioProfile {
    private static final int WINDOW_MS = 100;
    private static final double QUIET = 0.004;

    static final class Range {
        final int from;
        final int to;
        final boolean matchedDownload;

        Range(int from, int to) {
            this(from, to, false);
        }

        Range(int from, int to, boolean matchedDownload) {
            this.from = from;
            this.to = to;
            this.matchedDownload = matchedDownload;
        }
    }

    private static final class Window {
        final double rms;
        final double texture;

        Window(double rms, double texture) {
            this.rms = rms;
            this.texture = texture;
        }
    }

    final double gainDb;
    final List<Range> silence;
    final List<Range> ads;

    private AudioProfile(double gainDb, List<Range> silence, List<Range> ads) {
        this.gainDb = gainDb;
        this.silence = silence;
        this.ads = ads;
    }

    static AudioProfile read(FileInputStream audio, SourceCatalog.Source source) throws IOException {
        List<Range> matches = matchDownload(audio.getChannel(), source.adMatches);
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            extractor.setDataSource(audio.getFD());
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat candidate = extractor.getTrackFormat(i);
                String mime = candidate.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = candidate;
                    break;
                }
            }
            if (format == null) throw new IOException("No audio track");
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, null, null, 0);
            decoder.start();
            Meter meter = new Meter();
            meter.configure(format);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEnded = false;
            boolean outputEnded = false;
            long deadline = System.nanoTime() + java.util.concurrent.TimeUnit.MINUTES.toNanos(2);
            while (!outputEnded) {
                if (Thread.currentThread().isInterrupted() || System.nanoTime() > deadline) {
                    throw new IOException("Audio analysis interrupted or timed out");
                }
                if (!inputEnded) {
                    int index = decoder.dequeueInputBuffer(5000);
                    if (index >= 0) {
                        ByteBuffer input = decoder.getInputBuffer(index);
                        int size = extractor.readSampleData(input, 0);
                        inputEnded = size < 0;
                        decoder.queueInputBuffer(index, 0, Math.max(size, 0),
                            inputEnded ? 0 : extractor.getSampleTime(), inputEnded ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                        if (!inputEnded) extractor.advance();
                    }
                }
                int index = decoder.dequeueOutputBuffer(info, 5000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) meter.configure(decoder.getOutputFormat());
                if (index >= 0) {
                    if (info.size > 0) {
                        ByteBuffer buffer = decoder.getOutputBuffer(index).order(ByteOrder.nativeOrder());
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        meter.add(buffer);
                    }
                    outputEnded = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    decoder.releaseOutputBuffer(index, false);
                }
            }
            return meter.finish(source.sponsorBreaks, matches);
        } finally {
            if (decoder != null) decoder.release();
            extractor.release();
        }
    }

    private static List<Range> matchDownload(FileChannel audio, List<SourceCatalog.AdMatch> candidates)
            throws IOException {
        List<Range> matches = new ArrayList<>();
        long size = audio.size();
        if (candidates.stream().noneMatch(match -> match.bytes == size)) return matches;
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
        ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
        for (long offset = 0; offset < size;) {
            int count = audio.read(buffer, offset);
            if (count <= 0) throw new IOException("Incomplete ad match");
            offset += count;
            buffer.flip();
            digest.update(buffer);
            buffer.clear();
        }
        StringBuilder hash = new StringBuilder(64);
        for (byte value : digest.digest()) {
            hash.append(Character.forDigit((value & 0xff) >>> 4, 16));
            hash.append(Character.forDigit(value & 0xf, 16));
        }
        for (SourceCatalog.AdMatch match : candidates) {
            if (match.bytes == size && match.sha256.contentEquals(hash)) {
                matches.add(new Range(match.fromMs, match.toMs, true));
            }
        }
        matches.sort(Comparator.comparingInt(range -> range.from));
        return matches;
    }

    private static final class Meter {
        final List<Window> windows = new ArrayList<>();
        int encoding;
        int channels;
        int windowSamples;
        int count;
        double sum;
        double change;
        double peak;
        float[] previous;

        void configure(MediaFormat format) {
            encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
                ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            windowSamples = Math.max(channels, format.getInteger(MediaFormat.KEY_SAMPLE_RATE) * channels / 10);
            previous = new float[channels];
        }

        void add(ByteBuffer pcm) throws IOException {
            boolean floating = encoding == AudioFormat.ENCODING_PCM_FLOAT;
            if (!floating && encoding != AudioFormat.ENCODING_PCM_16BIT) throw new IOException("Unsupported PCM format");
            while (pcm.remaining() >= (floating ? 4 : 2)) {
                float sample = floating ? pcm.getFloat() : pcm.getShort() / 32768f;
                int channel = count % channels;
                peak = Math.max(peak, Math.abs(sample));
                sum += sample * sample;
                change += Math.abs(sample - previous[channel]);
                previous[channel] = sample;
                if (++count == windowSamples) {
                    double rms = Math.sqrt(sum / count);
                    windows.add(new Window(rms, change / count / Math.max(rms, 0.001)));
                    count = 0;
                    sum = 0;
                    change = 0;
                }
            }
        }

        AudioProfile finish(boolean sponsorBreaks, List<Range> matches) {
            double energy = 0;
            int active = 0;
            for (Window window : windows) {
                if (window.rms > 0.015) {
                    energy += window.rms * window.rms;
                    active++;
                }
            }
            double gain = 0;
            if (active > 0) {
                double target = -18 - 10 * Math.log10(energy / active);
                double headroom = -1 - 20 * Math.log10(peak);
                gain = Math.max(-18, Math.min(12, Math.min(target, headroom)));
            }
            List<Range> pauses = pauses(windows);
            List<Range> silence = new ArrayList<>();
            for (Range pause : pauses) {
                if (pause.to - pause.from >= 900) silence.add(new Range(pause.from + 180, pause.to - 180));
            }
            if (!matches.isEmpty()) return new AudioProfile(gain, silence, matches);
            List<Range> ads = detectAds(windows, pauses);
            if (sponsorBreaks) {
                for (Range range : detectSponsorBreaks(windows)) {
                    if (ads.stream().noneMatch(ad -> ad.from < range.to && ad.to > range.from)) ads.add(range);
                }
                ads.sort(Comparator.comparingInt(range -> range.from));
            }
            return new AudioProfile(gain, silence, ads);
        }
    }

    private static List<Range> pauses(List<Window> windows) {
        List<Range> result = new ArrayList<>();
        int start = -1;
        for (int i = 0; i <= windows.size(); i++) {
            boolean quiet = i < windows.size() && windows.get(i).rms < QUIET;
            if (quiet && start < 0) start = i;
            else if (!quiet && start >= 0) {
                if (i - start >= 4) result.add(new Range(start * WINDOW_MS, i * WINDOW_MS));
                start = -1;
            }
        }
        return result;
    }

    private static List<Range> detectAds(List<Window> windows, List<Range> pauses) {
        List<Range> result = new ArrayList<>();
        if (windows.size() < 1200) return result;
        for (int i = 1; i < pauses.size(); i++) {
            int from = pauses.get(i - 1).to / WINDOW_MS;
            int to = pauses.get(i).from / WINDOW_MS;
            if (from < 120 || to > windows.size() - 120 || to - from < 150 || to - from > 900) continue;
            Window middle = average(windows, from, to);
            Window before = average(windows, from - 100, from - 5);
            Window after = average(windows, to + 5, to + 100);
            if (middle.rms > 1.7 * Math.max(before.rms, after.rms)
                    && Math.abs(middle.texture - before.texture) > 0.18
                    && Math.abs(middle.texture - after.texture) > 0.18) {
                result.add(new Range(from * WINDOW_MS, pauses.get(i).to));
            }
        }
        return result;
    }

    private static List<Range> detectSponsorBreaks(List<Window> windows) {
        List<Range> result = new ArrayList<>();
        for (int intro = 120; intro + 300 < windows.size(); intro += 5) {
            Window before = average(windows, intro - 100, intro - 15);
            Window hit = average(windows, intro, intro + 20);
            if (hit.rms < 0.07 || hit.rms < 2 * before.rms || hit.texture < before.texture + 0.12) continue;
            int limit = Math.min(intro + 750, windows.size() - 100);
            for (int end = intro + 160; end < limit; end += 5) {
                Window tail = average(windows, end - 20, end);
                Window after = average(windows, end + 5, end + 70);
                Window block = average(windows, intro + 20, end);
                boolean matchedReturn = after.rms >= before.rms * 0.60 && after.rms <= before.rms * 1.40
                    && Math.abs(after.texture - before.texture) < 0.12;
                boolean clearChange = tail.rms > 1.5 * after.rms && tail.texture > after.texture + 0.10;
                if (matchedReturn && clearChange && block.rms >= 1.25 * before.rms) {
                    result.add(new Range(Math.max(0, intro * WINDOW_MS - 2500), end * WINDOW_MS));
                    intro = end;
                    break;
                }
            }
        }
        return result;
    }

    private static Window average(List<Window> windows, int from, int to) {
        double energy = 0;
        double texture = 0;
        int audible = 0;
        for (int i = from; i < to; i++) {
            Window window = windows.get(i);
            if (window.rms < QUIET) continue;
            energy += window.rms * window.rms;
            texture += window.texture;
            audible++;
        }
        return audible == 0 ? new Window(0, 0) : new Window(Math.sqrt(energy / audible), texture / audible);
    }
}
