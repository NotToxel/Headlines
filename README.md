# Headlines

**A news briefing with an ending.** Pick a few audio bulletins, set the order and press play. Headlines plays the latest edition of each one, then stops.

[User guide](docs/user-guide.md) · [Build for Android](#build-for-android) · [Changelog](CHANGELOG.md) · [Contributing](CONTRIBUTING.md)

<p align="center">
  <img src="docs/screenshots/home.png" width="30%" alt="Home with a briefing queue and mini-player">
  <img src="docs/screenshots/player.png" width="30%" alt="Now playing with chapter, transcript and queue tabs">
  <img src="docs/screenshots/sources.png" width="30%" alt="Browse sources by topic, region or duration">
</p>

## Make your first briefing

1. Open **Sources**. Browse by topic or region, filter for short bulletins, or use **Add feed** for a public HTTPS podcast feed or audio URL.
2. In **My briefing**, drag the sources into listening order and tap **Done**.
3. Tap **Play latest** to hear the whole queue, or tap a row to start there. Use **Download latest** to save it for later without starting playback.

Tap the mini-player to open **Now playing**. Read and search a transcript, jump to a chapter or edit the upcoming queue while the audio plays. **Library** brings together downloads, pinned editions and listening history for saved audio.

For a morning commute, open **Settings → Scheduled downloads** and choose your weekdays, time and network. Enable **Notify when ready to play** to start the saved queue from the notification. You can also start a briefing from the widget, launcher shortcuts or Quick Settings and listen with the screen off.

## What stays on your phone

Headlines needs no account. It fetches feeds, audio and remote artwork over HTTPS from publishers and their hosts. The BBC News headlines and Sky News UK covers are bundled for offline use. The [BBC News wordmark](https://github.com/tv-logo/tv-logos/blob/d32e347bb7c4c640dceec23957802ad9182f58a6/countries/united-kingdom/bbc-news-uk.png) and [Sky News icon](https://github.com/tv-logo/tv-logos/blob/d32e347bb7c4c640dceec23957802ad9182f58a6/countries/united-kingdom/sky-news-icon-uk.png) come from the TV Logos archive and belong to their respective owners. Each source keeps one saved edition. A successful refresh replaces it, and a failed refresh leaves the last good copy available offline.

Tap **Downloads** under the queue to review saved editions, rescan a recording offline or remove downloads. Your source order and schedules are preserved.

Audio analysis runs on the device. Preview sections before deciding whether to skip intros, outros or possible ads. **Ad detection is experimental and automatic skipping is off by default.** A repeated passage can be part of the story. Use **Undo skip** to hear it again. Playback edits leave the original file intact.

Opening **Chapters** or **Transcript** may fetch text from the publisher. Android 13+ devices with a compatible recognizer can generate short captions locally with word highlighting when timestamps are available. Optional AI headlines and summaries use ML Kit and an available Gemini Nano model on the device. Headlines does not send recordings or passages to a cloud AI service. The SDK may send operational and diagnostic metrics to Google. Generated text and titles live in the app cache.

## Build for Android

Headlines runs on **Android 8.0 or later** (API 26+) and targets Android 17. Install JDK 25, Android SDK Platform 37.0 and Build Tools 37.0.0. Open the project in Android Studio and run the **app** configuration, or use the included Gradle wrapper from the repository root.

```sh
./gradlew :app:assembleDebug
```

On Windows, run `.\gradlew.bat :app:assembleDebug`. The debug APK is in `app/build/outputs/apk/debug/app-debug.apk`. With a device or emulator connected, run `./gradlew :app:installDebug` to install it.

See [Contributing](CONTRIBUTING.md) for lint, tests and device checks, and [Releasing](docs/releasing.md) for versioning and signing.

## License

Headlines is licensed under the [GNU Affero General Public License version 3 only](LICENSE) (`AGPL-3.0-only`). Third-party dependencies retain their own licenses. Programme names, artwork and audio belong to their respective publishers.
