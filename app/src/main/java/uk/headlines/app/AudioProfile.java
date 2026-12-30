package uk.headlines.app;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/** Measures decoded PCM without modifying the publisher's download. */
final class AudioProfile {
    static final int WINDOW_MS = 100;
    private static final double QUIET = 0.004;
    static final int OPENING_PRIORITY_MS = 60_000;
    private static final int CLOSING_PREROLL_MS = 5_000;

    enum Stage { AUDIO, PREPARING, OPENING, CLOSING, ADS_AND_OUTRO, ADS, FINISHING, COMPLETE, FAILED }

    record Progress(Stage stage, int percent) {
        Progress(Stage stage) { this(stage, -1); }

        boolean active() { return stage != Stage.COMPLETE && stage != Stage.FAILED; }
        boolean measured() { return active() && percent > 0; }

        static Progress scanning(Stage stage, int windows, int duration) {
            // Reserve completion for the checks performed after the decoder reaches the end.
            int percent = duration > 0 ? (int) Math.min(99, windows * (WINDOW_MS * 100L) / duration) : -1;
            return new Progress(stage, percent);
        }
    }

    static final class Range {
        final int from;
        final int to;
        final boolean matchedPattern;
        final boolean repeatedAudio;

        Range(int from, int to) {
            this(from, to, false, false);
        }

        Range(int from, int to, boolean matchedPattern) {
            this(from, to, matchedPattern, false);
        }

        Range(int from, int to, boolean matchedPattern, boolean repeatedAudio) {
            this.from = from;
            this.to = to;
            this.matchedPattern = matchedPattern;
            this.repeatedAudio = repeatedAudio;
        }

        // Older pattern-only scans stored starts on a 100 ms grid. The MP3
        // header pass can place the same boundary a few frames away.
        boolean sameStart(int marker) {
            return Math.abs((long) from - marker) <= 500;
        }

        boolean autoSkip(boolean ads, boolean repeatedAds, boolean restored) {
            return !restored && (repeatedAudio ? repeatedAds : ads);
        }
    }

    static final class Window {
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
    final BriefingEdges.Matches edges;

    AudioProfile(double gainDb, List<Range> silence, List<Range> ads, BriefingEdges.Matches edges) {
        this.gainDb = gainDb;
        this.silence = silence;
        this.ads = ads;
        this.edges = edges;
    }

    static AudioProfile read(FileInputStream audio, boolean sponsorBreaks, List<AdPatterns.Template> templates,
            Consumer<List<Range>> found, List<BriefingEdges.Template> edges, int duration,
            IntConsumer foundIntro, IntConsumer foundOutro, Consumer<Progress> progress) throws IOException {
        // Null explicitly disables all ad classifiers. Empty templates still allow acoustic detection.
        sponsorBreaks = sponsorBreaks && templates != null;
        boolean candidate = duration >= 120_000 && Runtime.getRuntime().availableProcessors() >= 2;
        SponsorSplices index = sponsorBreaks || candidate ? SponsorSplices.inspect(audio.getChannel(), sponsorBreaks) : null;
        List<Range> inserts = sponsorBreaks ? index.ranges() : java.util.Collections.emptyList();
        if (!inserts.isEmpty()) found.accept(inserts);
        long deadline = System.nanoTime() + TimeUnit.MINUTES.toNanos(5);
        if (candidate && index.frames() > 0 && ParallelMp3.SLOT.tryAcquire()) {
            try {
                return analyze(audio, sponsorBreaks, templates, found, edges, duration, foundIntro,
                    foundOutro, progress, deadline, inserts, index);
            } catch (ParallelMp3.Unavailable unavailable) {
                if (Thread.currentThread().isInterrupted()) throw unavailable;
                // A decoder can reject concurrent sessions or emit a different number of
                // samples. Rebuild all state from the original descriptor in that case.
            } finally {
                ParallelMp3.SLOT.release();
            }
        }
        return analyze(audio, sponsorBreaks, templates, found, edges, duration, foundIntro,
            foundOutro, progress, deadline, inserts, null);
    }

