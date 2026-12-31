# Changelog

## 0.48.2 — 2026-12-31

- Refresh the README and organise the user guide around everyday listening tasks.
- Separate playback settings from setup and simplify contributor and maintenance guides.

## 0.48.1 — 2026-12-31

- Simplify the README and keep the latest working APK one tap away.
- Open the user guide from About and expand privacy or licence details as needed.

## 0.48.0 — 2026-12-31

- Filter saved history by completion state, see progress and play dates, and resume or replay directly from each card.
- Open listening statistics from Library or History. Compare seven days, thirty days and lifetime totals, inspect individual days and see time by source.
- Keep daily totals on device from the first play after updating. Older listening remains in lifetime totals.

## 0.47.0 — 2026-12-31

- Filter and sort sources by frequency, with separate daily and weekday choices. Reverse all seven sort orders and keep missing information last.
- Give filters and long choices full-width rows, wrap selected filters and keep the match count available in the filter dialog.
- Remove the on-device catalogue scan. Keep text availability labels on saved editions and add a manual maintainer report for bundled RSS feeds.

## 0.46.0 — 2026-12-30

- Start with an empty Home on a new installation. Opt into the starter trio, or clear Home under **Sources → My briefing → Start fresh**. Existing selections stay on the device.
- Choose **Play next** on a later bulletin during playback. Undo the last removal from the active queue before another edit or track change.
- Switch between publisher chapters in the player after opening Chapters. Bulletin transport buttons keep their normal function.
- Opt into a short rewind after pauses and interruptions. Manual seeks while paused take priority.

## 0.45.0 — 2026-12-30

- Tap the date below the Now playing title to see available publication, audio update, download and check times. Recent dates show relative time for 24 hours.
- Keep the scan ring visible during preparation, checks without a percentage and early section matches. Show a separate status for pinned audio.

## 0.44.0 — 2026-12-30

- Reuse a private debug key across computers and verify the configured signing certificate before a main APK upload.
- Revalidate recently parsed RSS feeds and avoid copying identical audio when servers return a matching strong ETag and size.
- Calculate Home download sizes off the UI thread when the card is visible.
- Show recent ad, intro and outro observations in source details. Add a short-news filter and links to broadcaster pages in Live radio.

## 0.43.0 — 2026-12-30

- Start the first bulletin while later downloads finish when queue order and resume history allow. Reuse successful checks for 30 seconds and offer **Play saved** on Home.
- Start playback while volume and silence analysis runs. Limit the wait for opening edits to 300 ms.
- Remember ad checks by source. BBC News headlines and Sky News UK default to off. Other audio checks still run.
- Keep the section card in place after an empty scan. Show actions for missing publisher text and let listeners tap artwork to open source details.

## 0.42.0 — 2026-12-30

- Enter custom time budgets up to 180 minutes. Use a two-column player in wide layouts, hide empty scan results and stop after the current bulletin from the timer menu.
- See listening time and your most played source in History. Launch named briefings from Android Auto or by voice.
- Save direct HTTPS radio streams on Home. Radio runs separately from downloaded briefings.
- Show publisher notes, text availability for saved editions, similar passages and an estimated transcription time. Limit temporary speech files, retry sparse English results and detect pauses between timed words.
- Opt into late edition checks for each scheduled download. See the next run and outstanding sources. Cancel network requests when Android stops a job.
- Validate more backup fields before restore, improve widget labels and use HTTP modification dates when ETags are unavailable.

## 0.41.0 — 2026-12-30

- Choose a saved briefing independently for each idle widget. Compact widgets use icon controls when labels would crowd the buttons.
- Play a saved briefing once from Home without changing the regular order or schedules. Review its estimated listening time, source order and whether it matches Home.

## 0.40.1 — 2026-12-30

- Include the app version in local debug APKs, Actions downloads and the main release. Keep the original download URL working for bookmarks.

## 0.40.0 — 2026-12-30

