# News sources and skip suggestions

[Find a short bulletin](user-guide.md#choose-news-sources) · [Review skip settings](playback.md#experimental-ad-detection) · [Check publisher links](#check-publisher-links)

## What the app can recognise

All 19 entries in the current [opening and closing patterns](../app/src/main/res/raw/briefing_edges.json) match the source-labelled examples in [the original template set](https://github.com/NotToxel/Headlines/blob/d5ce658/res/raw/briefing_edges.json) after removing the old `source` field. The numbers below count patterns. They do not measure accuracy or the number of independent broadcasts.

| Programme | Intro | Outro | Starting recommendation |
| --- | ---: | ---: | --- |
| BBC News headlines | 4 | 4 | Keep ad checks off unless you hear inserts. Preview the first and last words before enabling each skip. |
| Sky News UK | 1 | 1 | Keep ad checks off by default. Check several editions because the template set is small. |
| Reuters World News | 5 | 4 | Keep sponsor checks on and preview breaks and both edges. The same programme can carry different inserts. |
| Other 42 bundled sources | 0 | 0 | Leave automatic skips off until repeated local observations and listening checks support them. |

The [Reuters comparison](scan-benchmark.md) found zero, three and three candidate ranges in three downloads of one bulletin. That is evidence for variable inserts, insufficient to recommend automatic skipping across programmes. BBC and Sky defaults are preferences. They make no claim that future broadcasts will be ad-free. Shared audio patterns can match other sources.

**In the app**, open a source from its artwork. Look at Playback suggestions, then preview each detected range on the player. Check that the start of the first story and the final sentence remain intact. Aim to sample different days and presenters. Report false cuts using the edition date and timestamps. A source with no detected sections might still contain ads or a sign-off.

## Finding short news

Try **Sources → Section → 5 min or less**. The catalogue initially lists ten potential short bulletins and briefings including BBC, Sky, LBC, DW, NPR, CBC, SBS and ABC News Top Stories. Estimated duration adapts with downloads. The live radio menu includes an external Radio 1 link and Newsbeat page. These are separate from downloaded news.

## Check publisher links

For a local check on a network with publisher access, use Python 3 from the project root.

```sh
python tools/check-news.py
python tools/check-news.py --find "The Times News Briefing"
```

The first command produces a dated Markdown table for maintainers. It inspects
bundled RSS metadata only, skips the page and direct audio source, and never
reads a phone’s custom feeds. The manual [Check publisher links workflow](../.github/workflows/publisher-links.yml) writes this same table to its run summary. It requires
read access only and does not build an APK or update the release.

Each result refers to the latest playable RSS item using the app’s publication
ordering. **Yes** means the item advertised a supported HTTPS transcript
(WebVTT, SubRip or plain text) or Podcast Index JSON chapters. **No** means
the checked item lacked that link. **?** means the feed could not be checked,
including incomplete feeds or responses over 8 MiB. The report does not
test the linked files themselves.

The second command sends the named searches to Apple’s UK podcast directory
and omits exact feed URLs already in the catalogue. Review candidates with
the broadcaster before adding them.

## Update audio patterns

Use labelled local inputs and review generated features before committing them. [Ad pattern training](../tools/train_ad_patterns.py) requires FFmpeg. [Intro and outro training](../tools/train_briefing_edges.py) also needs FFprobe and NumPy. Keep recordings and training manifests out of Git.
