package uk.headlines.app;

import android.content.Context;
import android.util.Log;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

final class DownloadAnalysis {
    private final List<AdPatterns.Template> ads;
    private final List<BriefingEdges.Template> edges;

    DownloadAnalysis(Context context) {
        ads = AdPatterns.load(context);
        edges = BriefingEdges.load(context);
    }

    static String key(Bulletins.Episode episode) {
        return episode.editionKey + ":" + episode.source.sponsorBreaks;
    }

    AudioProfile scan(Bulletins.Episode edition, int duration) {
        return scan(edition, duration, progress -> {}, count -> {});
    }

    AudioProfile scan(Bulletins.Episode edition, int duration, Consumer<AudioProfile.Progress> progress,
            java.util.function.IntConsumer candidates) {
        try (var audio = new FileInputStream(edition.audio)) {
            AudioProfile profile = AudioProfile.read(audio, edition.source.sponsorBreaks, ads,
                matches -> candidates.accept(matches.size()),
                edges, duration, intro -> {}, outro -> {}, progress);
            Log.d("Headlines", "Analysed download for " + edition.source.id + ": " + profile.ads.size()
                + " possible ad breaks, " + profile.edges);
            return profile;
        } catch (IOException | RuntimeException failure) {
            Log.d("Headlines", "Could not analyse the download for " + edition.source.id, failure);
            return null;
        }
    }
}