- Download or remove the verified English Zipformer model separately. Android speech and publisher text work without the pack.
- Check the latest RSS editions for supported publisher text and chapter links in Sources.
- Size artwork from available player space and place detected sections just above the timeline.
- Keep short phrases together in captions, skip common greetings in local highlights and reject summaries with unsupported figures.
- Date backup filenames and store the creation time in the JSON.

## 0.39.0 — 2026-12-30

- Find pinned audio with missing or damaged details in Library. Restore the pin, save a copy, or confirm deletion of an individual file.

## 0.38.2 — 2026-12-30

- Download the latest verified main APK directly from the README or GitHub Releases.

## 0.38.1 — 2026-12-30

- Download a single universal Headlines.apk from GitHub Actions after each push or manual build.

## 0.38.0 — 2026-12-30

- Start with a shorter recognition batch and prefer quiet cuts in the recording. Carry all remaining samples into the next batch.
- Adjust the caption lead in Transcript options. Scroll the active caption into view with context above it.
- Regenerate a cached local transcript on demand and keep the previous complete copy if the replacement has gaps.
- Rank excerpts across unpunctuated passages. Keep Library scroll positions and refresh lists in place.

## 0.37.0 — 2026-12-29

- Add an optional end-of-briefing chime and improve capitalization of English speech results.
- Bundle an offline English Zipformer model with word timing and retain Android speech as an option. Keep completed batches for retries, handle standard and segmented results, and support recordings up to two hours.
- Rank original sentences for local highlights when Gemini Nano is unavailable. Follow playback with a small speed-adjusted lead.
- Switch Home, Sources and Library in the same activity. Keep the timeline and controls below the scrolling player.
- Mark source overrides and show the value restored by Use global.

## 0.36.0 — 2026-12-29

- Center Settings icons and wrap labels at larger text sizes. Choose Default, On or Off directly for individual sources.
- Hide Time budget from Home in Playback settings. Expand saved briefings to review source order before switching.
- Edit schedules in a wider dialog with a separate clock picker and scrollable options.
- Give Downloads, Pinned and History their own Library tabs. Move bulk removal under Manage.
- Show a recovery action for empty source, filter, settings and transcript searches.

## 0.35.0 — 2026-12-29

- Stream short captions as audio is decoded. Follow individual timed words when supplied and label estimates.
- Separate publisher chapters from suggestions based on transcript breaks. Add optional local headlines and summaries.
- Continue processing away from the player. Automatic generation requires opt-in and an explicit reading tab tap.
- Enlarge player artwork and move download progress outside the briefing card. Build 52.

## 0.34.0 — 2026-12-29

- Separate Home and Now playing. Expand the mini-player from any screen and return without stopping playback.
- Search transcripts, follow timed passages and jump between chapters with playback controls in reach. Show chapter titles and timeline markers after opening Chapters.
- Reorder the idle briefing or edit upcoming items for one listening session. Add Library access to downloads, pins and listening history for saved editions. Build 51.

## 0.33.0 — 2026-12-29

- Show approximate chapters immediately when publisher chapters are missing. Use caption gaps and pauses to choose seek points.
- Generate a timed transcript with section progress on supported Android 13+ devices. Cache complete results for reuse.
- Add optional on-device Gemini Nano summaries as chapter titles with local excerpt and numbered fallbacks. Build 50.

## 0.32.3 — 2026-12-29

- Use bundled full-colour square covers for BBC News headlines and Sky News UK, including offline and pinned playback. Build 49.

## 0.32.2 — 2026-12-29

- Show source settings only for sources in the current selection, a saved named briefing or a scheduled routine. Keep overrides when a source leaves all briefings. Build 48.

## 0.32.1 — 2026-12-29

- Keep the settings background, toolbar and mini-player visible while pages slide and fade. Use a dark window theme in night mode when opening Downloads and other activities. Build 47.

## 0.32.0 — 2026-12-29

- Organize settings by playback, sound, edits and experimental ad controls. Customize 14 settings per source from the searchable directory or source details. Preserve existing speed choices and allow individual and full resets. Build 46.

## 0.31.0 — 2026-12-29

