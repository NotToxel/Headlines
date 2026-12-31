package uk.headlines.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal const val ACTIVITY_DAYS = 30

internal fun dailyTotals(encoded: String, today: Long): Map<Long, Long> = buildMap {
    encoded.split(',').forEach { pair ->
        val day = pair.substringBefore('=').toLongOrNull() ?: return@forEach
        val duration = pair.substringAfter('=', "").toLongOrNull() ?: return@forEach
        if (day in (today - ACTIVITY_DAYS + 1)..today && duration > 0) put(day, duration)
    }
}

// Split actual elapsed playback across local midnights, including 23- and 25-hour days.
internal fun addListeningTime(encoded: String, elapsed: Long, end: Long, zone: ZoneId): String {
    if (elapsed <= 0) return encoded
    val today = Instant.ofEpochMilli(end).atZone(zone).toLocalDate()
    val days = dailyTotals(encoded, today.toEpochDay()).toMutableMap()
    var remaining = elapsed
    var cursor = end
    var date = today
    while (remaining > 0 && date > today.minusDays(ACTIVITY_DAYS.toLong())) {
        val midnight = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val spent = minOf(remaining, (cursor - midnight).coerceAtLeast(0))
        val day = date.toEpochDay()
        if (spent > 0) days[day] = (days[day] ?: 0L) + spent
        remaining -= spent
        cursor = midnight
        date = date.minusDays(1)
    }
    return days.entries.joinToString(",") { (day, time) -> "$day=$time" }
}

internal data class SourceTime(val id: String, val total: Long, val finished: Int, val daily: Map<Long, Long>)
internal data class ListeningSummary(
    val ranked: List<Pair<String, Long>>, val finished: Int, val days: List<Pair<LocalDate, Long>>
) {
    val total = ranked.sumOf { it.second }
    val activeDays = days.count { it.second > 0 }
    val average = if (activeDays == 0) 0L else days.sumOf { it.second } / activeDays
}

internal fun listeningSummary(sources: List<SourceTime>, today: LocalDate, period: Int): ListeningSummary {
    val count = if (period == 0) ACTIVITY_DAYS else period
    val dates = List(count) { today.minusDays((count - it - 1).toLong()) }
    val days = dates.map { date -> date to sources.sumOf { it.daily[date.toEpochDay()] ?: 0L } }
    val ranked = sources.map { source ->
        source.id to if (period == 0) source.total else dates.sumOf { source.daily[it.toEpochDay()] ?: 0L }
    }.filter { it.second > 0 }.sortedByDescending { it.second }
    return ListeningSummary(ranked, sources.sumOf { it.finished }, days)
}

internal fun savedProgress(position: Int, durationSeconds: Int): Float? =
    if (durationSeconds <= 0 || position <= 0) null else
        (position / (durationSeconds * 1000f)).coerceIn(0f, 0.99f)
