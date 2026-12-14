# Headlines implementation handoff

Work on codex/briefing-experience. Check status and read AGENTS.md, README.md
and CONTRIBUTING.md. Keep each change independently testable. Version once
per change set, update the changelog and this record together, then verify
the installed build. Keep releases local pending review. Preserve existing
IDs, audio, schedules and queue order. Never open visible terminals.

## Current checkpoint

- 0.15.1 build 21 adds a Resume regression test. Unknown durations and
  recordings ending at or before the checkpoint return zero. One millisecond
  remaining permits restore. Cloud lint, JVM tests (all three EditionPosition
  tests) and debug assembly passed. No device checks ran. Next wire the
  explicit Resume action described below. Playback behaviour is unchanged.

- 0.15.0 build 20 saves one position per source every 15 seconds, on pause
  and on release. Completion clears it. Next add explicit Resume using
  EditionPosition.restore against the opened recording and its duration.
  Keep Play latest fresh. Multi-edition history and replay remain open.
  Cloud lint, JVM tests (including replacement and invalid positions) and
  debug assembly passed. Installation, pause/restart, queue changes, media
  controls and screen-off playback remain unverified on devices.

Use the latest local commit on this branch. Check for unpushed commits
before moving to another computer. Cloud setup and troubleshooting are
in docs/cloud.md. Keep the checkpoint short and replace it at each release.
Older results remain in Git history and CHANGELOG.md.

- 0.14.0 added estimated duration, Play new only (last completed edition
  per source), speed overrides, a timer, a compact player and widget controls.
- 0.14.2 verified Pixel Launcher widget actions and recovery after process
  death on API 36. Controls reset on the first stale tap.
- 0.14.3 build 19 clears the timer indicator on expiry while paused.
  Lint, JVM tests and debug assembly passed. Installed on a headless
  Pixel 9 API 36. Changing sources and returning restored 1.5× on one
  source and 1× on another. The override survived a force-stop. The real
  10-minute timer cleared while paused without moving the playhead.
  Tests cover replacement and cancellation. Offline Play new only skipped
  both completed editions. Both shortcut intents and the Quick Settings
  tile started playback through Android. Launcher menu UI remains untested.
- Outstanding platform checks include API 26/37, large text and TalkBack.
  Emulator state checks do not establish audible quality or verified skips.

## Ordered backlog

1. Persist position and listening history by edition. Add explicit Resume,
   replay, pinned audio separate from the rotating cache, storage limits
   and cleanup. Never seek into a replacement edition.
2. Optional named briefings independent of schedules. Reuse ordered IDs,
   support selecting from home and widget. Add opt-in experimental time
   budgets using whole editions, keep Play latest unchanged.
3. Improve discovery with quick categories, collapsed filters, source
   previews that restore prior playback, and publisher episode descriptions.
4. Audit feeds and document actual chapter and transcript availability.
   Parse publisher chapters and transcripts with bounded HTTPS requests.
   Follow playback and highlight words only with word timing, otherwise
   highlight timed cues or present plain text. Test offline and seeking.
5. Add per-source playback settings with inheritance and explicit reset.
   Preserve experimental opt-ins. Add versioned backup and restore via
   Android storage picker, validate before applying, exclude audio and secrets.
6. Android Auto media browsing and playback. Test with Google Desktop Head
   Unit and an Android client, including offline, queue changes and controls.
   Check Wear OS phone media controls with a paired emulator where possible.
   Record blockers precisely. No car or standalone watch app assumed.

Defer live radio, sharing, generated summaries and story deduplication.
Use local commits or draft pull requests as authorised for each task. Never push to main, merge, publish releases, sign or tag automatically. Use generic synthetic fixtures. Record
device evidence separately from unit tests. Keep progress here after each
slice so interrupted work can resume safely.
