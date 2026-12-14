package uk.headlines.app;

import android.content.Context;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;

/** Finds previously labelled creatives anywhere in a decoded episode. */
final class AdPatterns {
    private static final int SCAN_INTERVAL = 5;
    private static final int ALIGNMENT_SLACK = 3;
    private static final double MIN_ANCHOR_SCORE = 0.75;
    private static final double MIN_PAIR_SCORE = 1.65;
    private static final int REPEAT_BLOCK = 50;
    private static final int MIN_REPEAT = 200;
    private static final int MAX_REPEAT = 750;

    static final class Template {
        final int frames;
        final int firstOffset;
        final int secondOffset;
        final double[] first;
        final double[] second;
        final int earlyOffset;
        final double[] early;

        Template(JSONObject item) throws Exception {
            frames = item.getInt("frames");
            firstOffset = item.getInt("firstOffset");
            secondOffset = item.getInt("secondOffset");
            first = normalize(item.getJSONArray("first"));
            second = normalize(item.getJSONArray("second"));
            earlyOffset = item.optInt("earlyOffset");
            JSONArray earlyAnchor = item.optJSONArray("early");
            early = earlyAnchor == null ? new double[0] : normalize(earlyAnchor);
        }
    }

    static List<Template> load(Context context) {
        List<Template> templates = new ArrayList<>();
        try (InputStream input = context.getResources().openRawResource(R.raw.ad_patterns)) {
            byte[] bytes = new byte[input.available()];
            new java.io.DataInputStream(input).readFully(bytes);
            JSONArray items = new JSONArray(new String(bytes, StandardCharsets.UTF_8));
            for (int index = 0; index < items.length(); index++) templates.add(new Template(items.getJSONObject(index)));
        } catch (Exception failure) {
            Log.w("Headlines", "Could not load ad patterns", failure);
        }
        return templates;
    }

    private static double[] normalize(JSONArray source) throws Exception {
        double[] values = new double[source.length() - 1];
        double average = 0;
        for (int index = 0; index < values.length; index++) {
            values[index] = (source.getDouble(index) + source.getDouble(index + 1)) / 2;
            average += values[index];
        }
        average /= values.length;
        double energy = 0;
        for (int index = 0; index < values.length; index++) {
            values[index] -= average;
            energy += values[index] * values[index];
        }
        for (int index = 0; index < values.length; index++) values[index] /= Math.sqrt(energy);
        return values;
    }

    static final class Scanner {
        private final List<Template> templates;
        private final Consumer<List<AudioProfile.Range>> found;
        private final List<Double> energy = new ArrayList<>();
        private final List<Double> smoothed = new ArrayList<>();
        private final List<AudioProfile.Range> ranges = new ArrayList<>();
        private final int[] nextStart;
        private final int[] nextEarly;

        Scanner(List<Template> templates, Consumer<List<AudioProfile.Range>> found) {
            this.templates = templates;
            this.found = found;
            nextStart = new int[templates.size()];
            nextEarly = new int[templates.size()];
        }

        void add(double rms) {
            double log = Math.log(Math.max(0.005, rms));
            if (!energy.isEmpty()) smoothed.add((energy.get(energy.size() - 1) + log) / 2);
            energy.add(log);
            if (energy.size() <= AudioProfile.OPENING_PRIORITY_MS / AudioProfile.WINDOW_MS
                    || energy.size() % SCAN_INTERVAL == 0) scan();
        }

        List<AudioProfile.Range> finish() {
            scan();
            return new ArrayList<>(ranges);
        }

