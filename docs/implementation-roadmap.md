# Headlines implementation handoff

Work on codex/cloud-progress. Check status and read AGENTS.md, README.md
and CONTRIBUTING.md. Keep each change independently testable. Version once
per change set, update the changelog and this record together, then verify
the installed build. Keep releases local pending review. Preserve existing
IDs, audio, schedules and queue order. Never open visible terminals.

## Current checkpoint

Local work on main 4e387e2 (0.29.0) now reaches 0.33.0 build 50.
Verify generated Chapters with and without Gemini Nano. Check opt-in,
cached titles, timeouts, cancellation and a return to excerpt titles.
Compare timed speech sections to actual playback on a supported phone.
Check the bundled red BBC and stacked Sky covers on device after upgrade.
On device, confirm the override directory and detail shortcut follow saved
membership across current, named and scheduled briefings, including re-adds.
Check navigation into and out of Downloads, Scheduled downloads and other
settings pages in light and dark mode, with and without active playback.
Only page content animates within Settings. Downloads uses a separate activity.
Test the source directory and source detail shortcut on Android. Verify
14 source overrides across queue transitions and restarts, including
widget and notification jumps, explicit Off and a single-source reset.
System volume and launch behavior stay global. Backup still includes
only speeds among per-source overrides.
Check source preview focus handoff, section return from the sheet and
widget, and grouped controls at compact and large text sizes on Android.
Verify the visible player actions and animated backup and schedule pages.
Check generated chapter navigation, Android 13+ file recognition, permission
denial, cancellation and fallback on unsupported devices before release.
Downloads supports pinned copies. Home supports named selections and
approximate whole-edition budgets. Android Auto uses the phone session.
Source details support transient previews. Supported RSS editions expose
publisher text. Settings includes backup and restore. Acoustic guesses
require audible comparison intervals. Skip preferences remain opt-in.

Offline Gradle lint passed with 19 warnings, all 104 JVM tests passed,
and debug assembly succeeded. No device attached and no emulator or
Desktop Head Unit installed. Synthetic tests cannot measure ad accuracy.
All 43 public RSS metadata probes failed to connect in this environment.
A retry returned proxy HTTP 403. Publisher coverage remains unknown.

## Future edition monitoring proposal

Keep checks off by default. Offer a 30-minute window per saved briefing
starting at a chosen time. Check once at the start and allow up to two
rechecks at least 15 minutes apart, including the deadline. Android can
delay background jobs. Skip late checks and never catch up after expiry.
Reuse scheduled refresh results and coalesce shared feeds. Use conditional
requests with ETag or Last-Modified when available. Compare stable edition
IDs and publication times because publishers can reuse audio URLs.
Stop checking each source on its first new edition. Respect network settings,
Retry-After and the window even on failure. Offer one grouped notification,
with audio downloads requiring a separate opt-in. No polling is active.

## Ordered backlog

1. Verify an upgrade from 0.24.0 on Android. Check pin, refresh, removal,
   offline playback and progress isolation. Add a recovery flow for
   unindexed audio that still counts toward quota. Preserve good files.
2. Exercise named selections, schedules, time estimates, queue jumps,
   widget refresh and screen-off playback. Add direct widget selection.
3. Verify transient audio focus and interruption handling. Audit actual
   publisher links on an accessible network. Check cue following, chapter
   seeking and cached text offline. Add publisher episode descriptions.
4. Round-trip backups through storage providers. Check invalid documents
   leave settings intact. Custom feeds require their original IDs.
5. Verify browsing, voice, offline playback and transport with an Android
   Auto Desktop Head Unit and phone. Check API 26/37, TalkBack and large text.
6. Compare skip boundaries on labelled recordings before tuning thresholds.
   Keep experimental skipping off by default and verify Undo after rescan.

Defer live radio, sharing, generated summaries and story deduplication.
Use local commits or draft pull requests as authorised for each task. Never push to main, merge, publish releases, sign or tag automatically. Use generic synthetic fixtures. Record
device evidence separately from unit tests. Keep progress here after each
slice so interrupted work can resume safely.