- Show a dedicated source preview player with loading, buffering, elapsed time and stop controls. Show section progress and the return point in the player and section sheet. Preserve the original checkpoint when leaving a preview.
- Update player and widget artwork, status labels, grouped controls and dynamic colours. The widget timeline follows section previews and its return button restores the briefing. Build 45.

## 0.30.0 — 2026-12-29

- Keep My briefings and Time budget at the top of the player. Add a dedicated backup screen and animate navigation to backups and scheduled downloads.
- Show Chapters and Transcript for every active recording. Generate approximate sections locally and offer experimental on-device file recognition on compatible Android 13+ devices. Build 44.

## 0.29.0 — 2026-12-29

- Require audible comparison audio on both sides of acoustic break guesses. Rebuild cached analyses on demand. Experimental skipping remains opt-in. Build 43.

## 0.28.0 — 2026-12-29

- Back up and restore ordered selections, named briefings, download routines and speeds through the system picker. Build 42.

## 0.27.0 — 2026-12-29

- Sample sources for 20 seconds and read publisher chapters and transcripts for supported RSS editions. Build 41.

## 0.26.0 — 2026-12-29

- Save named selections, play whole unheard editions by time and browse the phone queue from Android Auto. Build 40.

## 0.25.0 — 2026-12-29

- Pin, play and remove separate offline copies in Downloads. Show usage against a 256 MiB limit. Build 39.

## 0.24.0 — 2026-12-28

- Rank source searches by title and publisher, add quick filters and live match counts, and show duration and schedule while browsing. Confirm unsaved briefing changes on exit. Android build code advances to 38.

## 0.23.3 — 2026-12-28

- Group queue titles with durations and show the edition age alongside playback status. Hide duplicate size estimates and flag incomplete totals. Android build code advances to 37.

## 0.23.2 — 2026-12-23

- Keep small source covers on the device across restarts, even when Android clears the temporary artwork cache. Android build code advances to 36.

## 0.23.1 — 2026-12-23

- Reduce artwork work during fast scrolling by skipping queued downloads for rows that leave the screen and decoding smaller previews. Android build code advances to 35.

## 0.23.0 — 2026-12-23

- Tap an upcoming widget row to play that bulletin in the background. Smaller widgets simplify the controls, and larger ones use the player’s skip intervals and button styles. Android build code advances to 34.

## 0.22.0 — 2026-12-23

- Match the home screen widget to the player’s Material colours, typography and rounded controls. Taller widgets preview up to three upcoming bulletins before and during playback. Android build code advances to 33.

## 0.21.0 — 2026-12-23

- Check for updated recordings even when publishers reuse download links and look for newer dated audio further down RSS feeds.
- Play latest resumes unfinished recordings after a stop or restart. Changed recordings start fresh. Android build code advances to 32.

## 0.20.0 — 2026-12-19

- Resize the home screen player to see artwork, queue position and progress, jump ten seconds in either direction or open the full player.
- Set media volumes for the phone speaker, Bluetooth headphones and a designated Bluetooth or USB car stereo. Automatically switch levels when playback moves between outputs.
- Adjust Headlines volume independently and optionally set Android media volume when a briefing starts. Optionally restore the previous level afterwards unless you changed it during playback. Android build code advances to 31.

## 0.19.5 — 2026-12-15

- Speed up full scans of compatible MP3s by batching frames and decoding two parts of the same recording at once. Check joins and fall back to the original scanner if decoding differs at a boundary or returns the wrong sample count. Detection rules and saved profiles are unchanged. Android build code advances to 30.

## 0.19.4 — 2026-12-15

- Recheck the saved edition under the source lock before pinning, including when file size and timestamp match a replacement. Downloads controls remain pending. Android build code advances to 29.

## 0.19.3 — 2026-12-15

- Store listening identity, title and provider alongside internal pinned audio. Pin controls remain pending. Android build code advances to 28.

## 0.19.2 — 2026-12-15

- Reject a conflicting pin when refreshed audio has the same size and timestamp but different contents. Android build code advances to 27.

## 0.19.1 — 2026-12-15

- Add internal storage for pinned audio with a byte limit and explicit removal. Pin controls are still pending. Android build code advances to 26.

