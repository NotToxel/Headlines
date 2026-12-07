"""Train publisher edge templates from labelled download excerpts with FFmpeg and NumPy.

Pass a JSON manifest with source, intro, file, start, end, earliest, latest, minimum.
Times are seconds. Earliest/latest bound the anchor start relative to the opening
or (negative values) to the end of the episode. Start/end are absolute in the file.
Labelled boundaries should align to the 50 ms grid. Optional offset moves the cut
relative to the matched end of an intro anchor or start of an outro anchor.
The output contains normalized spectral features without audio.
"""
import json
from pathlib import Path
import subprocess
import sys

import numpy as np

RATE = 8000
SAMPLES = 400
BANDS = (7, 11, 16, 22, 30, 40, 52, 67, 86, 108, 136, 168, 205, 243)


def train(row):
    start, end = row["start"], row["end"]
    sample_rate = int(subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "a:0", "-show_entries",
        "stream=sample_rate", "-of", "csv=p=0", row["file"],
    ]))
    raw = subprocess.check_output([
        "ffmpeg", "-v", "error", "-i", row["file"], "-t", str(end + 0.05),
        "-map", "0:a:0", "-af", "pan=mono|c0=c0", "-f", "s16le", "-",
    ])
    decoded = np.frombuffer(raw, dtype="<i2")
    target = np.arange(round(start * RATE), round(end * RATE), dtype=np.int64)
    indices = ((target + 1) * sample_rate + RATE - 1) // RATE - 1
    pcm = decoded[indices] / 32768
    frame_count = len(pcm) // SAMPLES
    frames = pcm[:frame_count * SAMPLES].reshape(-1, SAMPLES) * np.hanning(SAMPLES)
    if frame_count < 12 or frame_count > 300:
        raise ValueError("Choose an anchor between 0.6 and 15 seconds")
    power = np.abs(np.fft.rfft(frames, n=512)) ** 2
    features = np.log(0.001 + np.stack([
        power[:, lo:hi].mean(axis=1) for lo, hi in zip(BANDS, BANDS[1:])
    ], axis=1))
    features -= features.mean(axis=1, keepdims=True)
    features /= np.linalg.norm(features, axis=1, keepdims=True).clip(0.1)
    return dict(source=row["source"], intro=row["intro"],
                earliest=round(row["earliest"] * 20), latest=round(row["latest"] * 20),
                minimum=row["minimum"], offset=round(row.get("offset", 0) * 20), shape=features.round(3).tolist())


if __name__ == "__main__":
    manifest, output = map(Path, sys.argv[1:])
    rows = [train(row) for row in json.loads(manifest.read_text(encoding="utf-8-sig"))]
    output.write_text("[\n" + ",\n".join(json.dumps(row, separators=(",", ":")) for row in rows) + "\n]\n",
                      encoding="utf-8")