        /** Suggests possible ad breaks based on long, closely matching audio at distinct positions. */
        List<AudioProfile.Range> unseenRepeats(List<AudioProfile.Range> pauses) {
            List<AudioProfile.Range> repeated = new ArrayList<>();
            // A pre-roll can begin at sample zero, with no leading pause.
            for (int left = -1; left < pauses.size(); left++) {
                int first = left < 0 ? 0 : pauses.get(left).to / AudioProfile.WINDOW_MS;
                if (first + MIN_REPEAT * 2 > energy.size()) break;
                double[] anchor = feature(first, REPEAT_BLOCK);
                if (anchor == null) continue;
                for (int right = left + 1; right < pauses.size(); right++) {
                    int second = pauses.get(right).to / AudioProfile.WINDOW_MS;
                    if (second - first < MIN_REPEAT - 3 || second + MIN_REPEAT > energy.size() + 3) continue;
                    int aligned = second;
                    double best = 0.84;
                    for (int offset = -3; offset <= 3; offset++) {
                        int candidate = second + offset;
                        if (candidate - first < MIN_REPEAT || candidate + MIN_REPEAT > energy.size()) continue;
                        double similarity = score(energy, candidate, anchor);
                        if (similarity > best) {
                            aligned = second + offset;
                            best = similarity;
                        }
                    }
                    if (best <= 0.84) continue;
                    int end = REPEAT_BLOCK;
                    // Never extend the first candidate into the second copy.
                    int latest = Math.min(aligned - first, Math.min(MAX_REPEAT, energy.size() - aligned));
                    while (end + REPEAT_BLOCK <= latest) {
                        double[] block = feature(first + end, REPEAT_BLOCK);
                        if (block == null || score(energy, aligned + end, block) < 0.78) break;
                        end += REPEAT_BLOCK;
                    }
                    if (end < MIN_REPEAT) continue;
                    int startMs = first * AudioProfile.WINDOW_MS;
                    int alignedMs = aligned * AudioProfile.WINDOW_MS;
                    int lengthMs = end * AudioProfile.WINDOW_MS;
                    addRepeat(repeated, startMs, startMs + lengthMs);
                    addRepeat(repeated, alignedMs, alignedMs + lengthMs);
                    break;
                }
            }
            return repeated;
        }

        private void addRepeat(List<AudioProfile.Range> repeated, int from, int to) {
            if (ranges.stream().anyMatch(range -> range.from < to && range.to > from)) return;
            if (repeated.stream().noneMatch(range -> range.from < to && range.to > from)) {
                repeated.add(new AudioProfile.Range(from, to, false, true));
            }
        }

        private double[] feature(int start, int count) {
            double[] values = new double[count];
            double mean = 0;
            for (int i = 0; i < count; i++) {
                values[i] = energy.get(start + i);
                mean += values[i] / count;
            }
            double variance = 0;
            for (int i = 0; i < count; i++) {
                values[i] -= mean;
                variance += values[i] * values[i];
            }
            if (variance < 0.15) return null;
            double norm = Math.sqrt(variance);
            for (int i = 0; i < count; i++) values[i] /= norm;
            return values;
        }

        private void scan() {
            int before = ranges.size();
            for (int index = 0; index < templates.size(); index++) {
                Template template = templates.get(index);
                if (template.early.length > 0) scan(template, template.early, template.earlyOffset, nextEarly, index, 1.77);
                scan(template, template.second, template.secondOffset, nextStart, index, MIN_PAIR_SCORE);
            }
            if (ranges.size() != before) {
                ranges.sort(Comparator.comparingInt(range -> range.from));
                found.accept(new ArrayList<>(ranges));
            }
        }

        private void scan(Template template, double[] anchor, int offset, int[] cursor, int index, double threshold) {
            int last = smoothed.size() - offset - anchor.length - ALIGNMENT_SLACK - 2;
            for (int start = cursor[index]; start <= last; start++) {
                double quality = pairScore(template, anchor, offset, start);
                if (quality < threshold) continue;
                int best = start;
                for (int candidate = start + 1; candidate <= start + 2; candidate++) {
                    double alternative = pairScore(template, anchor, offset, candidate);
                    if (alternative > quality) {
                        quality = alternative;
                        best = candidate;
                    }
                }
                int from = best * AudioProfile.WINDOW_MS;
                int to = (best + template.frames) * AudioProfile.WINDOW_MS;
                if (ranges.stream().noneMatch(range -> range.from < to && range.to > from)) {
                    ranges.add(new AudioProfile.Range(from, to, true));
                }
                start = best + template.frames - 1;
                cursor[index] = start + 1;
            }
            cursor[index] = Math.max(cursor[index], last + 1);
        }

        private double pairScore(Template template, double[] anchor, int offset, int start) {
            double first = score(smoothed, start + template.firstOffset, template.first);
            if (first < MIN_ANCHOR_SCORE) return 0;
            double second = 0;
            for (int shift = -ALIGNMENT_SLACK; shift <= ALIGNMENT_SLACK; shift++) {
                second = Math.max(second, score(smoothed, start + offset + shift, anchor));
            }
            return second >= MIN_ANCHOR_SCORE ? first + second : 0;
        }

        private static double score(List<Double> values, int start, double[] anchor) {
            double sum = 0;
            double squared = 0;
            double product = 0;
            for (int index = 0; index < anchor.length; index++) {
                double value = values.get(start + index);
                sum += value;
                squared += value * value;
                product += value * anchor[index];
            }
            return product / Math.sqrt(Math.max(1e-9, squared - sum * sum / anchor.length));
        }
    }
}
