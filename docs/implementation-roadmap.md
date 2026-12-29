# Headlines implementation handoff

Work on codex/cloud-progress. Check status and read AGENTS.md, README.md
and CONTRIBUTING.md. Keep each change independently testable. Version once
per change set, update the changelog and this record together, then verify
the installed build. Keep releases local pending review. Preserve existing
IDs, audio, schedules and queue order. Never open visible terminals.

## Current checkpoint

0.25.0 build 39 on upstream c2b8984 adds Downloads pin controls and isolated playback. Lint, 77 JVM tests and debug assembly passed. No attached device. Check pinned playback after refresh and cleanup of orphaned snapshots on device. Next add independent briefings and budgets.

## Ordered backlog

1. Add pinned
   audio separate from the rotating cache, storage limits and cleanup.
   Preserve existing checkpoints, automatic row resume and explicit replay.
   Never seek into a replacement edition.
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
