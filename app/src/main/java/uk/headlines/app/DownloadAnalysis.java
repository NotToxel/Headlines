package uk.headlines.app;

import android.content.Context;
import android.util.Log;

import java.io.FileInputStream;
import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

final class DownloadAnalysis {
    private final Context context;
    private List<AdPatterns.Template> ads;
    private final List<BriefingEdges.Template> edges;

    DownloadAnalysis(Context context) {
        this.context = context;
        edges = BriefingEdges.load(context);
    }

    static boolean scanAds(Context context, SourceCatalog.Source source) {
        return new PlayerSettings(context).forSource(source.id).flag(PlayerSettings.SCAN_ADS, source.scanAds);
    }

    static String key(Bulletins.Episode episode, boolean scanAds) {
        return episode.editionKey + ":" + (scanAds ? Boolean.toString(episode.source.sponsorBreaks) : "no-ads");
    }

    private synchronized List<AdPatterns.Template> templates() {
        if (ads == null) ads = AdPatterns.load(context);
        return ads;
    }

    AudioProfile scan(Bulletins.Episode edition, int duration, boolean scanAds) {
        return scan(edition, duration, scanAds, progress -> {}, count -> {});
    }

    AudioProfile scan(Bulletins.Episode edition, int duration, boolean scanAds, Consumer<AudioProfile.Progress> progress,
            java.util.function.IntConsumer candidates) {
        try (var audio = new FileInputStream(edition.audio)) {
            AudioProfile profile = AudioProfile.read(audio, edition.source.sponsorBreaks, scanAds ? templates() : null,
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
