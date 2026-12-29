package uk.headlines.app

import java.net.URI
import java.net.HttpURLConnection
import org.json.JSONObject


internal object PublisherText {
    private const val MAX_BYTES = 512 * 1024
    private val timestamp = Regex("""(?:(\d{1,3}):)?(\d{2}):(\d{2})[.,](\d{3})""")

    private fun millis(token: String): Long? {
        val values = timestamp.matchEntire(token)?.groupValues ?: return null
        val minutes = values[2].toLong()
        val seconds = values[3].toLong()
        if (minutes > 59 || seconds > 59) return null
        return ((values[1].toLongOrNull() ?: 0) * 3600 + minutes * 60 + seconds) * 1000 + values[4].toLong()
    }

    private val inlineTime = Regex("<([0-9:.,]+)>")
    private val tag = Regex("<[^>]+>")

    private fun caption(start: Long, end: Long, raw: String): Cue {
        val markers = inlineTime.findAll(raw).toList()
        val text = raw.replace(tag, "").trim()
        if (markers.isEmpty()) return Cue(start, text, end)
        val parts = mutableListOf<Word>()
        var time = start
        var offset = 0
        for (marker in markers) {
            val token = raw.substring(offset, marker.range.first).replace(tag, "").trim()
            if (token.isNotEmpty()) parts.add(Word(time, token))
            time = millis(marker.groupValues[1]) ?: return Cue(start, text, end)
            offset = marker.range.last + 1
        }
        val last = raw.substring(offset).replace(tag, "").trim()
        if (last.isNotEmpty()) parts.add(Word(time, last))
        return Cue(start, text, end, timedWords(text, parts, start, end))
    }

    fun transcript(body: String): List<Cue> {
        val lines = body.lines()
        val cues = mutableListOf<Cue>()
        for ((i, line) in lines.withIndex()) {
            val times = line.split("-->", limit = 2)
            if (times.size != 2) continue
            val start = millis(times[0].trim()) ?: continue
            val end = millis(times[1].trim().substringBefore(' ')) ?: continue
            val text = lines.subList(i + 1, lines.size).asSequence().takeWhile { it.isNotBlank() && "-->" !in it }
                .joinToString(" ").trim()
            if (end > start && text.isNotEmpty()) cues.add(caption(start, end, text))
            if (cues.size == 5000) break
        }
        return cues.ifEmpty {
            lines.asSequence().filter(String::isNotBlank).take(5000).flatMap { it.chunked(2000) }
                .map { Cue(-1, it) }.toList()
        }
    }

    fun chapters(body: String): List<Cue> {
        val rows = JSONObject(body).getJSONArray("chapters")
        return (0 until minOf(1000, rows.length())).mapNotNull { i ->
            val row = rows.optJSONObject(i) ?: return@mapNotNull null
            val start = row.optDouble("startTime")
            val title = row.optString("title").trim()
            if (start in 0.0..86400.0 && title.isNotEmpty()) Cue((start * 1000).toLong(), title) else null
        }.sortedBy { it.start }
    }

    fun fetch(url: String): String {
        val uri = URI(url)
        require(uri.scheme == "https" && uri.host != null && uri.userInfo == null)
        val connection = uri.toURL().openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 5000
            connection.readTimeout = 8000
            connection.instanceFollowRedirects = false
            require(connection.responseCode == 200 && connection.contentLengthLong <= MAX_BYTES)
            val output = java.io.ByteArrayOutputStream()
            connection.inputStream.use { input ->
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    require(output.size() + count <= MAX_BYTES)
                    output.write(buffer, 0, count)
                }
            }
            return output.toString("UTF-8")
        } finally {
            connection.disconnect()
        }
    }
}
