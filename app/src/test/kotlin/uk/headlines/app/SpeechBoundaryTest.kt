package uk.headlines.app

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.ByteBuffer
import java.nio.ByteOrder

class SpeechBoundaryTest {
    @get:Rule val folder = TemporaryFolder()

    private fun audio(quiet: IntRange): ByteArray {
        val bytes = ByteBuffer.allocate(32 * 2000).order(ByteOrder.LITTLE_ENDIAN)
        repeat(32000) { i -> bytes.putShort(if (i / 16 in quiet) 0 else 9000) }
        return bytes.array()
    }

    @Test fun choosesQuietBreakWithoutLosingOrDuplicatingSamples() {
        val original = audio(1400..1550)
        val file = folder.newFile()
        file.writeBytes(original)
        val carry = takeCarry(file)
        assertTrue(file.length() / 32 in 1450L..1510L)
        assertArrayEquals(original, file.readBytes() + carry)
    }

    @Test fun leavesSteadySoundAndAlreadySilentEndAlone() {
        assertEquals(0, carryMillis(audio(0..0)))
        assertEquals(0, carryMillis(audio(1700..1999)))
        assertEquals(0, carryMillis(audio(0..1999)))
        assertEquals(0, carryMillis(byteArrayOf()))
    }

    @Test fun firstCaptionBatchIsShortEvenOnLongRecordings() {
        assertEquals(listOf(0), recognitionWindows(13000, emptyList()))
        assertEquals(8100, recognitionWindows(100000, listOf(8100, 32000))[1])
        for (duration in 16000..7200000 step 72271) {
            val cuts = recognitionWindows(duration, emptyList()) + duration
            assertEquals(8000, cuts[1])
            assertTrue(cuts.zipWithNext().all { (a, b) -> b - a in 6000..16000 })
        }
    }

    @Test fun longEnglishRecordingKeepsShortWindowsEvenWithIrregularPauses() {
        val cuts = recognitionWindows(90250, listOf(8900, 21300, 34500, 59000, 75800)) + 90250
        assertEquals(listOf(0, 8900, 21300, 34500), cuts.take(4))
        assertTrue(cuts.zipWithNext().all { (a, b) -> b - a in 6000..16000 })
        assertEquals(listOf(0, 8000, 32000), recognitionWindows(48000, emptyList(), false))
    }

    @Test fun userLeadOnlyAffectsPlayback() {
        assertEquals(700, followTime(700, 5000, true, 1f, 0))
        assertEquals(700, followTime(700, 5000, false, 1f, 600))
        assertEquals(1600, followTime(700, 5000, true, 1.5f, 600))
    }

    @Test fun skipsGreetingToQuoteCentralTopicVerbatim() {
        val body = "welcome ".repeat(28) + "train service train delays rail service rail station ".repeat(4)
        val result = Chapter(0, "Travel", body.trim()).extractive()
        assertTrue(result.summary.contains("rail station"))
        assertTrue(body.contains(result.summary.trim('…')))
        assertFalse(result.ai)
    }
}
