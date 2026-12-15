package uk.headlines.app;

import android.util.AtomicFile;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Keeps one completed analysis per saved source in Android's disposable cache. */
final class AudioProfileCache {
    // Increment when the analysis or bundled patterns change.
    private static final int REVISION = 4;
    private static final int MAX_RANGES = 100_000;

    private static AtomicFile file(File cacheDir, String source) {
        UUID id = UUID.nameUUIDFromBytes(source.getBytes(StandardCharsets.UTF_8));
        return new AtomicFile(new File(cacheDir, "audio-profile-" + id));
    }

    static synchronized void remove(File cacheDir, String source) {
        file(cacheDir, source).delete();
    }

    static synchronized AudioProfile read(File cacheDir, String source, String editionKey) {
        try (DataInputStream input = new DataInputStream(file(cacheDir, source).openRead())) {
            if (input.readInt() != REVISION || !editionKey.equals(input.readUTF())) return null;
            double gain = input.readDouble();
            BriefingEdges.Matches edges = new BriefingEdges.Matches(input.readInt(), input.readInt());
            return new AudioProfile(gain, readRanges(input), readRanges(input), edges);
        } catch (IOException unavailable) {
            return null;
        }
    }

    static synchronized boolean write(File cacheDir, String source, String editionKey, AudioProfile profile) {
        AtomicFile file = file(cacheDir, source);
        FileOutputStream stream = null;
        try {
            stream = file.startWrite();
            DataOutputStream output = new DataOutputStream(stream);
            output.writeInt(REVISION);
            output.writeUTF(editionKey);
            output.writeDouble(profile.gainDb);
            output.writeInt(profile.edges.introEnd());
            output.writeInt(profile.edges.outroStart());
            writeRanges(output, profile.silence);
            writeRanges(output, profile.ads);
            file.finishWrite(stream);
            return true;
        } catch (IOException unavailable) {
            file.failWrite(stream);
            return false;
        }
    }

    private static List<AudioProfile.Range> readRanges(DataInputStream input) throws IOException {
        int count = input.readInt();
        if (count < 0 || count > MAX_RANGES) throw new IOException("Invalid cached range count");
        List<AudioProfile.Range> ranges = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ranges.add(new AudioProfile.Range(input.readInt(), input.readInt(), input.readBoolean(), input.readBoolean()));
        }
        return ranges;
    }

    private static void writeRanges(DataOutputStream output, List<AudioProfile.Range> ranges) throws IOException {
        output.writeInt(ranges.size());
        for (AudioProfile.Range range : ranges) {
            output.writeInt(range.from);
            output.writeInt(range.to);
            output.writeBoolean(range.matchedPattern);
            output.writeBoolean(range.repeatedAudio);
        }
    }
}
