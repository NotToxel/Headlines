"""Offline CPU smoke comparison on identical synthetic speech. No model downloads."""
import argparse
from pathlib import Path
import re
import subprocess
import time

import numpy as np


def tokens(text):
    return re.findall(r"[a-z0-9]+", text.lower())


def errors(reference, output):
    row = list(range(len(output) + 1))
    for i, word in enumerate(reference, 1):
        previous, row = row, [i]
        for j, candidate in enumerate(output, 1):
            row.append(min(previous[j] + 1, row[j-1] + 1, previous[j-1] + (word != candidate)))
    return row[-1]


def fixtures():
    for voice, text in [
        ("slt", "Rail services have resumed after heavy rain flooded two stations on the east coast."),
        ("rms", "The city council voted on Tuesday to build a new bridge across the river."),
        ("awb", "A new weather warning is in place tonight as strong winds move north."),
    ]:
        raw = subprocess.check_output([
            "ffmpeg", "-v", "error", "-f", "lavfi", "-i", f"flite=text='{text}':voice={voice}",
            "-ar", "16000", "-ac", "1", "-f", "s16le", "-",
        ])
        yield text, np.frombuffer(raw, dtype="<i2").astype(np.float32) / 32768


def zipformer(folder):
    import sherpa_onnx
    model = sherpa_onnx.OfflineRecognizer.from_transducer(
        tokens=str(folder / "tokens.txt"), num_threads=3,
        **{name: str(folder / f"{name}-epoch-99-avg-1.int8.onnx") for name in ("encoder", "decoder", "joiner")},
    )

    def decode(samples):
        stream = model.create_stream()
        stream.accept_waveform(16000, samples)
        model.decode_stream(stream)
        return stream.result.text
    return decode


def moonshine(folder):
    from moonshine_voice import ModelArch, Transcriber
    model = Transcriber(str(folder), ModelArch.SMALL_STREAMING)
    return lambda samples: " ".join(line.text for line in model.transcribe_without_streaming(samples.tolist()).lines)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("engine", choices=["zipformer", "moonshine"])
    parser.add_argument("model", type=Path, help="Extracted local model directory")
    options = parser.parse_args()
    cases = list(fixtures())
    decode = (zipformer if options.engine == "zipformer" else moonshine)(options.model)
    wrong = words = 0
    elapsed = duration = 0.0
    for text, samples in cases:
        start = time.perf_counter()
        result = decode(samples)
        elapsed += time.perf_counter() - start
        duration += len(samples) / 16000
        wrong += errors(tokens(text), tokens(result))
        words += len(tokens(text))
        print(result)
    print(f"{wrong}/{words} word edits ({wrong/words:.1%} WER), {elapsed:.2f}s for {duration:.2f}s audio")


if __name__ == "__main__":
    main()