## 0.19.0 — 2026-12-15

- Play new only remembers multiple completed editions per source and keeps the previous completion on upgrade. Android build code advances to 25.

## 0.18.0 — 2026-12-15

- Flag possible inserted sponsor breaks early on supported MP3 feeds, including Reuters World News. Playback can begin while the full scan runs. Automatic skipping remains experimental and off by default.
- Continue manual downloads and rescans in the background and show early rescan findings.
- Resume the same saved edition when tapping an in-progress queue row. Keep Replay and Play latest as fresh starts and distinguish queue states with labels.
- Add Forward → Off and a seek bar with playback times in the mini player. Reserve space for finish times and open section details in a sheet. Android build code advances to 24.

## 0.17.0 — 2026-12-15

- Replay any saved edition from the queue, including the current track. Replay ignores saved progress and respects intro trim. Android build code advances to 23.

## 0.16.0 — 2026-12-14

- Resume a saved edition from its checkpoint in the queue. Play latest still starts fresh. Android build code advances to 22.

## 0.15.1 — 2026-12-14

- Test that a saved position can be restored only when the recording duration is known and exceeds the position. Android build code advances to 21.

## 0.15.0 — 2026-12-14

- Save playback progress for the current recording per source and clear it on completion. Play latest still starts fresh. Android build code advances to 20.

## 0.14.3 — 2026-12-14

- Clear the timer indicator when sleep expires during a pause. Add regression tests and fresh-chat handoff instructions. Android build code advances to 19.

## 0.14.2 — 2026-12-14

- Show the current source in the playback widget and restore launch controls on the first stale widget tap after process death. Android build code advances to 18.

## 0.14.1 — 2026-12-14

- Prepare reproducible Linux setup and offline Android checks for cloud development. Android build code advances to 17.

## 0.14.0 — 2026-12-14

- Offer Play new only and label the last completed edition of each source.
- Estimate briefing length and time left, remember speed per source and add a sleep timer.
- Show compact playback controls on secondary screens and update widget controls during playback. Android build code advances to 16.

## 0.13.0 — 2026-12-14

- Tap the version in About Headlines to copy the version, Android build number, build type and Git commit. Android build code advances to 15.

## 0.12.0 — 2026-12-14

- Review saved audio and scan results in Downloads. Rescan offline, remove an edition or clear all listed downloads after confirmation.
- Keep manual downloads running while navigating between screens.
- Add two verified audio patterns, support 15-second examples and check for repeated passages at the start of a recording. Show skip status separately from detections.
- Search longer filter lists in compact dialogs. Group Settings by task and edit both manual trims in seconds.
- Increase the Android build code to 14.

## 0.11.1 — 2026-12-13

- Keep local development notes, editor settings and the optional Windows helper out of the public source tree.
- Simplify contributor guidance and document debug signing with the Gradle wrapper. Android build code advances to 13.

## 0.11.0 — 2026-12-13

- Redesign About Headlines with selectable version and build details, privacy and playback notes, publisher attribution and a link to the source code.
- Publish the project under AGPL-3.0-only with updated screenshots, build instructions and contributor guidance.
- Advance the Android build code to 12, retaining the existing application ID.

## 0.10.0 (development build)

### Changed

- Adopt three-part Semantic Versioning with `0.10.0` as the first planned release name. Android build code advances to `11` for upgrading the earlier `0.10` build.
- Move the app to a standard Android Gradle module and centralise dependency versions.
- Move **Download latest** into the queue and show saved audio usage and estimated download size.

### Added

- Add GitHub Actions checks for lint, JVM tests, and debug APK assembly.
- Add scheduling regression tests, contribution guidance, and a release process.

### Fixed

- Use the active Android locale for routine times, weekday labels, and the routine source picker.
- Show and preview detected sections even when automatic skipping is off.
- Clear interrupted partial downloads when the app next starts.

## 0.10 (previous development build)

- Expanded the source catalogue and added independent intro and outro detection.
- Added custom-day briefing schedules, configurable skip intervals, and an About screen.
- Recorded Android 16 playback, scheduling, and audio verification.
