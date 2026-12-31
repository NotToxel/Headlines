# Headlines documentation

For help using the app, start with the [user guide](user-guide.md) or [playback settings](playback.md).

## Development

| Task | Guide |
| --- | --- |
| Build, test or report a bug | [Contributing](../CONTRIBUTING.md) |
| Set up a Linux workspace | [Cloud development](cloud.md) |
| Review feeds and skip suggestions | [Source checks](source-checks.md) |
| Compare audio processing results | [Scan benchmark](scan-benchmark.md) · [Speech benchmark](speech-benchmark.md) |
| Check versions, APKs and signing | [Releasing](releasing.md) |
| Pick up work in progress | [Implementation roadmap](implementation-roadmap.md) · [Changelog](../CHANGELOG.md) |

## Project layout

[Compose screens and Kotlin services](../app/src/main/kotlin/uk/headlines/app) share the app with [Java playback, downloads and audio processing](../app/src/main/java/uk/headlines/app). Put interface text in [Android resources](../app/src/main/res/values) and publisher metadata in the [source catalogue](../app/src/main/res/raw/sources.json). Keep publisher-specific logic out of playback.

[JVM tests](../app/src/test) use local fixtures. [The version catalogue](../gradle/libs.versions.toml) pins plugins and dependencies. For optional English model packaging, see [Releasing](releasing.md#english-speech-pack).

## Device checks

Exercise affected features through their normal entry points. Record the device and OS, including the oldest affected and target Android versions for platform changes.

- **Playback** — Jump within the queue, let a bulletin finish, play offline and check media controls with the screen off. Try affected shortcuts, widgets and Quick Settings.
- **Scheduling** — Check order and network restrictions. Confirm the download stays silent and the notification plays saved editions.
- **Sources** — Verify playable HTTPS audio. Restart and check selection, order and saved editions.
- **Audio analysis** — Distinguish synthetic tests, acoustic guesses and verified skips on real recordings. Check **Undo skip** and confirm the original file stays intact.
- **Interface** — Check TalkBack labels, scrolling with enlarged text and rotation.
