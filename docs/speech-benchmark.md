# Offline transcription benchmark

This smoke test uses synthetic English speech. It checks whether a model runs and gives a rough word error rate. See [the user guide](user-guide.md#generate-a-transcript) for transcription in the app.

## Run locally

Run from the checkout with Python 3.12, NumPy and FFmpeg with the Flite
filter. Install sherpa-onnx for Zipformer or moonshine-voice for Moonshine
in a separate test environment. Supply the model directories yourself.
The script reads local files and synthesizes three short English sentences
in different voices. It sends no recordings over the network.

```sh
python3 tools/benchmark_speech.py zipformer /path/to/extracted/english-20230626
python3 tools/benchmark_speech.py moonshine /path/to/small-streaming-en
```

Word error rate counts insertions, deletions and substitutions after
lowercasing and splitting on punctuation. Timing excludes model loading
and speech synthesis. The Moonshine path uses its streaming model in
whole-clip mode. It cannot measure interactive partial-result latency.

## 0.42.0 observations

The desktop CPU run of the int8 English model with sherpa-onnx 1.12.26
used 5.49 seconds to process 13.79 seconds of synthetic speech on a
shared worker during a build. There were 3 edits across 41 words (7.3% word error rate).
The Android runtime uses 1.12.20. The Moonshine download returned HTTP
403 before inference, so there is no comparison result.

## Before choosing a model

For a model decision, compare both engines on the same phone with
labelled news recordings, including long editions, speaker changes,
proper names and background sound. Measure dropped phrases, timing
error, cold start, sustained processing speed, peak storage and power.
Check that word timestamps survive normalization. Keep private test
recordings and model weights outside Git.
