package uk.headlines.app;

import java.util.HashMap;
import java.util.Map;

/** Keeps each output's previous media level for the lifetime of one briefing. */
final class BriefingVolumes {
    private final Map<MediaOutput, VolumeRestore> previous = new HashMap<>();
    private MediaOutput active;

    boolean needsPreset(MediaOutput output, boolean starting, boolean byOutput) {
        return starting || (byOutput && !output.equals(active));
    }

    void applied(MediaOutput output, int before, int target, boolean restore) {
        active = output;
        if (restore) previous.computeIfAbsent(output, ignored -> new VolumeRestore()).begin(before, target);
        else previous.remove(output);
    }

    void observe(MediaOutput output, int level) {
        // The system can notify us of the new route's volume before the player changes routes.
        VolumeRestore restore = previous.get(output);
        if (restore != null && output.equals(active)) restore.observe(level, true);
    }

    int finish(MediaOutput output, int level) {
        VolumeRestore restore = previous.get(output);
        int original = restore == null ? -1 : restore.finish(level, output.equals(active));
        clear();
        return original;
    }

    void clear() {
        active = null;
        previous.clear();
    }
}
