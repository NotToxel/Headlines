# Audio scan performance

**15 December 2026** · API 36 emulator · Four cores

Two workers scanned each recording in about 10–11 seconds. The results matched the original scanner. These timings measure decoding and analysis speed. [Ad detection accuracy](source-checks.md) requires separate listening checks.

## Results

These are three downloads of the same Reuters World News bulletin with
different inserts. Each row compares one original scan with the median
of repeated two-worker scans on a four-core API 36 Android emulator.

| Audio length | Detected ranges | Original | Two workers | Observed range | Runs |
| --- | ---: | ---: | ---: | ---: | ---: |
| 10:46 | 0 | 57.716 s | 9.830 s | 8.994–10.665 s | 2 |
| 11:32 | 3 | 62.172 s | 10.192 s | 9.105–11.451 s | 4 |
| 12:02 | 3 | 65.466 s | 11.092 s | 10.666–11.517 s | 2 |

The first 11:32 comparison took 15.748 s with one worker batching
up to 15 frames per codec input, 9.801 s with two and 10.635 s with
three. Batching accounted for most of the gain. Two workers saved another
38% in that trial and kept the decoded buffers under 9 MiB combined.

## Comparison method

Run a local Android harness on each private recording with the same
templates and duration. Time `AudioProfile.read` directly, bypassing the
profile cache. Include SHA-256 over the ordered PCM bytes at the input
to `Meter.add` in both paths, using a duplicate buffer before consuming it.
Hold `ParallelMp3.SLOT` to force the original path for a control run.
Compare the digest, gain, quiet ranges, intro and outro, and all detected
range boundaries and flags. They matched for every comparison above.

## Limits and app timings

The recordings are contiguous 44.1 kHz, 160 kbps stereo MPEG-1 Layer III.
The fast path requires at least two cores, two minutes of audio and a file
of at most 64 MiB. Only one scan can use the two workers at a time.
Other scans can still use the original decoder. Timings exclude downloads
and UI work. Emulator load varies, and physical phone timings remain
unmeasured. Matching the original scanner does not establish whether every
detected range was an ad or every ad was found.

In the installed debug app, a separate 10:45 saved edition finished
about 13 seconds after tapping Rescan and immediately going Home.
Another run took about 41 seconds with the app returning to the
foreground partway through. Both reported the same intro, outro and
zero possible breaks. A system graphics crash affected an earlier
attempt, excluded from these app timings.
