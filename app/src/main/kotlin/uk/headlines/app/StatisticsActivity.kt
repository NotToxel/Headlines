package uk.headlines.app

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class StatisticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        headlinesContent {
            HeadlinesScreen(stringResource(R.string.statistics), wrapTitle = true,
                navigation = { BackControl { finish() } }) { StatisticsPage() }
        }
    }
}

private data class Played(val episode: Bulletins.Episode, val position: Int, val last: Long)
private data class Snapshot(
    val sources: Map<String, SourceCatalog.Source>, val times: List<SourceTime>,
    val history: List<Played>, val today: LocalDate, val since: LocalDate?
)

@Composable
private fun listeningSnapshot(episodes: List<Bulletins.Episode> = emptyList()): Snapshot? {
    val context = LocalContext.current
    val prefs = remember(context) { PlayerSettings(context).values }
    val sources = remember(context, episodes) { SourceCatalog.get(context).all().associateBy { it.id } }
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(prefs) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key.startsWith("listened_ms.") || key.startsWith("position.") ||
                key.startsWith("history.") || key.startsWith("heard.")) revision++
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val today by produceState(LocalDate.now()) {
        while (true) {
            delay(60_000)
            value = LocalDate.now()
        }
    }
    return produceState<Snapshot?>(null, revision, episodes, today) {
        value = withContext(Dispatchers.IO) {
            fun heard(id: String) = ListeningHistory.read(prefs.getStringSet("history.$id", null),
                prefs.getString("heard.$id", null))
            val times = sources.keys.map { id ->
                SourceTime(id, prefs.getLong("listened_ms.$id", 0), heard(id).size,
                    dailyTotals(prefs.getString("listened_ms.days.$id", "").orEmpty(), today.toEpochDay()))
            }
            val history = episodes.mapNotNull { episode ->
                val id = episode.source.id
                val position = EditionPosition.restore(prefs.getString("position.$id", null),
                    episode.editionKey, episode.listeningId, Int.MAX_VALUE)
                if (position == 0 && episode.listeningId !in heard(id)) return@mapNotNull null
                val last = when {
                    prefs.getString("listened_ms.edition.$id", null) == episode.editionKey ->
                        prefs.getLong("listened_ms.last.$id", 0)
                    position > 0 -> prefs.getLong("position.time.$id", 0)
                    else -> 0L
                }
                Played(episode, position, last)
            }.sortedByDescending { if (it.last > 0) it.last else it.episode.savedAt }
            val since = prefs.getLong("listened_ms.since", 0).takeIf { it > 0 }?.let {
                Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate()
            }
            Snapshot(sources, times, history, today, since)
        }
    }.value
}

@Composable
private fun duration(ms: Long): String {
    val seconds = ms / 1000
    return when {
        seconds >= 3600 -> stringResource(R.string.stats_hours, seconds / 3600, seconds / 60 % 60)
        seconds >= 60 -> stringResource(R.string.stats_minutes, seconds / 60, seconds % 60)
        ms in 1..999 -> stringResource(R.string.stats_short)
        else -> stringResource(R.string.stats_seconds, seconds)
    }
}

