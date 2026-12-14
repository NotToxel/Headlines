#!/usr/bin/env bash
# Run from a trusted checkout. Use setup for both new and cached containers.
set -euo pipefail
cd "$(dirname "$0")/.."
cache="${XDG_CACHE_HOME:-$HOME/.cache}/headlines"
export JAVA_HOME="$cache/temurin-25.0.5.1"
export ANDROID_HOME="$cache/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/cmdline-tools/latest/bin:$PATH"

fetch() {
    local file="$cache/$1" url="$2" digest="$3"
    if ! echo "$digest  $file" | sha256sum --check --status 2>/dev/null; then
        curl --fail --silent --show-error --location --retry 3 "$url" -o "$file.part"
        echo "$digest  $file.part" | sha256sum --check
        mv "$file.part" "$file"
    fi
}

flags=()
case "${1:-verify}" in
setup)
    [[ $(uname -sm) == "Linux x86_64" ]] || { echo "Requires x86-64 Linux" >&2; exit 1; }
    mkdir -p "$JAVA_HOME" "$ANDROID_HOME/cmdline-tools" "$ANDROID_HOME/licenses"
    if [[ ! -x "$JAVA_HOME/bin/javac" ]]; then
        fetch temurin25.tar.gz             https://github.com/adoptium/temurin25-binaries/releases/download/jdk-25.0.5.1%2B2/OpenJDK25U-jdk_x64_linux_hotspot_25.0.5.1_2.tar.gz             760f91b22c3efc9bd1b64ff950598231be82928cc807e30691a0e7a2995a62c0
        tar -xzf "$cache/temurin25.tar.gz" --strip-components=1 -C "$JAVA_HOME"
    fi
    if [[ ! -x "$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" ]]; then
        fetch tools.zip https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip             c71a5ad028f8cd0ed744b0876beb0007f93d082a7ba3e215685bb2b6420da9d3
        temp=$(mktemp -d "$ANDROID_HOME/cmdline-tools/tmp.XXXXXXXX")
        python3 -m zipfile -e "$cache/tools.zip" "$temp"
        chmod +x "$temp"/cmdline-tools/bin/*
        mv "$temp/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
        rmdir "$temp"
    fi
    # Carry forward only the Android SDK licence already accepted for this project.
    echo 24333f8a63b6825ea9c5514f83c2829b004d1fee > "$ANDROID_HOME/licenses/android-sdk-license"
    sdkmanager --sdk_root="$ANDROID_HOME" "platforms;android-37.0" "build-tools;37.0.0" </dev/null
    ;;
verify)
    [[ -x "$JAVA_HOME/bin/javac" && -x "$ANDROID_HOME/build-tools/37.0.0/aapt2" ]] ||
        { echo "Run bash tools/cloud.sh setup first" >&2; exit 1; }
    flags=(--offline)
    ;;
*) echo "Usage: bash tools/cloud.sh [setup|verify]" >&2; exit 2 ;;
esac
bash ./gradlew --no-daemon --max-workers=2 "${flags[@]}" :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
