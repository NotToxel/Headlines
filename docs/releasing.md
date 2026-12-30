# Releasing Headlines

## Version policy

The Android `versionName` and `versionCode` live in [app/build.gradle.kts](../app/build.gradle.kts). Headlines uses [Semantic Versioning](https://semver.org/) for release names and is in initial development on the `0.x` line. For each change set, bump the version once before committing. During this phase, increment the patch for fixes, documentation or maintenance and the minor for features or deliberate compatibility changes. Document compatibility changes and any migration. Declare the stable contract when publishing `1.0.0`. It covers saved source IDs and order, routine settings, downloadable media, and the documented playback entry points. After `1.0.0`, increment the major for incompatible changes to that contract, the minor for compatible features, and the patch for compatible fixes.

Use a Git tag such as `v0.10.0` for the matching app version. Prereleases may use `0.11.0-rc.1`. Increase Android’s integer `versionCode` by one for every change set, including prereleases, and keep the application ID and signing identity stable for upgrades. See [Android app versioning](https://developer.android.com/studio/publish/versioning).

## Release checklist

1. Set the version name and code, update the README download title and matching `Headlines-<version>.apk` URL, and move the relevant changelog entries into a dated release section.
2. Run the [project checks](../CONTRIBUTING.md#verification). Verify an in-place upgrade using the intended signing identity, then check any device behaviours affected by the release.
3. Tag the reviewed commit after checks pass. Build from a clean Git checkout of that tag. Tap the version in **Settings → About Headlines** on the release build and verify that the copied details show `release` and the first 12 characters of the tagged commit. A `-dirty` suffix or unavailable commit means the build cannot be traced to the exact release source. For a public distribution build, use the approved release signing key and publish the intended APK or AAB through the chosen channel.
4. Use the matching tag and changelog notes for the GitHub release. Increase the version for subsequent releases so the original tag and artifacts stay reproducible.

Keep stable copies of signing keys outside version control. For development installs, Gradle reuses `build/debug.keystore` when present. Otherwise it uses the standard Android debug keystore. Keep the same key to upgrade an existing installation.