@Composable
internal fun HistoryPage(episodes: List<Bulletins.Episode>, state: LazyListState, busy: Boolean, enabled: Boolean) {
    val snapshot = listeningSnapshot(episodes) ?: return
    val context = LocalContext.current
    val played = snapshot.history
    val progress = played.filter { it.position > 0 }
    val finished = played.filter { it.position == 0 }
    var filter by rememberSaveable { mutableIntStateOf(0) }
    val groups = listOf(played, progress, finished)
    val labels = listOf(R.string.history_all, R.string.queue_progress, R.string.history_finished)
    LazyColumn(state = state, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Card(onClick = { context.startActivity(Intent(context, StatisticsActivity::class.java)) },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(R.drawable.ic_stats), null)
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.statistics), style = MaterialTheme.typography.labelLarge)
                        Text(stringResource(R.string.listened_time, duration(snapshot.times.sumOf { it.total })),
                            style = MaterialTheme.typography.titleLarge)
                    }
                    Icon(painterResource(R.drawable.ic_expand), null, Modifier.rotate(-90f))
                }
            }
        }
        if (played.isNotEmpty()) item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                labels.forEachIndexed { index, label ->
                    FilterChip(selected = filter == index, onClick = { filter = index },
                        label = { Text(stringResource(R.string.history_count, stringResource(label), groups[index].size)) })
                }
            }
        }
        if (played.isEmpty() && !busy) item {
            EmptyState(R.string.nothing_played, R.string.history_empty, R.drawable.ic_play)
        } else if (groups[filter].isEmpty() && !busy) item {
            EmptyState(if (filter == 1) R.string.history_no_progress else R.string.history_no_finished,
                R.string.saved_history, R.drawable.ic_schedule, R.string.history_show_all) { filter = 0 }
        }
        items(groups[filter], key = { it.episode.source.id }) { HistoryCard(it, enabled) }
        if (groups[filter].isNotEmpty()) item {
            Text(stringResource(R.string.saved_history), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun HistoryCard(row: Played, enabled: Boolean) {
    val context = LocalContext.current
    val episode = row.episode
    val resume = row.position > 0
    val colors = MaterialTheme.colorScheme
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SourceCover(episode.source, 48)
                Column {
                    Text(episode.source.title, style = MaterialTheme.typography.titleMedium)
                    val stamp = if (row.last > 0) row.last else episode.savedAt
                    Text(stringResource(if (row.last > 0) R.string.history_played_at else R.string.history_saved_at,
                        DateUtils.getRelativeTimeSpanString(stamp)), style = MaterialTheme.typography.bodySmall)
                }
            }
            val fraction = savedProgress(row.position, episode.seconds)
            if (fraction != null) LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.padding(top = 4.dp, end = 8.dp)) {
                    Surface(shape = MaterialTheme.shapes.medium,
                        color = if (resume) colors.primaryContainer else colors.tertiaryContainer) {
                        Row(Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(painterResource(if (resume) R.drawable.ic_schedule else R.drawable.ic_check), null, Modifier.size(16.dp))
                            Text(stringResource(if (resume) R.string.queue_progress else R.string.history_finished),
                                style = MaterialTheme.typography.labelLarge)
                        }
                    }
                    if (resume) {
                        val elapsed = DateUtils.formatElapsedTime(row.position / 1000L)
                        Text(if (episode.seconds > row.position / 1000) stringResource(R.string.history_position,
                            elapsed, DateUtils.formatElapsedTime(episode.seconds.toLong())) else elapsed,
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                val play = {
                    PlaybackActions.startSource(context, episode.source.id,
                        if (resume) PlaybackActions.RESUME else PlaybackActions.REPLAY)
                    Unit
                }
                if (resume) FilledTonalButton(onClick = play, enabled = enabled) { Text(stringResource(R.string.schedule_resume)) }
                else OutlinedButton(onClick = play, enabled = enabled) { Text(stringResource(R.string.history_replay)) }
            }
        }
    }
}