    private static AudioProfile analyze(FileInputStream audio, boolean sponsorBreaks, List<AdPatterns.Template> templates,
            Consumer<List<Range>> found, List<BriefingEdges.Template> edges, int duration,
            IntConsumer foundIntro, IntConsumer foundOutro, Consumer<Progress> progress,
            long deadline, List<Range> inserts, SponsorSplices index) throws IOException {
        int closingMs = BriefingEdges.closingSearchMs(edges);
        AdPatterns.Scanner scanner = templates == null ? null : new AdPatterns.Scanner(templates, matches -> found.accept(withInserts(matches, inserts)));
        Meter meter = new Meter(scanner,
            edges.isEmpty() ? null : new BriefingEdges.Scanner(edges, duration), foundIntro, progress, duration, closingMs > 0);
        int openingMs = Math.min(OPENING_PRIORITY_MS, duration / 4);
        int closingSeekMs = closingMs + CLOSING_PREROLL_MS;
        boolean seekClosing = closingMs > 0 && duration > openingMs + closingSeekMs;
        BooleanSupplier closingCheck = seekClosing ? () -> {
            if (meter.windows.size() < openingMs / WINDOW_MS) return false;
            progress.accept(new Progress(Stage.CLOSING));
            try {
                ClosingMeter closing = new ClosingMeter(edges, closingMs);
                long seekUs = TimeUnit.MILLISECONDS.toMicros(duration - closingSeekMs);
                long closingDeadline = Math.min(deadline, System.nanoTime() + TimeUnit.SECONDS.toNanos(12));
                decode(audio, seekUs, closingDeadline, closing, null);
                meter.outro = closing.match(duration);
                if (meter.outro > 0) foundOutro.accept(meter.outro);
            } catch (IOException | RuntimeException unavailable) {
                // The sequential meter still checks the closing audio if seeking fails.
            }
            meter.lastProgress = null;
            return true;
        } : null;
        if (index != null) {
            ParallelMp3.read(audio, index, deadline, meter, closingCheck);
        } else decode(audio, 0, deadline, meter, closingCheck);
        progress.accept(new Progress(Stage.FINISHING));
        return meter.finish(sponsorBreaks, inserts);
    }

    interface PcmMeter {
        void configure(MediaFormat format) throws IOException;
        void add(ByteBuffer pcm, long timeUs) throws IOException;
    }

    private static void decode(FileInputStream audio, long seekUs, long deadline, PcmMeter meter,
            BooleanSupplier betweenBuffers) throws IOException {
        decode(audio, seekUs, deadline, meter, betweenBuffers, null);
    }

    static void decode(FileInputStream audio, long seekUs, long deadline, PcmMeter meter,
            BooleanSupplier betweenBuffers, ParallelMp3 block) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        try {
            if (block == null) extractor.setDataSource(audio.getFD());
            else extractor.setDataSource(audio.getFD(), block.offset, block.length);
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
            if (seekUs > 0) extractor.seekTo(seekUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC);
            decoder = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            decoder.configure(format, null, null, 0);
            decoder.start();
            meter.configure(format);
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputEnded = false;
            boolean outputEnded = false;
            while (!outputEnded) {
                if (Thread.currentThread().isInterrupted() || System.nanoTime() > deadline) {
                    throw new IOException("Audio analysis interrupted or timed out");
                }
                while (!inputEnded) {
                    int index = decoder.dequeueInputBuffer(0);
                    if (index < 0) break;
                    ByteBuffer input = decoder.getInputBuffer(index);
                    long time = block == null ? 0 : block.timeUs();
                    int size = block == null ? extractor.readSampleData(input, 0) : block.readBatch(input);
                    if (block == null && size >= 0) time = extractor.getSampleTime();
                    inputEnded = size < 0;
                    decoder.queueInputBuffer(index, 0, Math.max(size, 0),
                        inputEnded ? 0 : time, inputEnded ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                    if (!inputEnded && block == null) extractor.advance();
                }
                // Refill the input queue promptly when the decoder returns an input slot.
                int index = decoder.dequeueOutputBuffer(info, 1000);
                if (index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) meter.configure(decoder.getOutputFormat());
                if (index >= 0) {
                    if (info.size > 0) {
                        ByteBuffer buffer = decoder.getOutputBuffer(index).order(ByteOrder.nativeOrder());
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        meter.add(buffer, info.presentationTimeUs);
                    }
                    outputEnded = (info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    decoder.releaseOutputBuffer(index, false);
                    if (!outputEnded && betweenBuffers != null && betweenBuffers.getAsBoolean()) betweenBuffers = null;
                }
            }
        } finally {
            if (decoder != null) decoder.release();
            extractor.release();
        }
    }

    private static final class ClosingMeter implements PcmMeter {
        private static final int PHASES = 4;
        private final BriefingEdges.Scanner[] scanners = new BriefingEdges.Scanner[PHASES];
        private final int[] preroll = new int[PHASES];
        private final int closingMs;
        private int frameBytes;
        private int sampleRate;
        private boolean floating;
        private long firstUs = -1;
        private long frames;

        ClosingMeter(List<BriefingEdges.Template> templates, int closingMs) {
            this.closingMs = closingMs;
            for (int i = 0; i < PHASES; i++) scanners[i] = new BriefingEdges.Scanner(templates, 0);
        }

        @Override public void configure(MediaFormat format) throws IOException {
            floating = floatingPcm(format);
            frameBytes = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) * (floating ? 4 : 2);
            sampleRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE);
            for (BriefingEdges.Scanner scanner : scanners) scanner.configure(sampleRate);
        }

