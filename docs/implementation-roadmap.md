# Headlines implementation handoff

Work on codex/briefing-experience. Check status and read AGENTS.md, README.md
and CONTRIBUTING.md. Keep each change independently testable. Version once
per change set, update the changelog and this record together, then verify
the installed build. Keep releases local pending review. Preserve existing
IDs, audio, schedules and queue order. Never open visible terminals.

## 0.14.0 build 16

Implemented queue estimates, Play new only with one completed ID per source,
per-source speed, sleep timer, compact transport and stateful widget.
Lint, JVM tests and debug assembly passed. Installed on headless Pixel 9
API 36. Verified total and remaining time, offline playback, completion
marking, media pause, Settings mini-player resume and screen-off session.
No claim of audible output or verified ad detection. Widget host had only
an older application ID pinned. Check current widget clicks, timer expiry,
speed persistence, screen reader, large text, shortcuts and API 26/37.

## 0.14.2 build 18 — widget

Verified the installed build on a disposable headless Pixel 9 API 36.
Lint, JVM tests and debug assembly passed. Pinned the current application ID
in Pixel Launcher. Offline Play latest, pause, resume and next changed the
media session and displayed the correct source. Reproduced Android blocking
a stale service intent after process death. Verified that the replacement
widget broadcast resets stale controls on the first tap without playing.
Also checked Play first, media stop and screen-off session state during
development. Outstanding checks include API 26/37, TalkBack and large text.

## Ordered backlog

1. Verify timer expiry, remembered speed and repeat listening.
   Add regression coverage. Recheck launcher shortcuts and Quick Settings.
2. Persist position and listening history by edition. Add explicit Resume,
   replay, pinned audio separate from the rotating cache, storage limits
   and cleanup. Never seek into a replacement edition.
3. Optional named briefings independent of schedules. Reuse ordered IDs,
   support selecting from home and widget. Add opt-in experimental time
   budgets using whole editions, keep Play latest unchanged.
4. Improve discovery with quick categories, collapsed filters, source
   previews that restore prior playback, and publisher episode descriptions.
5. Audit feeds and document actual chapter and transcript availability.
   Parse publisher chapters and transcripts with bounded HTTPS requests.
   Follow playback and highlight words only with word timing, otherwise
   highlight timed cues or present plain text. Test offline and seeking.
6. Add per-source playback settings with inheritance and explicit reset.
   Preserve experimental opt-ins. Add versioned backup and restore via
   Android storage picker, validate before applying, exclude audio and secrets.
7. Android Auto media browsing and playback. Test with Google Desktop Head
   Unit and an Android client, including offline, queue changes and controls.
   Check Wear OS phone media controls with a paired emulator where possible.
   Record blockers precisely. No car or standalone watch app assumed.

Defer live radio, sharing, generated summaries and story deduplication.
Use local commits or draft pull requests as authorised for each task. Never push to main, merge, publish releases, sign or tag automatically. Use generic synthetic fixtures. Record
device evidence separately from unit tests. Keep progress here after each
slice so interrupted work can resume safely.
