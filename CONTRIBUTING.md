# Contributing to Headlines

Use a focused branch and pull request for each change. Explain what users will see, how you verified the change, and any checks that still need a device. Include before-and-after screenshots for visible changes when they help reviewers.

See [Cloud development](docs/cloud.md) for Linux setup, offline verification and the ongoing roadmap.

## Project layout

- [app/src/main/kotlin](app/src/main/kotlin) contains the Compose screens and theme.
- [app/src/main/java](app/src/main/java) contains playback, download scheduling, source management, and audio processing.
- [app/src/main/res](app/src/main/res) contains Android resources and the [source catalogue](app/src/main/res/raw/sources.json).
- [app/src/test](app/src/test) contains JVM tests. [gradle/libs.versions.toml](gradle/libs.versions.toml) pins plugins and dependencies.
- [tools](tools) contains local development scripts.

## Development conventions

- Keep Compose screens focused on rendering and user actions. Keep playback, downloads, and scheduling owned by their existing Android components.
- Keep publisher URLs and metadata in the catalogue or user configuration. Preserve source IDs, order, saved files, routine preferences, shortcuts, and app identity across updates.
- Follow existing Kotlin and Java conventions. Keep network and disk work off the main thread, use Android string resources for new user-facing copy, and give interactive controls accessible labels.
- Verify changed behaviour through the app’s normal entry points. Add deterministic tests for logic changes and use fixed clocks, test data, or synthetic media where practical.
- Keep signing keys, local SDK settings, downloaded audio, and private fixtures out of Git. Use `local-test-data/` for local fixtures.

The catalogue supports RSS enclosures, direct audio files, and public pages that link to a downloadable edition. To regenerate templates, use [train_ad_patterns.py](tools/train_ad_patterns.py) with FFmpeg, or [train_briefing_edges.py](tools/train_briefing_edges.py) with FFmpeg, FFprobe, and NumPy. Use labelled local inputs and review the generated features before committing them.

## Verification

Run `./gradlew :app:lintDebug :app:testDebugUnitTest :app:assembleDebug` from the repository root. Use `.\gradlew.bat` on Windows. Reports are under `app/build/reports/`.

For Android-specific changes, record the OS version and device or emulator used. Check at least the oldest supported Android version affected by the change and the target version when testing platform behaviour.

- **Playback** — Test queue jumps, advancing to the next source, saved audio offline, Android media controls, and screen-off playback. Exercise launcher shortcuts, the widget, and the Quick Settings tile when their paths are affected.
- **Scheduling** — Confirm a due briefing downloads in source order under its network constraints. Check that the notification plays saved editions and that a download alone starts no audio.
- **Sources** — Confirm new endpoints return playable HTTPS audio. Check that selection and order survive restart and that existing saved copies still play.
- **Audio analysis** — Record whether results came from synthetic inputs, acoustic guesses, or verified playback of real editions. Confirm that undo is available and original media remains intact when skip behaviour changes.