        @Override public void add(ByteBuffer pcm, long timeUs) throws IOException {
            if (firstUs < 0) {
                firstUs = timeUs;
                long frameUs = TimeUnit.MILLISECONDS.toMicros(BriefingEdges.FRAME_MS);
                long alignedUs = ((timeUs + frameUs - 1) / frameUs) * frameUs;
                // A compressed seek can land slightly out of phase with a scan from the start.
                for (int i = 0; i < PHASES; i++) {
                    long phaseUs = alignedUs - timeUs + i * frameUs / PHASES;
                    preroll[i] = (int) Math.round(phaseUs * sampleRate / 1_000_000.0);
                }
            }
            int count = pcm.remaining() / frameBytes;
            // Some extractors silently seek back to the start. Keep this pass bounded.
            if ((frames + count) * 1000 > (long) sampleRate * (closingMs + 2 * CLOSING_PREROLL_MS)) {
                throw new IOException("Closing seek landed too early");
            }
            for (int offset = pcm.position(); count > 0; count--, offset += frameBytes, frames++) {
                float sample = floating ? pcm.getFloat(offset) : pcm.getShort(offset) / 32768f;
                for (int i = 0; i < PHASES; i++) {
                    if (frames >= preroll[i]) scanners[i].add(sample);
                }
            }
        }

        int match(int duration) {
            if (firstUs < 0 || sampleRate <= 0) return 0;
            for (int i = 0; i < PHASES; i++) {
                long start = TimeUnit.MICROSECONDS.toMillis(firstUs + preroll[i] * 1_000_000L / sampleRate);
                long decodedMs = (frames - preroll[i]) * 1000 / sampleRate;
                int boundary = closingBoundary(duration, start, decodedMs, closingMs, scanners[i]::outroStart);
                if (boundary > 0) return boundary;
            }
            return 0;
        }
    }

    static int closingBoundary(int duration, long start, long decodedMs, int closingMs, IntSupplier match) {
        long end = start + decodedMs;
        if (start <= 0 || decodedMs < closingMs || Math.abs(end - duration) > 1000) return 0;
        int offset = match.getAsInt();
        long boundary = start + offset;
        return offset > 0 && boundary < duration ? (int) boundary : 0;
    }

