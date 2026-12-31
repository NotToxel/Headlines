# Releasing Headlines

## Version policy

The Android `versionName` and `versionCode` live in [app/build.gradle.kts](../app/build.gradle.kts). Headlines uses [Semantic Versioning](https://semver.org/) for release names and is in initial development on the `0.x` line. For each change set, bump the version once before committing. During this phase, increment the patch for fixes, documentation or maintenance and the minor for features or deliberate compatibility changes. Document compatibility changes and any migration. Declare the stable contract when publishing `1.0.0`. It covers saved source IDs and order, routine settings, downloadable media, and the documented playback entry points. After `1.0.0`, increment the major for incompatible changes to that contract, the minor for compatible features, and the patch for compatible fixes.

Use a Git tag such as `v0.10.0` for the matching app version. Prereleases may use `0.11.0-rc.1`. Increase Android’s integer `versionCode` by one for every change set, including prereleases, and keep the application ID and signing identity stable for upgrades. See [Android app versioning](https://developer.android.com/studio/publish/versioning).

## Release checklist

1. Set the version name and code, keep the README linked to the permanent `Headlines.apk` asset, and move the relevant changelog entries into a dated release section.
2. Run the [project checks](../CONTRIBUTING.md#verification). Verify an in-place upgrade using the intended signing identity, then check any device behaviours affected by the release.
3. Tag the reviewed commit after checks pass. Build from a clean Git checkout of that tag. Tap the version in **Settings → About Headlines** on the release build and verify that the copied details show `release` and the first 12 characters of the tagged commit. A `-dirty` suffix or unavailable commit means the build cannot be traced to the exact release source. For a public distribution build, use the approved release signing key and publish the intended APK or AAB through the chosen channel.
4. Use the matching tag and changelog notes for the GitHub release. Increase the version for subsequent releases so the original tag and artifacts stay reproducible.

## Use one debug key on every computer

Android requires the same application ID and signing certificate for an in-place update. The version code must be at least as high as the installed one. Each fresh Android development environment can generate a different debug key. A public certificate or an APK cannot recover a lost private key.

1. On the computer that built the APK you want to keep updating, install Python 3, a JDK with `keytool` on PATH and the GitHub CLI. Run `gh auth login` with an account that can manage Actions secrets and variables in NotToxel/Headlines.
2. From the repository root, run `python tools/dev-signing.py`. On macOS or Linux use `python3` if necessary. It reuses the configured key, otherwise it imports the old project `build/debug.keystore` or the normal `~/.android/debug.keystore` in that order. To choose a different existing file explicitly, use `python tools/dev-signing.py --from "/path/to/debug.keystore"`. Only use a dedicated debug key with the standard Android alias and passwords. If no key exists, build a debug APK once first.
3. Compare the printed SHA-256 with `apksigner verify --print-certs Headlines.apk` for the APK you intend to update. Use Android SDK Build Tools for this command. If the old key is unavailable, back up your data before a one-time uninstall and reinstall. Do not delete a working installation merely to test the setup.
4. Run `python tools/dev-signing.py --github` on that computer once, then confirm the target repository. This replaces the Actions secret `HEADLINES_DEBUG_KEYSTORE_BASE64` and sets the public variable `HEADLINES_DEBUG_CERT_SHA256`. Check both steps succeeded. Subsequent main builds verify the fingerprint before uploading. Without setup, a fresh runner can still make a temporary debug key. Pull requests never use the shared secret.
5. Transfer the same `~/.headlines/debug.keystore` privately to your other trusted computers. On Windows the folder is `%USERPROFILE%\.headlines`. Use `--from` with the transferred file on each computer and check the printed fingerprint matches. The helper refuses to overwrite a different key. If intentionally changing keys, back up the existing file and move it out of the way first.
6. Sync Gradle in Android Studio. A normal debug build picks up the shared file outside the project, even after a clean. An absolute `HEADLINES_DEBUG_KEYSTORE` environment variable takes precedence and a missing explicit file fails the build. Unset it for the helper. Without either, Gradle checks the legacy project key then uses Android’s normal debug configuration.

Keep an encrypted backup. Anyone with this debug key can sign compatible updates. Never paste it into chat, commit it, put it in a release or use a production signing key. The GitHub secret is write-only and cannot serve as a backup.

## Download an APK

The [latest successful build](https://github.com/NotToxel/Headlines/releases/download/main-apk/Headlines.apk) stays available while checks run. For the versioned debug APK, open [Release details](https://github.com/NotToxel/Headlines/releases/tag/main-apk) and choose `Headlines-<version>.apk` under **Assets**.

For other branches or older builds, open [Android in GitHub Actions](https://github.com/NotToxel/Headlines/actions/workflows/android.yml) while signed in, choose the push you want and select the versioned APK in the run summary. Each push and manual run keeps one universal debug APK for 14 days. Check the test results separately because the download appears before lint and tests finish.
