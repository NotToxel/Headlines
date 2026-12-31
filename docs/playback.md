# Playback settings

[User guide](user-guide.md) · [Volume](#sound-and-volume) · [Per-source settings](#per-source-settings) · [Playback edits](#playback-edits) · [Ad detection](#experimental-ad-detection)

## Playback

Open **Settings → Playback** to set the defaults for your briefing.

Enable **Play on open** to start the latest briefing when opening Headlines
from its launcher icon. **Forward button** changes the default five-second
jump. Choose **Off** to remove Forward from the player and Android media controls. **Skip-back button** adds a backward jump when you choose a duration.
Android media controls use the same intervals.

Choose a **Default playback speed** from 0.75× to 2× in **Settings → Playback**.
Tap the speed button in the player to change it for the current bulletin.
The speed is remembered for this source. Choose **Use default** to clear
the override. The mini-player shows progress and has pause, resume and next controls. Drag across its title to seek.

**Settings → Playback → Rewind after a pause** is off by default. Enable
it to replay three seconds after at least 30 seconds away, or seven
seconds after five minutes. It also applies when resuming a saved
position. Seeking while paused overrides the rewind. Known skipped
ranges limit how far back the player goes.

Enable **Settings → Playback → End of briefing chime** for a short tone after the final edition. It starts off. Stopping, previewing a section or playing a pinned copy does not trigger it.

Turn off **Tap artwork to open source details** to disable the logo shortcut.

## Sound and volume

Volume normalization is on by default. The player measures decoded audio and
adjusts its level towards a common target, with gain limits. Volume boost
uses the audio effects supported by the device.

Under **Settings → Sound and volume**, **Headlines volume** adjusts only the app’s
audio. Leave it at 100% for full output. To start each briefing at a specific
phone volume, turn on **Set media volume at start** and choose a percentage.
Android rounds to a volume step on the current output, including headphones.
This option is off by default and affects other media apps. Enable **Restore
volume after playback** to return to the previous level when the briefing
finishes or you stop it. Pausing and changing bulletins keep the current level.
If you change media volume yourself, Headlines leaves it alone, even if you
return to the preset. Without restoration, the new level stays in effect.

### Headphones and cars

For separate starting levels, turn on **Different volumes by output**. Set
**Phone speaker**, **Bluetooth headphones** and **Car**. Connect the car via
Bluetooth or USB, select it as the media output, then tap **Use … as my car**.
Headlines remembers one car by connection type and device name, so give it
a distinct name. Use **Forget car** to remove the assignment. All other
Bluetooth devices use the headphones level. Unassigned wired outputs use
the default media volume. Headlines applies the matching preset at the start
of a briefing and when audio moves to another output. If you switch while
paused, the new preset applies on resume. Changing bulletins on the same
output keeps your manual adjustments. At the end, volume restoration applies
only to the active output. Headlines cannot change disconnected devices.

## Per-source settings

Open **Settings → Per-source settings** to search by source or publisher.
Only sources in your current selection, saved named briefings or scheduled
routines appear. Each source
appears once, with the current queue first. Removing a source from all
briefings hides its settings and preserves them for when you add it again. **Customized only** shows sources with
overrides. You can also open **Source settings** directly from source details.

Both the global menu and the source menu group preferences into four pages.

- **Playback** sets speed and forward and back intervals.
- **Sound and volume** sets Headlines volume and normalization.
- **Playback edits** controls silence, intro and outro skipping and manual
  start and end trims. A source can override just one end.
- **Ad detection · Experimental** controls ad and repeated-audio skipping
  separately, plus the lead and tail adjustments.

For switches, tap **Default**, **On** or **Off** directly. **Default** follows
future global changes. Other customized values show a **Use global** button with the value it will restore. An explicit
Off or zero remains in effect even if you change the global default. Use
**Reset all overrides** on the source page to restore inheritance for that
source without changing downloads, listening history or other sources.
Device media volume, routing, launch behavior and schedules stay global.
Backups include per-source speeds. Other playback overrides stay on the phone.

## Playback edits

**Skip detected intros** and **Skip detected outros** are independent,
opt-in settings. The detector looks for recognisable openings and sign-offs
in the audio. In **Manual trim**, enter the seconds to skip at the start and end (0–300)
and tap **Save**. **Reset** sets both values to zero before saving.

**Skip long silences** shortens quiet gaps.

## Experimental ad detection

Automatic ad skipping is off by default. Listen to a few editions before enabling it. A repeated passage can be part of the story.

- **Skip possible ad breaks** controls automatic ad skips. Adjust the start and end margins separately from zero to five seconds. Each defaults to one second.
- **Skip repeated-audio guesses** is a separate opt-in for repeated passages. Enabling the first switch leaves this one off.

Open **Settings → Per-source settings**, choose a source and set
**Check for ads**. BBC News headlines and Sky News UK default to off.
Each source remembers your choice for future downloads and playback.
Turning off detection skips ad matching and guesses, including repeated
audio. Intro, outro, volume and silence checks still run. Turning detection
on leaves the automatic skip switches under your control.

### Preview and undo

On **Now playing → Player**, tap the detected sections card. The timeline shows detections with automatic skipping
off, too. The detected-section summary counts matched ads and possible ads
separately and shows how many sections were skipped. Open it to check
which ranges have auto-skip enabled, or tap **Preview** to hear a section.
A repeated-audio guess needs its own switch even if ad skipping is on.
When the section ends or you tap **Stop & return**, the player returns to where
you were and restores your previous playing or paused state.

Tap **Undo skip** to replay a skipped section and keep it playable on
that download. A possible break can also be skipped manually while the playhead is inside its range.

**Stop & return** is also available from the widget during a preview.

All analysis runs on the device and playback edits keep the original
downloads intact. The time in brackets under the timeline shows progress and
duration with enabled edits applied. It updates as detection finishes.

### Playback suggestions

Open a source’s details to see **Playback suggestions**. Intro and outro
bars count detections in up to ten recently analysed editions. A review
suggestion appears after at least three editions when the detector finds
the same type of boundary in at least three quarters of them. Preview the
cuts in the player before enabling a skip.

Ad counts are editions with at least one pattern match or with only
unconfirmed guesses. Editions scanned with ad detection off do not count
toward the ad sample. A rescan replaces that edition’s result. Removing
the saved download clears the source’s observations. Existing cached
analyses can be added using **Library → Downloads → Rescan**. These
suggestions never enable automatic skipping.

See [source checks](source-checks.md) for the pattern inventory and testing notes.
