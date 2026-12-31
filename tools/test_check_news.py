import runpy
import unittest
from pathlib import Path

rss = runpy.run_path(str(Path(__file__).with_name("check-news.py")))["rss"]


def item(day, tags):
    date = f"<pubDate>Wed, {day} Jan 2025 15:00:00 +0100</pubDate>" if day else ""
    return f'<item>{date}<enclosure type="audio/mpeg" url="https://example.org/audio"/>{tags}</item>'


def feed(items):
    return rss(f'<rss xmlns:p="urn:podcast"><channel>{items}</channel></rss>'.encode())


class FeedTest(unittest.TestCase):
    transcript = '<p:transcript type="text/vtt; charset=utf-8" url="https://example.org/t"/>'
    chapters = '<p:chapters type="application/json+chapters" url="https://example.org/c"/>'

    def test_newest_playable_only(self):
        self.assertEqual(("Checked", "Yes", "No", "2025-01-08 14:00"),
                         feed(item(1, self.chapters) + item(8, self.transcript) + item(1, "")))

    def test_undated_leading_item_retains_publisher_order(self):
        self.assertEqual(("Checked", "Yes", "Yes", "Undated"),
                         feed(item(None, self.chapters + self.transcript) + item(8, "")))

    def test_unsupported_is_distinct_from_failed(self):
        tags = self.chapters.replace("https:", "http:") + self.transcript.replace("text/vtt", "text/html")
        self.assertEqual(("No", "No"), feed(item(1, tags))[1:3])
        self.assertEqual(("?", "?"), feed("<item/>")[1:3])


if __name__ == "__main__":
    unittest.main()
