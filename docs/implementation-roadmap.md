# Implementation roadmap

Follow the [project guidance](../AGENTS.md) and [contributor checklist](../CONTRIBUTING.md). Check upstream branches and tags before starting. Keep one change in progress at a time and record evidence here before a local checkpoint.

## Current checkpoint

**0.48.2 · Build 70** updates the README, [user guide](user-guide.md), [playback reference](playback.md) and [developer documentation](README.md). No playback logic changed.

- Debug assembly and lint passed with 13 warnings and no errors.
- Windows passed 172 of 173 JVM tests. Windows denied symbolic link creation in `unindexedAudioCannotEscapePinnedStorage`. All ten compiled `PinnedAudioTest` tests passed under Linux with JUnit 4.13.2.
- Upgraded 0.10.0 to 0.48.2 on an API 36 emulator. Verified the installed version, opened Sources, used Play saved and expanded the mini-player. Audio output was disabled.

**Next** — Exercise the first backlog item on hardware. Also check About links and version copying, rotation and enlarged text from 0.48.1.

## Ordered backlog

1. Exercise named selections, schedules, time estimates, queue jumps,
   widget refresh and screen-off playback. Direct widget selection landed in 0.41.0.
2. Verify transient audio focus and interruption handling. Audit actual
   publisher links on an accessible network. Check cue following, chapter
   seeking and cached text offline. Verify RSS descriptions on real editions.
3. Round-trip backups through storage providers. Check invalid documents
   leave settings intact. Custom feeds require their original IDs.
4. Verify browsing, voice, offline playback and transport with an Android
   Auto Desktop Head Unit and phone. Check API 26/37, TalkBack and large text.
5. Compare skip boundaries on labelled recordings before tuning thresholds.
   Keep experimental skipping off by default and verify Undo after rescan.

Keep similar reports informational. Never skip based on text similarity. Use generic synthetic fixtures and record device evidence separately. Keep changes local unless authorised to share them.

## Edition monitoring

Version 0.42 adds opt-in retries for existing download schedules under
their original network constraints. Expect fewer attempts when alarms
are delayed. Verify overlap, expiry, cancellation and notification order
on a device. A future standalone alert without audio would need a
separate opt-in, conditional feed requests and Retry-After handling.

## Previous checkpoints

<details>
<summary>Verification notes and outstanding checks through 0.48.1</summary>

Version 0.48.1 build 69 shortens the README and uses the permanent APK
link. About links to the guide and repository, with expandable privacy
and licence details. Check version copying, external links, rotation
and enlarged text on Android. No device was connected.
Verified local README links, 173 JVM tests, APK version, signing and
16 KB alignment. Lint reported 0 errors and 10 existing warnings.

Version 0.48.0 build 68 adds filtered History and a Library statistics
page. The design draws on Pocket Casts’ listening overview and
AntennaPod’s date filters and per-source totals. Keep completion
counts separate from the time series. Existing completion IDs have
no dates. Daily totals start at the first new playback checkpoint.

Verified 173 JVM tests with the speech pack. Lint found 0 errors and
10 existing warnings. APK version, signature and 16 KB alignment passed.
No Android device was connected.

Next verify the History filters, resume, replay, date selection, large
text, rotation, screen-off playback and media controls on Android.
Check an update with lifetime totals but no daily data. The publisher
report still needs an unrestricted network as described below.

Version 0.47.0 build 67 adds frequency as a separate filter and sort
field, reverse order for each sort and scrollable choice lists. The
app now relies on saved edition metadata for publisher link labels.

Verified 167 JVM tests with the speech pack and three Python report
tests. Lint returned 0 errors and 10 warnings. APK version, signature
and 16 KB alignment passed. The manual workflow was checked locally
for YAML syntax only.

All 43 RSS feeds requested through the restricted network were blocked
with 403 responses. No availability conclusions were drawn. Next run
**Check publisher links** on an approved network after publication and
record the dated results. Test narrow windows, large fonts, keyboard
navigation and rotation on Android. No device run for this change.

Version 0.46.0 build 66 adds Play next, one-step queue removal undo,
publisher chapter navigation and opt-in rewind for interruptions.
New installations start with an empty Home. The starter is an independent
catalogue list. On first access without a stored selection, an app update
preserves the previous implicit trio. Verify fresh install, explicit empty
selection, starter restore, named lists and Follow Home schedules on Android.
The queue and playback work addresses backlog items 2 and 3.

