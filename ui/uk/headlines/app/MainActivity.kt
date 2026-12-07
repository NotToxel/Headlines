package uk.headlines.app

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Bundle
import android.os.IBinder
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    private lateinit var settings: PlayerSettings
    private var playback: PlaybackService? = null
    private var bound = false
    private var pendingPlayOnOpen = false
    private var screen by mutableStateOf(PlayerScreen())
    private var position by mutableIntStateOf(0)
    private var canGoBack by mutableStateOf(false)
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            playback = (binder as PlaybackService.LocalBinder).service()
            playback?.observe(::refresh)
            startOnOpen()
        }

        override fun onServiceDisconnected(name: ComponentName) {
            playback = null
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DownloadSchedule(this).restoreIfNeeded()
        volumeControlStream = AudioManager.STREAM_MUSIC
        settings = PlayerSettings(this)
        pendingPlayOnOpen = savedInstanceState == null && isLauncherIntent(intent)
        headlinesContent { Player() }
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    while (true) {
                        updatePosition()
                        delay(500)
                    }
                }
                launch {
                    while (true) {
                        delay(DateUtils.MINUTE_IN_MILLIS)
                        refresh()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingPlayOnOpen = isLauncherIntent(intent)
        startOnOpen()
    }

    private fun isLauncherIntent(intent: Intent): Boolean =
        intent.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)

    private fun startOnOpen() {
        val service = playback ?: return
        if (!pendingPlayOnOpen) return
        pendingPlayOnOpen = false
        if (settings.playOnOpen() && service.canStartOnOpen()) {
            PlaybackActions.start(this, PlaybackActions.LATEST)
        }
    }

    override fun onStart() {
        super.onStart()
        bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
    }

    override fun onStop() {
        playback?.observe(null)
        if (bound) unbindService(connection)
        bound = false
        playback = null
        super.onStop()
    }

    private fun updatePosition() {
        position = playback?.position() ?: 0
        canGoBack = playback?.canGoBack() == true
    }

    private fun refresh() {
        screen = playback?.let { service ->
            PlayerScreen(
                ready = !service.refreshing,
                connected = true,
                hasTrack = service.hasTrack(),
                playing = service.isPlaying(),
                next = service.canSkip(),
                title = service.title,
                status = service.status,
                cover = service.cover(),
                duration = service.duration(),
                speed = settings.speed(),
                forward = settings.forward(),
                back = settings.back(),
                excluded = service.excludedAudio(),
                breaks = service.adBreaks().map {
                    AdMarker(it.from, service.adStart(it), service.adEnd(it), it.matchedPattern,
                        it.from in service.skippedAds(), it.from in service.restoredAds(), it.reviewOnly)
                },
                queue = service.queueSources().map { source ->
                    QueueEntry(source, editionDetail(source, service.edition(source)),
                        source == service.currentSource())
                },
            )
        } ?: PlayerScreen()
        updatePosition()
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun Player() {
        val current = screen
        var showSpeed by rememberSaveable { mutableStateOf(false) }
        HeadlinesScreen("Headlines", actions = {
            FilledTonalIconButton(
                onClick = { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) },
                modifier = Modifier.size(48.dp),
                shape = MaterialTheme.shapes.medium,
            ) {
                Icon(painterResource(R.drawable.ic_settings), "Settings")
            }
        }) {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.extraLarge,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    ) {
                        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Cover(current.cover, 64)
                                Text(current.title, style = MaterialTheme.typography.headlineSmall)
                            }
                            PlaybackTimeline(current, position, { showSpeed = true }, { target ->
                                playback?.seek(target.toLong())
                                updatePosition()
                            }, { playback?.playAdSection(it) }, { playback?.skipAdSection(it) })
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PlaybackIcon(R.drawable.ic_previous, "Previous", canGoBack, Modifier.weight(1f)) {
                                    playback?.previous()
                                }
                                if (current.back > 0) {
                                    JumpControl(R.drawable.ic_rewind, "Back", current.back,
                                        current.hasTrack && position > 0, Modifier.weight(1f)) {
                                        playback?.skipAhead(-current.back)
                                    }
                                }
                                FilledIconButton(
                                    onClick = { playback?.toggle() },
                                    enabled = current.hasTrack,
                                    modifier = Modifier.weight(1.25f).height(56.dp),
                                    shape = MaterialTheme.shapes.large,
                                ) {
                                    Icon(
                                        painterResource(if (current.playing) R.drawable.ic_pause else R.drawable.ic_play),
                                        if (current.playing) "Pause" else if (current.hasTrack) "Resume" else "Play",
                                        Modifier.size(32.dp),
                                    )
                                }
                                val canForward = current.hasTrack && position < current.duration
                                JumpControl(R.drawable.ic_forward, "Forward", current.forward, canForward, Modifier.weight(1f)) {
                                    playback?.skipAhead(current.forward)
                                }
                                PlaybackIcon(R.drawable.ic_next, "Next", current.next, Modifier.weight(1f)) {
                                    playback?.next()
                                }
                            }
                        }
                    }
                }
                item {
                    Button(
                        onClick = { PlaybackActions.start(this@MainActivity, PlaybackActions.LATEST) },
                        enabled = current.ready,
                        shapes = ButtonDefaults.shapes(),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp),
                    ) { Text("Play latest", style = MaterialTheme.typography.titleMedium) }
                    FilledTonalButton(onClick = { playback?.downloadAll() }, enabled = current.ready,
                        shapes = ButtonDefaults.shapes(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        ActionLabel(R.drawable.ic_download, "Download all")
                    }
                }
                if (current.status.isNotBlank()) {
                    item {
                        Text(current.status, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                item {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SectionTitle("Queue", Modifier.weight(1f))
                        FilledTonalButton(
                            onClick = { startActivity(Intent(this@MainActivity, SourcesActivity::class.java)) },
                            enabled = current.connected,
                            shapes = ButtonDefaults.shapes(),
                        ) { ActionLabel(R.drawable.ic_sections, "Choose sources") }
                    }
                }
                items(current.queue, key = { it.source.id }) { entry ->
                    val context = this@MainActivity
                    SourceRow(entry) { PlaybackActions.startSource(context, entry.source.id) }
                }
                if (current.connected && current.queue.isEmpty()) {
                    item { Text("Choose sources to build your briefing.", Modifier.padding(4.dp)) }
                }
            }
        }
        if (showSpeed) SpeedDialog(settings, { showSpeed = false }) {
            settings.values.edit().putFloat(PlayerSettings.SPEED, it).apply()
            showSpeed = false
            refresh()
        }
    }
}

