"""Generate compact ad patterns from labelled local audio, using FFmpeg on PATH.

Pass one or more triples of a label, audio path, and start:end in seconds.
The output contains energy measurements and relative offsets. It contains no audio.
"""

import array
import json
import math
from pathlib import Path
import subprocess
import sys


def train(label, path, bounds):
    start, end = map(float, bounds.split(":"))
    length = round((end - start) * 10)
    if length < 150:
        raise ValueError(f"{label} needs at least 15 seconds")
    audio = array.array("h", subprocess.check_output([
        "ffmpeg", "-v", "error", "-ss", str(start), "-i", path, "-t", str(length / 10),
        "-ac", "1", "-ar", "16000", "-f", "s16le", "-",
    ]))
    energy = []
    for frame in range(length):
        samples = audio[frame * 1600:(frame + 1) * 1600]
        if len(samples) != 1600:
            raise ValueError(f"{label} extends beyond the audio")
        rms = math.sqrt(sum(sample * sample for sample in samples) / len(samples)) / 32768
        energy.append(round(math.log(max(rms, 0.005)), 3))
    if length < 180:
        # Keep two disjoint anchors clear of the splice at either end.
        second = length - 65
        return {"label": label, "frames": length, "firstOffset": 10, "secondOffset": second,
                "first": energy[10:65], "second": energy[second:second + 55]}
    first = 12
    second = length - 88
    early = 85
    return {"label": label, "frames": length, "firstOffset": first, "secondOffset": second,
            "first": energy[first:first + 70], "second": energy[second:second + 70],
            "earlyOffset": early, "early": energy[early:early + 55]}


def main(args):
    if len(args) < 4 or (len(args) - 1) % 3:
        raise SystemExit("Usage: train_ad_patterns.py output.json label audio start:end [label audio start:end...]")
    output, *examples = args
    patterns = [train(*examples[i:i + 3]) for i in range(0, len(examples), 3)]
    Path(output).write_text(json.dumps(patterns, indent=2) + "\n", encoding="utf-8")


if __name__ == "__main__":
    main(sys.argv[1:])
