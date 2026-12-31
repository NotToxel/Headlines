# Contributing to Headlines

[Search existing issues](https://github.com/NotToxel/Headlines/issues) before opening a new one. For bugs, include steps to reproduce, what you expected and what happened. Tap the version in **Settings → About Headlines** to copy build details. Include your Android version and device model separately.

## Build and run

Install JDK 25, Android SDK Platform 37.0 and Build Tools 37.0.0. Open the project in Android Studio and run **app**, or connect a device or emulator running Android 8.0+ and run this from the repository root.

```sh
./gradlew :app:installDebug
```

On Windows, use `.\gradlew.bat` in place of `./gradlew`. The first build downloads and verifies the speech runtime. The [English model](docs/user-guide.md#generate-a-transcript) is optional.

## Verification

```sh
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
```

Find reports in `app/build/reports/` and the APK in `app/build/outputs/apk/debug/`. Add deterministic tests for logic changes and try the affected flow in the app. See the [device checklist](docs/README.md#device-checks) for what to cover.

## Open a pull request

- Start a focused branch from `main`. Follow the [project conventions](AGENTS.md) and [version policy](docs/releasing.md#version-policy). Update the [changelog](CHANGELOG.md).
- Keep private media, local configuration and signing keys out of Git. Put local fixtures in `local-test-data/`.
- Describe the change, checks run and any outstanding device tests. Include screenshots for UI changes.

See the [developer documentation](docs/README.md) for the project layout, cloud setup and source checks.
