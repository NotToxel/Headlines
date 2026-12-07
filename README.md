# Headlines

**A personal news briefing player for Android.** Pick short audio news programmes, put them in your preferred order, and listen to the latest editions or saved copies.

Android 8.0 and later · Early development

## What you can do

- Build a briefing from the source catalogue or add a public HTTPS podcast feed.
- Play the full queue or jump to a source. Under **Queue**, see how much audio is saved, check the next download estimate, or tap **Download latest** for offline listening.
- Schedule downloads by day and time. An optional notification lets you start the saved briefing when you are ready.
- Start playback from a launcher shortcut, home-screen widget, or Quick Settings tile. Control it from Android’s media controls.
- Adjust playback speed and skip intervals. Preview detected intros, outros, and possible ad breaks from **Detected sections** beneath the player controls. Automatic skipping is optional and preserves the original audio.

<img src="docs/screenshots/player.png" width="260" alt="Headlines player showing a briefing queue">

See the [user guide](docs/user-guide.md) for playback, scheduling, and source setup. Headlines fetches audio directly from publishers over HTTPS and requires no account. Publishers provide the audio and artwork.

## Build and run

Open the repository root in Android Studio and run the **app** debug configuration. Install Android SDK Platform **37.0** and Build Tools **37.0.0** through SDK Manager. Use **JDK 25** for Gradle. The app targets Android 17 and supports Android 8.0 (API 26) and later.

```sh
./gradlew :app:assembleDebug
```

On Windows, use `.\gradlew.bat :app:assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Contribute

```sh
./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug
```

GitHub Actions runs these checks on pull requests and pushes to `main`. Use the [contributing guide](CONTRIBUTING.md) for development conventions and device checks, the [release guide](docs/releasing.md) for versioning and signing, and the [changelog](CHANGELOG.md) for release history.