Compared [AntennaPod’s pause handling](https://github.com/AntennaPod/AntennaPod/blob/HEAD/playback/base/src/main/java/de/danoeh/antennapod/playback/base/RewindAfterPauseUtils.java)
and [Pocket Casts’ chapter controls](https://github.com/Automattic/pocket-casts-android/blob/HEAD/modules/features/player/src/main/java/au/com/shiftyjelly/pocketcasts/player/view/chapters/ChaptersViewModel.kt).
For short bulletins the rewind is capped at seven seconds. Chapter
navigation uses loaded publisher markers. A future timestamp bookmark
should identify the exact recording and work offline with pinned audio.

All 164 local JVM tests passed with the speech pack. Lint reported
0 errors and 10 warnings. Verified APK version, signing certificate
and 16 KB alignment. Compared catalogue data to 0.45.0 and confirmed
all 45 sources are unchanged apart from extracting starter membership.

Next test a named briefing with a widget and locked screen. Promote and
remove upcoming bulletins, undo and confirm that the saved order holds.
Test transient focus loss for 10 and 40 seconds, manual pause before gain,
a seek while paused, a later resume after service expiry and a cached
chapter jump offline. Hardware checks remain open.

Version 0.45.0 build 65 adds edition timestamps to Now playing and
keeps the scan ring visible when early matches arrive or a phase has
no percentage. Dates belong to the opened recording. The fallback
sorting date is never presented as a publisher date.

All 160 JVM tests passed with the speech pack. Lint reported 0 errors
and 10 warnings. Verified the version, 16 KB alignment and signing
certificate against the local 0.44.0 APK.

Next check the timestamp dialog on an RSS bulletin, a rolling MP3
and a pinned copy. On hardware, watch a full scan with early matches,
verify the ring and chevron coexist, and check enlarged text, landscape
and 12/24-hour preferences. No device run for this build.

Version 0.44.0 build 64 adds shared debug signing, optional CI certificate
pinning, RSS revalidation, strong audio validator checks, lazy Home storage
totals, local skip suggestions, a short-news filter and external broadcaster
links. See [signing setup](releasing.md#use-one-debug-key-on-every-computer)
and [source evidence](source-checks.md).

Verified 157 JVM tests with the speech pack, APK signature, version and
16 KB alignment. Lint reported 0 errors and 10 warnings. The APK matches
the previous local signer. GitHub’s
0.43.0 signer differs. Tested a second home directory, conflicting key
refusal, a simulated CLI upload with a disposable key and acceptance and
rejection of fingerprints using the workflow shell step. The GitHub
integration returned 403 for repository secrets. The owner needs to
configure the intended key and pin from a trusted computer. No secrets
were uploaded.

Next verify two local builds and one main build on the same phone.
Test the Radio 1 link in the UK, compare cold and warm downloads, and
measure tap to first audio. All 44 publisher page/feed requests and the
directory searches were blocked by the network proxy. No new podcast
was promoted to the catalogue. Use tools/check-news.py on a permitted
network. Recheck local suggestions against labelled news recordings.
The previous hardware checks below remain open.

Version 0.43.0 build 63 starts the first available queue head early
when resume history allows. Play saved bypasses the network. Play latest
can reuse a successful check for 30 seconds. Opening edits get up to
300 ms before playback proceeds. Ad checks follow each source's preference
and default off for BBC News headlines and Sky News UK. Empty scan results
keep the player layout stable. Artwork can open source details, and
missing reading material has an action card.

All 153 JVM tests passed with the speech pack. Debug lint reported
0 errors and 10 warnings. Verified the APK version, signature and
16 KB alignment. Ad scan bypass was tested on synthetic MP3 frames.

Next measure tap to audible speech on the S24 Ultra with Play saved,
a recently checked edition and a cold download. The one-second target is
unverified. Test pause, stop, completion and a later resume point while
another source downloads slowly. Check the media keys and screen-off
playback. Verify the card height at large font sizes, source navigation
and ad settings after a restart. No installed-device checks for this build.

Version 0.42.0 build 62 adds adaptive playback layouts, a bulletin-end
timer, custom listening budgets, local history statistics, named car
playback, direct HTTPS radio, late download checks, RSS notes, similar
passage labels and bounded speech decoding. See the user guide and
[speech benchmark](speech-benchmark.md).

Verified version 0.42.0 on API 26 in a software emulator with synthetic
audio. Opened the radio form from Home and replayed saved audio from
the queue. The media session remained playing with the screen asleep.
The pause key check timed out. This device run preceded changes to
preparation status, voice lookup, custom minutes and sparse recognition.
Final local debug APK signature and alignment passed, as did all 150
JVM tests with the optional speech pack. Lint reported 0 errors and 10 warnings.

Next use Android 13+ hardware for long transcripts, background jobs,
playhead sync and local AI. Compare labelled broadcasts before changing
speech models or ad thresholds. All 43 feed requests and the Moonshine
download returned HTTP 403 on this network. Verify streams, publisher
metadata, alarm delays, backups, Auto controls, accessibility and layout
at high font scales on hardware. Recheck media-key pause after startup.

Version 0.41.0 build 61 adds a briefing choice per idle widget and
one-time playback from Home. The briefing cards show source counts,
listening time adjusted for speed and a match indicator for Home.
On API 26, confirmed installed version 0.41.0 in a disposable widget
host at 350 × 310 and 205 × 62 dp. Selecting Short mix changed one
widget preference and reversed the first two sources. Play latest
showed both widgets playing saved synthetic Sky audio at 1:27 with
BBC next. This preceded the final Play first icon and source-count
badge polish. Live refresh was unavailable in the emulator.
Final debug assembly, APK signature, alignment and 142 JVM tests passed.
Lint reported 0 errors and 19 warnings.
Next check Home Play now vs Use briefing, schedules, large text,
queue jumps, shortcuts and screen-off controls on a phone launcher.
Keep local until authorized to publish.

Version 0.40.1 build 60 uses the Gradle version name for local and CI
debug APKs. The README switched to the permanent link in 0.48.1.
The stable Headlines.apk permalink remains available during builds.
Verified the local signed Headlines-0.40.1.apk and manifest, 139 tests,
lint (0 errors, 21 warnings) and a simulated release with both names
and the existing speech pack. On the next authorized push check both
public download filenames and matching digests. Version 0.40.0 and
the optional English model were published successfully in run 52673265417.

Version 0.40.0 build 59 on local main prioritizes the user’s player,
reading and storage requests. Skip upgrade exercises. APK size fell from
173,449,807 to 51,999,320 bytes across all four ABIs. Debug assembly,
signature, alignment and 139 JVM tests passed, lint had 0 errors and
21 warnings. Built the 56,720,780-byte optional English pack from the
verified release archive with tools/speech-pack.sh. Tested all four
extracted digests using HEADLINES_TEST_PACK and rejected damaged inputs.
Verified the workflow YAML and shell syntax locally. The new release
asset is pending an authorized main push. Use Install from ZIP locally.

On the API 26 emulator at 480 × 1040, the paused Sky player with a
synthetic recording placed Detected sections above the controls and
expanded the art. This preceded the final long greeting filter fix.
All 43 RSS probes encountered HTTP 403 in this environment. The BBC
page and Sky audio URL have no RSS metadata here. Check Sources →
Publisher text on an accessible network. Verify model download,
cancellation, removal, English timing and long audio on Android 13+
hardware. Exercise the dated backup through a document provider.
Continue with direct widget briefing selection.

Version 0.39.0 build 58 adds recovery in Library → Pinned on local main.
All 131 JVM tests passed. Debug assembly and lint passed with 0 errors
and 20 warnings. Tests include changed files, damaged metadata, export,
quota, path safety, refresh and removal.

Upgraded 0.24.0 build 38 to build 58 in place on an API 26 emulator
with three synthetic downloads. A sample checksum survived the upgrade.
A missing index showed 720 kB in use. Restore pin rebuilt only metadata.
With the rotating file moved aside, Play offline advanced to 41 seconds.
After returning the regular file and removing the pin, pinned storage was
empty and the regular checksum unchanged. No listening progress appeared
in bulletin preferences. Software emulation produced system UI timeouts.
Check Save a copy through a real document provider and a scheduled refresh
with existing listening progress on hardware. Continue with widget selection.

The main-apk asset digest matched run 52664575351 for 0.38.2. Verify
replacement after the next authorized push. GitHub has only main.

Version 0.38.2 build 57 adds a permanent README link and a rolling
main-apk prerelease. The previous Android run 52663044617 successfully
uploaded the raw APK. Check the public asset digest against the Actions
artifact and check replacement on the next main push.

Version 0.38.1 build 56 adds a directly downloadable debug APK to the
Android workflow for every push and manual run. Pull requests still run
verification without uploading a duplicate. Check the first main run for
a signed Headlines.apk and verify upgrade compatibility on device after
configuring a persistent debug signing key.

Local branch codex/full-player starts at origin/main d88b545 (0.33.0).

Version 0.38.0 build 55 shortens English batches and looks for quiet
boundaries. In a 23.34 s concatenation of two reference recordings,
Zipformer dropped most of the first passage in a single pass. Splitting
at 6.91 s retained both passages with some wording differences on Linux
(Sherpa-ONNX 1.12.26). This sample does not establish accuracy on news.
The API 26 emulator upgraded from 54 to 55 and opened Home, Library and
Sources in MainActivity before the final batch and slider adjustments.
The final debug build passed all 128 JVM tests and lint (0 errors,
20 warnings). Verified both signatures, 16 KiB alignment, ARM64
payload equivalence and the zipped APK byte for byte.

Next, use Transcript → Options → Transcribe again on a long Reuters
edition on the S24 Ultra. Compare missing speech, time to first caption,
follow timing after a seek, local highlights without Nano and recovery
from interruption. Check Library scroll restoration across tabs.

Version 0.37.0 build 54 passed 122 JVM tests, debug assembly and lint
(0 errors, 20 warnings). Verified the upgrade from build 53 to build 54
on the API 26 emulator. Checked both APK signatures, 16 KiB alignment
and identical ARM64 app payloads. The bundled Zipformer int8 weights
returned tokens and timestamps on two supplied test clips using
Sherpa-ONNX 1.12.26 on Linux. Android uses 1.12.20. The Moonshine Voice
0.1.6 manifest lists 224,392,454 bytes for Small Streaming with word
timing, versus 70,350,183 bytes for Zipformer. Moonshine downloads were
blocked here, so there is no comparative accuracy or speed measurement.

Next, compare the bundled recognizer against installed speech on an S24
Ultra with a long news recording. Check names, skipped phrases, timing
after seeking, the 220 ms lead at different speeds, recovery after an
interruption and local highlights with Gemini Nano absent. Listen for the
optional chime at queue completion and check muted playback, preview,
screen-off playback, sleep timer and manual stop on physical hardware.

Version 0.36.0 build 53 passed 115 JVM tests, debug assembly and lint
(0 errors, 20 warnings). Verified an upgrade from build 52 on the API 26
emulator. At 150% font scale, checked stacked Home actions, the empty
Briefings dialog, centered Settings menu icons, Downloads and Pinned,
the schedule editor and the separate clock picker. During the first
launch alongside Gradle, Android reported a service timeout while the
UI thread initialized Compose. The final APK displayed Home in 19 seconds
on the software emulator with Gradle idle. Check cold start on a phone,
saving a custom order with the keyboard
open, and the four search reset actions at maximum font scale. Compare
speech speed and available local models on the S24 Ultra.

Version 0.35.0 build 52 passed 114 JVM tests, lint and assembly. The API 26
installation succeeded. Test ML Kit file input, Android word timing and
background cancellation on a supported phone, including the S24 Ultra.

Version 0.34.0 build 51 separates Home, Now playing and Library. Test
the mini-player from each destination, the return to unsaved source edits,
queue changes during playback and search with a keyboard and large text.
History lists only editions still in Downloads. Reading fetches publisher
text when the corresponding panel opens. Chapter markers then appear on
the main timeline for the current track.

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

Offline Gradle lint passed with 20 warnings, all 108 JVM tests passed,
and debug assembly succeeded. Installed 0.34.0 build 51 on a headless
API 26 emulator. Used synthetic offline audio and cached test captions and
chapters. Verified saved replay, mini-player expansion, Android media pause,
chapter and transcript highlighting, seeking to 2:20 by tapping a caption,
timeline markers and queue edit controls. Software
emulation produced system timeouts during startup. Check responsiveness,
screen-off playback, TalkBack, widgets and live feeds on hardware and
API 37 before release. Synthetic tests cannot measure ad accuracy.
All 43 public RSS metadata probes failed to connect in this environment.
A retry returned proxy HTTP 403. Publisher coverage remains unknown.

</details>
