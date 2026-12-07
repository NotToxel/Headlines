# Headlines for Android

Tap **Play latest** to refresh and play your selected sources in order.
BBC, Sky and Reuters are selected initially. Tap any queue row to jump there.
The player advances automatically and supports pause, resume, and seeking.
**Download all** updates the selected editions without starting playback.
If a refresh fails, Headlines uses the available saved copies. If a saved
file is incomplete, Headlines downloads it again when the connection allows.

## Choose news sources

Open **Choose sources** beside the queue to see publisher artwork and typical
durations. Add the shows you want, hold a row’s handle and drag it into order,
then tap **Done**. Changes apply to the next briefing. Search matches show
names and descriptions. Downloaded editions refine the estimated duration.

Use **Add feed** to enter a public HTTPS podcast RSS feed. For a direct,
downloadable bulletin, enter its HTTPS audio URL and enable **Direct audio
file**. The optional artwork field accepts an HTTPS image URL. RSS sources
can supply their own cover image. Continuous live stations need a different
playback mode.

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

Adjust speed from 0.75× to 2× in the player or in **Settings**. Volume
normalization is on by default. The player measures decoded audio and
adjusts its level towards a common target, with gain limits. Volume boost
uses the audio effects supported by the device.

**Trim audio** cuts a set number of seconds from the beginning or end.
**Skip long silences** shortens quiet gaps. **Skip possible ad breaks** is
experimental and off by default. It looks for bounded sections with an
abrupt change in level and sound, checks both sides, and skips likely
breaks during playback. Reuters uses a separate profile for a loud sponsor
transition followed by a return to the briefing. Coloured timeline marks
and time ranges show detections and actual skips. It can miss adverts or
skip editorial audio.
All analysis runs on the device and playback edits keep the original
downloads intact.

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