private data class PlayerScreen(
    val ready: Boolean = false,
    val connected: Boolean = false,
    val hasTrack: Boolean = false,
    val playing: Boolean = false,
    val next: Boolean = false,
    val title: String = "Ready to listen",
    val status: String = "",
    val cover: Bitmap? = null,
    val duration: Int = 0,
    val speed: Float = 1f,
    val forward: Int = PlayerSettings.DEFAULT_FORWARD,
    val back: Int = 0,
    val excluded: List<AudioProfile.Range> = emptyList(),
    val breaks: List<AdMarker> = emptyList(),
    val queue: List<QueueEntry> = emptyList(),
)

private data class AdMarker(val id: Int, val start: Int, val end: Int, val matchedPattern: Boolean, val skipped: Boolean,
    val restored: Boolean, val reviewOnly: Boolean)

private data class QueueEntry(val source: SourceCatalog.Source, val detail: String, val active: Boolean)

@Composable
private fun PlaybackIcon(icon: Int, label: String, enabled: Boolean, modifier: Modifier, action: () -> Unit) {
    FilledTonalIconButton(
        onClick = action,
        enabled = enabled,
        modifier = modifier.height(48.dp),
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Icon(painterResource(icon), label)
    }
}

@Composable
private fun JumpControl(icon: Int, direction: String, seconds: Int, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    FilledTonalIconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(48.dp).semantics { contentDescription = "$direction $seconds seconds" },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(28.dp))
            Text(seconds.toString(), Modifier.offset(y = 2.dp).clearAndSetSemantics {},
                fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun reportTime(position: Int, excluded: List<AudioProfile.Range>): String {
    val removed = excluded.sumOf { (position.coerceAtMost(it.to) - it.from).coerceAtLeast(0) }
    return clockTime((position - removed).coerceAtLeast(0) / 1000)
}

@Composable
private fun PlaybackTimeline(screen: PlayerScreen, position: Int, showSpeed: () -> Unit, seek: (Int) -> Unit,
    restore: (Int) -> Unit, skip: (Int) -> Unit) {
    var pending by remember(screen.title, screen.duration) { mutableStateOf<Float?>(null) }
    val duration = screen.duration.coerceAtLeast(1)
    val progress = (pending ?: position.toFloat()).coerceIn(0f, duration.toFloat())
    val slider = key(screen.title, duration) { rememberSliderState(trackRange = 0f..duration.toFloat()) }
    SideEffect { slider.value = progress }
    Slider(
        state = slider,
        onValueChange = { pending = it },
        onValueChangeFinished = {
            pending?.let { seek(it.toInt()) }
            pending = null
        },
        enabled = screen.hasTrack && screen.duration > 0,
        colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline),
        modifier = Modifier.semantics { contentDescription = "Playback position" },
    )
    if (screen.breaks.isNotEmpty()) {
        val detectedColor = MaterialTheme.colorScheme.error
        val skippedColor = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxWidth().height(4.dp)) {
            screen.breaks.forEach { marker ->
                val start = size.width * marker.start.coerceIn(0, duration) / duration
                val end = size.width * marker.end.coerceIn(0, duration) / duration
                if (end > start) drawRoundRect(
                    if (marker.skipped) skippedColor else detectedColor,
                    Offset(start, 0f), Size(end - start, size.height), CornerRadius(size.height / 2),
                )
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        FlowRow(
            Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${clockTime(progress.toInt() / 1000)} / ${clockTime((screen.duration + 500) / 1000)}",
                style = MaterialTheme.typography.labelMedium)
            if (screen.excluded.isNotEmpty()) {
                val elapsed = reportTime(progress.toInt(), screen.excluded)
                val total = reportTime(screen.duration, screen.excluded)
                Text("($elapsed / $total)", Modifier.clearAndSetSemantics {
                    contentDescription = "Report time, $elapsed of $total"
                }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
        FilledTonalButton(onClick = showSpeed) { Text(PlayerSettings.label(screen.speed) + " speed") }
    }
    screen.breaks.forEach { marker ->
        val label = if (marker.matchedPattern) "Ad break" else "Possible ad break"
        val status = when {
            marker.restored -> "Restored"
            marker.skipped -> "Skipped"
            marker.matchedPattern -> "Pattern match"
            marker.reviewOnly -> "Repeated audio · Review"
            else -> "Detected"
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("$label ${clockTime((marker.start + 500) / 1000)}–${clockTime((marker.end + 500) / 1000)} · $status",
                Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            if (marker.skipped) FilledTonalButton(onClick = { restore(marker.id) }) { Text("Undo skip") }
            else if (position in marker.start until marker.end) {
                FilledTonalButton(onClick = { skip(marker.id) }) { Text("Skip section") }
            }
        }
    }
}

@Composable
private fun SourceRow(entry: QueueEntry, play: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        shape = shape,
        color = if (entry.active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        ListItem(
            modifier = Modifier.clickable(role = Role.Button, onClickLabel = "Play ${entry.source.title}", onClick = play),
            leadingContent = { SourceCover(entry.source, 52) },
            supportingContent = { Text(entry.detail) },
            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
        ) { Text(entry.source.title) }
    }
}

private fun editionDetail(source: SourceCatalog.Source, result: Bulletins.Result): String = buildString {
    val episode = result.episode
    val seconds = episode?.seconds ?: source.seconds
    append(source.description)
    if (seconds > 0) {
        append(" · ")
        append(if (episode == null) "About ${(seconds / 60).coerceAtLeast(1)} min" else clockTime(seconds))
    }
    if (episode != null) {
        val now = System.currentTimeMillis()
        val age = if (now - episode.updated in 0 until DateUtils.MINUTE_IN_MILLIS) "just now" else
            DateUtils.getRelativeTimeSpanString(episode.updated, now, DateUtils.MINUTE_IN_MILLIS, DateUtils.FORMAT_ABBREV_RELATIVE)
        val date = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(episode.updated))
        append(if (result.savedCopy) "\nSaved copy · " else "\nUpdated ")
        append(age).append(" · ").append(date)
    } else if (result.savedCopy) {
        append(" · Unavailable")
    }
}

private fun clockTime(seconds: Int): String =
    String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)