@Composable
private fun StatisticsPage() {
    val snapshot = listeningSnapshot() ?: return
    var period by rememberSaveable { mutableIntStateOf(0) }
    val summary = remember(snapshot, period) { listeningSummary(snapshot.times, snapshot.today, period) }
    val state = rememberLazyListState()
    LazyColumn(state = state, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0 to R.string.stats_all, 7 to R.string.stats_week, 30 to R.string.stats_month).forEach { (days, label) ->
                    FilterChip(selected = period == days, onClick = { period = days }, label = { Text(stringResource(label)) })
                }
            }
        }
        if (summary.total > 0 || period == 0 && summary.finished > 0) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.stats_time), style = MaterialTheme.typography.labelLarge)
                        Text(duration(summary.total), style = MaterialTheme.typography.displaySmall)
                        HorizontalDivider()
                        Metric(R.string.stats_sources, summary.ranked.size.toString())
                        if (period == 0) Metric(R.string.stats_finished, summary.finished.toString())
                        else {
                            Metric(R.string.stats_days, summary.activeDays.toString())
                            Metric(R.string.stats_average, duration(summary.average))
                        }
                    }
                }
            }
            if (summary.activeDays > 0) item { DailyActivity(summary.days, snapshot.since) }
        } else item {
            EmptyState(R.string.stats_none, if (period == 0) R.string.stats_hint else R.string.stats_period_hint,
                R.drawable.ic_stats, if (period == 0) null else R.string.stats_all) { period = 0 }
        }
        if (snapshot.times.any { it.total > 0 } && (snapshot.since == null || snapshot.since > summary.days.first().first)) item {
            Text(if (snapshot.since == null) stringResource(R.string.stats_start)
                else stringResource(R.string.stats_since, snapshot.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))),
                style = MaterialTheme.typography.bodySmall)
        }
        if (summary.ranked.isNotEmpty()) item { SectionTitle(stringResource(R.string.stats_rank)) }
        items(summary.ranked, key = { it.first }) { (id, time) ->
            val share = time.toDouble() / summary.total
            val percent = NumberFormat.getPercentInstance().apply { maximumFractionDigits = 1 }
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                val source = snapshot.sources.getValue(id)
                SourceCover(source, 48, state)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(source.title, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.stats_share, duration(time),
                        if (share < .001) stringResource(R.string.stats_small_share) else percent.format(share)), style = MaterialTheme.typography.bodyMedium)
                    LinearProgressIndicator(progress = { share.toFloat() }, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        item { Text(stringResource(R.string.stats_method), style = MaterialTheme.typography.bodySmall) }
    }
}

@Composable
private fun Metric(label: Int, value: String) {
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(label), Modifier.padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.titleSmall)
    }
}

@Composable
private fun DailyActivity(days: List<Pair<LocalDate, Long>>, since: LocalDate?) {
    val peak = days.maxOf { it.second }.coerceAtLeast(1)
    var selected by rememberSaveable(days.size, days.last().first) { mutableIntStateOf(days.indexOfLast { it.second > 0 }) }
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val colors = MaterialTheme.colorScheme
    Card {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.stats_activity,
                stringResource(if (days.size == 7) R.string.stats_week else R.string.stats_month)), style = MaterialTheme.typography.titleMedium)
            Row(Modifier.fillMaxWidth().height(96.dp).pointerInput(days.size) {
                detectTapGestures { point ->
                    selected = (point.x / size.width * days.size).toInt().coerceIn(days.indices)
                }
            }, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                days.forEachIndexed { index, (date, time) ->
                    val shape = RoundedCornerShape(6.dp)
                    Box(Modifier.weight(1f).fillMaxHeight().background(
                        when {
                            selected == index -> colors.primaryContainer
                            since != null && date < since -> colors.surfaceVariant
                            else -> colors.surfaceContainerLow
                        }, shape),
                        contentAlignment = Alignment.BottomCenter) {
                        if (time > 0) Box(Modifier.fillMaxWidth().fillMaxHeight((time.toFloat() / peak).coerceAtLeast(.03f))
                            .background(if (selected == index) colors.primary else colors.secondary, shape))
                    }
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = selected > 0, onClick = { selected-- }) {
                    Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.stats_previous), Modifier.rotate(90f))
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(days[selected].first.format(formatter), style = MaterialTheme.typography.labelLarge)
                    val (date, elapsed) = days[selected]
                    Text(if (elapsed == 0L && since != null && date < since) stringResource(R.string.stats_untracked)
                        else duration(elapsed), style = MaterialTheme.typography.titleMedium)
                }
                IconButton(enabled = selected < days.lastIndex, onClick = { selected++ }) {
                    Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.stats_next), Modifier.rotate(-90f))
                }
            }
        }
    }
}
