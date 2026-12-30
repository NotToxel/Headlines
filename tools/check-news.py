"""Report publisher metadata or find candidate news podcasts. Never download recordings."""
import argparse
from concurrent.futures import ThreadPoolExecutor
import json
from pathlib import Path
import re
import sys
from urllib.parse import urlencode, urlsplit
from urllib.request import Request, urlopen
import xml.etree.ElementTree as ET


def read(url, limit):
    if urlsplit(url).scheme != "https":
        raise ValueError("HTTPS required")
    with urlopen(Request(url, headers={"User-Agent": "Headlines/0.44 source check"}), timeout=12) as response:
        if urlsplit(response.url).scheme != "https" or response.headers.get_content_maintype() == "audio":
            raise ValueError("Expected HTTPS metadata")
        return response.read(limit)


def rss(data):
    # Inspect the leading playable item even when archives exceed the read limit.
    parser = ET.XMLPullParser(events=("end",))
    parser.feed(data)
    for _, item in parser.read_events():
        if item.tag.split("}")[-1] != "item":
            continue
        tags = {child.tag.split("}")[-1] for child in item if child.get("url", "").startswith("https://")}
        if "enclosure" in tags:
            labels = sorted(tags & {"transcript", "chapters"})
            return "RSS enclosure · " + (", ".join(labels) or "no text links")
        item.clear()
    return "No HTTPS enclosure in first 2 MiB"


def inspect(source):
    try:
        if source["format"] == "AUDIO":
            result = "Direct audio · skipped"
        else:
            data = read(source["url"], 2 * 1024 * 1024)
            if source["format"] == "PAGE":
                result = "Page link found" if re.search(source["pattern"], data.decode("utf-8", "replace")) else "Page link absent"
            else:
                result = rss(data)
    except (OSError, ValueError, ET.ParseError) as error:
        result = str(error)
    return source["title"] + " · " + result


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
    with ThreadPoolExecutor(max_workers=4) as workers:
        for line in workers.map(inspect, sources):
            print(line)


if __name__ == "__main__":
    main()
