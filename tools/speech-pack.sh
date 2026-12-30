#!/usr/bin/env bash
# Build the optional data-only archive from the original release, never from an APK.
set -euo pipefail
work=$(mktemp -d)
trap 'rm -r "$work"' EXIT
archive="${1:-$work/source.tar.bz2}"
if [[ $# == 0 ]]; then
  curl --fail --location --retry 3 -o "$archive" \
    https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-zipformer-en-2023-06-26.tar.bz2
fi
echo "652181d80dfe0e8e0659cf32036d1d6ef56fa2f1ab5b35c54d0cee8a663e8954  $archive" | sha256sum -c -
tar -xjf "$archive" --wildcards -C "$work" '*/tokens.txt' '*/*.int8.onnx'
zip -qj "$work/english.zip" "$work"/*/{tokens.txt,*.int8.onnx}
mv "$work/english.zip" english-20230626.zip
