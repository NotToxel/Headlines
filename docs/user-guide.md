# Headlines user guide

## Play your first briefing

1. On **Home**, tap **Use starter briefing** for a ready-made selection. To pick your own, tap **Choose sources** and use **+** beside each bulletin.
2. In **Sources → My briefing**, drag the handles into listening order and tap **Done**. With TalkBack, use **Move up** and **Move down**.
3. Tap **Play latest**. Headlines checks for updates, plays one edition per source and stops at the end. Tap the mini-player to open **Now playing**.

| I want to… | Where to go |
| --- | --- |
| Find short bulletins or add a feed | [Sources](#choose-news-sources) |
| Resume, replay or change what comes next | [Playback and queue](#playback-and-queue) |
| Save a selection or fit a commute | [Briefings and time limits](#briefings-and-time-limits) |
| Listen offline or keep an edition | [Downloads and pins](#manage-saved-audio) · [Schedules](#scheduled-downloads) |
| Find something I heard | [History](#listening-history) · [Chapters and transcripts](#chapters-and-transcripts) |
| Change speed, volume or skipping | [Playback settings](playback.md) |
| Listen outside the app | [Shortcuts, widgets and Android Auto](#android-shortcuts) · [Live radio](#live-radio) |
| Move to another phone | [Backup and restore](#back-up-your-briefing) |

## Choose news sources

Search **Sources → Browse** by title, publisher, region, topic or frequency. Tap the sliders to combine filters. For short bulletins, tap **Under 5 min** below the search box. Durations are estimates that can change with each download.

- **Not in my briefing** hides sources you already follow. **Clear filters** keeps your search text.
- Tap the sort bar to change the order or the arrow to reverse it. **Newest saved** uses editions on this device.
- Tap a source to see details and related bulletins. Use **+** to add it or the checkmark to remove it.

Open a source to preview up to 20 seconds. The preview uses saved audio
when available and otherwise streams from the publisher. Leaving the
screen ends the preview. A preview panel replaces the mini-player while
the sample loads and plays. It shows elapsed time and identifies a
briefing paused for the sample. Tap the square stop control to finish early.

### Add a feed

Use **Add feed** to enter a public HTTPS podcast RSS feed. For a direct,
downloadable bulletin, enter its HTTPS audio URL and enable **Direct audio
file**. The optional artwork field accepts an HTTPS image URL. RSS sources
can supply their own cover image. For a continuous stream, use [live radio](#live-radio).

### Clear your selection

To clear Home, open **Sources → My briefing → Start fresh**. Tap **Undo
clear** to reverse it, **Browse** to choose replacements, or **Done** to
save an empty selection. The starter remains available on empty Home.
The selection stays on this device. The current listening session, custom
feeds, saved briefings, downloads and pins stay intact. Widgets and schedules
set to follow Home use your new selection. Independently configured lists
keep their own order.

## Playback and queue

| Action | What plays |
| --- | --- |
| **Play latest** | The latest available editions. Resumes an unfinished recording unless an earlier source has a new edition. |
| **Play saved** | The current downloads, without waiting for a connection. |
| **Play new only** | Editions you haven’t finished. Available while idle. |
| **In progress** | The saved recording from where you stopped. |
| **Replay saved edition** | The same recording from the start, with your intro settings. |

Finishing a bulletin, including reaching a configured outro cut, marks it heard. Jumping to the next one leaves it unfinished. A replacement recording starts fresh. Publishers that omit stable IDs or dates can make older editions appear new.

### Change what plays next

Tap **Edit queue** and drag the handles to reorder your briefing while idle.
During playback you can move or remove upcoming items for this session only.
Tap **Done** to hide the controls. Use **Sources** for permanent changes.

While listening, use **Play next** on a later bulletin in Home or Queue
to put it immediately after this one. The current audio keeps playing.
After removing an upcoming bulletin, tap **Undo** at the queue heading.
Undo lasts until the next edit, a change of bulletin or removal of the
underlying download. Session edits leave the saved source order intact.

### Use the player

Tap the mini-player or the current row to open **Now playing**. Switch between
**Player**, **Chapters**, **Transcript** and **Queue**. The transport controls
stay available while you read or browse the queue. Tap the down arrow or
swipe down on the title bar to return to your previous screen. Android Back
returns from a panel to **Player**, then minimizes the player.

Drag the timeline to seek. Use the main previous and next buttons to move between bulletins. Tap the clock to set a sleep timer or choose **Stop after this bulletin**. If you skip ahead, the stop point moves to the new bulletin.

Tap a source logo for details or the date for **Edition details**. The displayed date uses the publication time, then the server’s modification time, then the download time. **Last checked** can be more recent.

Open the detected sections card to **Preview** a match. **Undo skip** replays a section. [Automatic ad skipping](playback.md#experimental-ad-detection) is experimental and off by default. Playback edits leave the original recording intact.

## Briefings and time limits

Tap **Briefings → Save current selection** on Home to name a copy of the
current order. Each saved briefing shows its source count and an estimate
based on typical edition lengths and your playback speeds when available.
Tap a card to review the source order.

- **Play now** starts the saved briefing once, replacing any active queue.
  Your Home selection and scheduled downloads stay the same.
- **Use briefing** changes your Home selection and any schedules or
  widgets following Home. The current playback session can finish.

Saving under the same name updates the copy and widgets using it.
Deleting a copy returns its widgets to **Follow Home**.

### Fit a time budget

On Home, tap **Time budget**. Choose a preset or enter 1–180 minutes. Headlines refreshes your sources and plays whole unheard editions
in priority order. If an edition is too long, a shorter one later in the
queue may still fit. The estimate uses source speeds and rounded running
times. It excludes download time and interruptions. To hide the button,
turn off **Settings → Playback → Show Time budget on Home**.

## Manage saved audio

Tap **Download latest** under **Queue** to refresh without playing. You can leave the app or tap **Cancel** to stop. Completed downloads stay available. Before going offline, check **Library → Downloads** and use **Play saved**.

Headlines keeps one regular download per source. A new edition replaces the old one only after validation. If a refresh fails, you can still play the last good copy.

### Keep an edition

Use **Pin edition** in the player options or Downloads to keep a separate copy when the publisher
updates a bulletin. Pinned copies share a 256 MiB limit. **Play offline**
starts the copy separately without changing your regular listening history.
Clearing downloads keeps pins. Use **Remove pin** to free their space.

If a recording loses its details, look under **Library → Pinned** for
**Missing recording details**. The file still uses pinned storage.
**Restore pin** rebuilds the listing when the file name matches a known
source and the expected file size. It leaves the audio untouched and
cannot fix damaged sound. **Save a copy** exports the file to a location
you choose. Check the copy before using **Delete file** to free space.

### Review or remove downloads

Open **Library** or **Settings → Downloads**. Switch to **Pinned** for permanent copies
or **History** for played and partially heard downloads. The **Downloads** list
includes sources you removed from your briefing. Each row shows the file
size, when it was saved and the most recent scan result. **No saved analysis**
means there is no current scan on disk. **No ads detected** means the scan
finished without finding a match or a possible break. Ads can still be present.

- **Rescan** checks the same recording offline. You can leave Downloads or switch apps. Return to see early estimates while the full check runs. A successful scan replaces the previous analysis. Restart the bulletin to use the new results. Running the same detector twice on identical audio usually gives the same result.
- **Remove** deletes one saved edition. **Manage → Clear all downloads** deletes the listed editions, including those outside the queue. Both ask for confirmation and stop playback if the queue uses the removed audio.
- To fetch new copies after clearing, return to the queue and tap **Download latest**. Only selected sources will download. You need a connection, and the publisher may serve different audio even for the same edition.

Your source selection, playback order, settings and scheduled routines stay in place.

## Scheduled downloads

1. Open **Settings → Scheduled downloads → Add briefing**. Choose a local time and days.
2. Use **Choose sources** to set a separate order or follow **My briefing**. Under **Network options**, choose whether to allow metered connections. The default is unmetered.
3. Enable **Notify when ready to play** and allow notifications for a **Play briefing** button. Downloads never start playback on their own. The button plays the copies currently saved.

### If a download is late or missing

- Check the next run in the schedule. Android can defer work while idle or restrict background activity. Follow the system settings link if Headlines reports a restriction.
- Enable **Check for late editions** for a 30 or 45 minute retry window. Checks are at least 15 minutes apart and still need an eligible connection. The final notification may include an older edition.
- Tap **Resume** if the routine paused after three scheduled days with unplayed new editions. Disable **Pause when I stop listening** to keep it running. Remove all routines to stop automatic downloads.

## Listening history

In **Library → History**, choose **In progress** to resume an edition or **Finished** to replay one. These counts cover editions still in Downloads. A position bar uses the estimated duration when available. Older entries without a playback timestamp show the download date instead.

### Listening statistics

Tap the chart in **Library** or the listening time card in **History**. **All time** shows listening time recorded since version 0.42, the number of sources heard and distinct completed editions. Finishing the same edition again adds listening time without counting another completion. Replacing a download leaves the totals intact.

Choose **7 days** or **30 days** for a rolling window including today. The average divides time by days with playback. Tap a bar or use the arrows to inspect a date. The sources below are ranked by their share of listening in the selected period.

Daily tracking begins with playback on version 0.48.0. Earlier totals have no dates. Times use the local calendar and count actual time playing recorded audio, including pinned copies and replays. Seeking forward, pauses, previews and live radio add no time. Playback updates periodically and when you pause or stop.

## Chapters and transcripts

Open **Chapters** to load the publisher’s chapter list. Back on **Player**,
use the arrows beside the chapter title to navigate within the recording.
The left arrow restarts a chapter or goes back one if you’re within its
first three seconds. The right arrow goes to the next chapter. The main
transport still moves between bulletins. Estimated story breaks stay
in the Chapters tab.

Open **Chapters → Publisher notes** for the feed description. Only publisher chapters add timeline markers. Suggested sections use cues in timed text and can miss story boundaries.

### Follow the text

Open **Transcript** to search. Tap a timed caption to seek. Drag the list or choose **Read freely** to stop automatic scrolling. **Follow audio** clears the search and returns to the current passage. Plain text has no seek targets.

**Sources** shows supported publisher links for saved editions. Opening a panel can fetch text and cache it until Android clears it. A similar wording label compares recent transcripts on this device and never changes playback.

### Generate a transcript

For missing text, tap **Generate transcript** on Android 13 or newer.
Recordings up to two hours are supported. To use offline English with
word timing, open **Transcript → Options → Download English model**.
The download is about 57 MB and uses 70 MB of storage. You can also use
**Install from ZIP** with the original `english-20230626.zip`. Headlines
verifies all four files before enabling Zipformer. This model needs no
microphone permission. Use **Remove model** to reclaim the space.

Without Zipformer, Headlines tries installed ML Kit
speech models and Android’s local recognizer. Android recognition requires
microphone permission and an incompatible recognizer may activate the
microphone even when given a recording. Both modes prefer timed publisher text.

Each engine keeps its own local results. If recognition misses a batch,
**Retry missing audio** reuses the completed batches in the cache. Audio
without speech can also leave gaps. For a complete machine transcript, use
**Options → Transcribe again** to start fresh. A replacement with gaps
leaves your last complete transcript in place.

**Follow audio** highlights timed words
slightly ahead during playback. Captions without word times use line-level
timing. In **Transcript → Options**, set **Caption lead** from 0 to 600 ms.
The default is 220 ms. Increase the lead if highlighting arrives late.
The adjustment follows playback speed and stops when you pause.

Each section can show a **Transcript highlight** selected from the original
text on the phone. **Summarize** checks for Gemini Nano. If it is unavailable,
the local highlights remain visible. Generated summaries are labeled separately.
English captions use pause-based punctuation and restore common acronyms. Check names, figures and punctuation against the recording.

Processing continues after leaving the panel. Cancel it in the player or
from the notification. Under **Options**, enable **Generate when I open
Chapters or Transcript** to request text and summaries on a tab tap.
It starts off. Playing a briefing or advancing to another item does not
trigger generation.

## Android shortcuts

- Touch and hold the **Headlines** app icon. Choose **Play latest** or
  **Play first**. On supported launchers, drag either shortcut to the home
  screen to pin it.
- Touch and hold an empty spot on the home screen, open **Widgets**, then add
  **Headlines player**. When idle, tap the list icon to choose a saved briefing
  or **Follow Home**. Each widget remembers its own choice. Play latest,
  Play first and the upcoming rows use that widget’s order. Selecting a
  briefing here leaves Home and scheduled downloads unchanged.
  During playback all widgets control the same session. Tap the title to open the full
  player and drag the timeline. The compact widget keeps play and pause
  beside the title. Resize it for previous and next controls, a timeline and
  your configured skip intervals. Wider layouts also have a stop button.
  **Up next** shows up to three sources in your saved order before you start,
  then follows the live queue. Tap a row to start there without opening the app.
- Swipe down twice and open the Quick Settings editor. Add **Play headlines**.
  Tapping the tile starts the queue.

The shortcuts, widget and tile start audio in the background. Pause, resume,
skip or stop using Android’s media controls. Playback can continue after
you leave the app or turn the screen off.
If Android temporarily gives audio focus to a notification or another app,
Headlines pauses and continues from the same point when focus returns. To
stay paused, tap **Cancel automatic resume** while waiting. If another app
takes audio focus permanently, use **Resume** when you're ready.

### Android Auto

On Android Auto, select a named briefing, say its exact name in a media search, browse the selected sources or choose Play latest,
Play new only or Play offline. The offline option uses the regular saved
queue. Car controls operate the same session as the phone.

## Live radio

Tap the radio icon on Home. Enter a name and the direct HTTPS audio URL from the station, then save and play. Web pages and playlist files may fail. Android must support the stream format. Radio uses the current connection, including mobile data, independently of scheduled download preferences. Stop it from the radio menu or the media notification. A loss of audio focus stops the stream. There is no recording, seeking or transcription of live radio.

Station addresses stay in the app on this device. Use public stream links without private access tokens. Saved stations and listening counters are outside briefing backups.

## Back up your briefing

Choose **Settings → Backup and restore → Create backup** to save a JSON
file with source IDs in order, named selections, routine definitions and
global and per-source playback speeds. The suggested filename includes
the local date and time, such as `Headlines-2026-04-05-090703.json`.
The file also records its creation time in UTC. Keep this file private because it
includes your listening preferences and schedule. Audio, feed addresses,
listening history, device volumes and skip preferences are excluded.

Use **Restore backup** to review the counts before replacement. Restore
requires all referenced source IDs to exist. Custom feeds have installation-
specific IDs, so backups referencing them cannot migrate to a fresh install.
Restoring schedules may enable downloads on mobile data.

## Privacy and credits

Headlines needs no account. It fetches feeds, audio and remote artwork over HTTPS from publishers and their hosts. The BBC News headlines and Sky News UK covers are bundled for offline use. The [BBC News wordmark](https://github.com/tv-logo/tv-logos/blob/d32e347bb7c4c640dceec23957802ad9182f58a6/countries/united-kingdom/bbc-news-uk.png) and [Sky News icon](https://github.com/tv-logo/tv-logos/blob/d32e347bb7c4c640dceec23957802ad9182f58a6/countries/united-kingdom/sky-news-icon-uk.png) come from the TV Logos archive and belong to their respective owners.

Opening **Chapters** or **Transcript** may fetch text from the publisher. Headlines does not send recordings or passages to a cloud AI service. Optional ML Kit features may send operational and diagnostic metrics to Google. Generated text and titles live in the app cache.

Headlines is licensed under the [GNU Affero General Public License version 3 only](../LICENSE) (`AGPL-3.0-only`). Third-party dependencies retain their own licenses. Programme names, artwork and audio belong to their respective publishers.

## About Headlines

Open **Settings → About Headlines** for the user guide and source code.
Tap **Privacy** or **Licence and credits** to see details. Tap the version to copy the app version,
Android build number, build type and Git commit for a bug report. A `-dirty`
suffix means the checkout contained local changes when the build was configured.
If Git information was unavailable, the copied details say so.
