package uk.headlines.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.LocalDateTime
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ReadingOptionsTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun filenamesSortByLocalTime() {
        val time = LocalDateTime.of(2026, 4, 5, 9, 7, 3)
        assertEquals("Headlines-2026-04-05-090703.json", backupName(time))
        assertTrue(backupName(time) < backupName(time.plusSeconds(1)))
    }

    @Test fun artworkUsesSpaceLeftAfterText() {
        assertEquals(430, playerCoverSize(780, 500, 320, 10))
        assertEquals(230, playerCoverSize(780, 500, 520, 10))
        assertEquals(80, playerCoverSize(240, 400, 300, 10))
        assertEquals(360, playerCoverSize(1100, 360, 280, 10))
        assertEquals(480, playerCoverSize(1300, 940, 320, 10))
    }

    @Test fun publisherLinksAreIndependent() {
        assertEquals(Coverage.Both, coverage("text", "chapter"))
        assertEquals(Coverage.Chapters, coverage("", "chapter"))
        assertEquals(Coverage.Transcript, coverage("text", ""))
        assertEquals(Coverage.Neither, coverage("", ""))
    }

    @Test fun phraseBreakRetainsAllWordsAndTiming() {
        val text = "Heavy rain is expected, so trains will run more slowly this evening"
        val words = text.split(" ").mapIndexed { i, token -> Word(300L * i, token) }
        val rows = captions(Cue(0, text, 5000, words))
        assertEquals("Heavy rain is expected,", rows.first().text)
        assertEquals(words, rows.flatMap { it.words })
        assertEquals(words[4].start, rows[1].start)
        assertEquals(listOf(8, 3), captions(Cue(0, "a ".repeat(11), 3000)).map { it.text.split(" ").size })
    }

    @Test fun avoidIntroductionsAndPartialNumericMatches() {
        val chapter = Chapter(0, "Update", "Welcome back to the evening bulletin. Services resumed after 23 days.")
        assertEquals("Services resumed after 23 days.", chapter.extractive().summary)
        assertNull(parseSummary("Services resumed\nServices resumed after 3 days.", chapter))
        assertNull(parseSummary("Services resumed\nServices resumed after 23% of repairs.", chapter))
    }

    @Test fun unpunctuatedGreetingDoesNotHideTheStory() {
        val body = "Welcome back to the latest bulletin " + "rail traffic resumes after flooding ".repeat(8)
        val result = Chapter(0, "Rail", body).extractive()
        assertTrue(result.summary.contains("rail traffic"))
    }

    @Test fun invalidPackLeavesNoDataOrPartialFiles() {
        val target = File(folder.root, "model")
        for (name in listOf("../escaped", "tokens.txt", "unknown")) {
            val data = ByteArrayOutputStream()
            ZipOutputStream(data).use { it.putNextEntry(ZipEntry(name)); it.write(ByteArray(5048)) }
            assertTrue(runCatching { unpackSpeech(data.toByteArray().inputStream(), target) {} }.isFailure)
            assertTrue(folder.root.listFiles()!!.isEmpty())
        }
    }

    @Test fun verifyReleasePackWhenProvided() {
        val path = System.getenv("HEADLINES_TEST_PACK") ?: return
        val target = File(folder.root, "model")
        var last = 0
        File(path).inputStream().use { input ->
            unpackSpeech(input, target) { assertTrue(it >= last); last = it }
        }
        assertEquals(99, last)
        assertEquals(4, target.listFiles()!!.size)
        assertEquals(70350183L, target.listFiles()!!.sumOf { it.length() })
    }
}
