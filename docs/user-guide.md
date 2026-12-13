# Using Headlines

Tap **Play latest** to refresh and play your selected sources in order.
Tap any queue row to jump there.
The player advances automatically. The transport icons restart or go to
the previous source, play or pause, jump forward, and go to the next source.
Use the timeline to seek to a specific position.
Queue entries show publisher artwork and edition times.
Under **Queue**, tap **Download latest** to refresh your selected editions
without starting playback. The queue shows how much saved audio is on the
device and estimates the next download from previous editions. Sizes stay
unknown until the first download.
Tap **Cancel** while Headlines is checking or downloading editions to stop
the request. Editions already saved stay available.

A successful refresh replaces the old edition after validating the new file.
If a refresh fails, Headlines uses the available saved copies. If a saved
file is incomplete, Headlines downloads it again when the connection allows.

## Choose news sources

Open **Choose sources** beside the queue. In **Browse**, search by name, publisher,
region, or topic. Filter by section, region, provider, topic, or usual duration.
The duration bands are under 5 minutes, 5 to under 10, 10 to under 20, and 20 or
more. Feeds without a duration estimate have their own filter. Tap a source for
its summary, saved-edition status, and tags that link to related sources.

Sort by name, newest saved edition, shortest runtime, news type, or region.
Newest saved edition uses timestamps already on the device. Downloaded
editions refine the estimated duration. In **My briefing**, drag a source by
its two-line handle. The handle highlights when touched, and the other
sources move as you drag past them. With TalkBack,
use the handle’s **Move up** and **Move down** actions. Tap **Done** to save the
playback order.

Use **Add feed** to enter a public HTTPS podcast RSS feed. For a direct,
downloadable bulletin, enter its HTTPS audio URL and enable **Direct audio
file**. The optional artwork field accepts an HTTPS image URL. RSS sources
can supply their own cover image. Continuous live stations need a different
playback mode.

## Scheduled downloads

In **Settings → Scheduled downloads**, tap **Add briefing** to set a
local time and choose daily, weekdays, weekends, or individual days. Give
each briefing an optional name and use **Choose sources** to set its own
playback order or follow **My briefing**. For example, a morning briefing
can cover world news and an evening briefing can use your local sources.

Tap a routine or its **Edit** button to change it. By default, Headlines pauses
a routine before the next scheduled download after three scheduled days with
new editions that went unplayed. **Resume** restarts the schedule. Turn off
**Pause when I stop listening** in the routine editor to keep it running.

Enable **Notify when ready to play** and allow Android notifications to
get a **Play briefing** button when at least one edition is available.
Tap it to start listening to the saved editions, even offline. Headlines
keeps one saved edition per source, so playback uses the copy currently
on the device. Scheduled downloads start no audio on their own.

Downloads wait for an eligible connection. Unmetered connections are
the default, and each briefing can override this under **Network options**.
Android may also defer background downloads while the device is idle.
If Android reports that Headlines is restricted, the scheduled downloads
section links to the app's system settings. Remove all briefings to turn
automatic downloads off.

## Android shortcuts

- Touch and hold the **Headlines** app icon. Choose **Play latest** or
  **Play first**. On supported launchers, drag either shortcut to the home
  screen to pin it.
- Touch and hold an empty spot on the home screen, open **Widgets**, then add
  **Headlines player**. Its buttons play the full queue or just the first
  source in your saved order.
- Swipe down twice and open the Quick Settings editor. Add **Play headlines**.
  Tapping the tile starts the queue.

The shortcuts, widget and tile start audio in the background. Pause, resume,
skip or stop using Android’s media controls. Playback can continue after
you leave the app or turn the screen off.
If Android temporarily gives audio focus to a notification or another app,
Headlines pauses and continues from the same point when focus returns. To
stay paused, tap **Cancel automatic resume** while waiting. If another app
takes audio focus permanently, use **Resume** when you're ready.

## Player settings

Enable **Play on open** to start the latest briefing when opening Headlines
from its launcher icon. **Forward button** changes the default five-second
jump. **Skip-back button** adds a backward jump when you choose a duration.
Android media controls use the same intervals.

Choose a **Default playback speed** from 0.75× to 2× in **Settings**.
Tap the speed button in the player to change it for the current bulletin.
The next bulletin uses the default. Choose **Use default** to return to
it immediately.

Volume normalization is on by default. The player measures decoded audio and
adjusts its level towards a common target, with gain limits. Volume boost
uses the audio effects supported by the device.

**Skip detected intros** and **Skip detected outros** are independent,
opt-in settings. The detector looks for recognisable openings and sign-offs
in the audio. **Manual trim** cuts a set number of seconds from either end.
**Skip long silences** shortens quiet gaps. **Skip possible ad breaks** is
off by default. Headlines can recognise a known creative from two early
audio patterns and check a later section when the early match is uncertain.
Adjust how early
a skip starts and how late it resumes independently, from zero to five
seconds. Both sides start at one second.
The separate acoustic detector looks for changes in sound and for long
repeated passages. Enable **Skip repeated-audio guesses** to auto-skip
repeated passages flagged as possible ads. This switch is independent of
**Skip possible ad breaks** and defaults to off. The detector can mistake
repeated programme audio for an ad. Use **Undo skip** to restore a section.

Headlines checks new audio for sections as part of the download. When a saved
edition still needs a scan, the player shows the current phase and progress below
the transport controls. The timeline shows detections with automatic skipping
off, too. The detected-section summary counts matched ads and possible ads
separately. Open it and tap **Preview** to hear a section.
When the section ends or you tap **Stop & return**, the player returns to where
you were and restores your previous playing or paused state.

Tap **Undo skip** to replay a skipped section and keep it playable on
that download. A possible break can also be skipped manually while the
playhead is inside its range. The app ships learned audio features and
relative offsets.
All analysis runs on the device and playback edits keep the original
downloads intact. The time in brackets under the timeline shows progress and
duration with enabled edits applied. It updates as detection finishes.

**Settings → About Headlines** shows the version and build number, a link to the source code,
publisher attribution, and how the app handles audio.

Headlines refreshes on demand and keeps one local audio file per source.
Each queue row shows the edition’s age and its date and time in the device’s
local time zone.
It uses HTTPS directly and needs no API key, server, or account.