    static boolean floatingPcm(MediaFormat format) throws IOException {
        int encoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING)
            ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
        if (encoding == AudioFormat.ENCODING_PCM_FLOAT) return true;
        if (encoding == AudioFormat.ENCODING_PCM_16BIT) return false;
        throw new IOException("Unsupported PCM format");
    }

    private static final class Meter implements PcmMeter {
        final AdPatterns.Scanner scanner;
        final BriefingEdges.Scanner edges;
        final IntConsumer foundIntro;
        final Consumer<Progress> progress;
        final int duration;
        final boolean checkOutro;
        Progress lastProgress;
        final List<Window> windows = new ArrayList<>();
        int outro;
        boolean floating;
        int channels;
        int windowSamples;
        int count;
        double sum;
        double change;
        double peak;
        float[] previous;
        // Bulk reads avoid a direct buffer access for every decoded sample.
        private final short[] samples = new short[4096];

        Meter(AdPatterns.Scanner scanner, BriefingEdges.Scanner edges, IntConsumer foundIntro,
                Consumer<Progress> progress, int duration, boolean checkOutro) {
            this.scanner = scanner;
            this.edges = edges;
            this.foundIntro = foundIntro;
            this.progress = progress;
            this.duration = duration;
            this.checkOutro = checkOutro;
        }

        @Override public void configure(MediaFormat format) throws IOException {
            floating = floatingPcm(format);
            channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT);
            windowSamples = Math.max(channels, format.getInteger(MediaFormat.KEY_SAMPLE_RATE) * channels / 10);
            previous = new float[channels];
            if (edges != null) edges.configure(format.getInteger(MediaFormat.KEY_SAMPLE_RATE));
        }

        @Override public void add(ByteBuffer pcm, long timeUs) {
            boolean measureEdges = edges != null && outro == 0;
            if (!floating) {
                var shorts = pcm.asShortBuffer();
                while (shorts.hasRemaining()) {
                    int length = Math.min(samples.length, shorts.remaining());
                    shorts.get(samples, 0, length);
                    for (int i = 0; i < length; i++) measure(samples[i] / 32768f, measureEdges);
                }
            } else {
                while (pcm.remaining() >= Float.BYTES) measure(pcm.getFloat(), measureEdges);
            }
        }

        private void measure(float sample, boolean measureEdges) {
            int channel = count % channels;
            if (measureEdges && channel == 0) edges.add(sample);
            peak = Math.max(peak, Math.abs(sample));
            sum += sample * sample;
            change += Math.abs(sample - previous[channel]);
            previous[channel] = sample;
            if (++count == windowSamples) {
                double rms = Math.sqrt(sum / count);
                windows.add(new Window(rms, change / count / Math.max(rms, 0.001)));
                if (scanner != null) scanner.add(rms);
                int intro = edges != null && !edges.openingChecked() ? edges.introEnd() : 0;
                Stage stage = scanner == null ? Stage.AUDIO : edges != null && !edges.openingChecked() ? Stage.OPENING
                    : checkOutro && outro == 0 ? Stage.ADS_AND_OUTRO : Stage.ADS;
                Progress current = Progress.scanning(stage, windows.size(), duration);
                if (!current.equals(lastProgress)) {
                    lastProgress = current;
                    progress.accept(current);
                }
                if (intro > 0) foundIntro.accept(intro);
                count = 0;
                sum = 0;
                change = 0;
            }
        }

        AudioProfile finish(boolean sponsorBreaks, List<Range> inserts) {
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
            List<Range> ads = java.util.Collections.emptyList();
            if (scanner != null) {
                ads = withInserts(scanner.finish(), inserts);
                WindowAverages averages = new WindowAverages(windows);
                addSeparate(ads, detectAds(averages, pauses));
                if (sponsorBreaks) {
                    addSeparate(ads, detectSponsorBreaks(averages));
                }
                addSeparate(ads, scanner.unseenRepeats(pauses));
                ads.sort(Comparator.comparingInt(range -> range.from));
            }
            BriefingEdges.Matches matches = edges == null ? BriefingEdges.Matches.NONE
                : outro > 0 ? new BriefingEdges.Matches(edges.introEnd(), outro) : edges.finish();
            return new AudioProfile(gain, silence, ads, matches);
        }
    }

    // Keep the early marker ID stable for Preview and Undo when a template later confirms it.
    static List<Range> withInserts(List<Range> matches, List<Range> inserts) {
        List<Range> ads = new ArrayList<>(matches);
        for (Range insert : inserts) {
            boolean overlaps = false;
            for (int i = 0; i < ads.size(); i++) {
                Range match = ads.get(i);
                if (match.from >= insert.to || match.to <= insert.from) continue;
                overlaps = true;
                if (match.sameStart(insert.from) && Math.abs(match.to - insert.to) <= 500) {
                    ads.set(i, new Range(insert.from, insert.to, true));
                }
                break;
            }
            if (!overlaps) ads.add(insert);
        }
        ads.sort(Comparator.comparingInt(range -> range.from));
        return ads;
    }

    private static void addSeparate(List<Range> ads, List<Range> candidates) {
        for (Range range : candidates) {
            if (ads.stream().noneMatch(ad -> ad.from < range.to && ad.to > range.from)) ads.add(range);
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

    static List<Range> detectAds(List<Window> windows) {
        return detectAds(new WindowAverages(windows), pauses(windows));
    }

    private static List<Range> detectAds(WindowAverages windows, List<Range> pauses) {
        List<Range> result = new ArrayList<>();
        if (windows.size() < 1200) return result;
        for (int i = 1; i < pauses.size(); i++) {
            int from = pauses.get(i - 1).to / WINDOW_MS;
            int to = pauses.get(i).from / WINDOW_MS;
            if (from < 120 || to > windows.size() - 120 || to - from < 150 || to - from > 900) continue;
            // Silence has zero energy and texture. Without real audio on both sides,
            // even an ordinary story between long pauses can look like an insert.
            if (!windows.hasContext(from - 100, from - 5) || !windows.hasContext(to + 5, to + 100)) continue;
            Window middle = windows.average(from, to);
            Window before = windows.average(from - 100, from - 5);
            Window after = windows.average(to + 5, to + 100);
            if (middle.rms > 1.7 * Math.max(before.rms, after.rms)
                    && Math.abs(middle.texture - before.texture) > 0.18
                    && Math.abs(middle.texture - after.texture) > 0.18) {
                result.add(new Range(from * WINDOW_MS, pauses.get(i).to));
            }
        }
        return result;
    }

    private static List<Range> detectSponsorBreaks(WindowAverages windows) {
        List<Range> result = new ArrayList<>();
        for (int intro = 120; intro + 300 < windows.size(); intro += 5) {
            if (!windows.hasContext(intro - 100, intro - 15)) continue;
            Window before = windows.average(intro - 100, intro - 15);
            Window hit = windows.average(intro, intro + 20);
            if (hit.rms < 0.07 || hit.rms < 2 * before.rms || hit.texture < before.texture + 0.12) continue;
            int limit = Math.min(intro + 750, windows.size() - 100);
            for (int end = intro + 160; end < limit; end += 5) {
                if (!windows.hasContext(end + 5, end + 70)) continue;
                Window tail = windows.average(end - 20, end);
                Window after = windows.average(end + 5, end + 70);
                Window block = windows.average(intro + 20, end);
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

    private static final class WindowAverages {
        private final double[] energy;
        private final double[] texture;
        private final int[] audible;

        WindowAverages(List<Window> windows) {
            energy = new double[windows.size() + 1];
            texture = new double[energy.length];
            audible = new int[energy.length];
            for (int i = 0; i < windows.size(); i++) {
                Window window = windows.get(i);
                boolean active = window.rms >= QUIET;
                energy[i + 1] = energy[i] + (active ? window.rms * window.rms : 0);
                texture[i + 1] = texture[i] + (active ? window.texture : 0);
                audible[i + 1] = audible[i] + (active ? 1 : 0);
            }
        }

        int size() { return energy.length - 1; }

        // Require at least half the comparison interval to be audible.
        boolean hasContext(int from, int to) {
            return (audible[to] - audible[from]) * 2 >= to - from;
        }

        Window average(int from, int to) {
            int active = audible[to] - audible[from];
            if (active == 0) return new Window(0, 0);
            return new Window(Math.sqrt((energy[to] - energy[from]) / active),
                (texture[to] - texture[from]) / active);
        }
    }
}
