"""Report publisher metadata or find candidate news podcasts. Never download recordings."""
import argparse
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
from urllib.error import HTTPError
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import sys
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET


def read(url, limit):
    if urlsplit(url).scheme != "https":
        raise ValueError("HTTPS required")
    with urlopen(Request(url, headers={"User-Agent": "Headlines catalogue check"}), timeout=12) as response:
        if urlsplit(response.url).scheme != "https" or response.headers.get_content_maintype() == "audio":
            raise ValueError("Expected HTTPS metadata")
        return response.read(limit + 1)


def rss(data):
    """Use the same enclosure, publication ordering and supported link types as Bulletins."""
    latest = None
    for item in ET.fromstring(data).iter():
        if item.tag.split("}")[-1] != "item":
            continue
        audio = False
        published = None
        links = set()
        for child in item:
            tag = child.tag.split("}")[-1]
            url = child.get("url", "")
            mime = child.get("type", "")
            if tag == "enclosure" and mime.startswith("audio/") and url.startswith(("https://", "http://")):
                audio = True
            if tag == "pubDate":
                try:
                    date = parsedate_to_datetime((child.text or "").strip())
                    published = date.astimezone(timezone.utc) if date.tzinfo else None
                except (ValueError, TypeError, OverflowError):
                    published = None
            if not url.startswith("https://") or len(url) > 4096:
                continue
            mime = mime.partition(";")[0].strip().lower()
            if tag == "transcript" and mime in {"text/vtt", "application/x-subrip", "text/plain"}:
                links.add(tag)
            if tag == "chapters" and mime == "application/json+chapters":
                links.add(tag)
        if audio and (latest is None or (latest[0] and published and published > latest[0])):
            latest = published, links
    if latest is None:
        return "No playable item", "?", "?", "—"
    date, links = latest
    return ("Checked", "Yes" if "transcript" in links else "No",
            "Yes" if "chapters" in links else "No", date.strftime("%Y-%m-%d %H:%M") if date else "Undated")


def inspect(source):
    if source["format"] != "RSS":
        return "Non-RSS", "—", "—", "—"
    try:
        limit = 8 * 1024 * 1024
        data = read(source["url"], limit)
        if len(data) > limit:
            return "Feed over 8 MiB", "?", "?", "—"
        return rss(data)
    except HTTPError as error:
        status = f"HTTP {error.code}"
    except (OSError, ValueError, ET.ParseError, LookupError) as error:
        status = "Blocked (403)" if "403 Forbidden" in str(error) else type(error).__name__
    return status, "?", "?", "—"


def report(sources):
    print("# Publisher links · " + datetime.now(timezone.utc).strftime("%Y-%m-%d %H:%M UTC"))
    print()
    print("Latest audio edition per bundled feed. Yes means a supported HTTPS link was advertised. "
          "No means it was absent. ? means the edition could not be checked. No audio or linked documents were requested.")
    print()
    print("| Source | Transcript | Chapters | Published (UTC) | Status |")
    print("| --- | --- | --- | --- | --- |")
    with ThreadPoolExecutor(max_workers=4) as workers:
        results = list(workers.map(inspect, sources))
    for source, (status, transcript, chapters, published) in zip(sources, results):
        title = source["title"].replace("|", " / ")
        print(f"| {title} | {transcript} | {chapters} | {published} | {status} |")
    print()
    print(f"Checked {sum(row[0] == 'Checked' for row in results)} of "
          f"{sum(s['format'] == 'RSS' for s in sources)} RSS feeds.")


def discover(term, known):
    params = urlencode(dict(term=term, country="gb", media="podcast", entity="podcast", limit=6))
    results = json.loads(read("https://itunes.apple.com/search?" + params, 512 * 1024))
    for result in results["results"]:
        feed = result.get("feedUrl", "")
        if feed.startswith("https://") and feed not in known:
            print(result["collectionName"], result.get("artistName", ""), feed, sep=" | ")
            known.add(feed)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--find", nargs="+", help="search Apple’s UK podcast directory for new feeds")
    args = parser.parse_args()
    path = Path(__file__).resolve().parents[1] / "app/src/main/res/raw/sources.json"
    sources = json.loads(path.read_text(encoding="utf-8"))["sources"]
    if args.find:
        known = {source["url"] for source in sources}
        for term in args.find:
            try:
                discover(term, known)
            except (OSError, ValueError, KeyError) as error:
                print(term, error, file=sys.stderr)
        return
    report(sources)


if __name__ == "__main__":
    main()
