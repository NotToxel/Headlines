# Releasing Headlines

## Download an APK

The [latest successful build](https://github.com/NotToxel/Headlines/releases/download/main-apk/Headlines.apk) stays available while checks run. For the versioned debug APK, open [Release details](https://github.com/NotToxel/Headlines/releases/tag/main-apk) and choose `Headlines-<version>.apk` under **Assets**.

For other branches or older builds, open [Android in GitHub Actions](https://github.com/NotToxel/Headlines/actions/workflows/android.yml) while signed in, choose the push you want and select the versioned APK in the run summary. Each push and manual run keeps one universal debug APK for 14 days. Check the test results separately because the download appears before lint and tests finish.

The rolling `main-apk` prerelease tracks successful builds. Keep the README linked to the permanent asset. A tagged version release has its own changelog and immutable artifacts.

## Version policy

Update [versionName and versionCode](../app/build.gradle.kts) once per change set before committing. Add a dated [changelog entry](../CHANGELOG.md). Increase Android’s integer version code by one, including for prereleases.

| Change | During 0.x | From 1.0.0 |
| --- | --- | --- |
| Fix, documentation or maintenance | Patch | Patch |
| Compatible feature | Minor | Minor |
| Incompatible change | Minor with migration notes | Major with migration notes |

Use the highest applicable [Semantic Versioning](https://semver.org/) increment and reset lower components to zero. Declare the stable contract at 1.0.0, covering source IDs and order, routine settings, downloaded media and playback entry points. See [Android versioning](https://developer.android.com/studio/publish/versioning).

## Release checklist

1. Confirm the version and changelog. Run [project checks](../CONTRIBUTING.md#verification) and test an in-place upgrade with the intended signing identity.
2. After approval, tag the reviewed commit with the matching version, such as `v0.10.0` or `v0.11.0-rc.1`. Build from a clean checkout of that tag.
3. In **Settings → About Headlines**, tap the version. Confirm the copied details show `release` and the first 12 characters of the tagged commit. Investigate a missing revision or `-dirty` suffix before publishing.
4. Use the approved release key for public distribution. Publish the intended APK or AAB through the approved channel. Use the matching tag and changelog for GitHub. Keep existing tags and assets intact.

## English speech pack

The first build downloads the [Sherpa-ONNX runtime](https://github.com/k2-fsa/sherpa-onnx/releases/tag/v1.12.20) and verifies its SHA-256 digest. The English weights ship separately. When the pack is missing, the main workflow runs `bash tools/speech-pack.sh` to verify the archive and package the int8 weights and vocabulary. See [manual installation](user-guide.md#generate-a-transcript) and [licences](../app/src/main/assets/licenses).

## Use one debug key on every computer

Android requires the same application ID and signing certificate for an in-place update. The version code must be at least as high as the installed one. Each fresh Android development environment can generate a different debug key. A public certificate or an APK cannot recover a lost private key.

### Prepare and verify the key

1. On the computer that built the APK you want to keep updating, install Python 3, a JDK with `keytool` on PATH and the GitHub CLI. Run `gh auth login` with an account that can manage Actions secrets and variables in NotToxel/Headlines.
2. From the repository root, run `python tools/dev-signing.py`. On macOS or Linux use `python3` if necessary. It reuses the configured key, otherwise it imports the old project `build/debug.keystore` or the normal `~/.android/debug.keystore` in that order. To choose a different existing file explicitly, use `python tools/dev-signing.py --from "/path/to/debug.keystore"`. Only use a dedicated debug key with the standard Android alias and passwords. If no key exists, build a debug APK once first.
3. Compare the printed SHA-256 with `apksigner verify --print-certs Headlines.apk` for the APK you intend to update. Use Android SDK Build Tools for this command. If the old key is unavailable, back up your data before a one-time uninstall and reinstall. Do not delete a working installation merely to test the setup.

### Configure Actions and other computers

1. Run `python tools/dev-signing.py --github` on that computer once, then confirm the target repository. This replaces the Actions secret `HEADLINES_DEBUG_KEYSTORE_BASE64` and sets the public variable `HEADLINES_DEBUG_CERT_SHA256`. Check both steps succeeded. Subsequent main builds verify the fingerprint before uploading. Without setup, a fresh runner can still make a temporary debug key. Pull requests never use the shared secret.
2. Transfer the same `~/.headlines/debug.keystore` privately to your other trusted computers. On Windows the folder is `%USERPROFILE%\.headlines`. Use `--from` with the transferred file on each computer and check the printed fingerprint matches. The helper refuses to overwrite a different key. If intentionally changing keys, back up the existing file and move it out of the way first.
3. Sync Gradle in Android Studio. A normal debug build picks up the shared file outside the project, even after a clean. An absolute `HEADLINES_DEBUG_KEYSTORE` environment variable takes precedence and a missing explicit file fails the build. Unset it for the helper. Without either, Gradle checks the legacy project key then uses Android’s normal debug configuration.

Keep an encrypted backup. Anyone with this debug key can sign compatible updates. Never paste it into chat, commit it, put it in a release or use a production signing key. The GitHub secret is write-only and cannot serve as a backup.
