package uk.headlines.app;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Matches compact speech and music templates near the episode edges. */
final class BriefingEdges {
    static final int FRAME_MS = 50;
    static final int CLOSING_MS = 45_000;
    private static final int SAMPLE_RATE = 8000;
    private static final int SAMPLES = SAMPLE_RATE * FRAME_MS / 1000;
    private static final int FFT_SIZE = 512;
    private static final int[] BANDS = {7, 11, 16, 22, 30, 40, 52, 67, 86, 108, 136, 168, 205, 243};
    private static final int OPENING_FRAMES = 220;
    private static final int EDGE_FRAMES = CLOSING_MS / FRAME_MS;
    private static final double[] SPEEDS = {0.85, 0.925, 1, 1.075, 1.15};
    private static final double[] TAPER = new double[SAMPLES];
    private static final double[] COSINE = new double[FFT_SIZE / 2];
    private static final double[] SINE = new double[FFT_SIZE / 2];

    static {
        for (int i = 0; i < SAMPLES; i++) TAPER[i] = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SAMPLES - 1));
        for (int i = 0; i < COSINE.length; i++) {
            COSINE[i] = Math.cos(2 * Math.PI * i / FFT_SIZE);
            SINE[i] = -Math.sin(2 * Math.PI * i / FFT_SIZE);
        }
    }

    static final class Template {
        final boolean intro;
        final int earliest;
        final int latest;
        final double minimum;
        final int offset;
        final double[][] shape;

        Template(JSONObject item) throws Exception {
            intro = item.getBoolean("intro");
            earliest = item.getInt("earliest");
            latest = item.getInt("latest");
            minimum = item.getDouble("minimum");
            offset = item.optInt("offset");
            JSONArray frames = item.getJSONArray("shape");
            shape = new double[frames.length()][BANDS.length - 1];
            for (int frame = 0; frame < shape.length; frame++) {
                JSONArray bands = frames.getJSONArray(frame);
                for (int band = 0; band < shape[frame].length; band++) shape[frame][band] = bands.getDouble(band);
            }
        }
    }

    static List<Template> load(Context context) {
        List<Template> templates = new ArrayList<>();
        try (InputStream input = context.getResources().openRawResource(R.raw.briefing_edges)) {
            byte[] bytes = new byte[input.available()];
            new java.io.DataInputStream(input).readFully(bytes);
            JSONArray items = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            for (int index = 0; index < items.length(); index++) templates.add(new Template(items.getJSONObject(index)));
        } catch (Exception failure) {
            Log.w("Headlines", "Could not load briefing edge patterns", failure);
        }
        return templates;
    }

    record Matches(int introEnd, int outroStart) {
        static final Matches NONE = new Matches(0, 0);
    }

    static int closingSearchMs(List<Template> templates) {
        int frames = 0;
        for (Template template : templates) {
            if (!template.intro) frames = Math.max(frames, -template.earliest);
        }
        return Math.min(frames * FRAME_MS, CLOSING_MS);
    }

    static final class Scanner {
        private final List<Template> templates;
        private final int expectedFrames;
        private final double[][] opening;
        private float[] openingSamples;
        private final double[][] closing = new double[EDGE_FRAMES][];
        private final double[] real = new double[FFT_SIZE];
        private final double[] imaginary = new double[FFT_SIZE];
        private int sampleRate;
        private int phase;
        private int count;
        private int frames;
        private int intro = -1;
        private int firstClosingFrame;

        Scanner(List<Template> templates, int duration) {
            this.templates = templates;
            expectedFrames = duration / FRAME_MS;
            opening = new double[openingFrames(templates)][];
            if (duration > 0) openingSamples = new float[opening.length * SAMPLES];
        }

        private static int openingFrames(List<Template> templates) {
            int end = 0;
            for (Template template : templates) {
                if (!template.intro) continue;
                int longest = (int) Math.round(template.shape.length * SPEEDS[SPEEDS.length - 1]);
                end = Math.max(end, template.latest + longest);
            }
            return Math.min(end, OPENING_FRAMES);
        }

        void configure(int sampleRate) { this.sampleRate = sampleRate; }

        void add(float sample) {
            // Leave margin for the small duration differences between extractor and player.
            boolean measure = frames < opening.length || frames >= expectedFrames - closing.length - 100;
            collect(sample, measure);
        }

        private void collect(float sample, boolean measure) {
            phase += SAMPLE_RATE;
            if (phase < sampleRate) return;
            phase -= sampleRate;
            if (openingSamples != null && frames < opening.length) openingSamples[frames * SAMPLES + count] = sample;
            if (measure) real[count] = sample * TAPER[count];
            if (++count != SAMPLES) return;
            if (measure) {
                double[] feature = feature(real, imaginary);
                if (frames < opening.length) opening[frames] = feature;
                closing[frames % closing.length] = feature;
            } else firstClosingFrame = frames + 1;
            frames++;
            count = 0;
        }

        private static double[] feature(double[] real, double[] imaginary) {
            Arrays.fill(real, SAMPLES, FFT_SIZE, 0);
            Arrays.fill(imaginary, 0);
            for (int i = 1, j = 0; i < FFT_SIZE; i++) {
                int bit = FFT_SIZE >> 1;
                for (; (j & bit) != 0; bit >>= 1) j ^= bit;
                j ^= bit;
                if (i < j) {
                    double value = real[i];
                    real[i] = real[j];
                    real[j] = value;
                }
            }
            for (int length = 2; length <= FFT_SIZE; length <<= 1) {
                int half = length / 2;
                for (int start = 0; start < FFT_SIZE; start += length) {
                    for (int bin = 0; bin < half; bin++) {
                        int angle = bin * FFT_SIZE / length;
                        int left = start + bin;
                        int right = left + half;
                        double r = real[right] * COSINE[angle] - imaginary[right] * SINE[angle];
                        double i = real[right] * SINE[angle] + imaginary[right] * COSINE[angle];
                        real[right] = real[left] - r;
                        imaginary[right] = imaginary[left] - i;
                        real[left] += r;
                        imaginary[left] += i;
                    }
                }
            }
            double[] result = new double[BANDS.length - 1];
            double mean = 0;
            for (int band = 0; band < result.length; band++) {
                double power = 0;
                for (int bin = BANDS[band]; bin < BANDS[band + 1]; bin++) {
                    power += real[bin] * real[bin] + imaginary[bin] * imaginary[bin];
                }
                result[band] = Math.log(0.001 + power / (BANDS[band + 1] - BANDS[band]));
                mean += result[band] / result.length;
            }
            double norm = 0;
            for (int band = 0; band < result.length; band++) {
                result[band] -= mean;
                norm += result[band] * result[band];
            }
            double scale = Math.sqrt(Math.max(norm, 0.01));
            for (int band = 0; band < result.length; band++) result[band] /= scale;
            return result;
        }

        Matches finish() {
            return new Matches(intro < 0 ? matchOpening() : intro, outroStart());
        }

        int introEnd() {
            if (intro < 0 && frames >= opening.length) intro = matchOpening();
            return Math.max(0, intro);
        }

        boolean openingChecked() { return intro >= 0; }

        int outroStart() { return match(false, null); }

        private int matchOpening() {
            int boundary = match(true, opening);
            float[] samples = openingSamples;
            openingSamples = null;
            if (boundary > 0 || samples == null) return boundary;

            // MP3 decoders can place the opening audio at a different point within a 50 ms frame.
            int available = Math.min(samples.length, frames * SAMPLES + count);
            double[] waveform = new double[FFT_SIZE];
            double[] spectrum = new double[FFT_SIZE];
            for (int offset = SAMPLES / 4; offset < SAMPLES; offset += SAMPLES / 4) {
                double[][] shifted = new double[Math.max(0, (available - offset) / SAMPLES)][];
                for (int frame = 0; frame < shifted.length; frame++) {
                    int start = offset + frame * SAMPLES;
                    for (int i = 0; i < SAMPLES; i++) waveform[i] = samples[start + i] * TAPER[i];
                    shifted[frame] = feature(waveform, spectrum);
                }
                boundary = match(true, shifted);
                if (boundary > 0) return boundary + offset * 1000 / SAMPLE_RATE;
            }
            return 0;
        }

        private int match(boolean intro, double[][] startFrames) {
            double best = 0;
            int boundary = 0;
            for (Template template : templates) {
                if (template.intro != intro) continue;
                int origin = intro ? 0 : frames;
                int earliest = Math.max(intro ? 0 : Math.max(firstClosingFrame, frames - closing.length), origin + template.earliest);
                int latest = origin + template.latest;
                for (double stretch : SPEEDS) {
                    int length = (int) Math.round(template.shape.length * stretch);
                    int end = Math.min(latest, Math.min(frames, intro ? startFrames.length : frames) - length);
                    for (int start = earliest; start <= end; start++) {
                        double total = 0;
                        for (int index = 0; index < template.shape.length; index++) {
                            int frame = start + (int) (index * stretch);
                            double[] actual = intro ? startFrames[frame] : closing[frame % closing.length];
                            if (actual == null) break;
                            total += similarity(actual, template.shape[index]);
                        }
                        double score = total / template.shape.length;
                        if (score >= template.minimum && score > best) {
                            best = score;
                            boundary = (intro ? start + length + template.offset : start + template.offset) * FRAME_MS;
                        }
                    }
                }
            }
            return boundary;
        }

        private static double similarity(double[] actual, double[] expected) {
            double product = 0;
            for (int i = 0; i < actual.length; i++) product += actual[i] * expected[i];
            return product;
        }
    }
}
