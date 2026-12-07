# Headlines for Android

Tap **Play latest** to refresh and play your selected sources in order.
BBC, Sky and Reuters are selected initially. Tap any queue row to jump there.
The player advances automatically. The transport icons restart or go to
the previous source, play or pause, jump forward, and go to the next source.
Use the timeline to seek to a specific position.
Queue entries show publisher artwork and edition times.
**Download all** updates the selected editions without starting playback.
If a refresh fails, Headlines uses the available saved copies. If a saved
file is incomplete, Headlines downloads it again when the connection allows.

## Choose news sources

Open **Choose sources** beside the queue. In **Browse**, search by name, region,
or news type. Filter by country, area, or section, including World, Hourly,
Daily, Regional, Bulletins, Briefings, Roundups, and Extended briefings.
Live news has an empty state until live playback is supported.

Sort by name, newest saved edition, shortest runtime, news type, or region.
Newest saved edition uses timestamps already on the device. Downloaded
editions refine the estimated duration. Open **My briefing** to drag selected
sources into playback order, then tap **Done**. Browse sorting has no effect
on playback order.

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

## Player settings

Enable **Play on open** to start the latest briefing when opening Headlines
from its launcher icon. **Forward button** changes the default five-second
jump. **Skip-back button** adds a backward jump when you choose a duration.
Android media controls use the same intervals.

Adjust speed from 0.75× to 2× in the player or in **Settings**. Volume
normalization is on by default. The player measures decoded audio and
adjusts its level towards a common target, with gain limits. Volume boost
uses the audio effects supported by the device.

**Skip detected intros** and **Skip detected outros** are independent,
opt-in settings. The detector looks for recognisable openings and sign-offs
in BBC News, Sky News UK, and Reuters World News. Unmatched audio stays
playable. **Manual trim** cuts a set number of seconds from either end.
**Skip long silences** shortens quiet gaps. **Skip possible ad breaks** is
off by default. Headlines can recognise a known creative from two early
audio patterns and check a later section when the early match is uncertain.
It ships with patterns learned from Reuters downloads. Adjust how early
a skip starts and how late it resumes independently, from zero to five
seconds. Both sides start at one second.
The separate acoustic detector looks for changes in sound and for long
repeated passages. Repeated audio without a pattern match is suggested
for review. Acoustic detection is experimental.

Tap **Undo skip** to replay a skipped section and keep it playable on
that download. A possible break can also be skipped manually while the
playhead is inside its range. Use `tools/train_ad_patterns.py` with FFmpeg
to regenerate patterns from labelled local audio. The app ships only the
learned features and relative offsets.
All analysis runs on the device and playback edits keep the original
downloads intact. The time in brackets under the timeline shows progress and
duration with enabled edits applied. It updates as detection finishes.
Use `tools/train_briefing_edges.py` with FFmpeg, FFprobe, NumPy, and a
labelled local manifest to regenerate the intro and outro templates.

**Settings → About Headlines** shows the version,
publisher attribution, and how the app handles audio.

Headlines refreshes on demand and keeps one local audio file per source.
Each queue row shows the edition’s age and its date and time in the device’s
local time zone.
It uses HTTPS directly and needs no API key, server, or account.
The bundled source catalogue lives in `res/raw/sources.json`. Keep each
source ID stable to preserve its saved selection and downloaded audio.
The catalogue supports `RSS` audio enclosures, direct `AUDIO` files, and
`PAGE` adapters with a capture pattern for a public download link. The
BBC five-minute bulletin uses a page adapter. New catalogue entries are
optional unless marked as enabled for fresh installs.

The included feeds are maintained independently of the source lists in
Google Home and 1 Radio News. A provider can be added once a public,
playable endpoint is known.

## Develop in Android Studio

Open the repository folder in Android Studio and sync the Gradle project.
Install Android SDK Platform 37.0 and Build Tools 37.0.0 through SDK Manager.
Select a device in the toolbar and run the Headlines debug configuration.
The app supports Android 8.0 and later and targets Android 17.

## Build on Windows

Run `.\gradlew.bat assembleDebug` from the project root.
