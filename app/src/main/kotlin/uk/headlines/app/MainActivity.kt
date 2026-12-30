package uk.headlines.app

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Bundle
import android.os.IBinder
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.text.style.TextOverflow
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
    companion object { const val OPEN_PLAYER = "uk.headlines.app.OPEN_PLAYER" }
    private val refreshListener = Runnable { refresh() }
    private lateinit var settings: PlayerSettings
    private var playback by mutableStateOf<PlaybackService?>(null)
    private val library = LibraryState(this) { playback }
    private var destination by mutableStateOf(Destination.Home)
    private var bound = false
    private var pendingPlayOnOpen = false
    private var screen by mutableStateOf(PlayerScreen())
    private var position by mutableIntStateOf(0)
    private var canGoBack by mutableStateOf(false)
    private var sectionProgress by mutableStateOf<AudioProfile.Progress?>(null)
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            playback = (binder as PlaybackService.LocalBinder).service()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                playback?.observe(refreshListener)
                startOnOpen()
            }
        }

        override fun onServiceDisconnected(name: ComponentName) {
            playback = null
            refresh()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        SpeechPack.check(this)
        destination = Destination.entries.firstOrNull { it.name == savedInstanceState?.getString("tab") } ?: Destination.Home
        DownloadSchedule(this).restoreIfNeeded()
        volumeControlStream = AudioManager.STREAM_MUSIC
        settings = PlayerSettings(this)
        pendingPlayOnOpen = savedInstanceState == null && isLauncherIntent(intent)
        if (savedInstanceState == null) voiceSearch(intent)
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
        voiceSearch(intent)
        pendingPlayOnOpen = isLauncherIntent(intent)
        startOnOpen()
    }

    private fun voiceSearch(intent: Intent) {
        if (intent.action == android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH) {
            PlaybackActions.search(this, intent.getStringExtra(android.app.SearchManager.QUERY))
        }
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

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("tab", destination.name)
        super.onSaveInstanceState(outState)
    }

    override fun onStart() {
        super.onStart()
        if (!bound) bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
        else {
            playback?.observe(refreshListener)
            startOnOpen()
        }
    }

    override fun onStop() {
        playback?.stopObserving(refreshListener)
        // Keep manual downloads alive while a child screen covers the player.
        super.onStop()
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        playback = null
        super.onDestroy()
    }

    private fun updatePosition() {
        position = playback?.position() ?: 0
        canGoBack = playback?.canGoBack() == true
        sectionProgress = playback?.sectionProgress()
    }

    private fun refresh() {
        screen = playback?.let { service ->
            PlayerScreen(
                connected = true,
                rescanning = OfflineJob.scanning(),
                hasTrack = service.hasTrack(),
                playing = service.isPlaying(),
                preparing = service.preparingPlayback(),
                waitingForFocus = service.waitingForAudioFocus(),
                downloading = service.canCancelDownload(),
                next = service.canSkip(),
                removedTitle = service.removedTitle(),
                times = service.editionTimes(),
                title = service.title,
                status = service.displayStatus(),
                cover = service.cover(),
                duration = service.duration(),
                playbackId = service.playbackId(),
                sleepMinutes = service.sleepMinutes(),
                speedOverride = service.trackSpeedOverride(),
                artworkLink = settings.flag(PlayerSettings.ARTWORK_LINK, true),
                showBudget = settings.flag(PlayerSettings.SHOW_BUDGET, true),
                defaultSpeed = settings.speed(),
                forward = service.forwardSeconds(),
                back = service.backSeconds(),
                excluded = service.excludedAudio(),
                sections = detectedSections(service),
                preview = service.preview(),
                returnPosition = service.previewReturnPosition(),
                queue = service.queueSources().map { source ->
                    val result = service.edition(source)
                    val active = source == service.currentSource()
                    val resume = result.episode?.let { service.canResume(it) } == true
                    val label = when {
                        active -> R.string.queue_current
                        resume -> R.string.queue_progress
                        result.episode?.let { service.heard(it) } == true -> R.string.heard
                        result.episode != null -> R.string.saved_label
                        result.savedCopy -> R.string.queue_unavailable
                        else -> R.string.queue_online
                    }
                    QueueEntry(source, result.episode?.updated, label, active,
                        result.episode?.seconds ?: source.seconds,
                        settings.sourceSpeed(source.id) ?: settings.speed(),
                        resume)
                },
            )
        } ?: PlayerScreen()
        updatePosition()
    }

    @Composable
    private fun Player() {
        val current = screen
        val standalone = intent.action == OPEN_PLAYER
        var expanded by rememberSaveable { mutableStateOf(standalone) }
        var panel by rememberSaveable { mutableStateOf(PlayerPanel.Player) }
        val homeList = rememberLazyListState()
        var chapters by remember(current.playbackId) { mutableStateOf(emptyList<Cue>()) }
        fun minimize() {
            if (standalone) finish() else expanded = false
        }
        LaunchedEffect(current.connected, current.hasTrack, current.downloading) {
            if (expanded && current.connected && !current.hasTrack && !current.downloading) minimize()
        }
        val savedTabs = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        val catalog = remember { SourceCatalog.get(this) }
        val bulletins = remember { Bulletins(applicationContext) }
        var sources by remember { mutableStateOf<List<SourceListing>>(emptyList()) }
        LaunchedEffect(destination, current.downloading) {
            if (!standalone && (sources.isEmpty() || destination == Destination.Sources)) {
                sources = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    catalog.all().map { listing(it, bulletins) }
                }
            }
        }
        if (expanded && current.hasTrack) {
            BackHandler {
                if (panel != PlayerPanel.Player) panel = PlayerPanel.Player else minimize()
            }
            NowPlaying(current, if (current.preview == null) panel else PlayerPanel.Player,
                chapters, { chapters = it }, { panel = it }, ::minimize)
        } else if (!standalone) {
            CompositionLocalProvider(LocalExpandPlayer provides { expanded = true }) {
                androidx.compose.animation.Crossfade(destination, animationSpec = androidx.compose.animation.core.tween(140),
                    label = "Main navigation") { page ->
                    savedTabs.SaveableStateProvider(page.name) {
                        when (page) {
                            Destination.Home -> HeadlinesScreen(stringResource(R.string.app_name), actions = {
                                RadioButtonMenu()
                                IconButton(onClick = { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }) {
                                    Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.settings_title))
                                }
                            }, bottomBar = {
                                AppNavigation(page) { target ->
                                    if (target == page) lifecycleScope.launch { homeList.animateScrollToItem(0) }
                                    else destination = target
                                }
                            }) { QueueList(current, homeList, home = true) { expanded = true } }
                            Destination.Library -> library.Screen { destination = it }
                            Destination.Sources -> if (sources.isEmpty()) {
                                BackHandler { destination = Destination.Home }
                                HeadlinesScreen(stringResource(R.string.sources_title),
                                    bottomBar = { AppNavigation(page) { destination = it } }) {
                                    LinearProgressIndicator(Modifier.fillMaxWidth())
                                }
                            } else Sources(catalog, bulletins, sources) {
                                destination = it
                                refresh()
                                refreshWidgets(this@MainActivity)
                            }
                        }
                    }
                }
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun QueueList(current: PlayerScreen, list: androidx.compose.foundation.lazy.LazyListState,
        home: Boolean, openPlayer: () -> Unit) {
        var editing by rememberSaveable(current.playbackId) { mutableStateOf(false) }
        val order = remember(current.queue) {
            current.queue.drop(current.queue.indexOfFirst { it.active } + 1).map { it.source.id }
        }
        fun move(id: String, target: String): Boolean {
            if (current.hasTrack) return playback?.editUpcoming(current.playbackId, id, target) == true
            val catalog = SourceCatalog.get(this)
            val selected = catalog.selected()
            if (selected.map { it.id } != order) return false
            val from = order.indexOf(id)
            val to = order.indexOf(target)
            if (!QueueEdit.apply(selected, -1, from, to)) return false
            catalog.setSelected(selected)
            refresh()
            refreshWidgets(this)
            return true
        }
        val reorder = rememberBriefingReorder(list, order, ::move)
        LazyColumn(state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (home) {
                item {
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                        Column(Modifier.fillMaxWidth().padding(16.dp)) {
                            if (current.connected && current.queue.isEmpty()) {
                                val catalog = remember { SourceCatalog.get(this@MainActivity) }
                                val starter = remember { catalog.starter() }
                                Text(stringResource(R.string.build_briefing), style = MaterialTheme.typography.headlineSmall)
                                Button(onClick = { destination = Destination.Sources },
                                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                                    ActionLabel(R.drawable.ic_add, stringResource(R.string.choose_sources))
                                }
                                if (starter.isNotEmpty()) {
                                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                                    Text(starter.joinToString(" · ") { it.title }, style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    OutlinedButton(onClick = {
                                        catalog.setSelected(starter)
                                        refresh()
                                        refreshWidgets(this@MainActivity)
                                    }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                        Text(stringResource(R.string.use_starter))
                                    }
                                }
                            } else {
                                Text(stringResource(R.string.player_briefing_title), style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold)
                                BriefingTime(current, position)
                                if (!current.downloading && current.queue.isNotEmpty()) {
                                    Button(
                                        onClick = { PlaybackActions.start(this@MainActivity, PlaybackActions.LATEST) },
                                        enabled = current.connected,
                                        shapes = ButtonDefaults.shapes(),
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 56.dp),
                                    ) { ActionLabel(R.drawable.ic_play, stringResource(R.string.play_latest)) }
                                    if (!current.hasTrack) {
                                        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                                            if (current.queue.any { it.updated != null }) {
                                                TextButton(onClick = { PlaybackActions.start(this@MainActivity, PlaybackActions.OFFLINE) }) {
                                                    ActionLabel(R.drawable.ic_download, stringResource(R.string.instant_saved))
                                                }
                                            }
                                            TextButton(onClick = { PlaybackActions.start(this@MainActivity, PlaybackActions.NEW) }) {
                                                Text(stringResource(R.string.play_new))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (current.downloading) item {
                    DownloadProgress(current.status) { playback?.cancelDownload() }
                }
                item {
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        maxItemsInEachRow = if (androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.2f) 1 else 2) {
                        BriefingPicker(Modifier.weight(1f), current.hasTrack) { refresh(); refreshWidgets(this@MainActivity) }
                        if (current.showBudget && current.queue.isNotEmpty()) BudgetPicker(Modifier.weight(1f), current.connected && !current.downloading)
                    }
                }
                if (current.status.isNotBlank() && !current.downloading) item {
                    Text(current.status, Modifier.padding(horizontal = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
                        color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                }
            }
            if (!home || current.queue.isNotEmpty()) item {
                FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.queue_title) + " · " + current.queue.size,
                        style = MaterialTheme.typography.titleLarge)
                    if (!current.downloading && (editing || order.size >= (if (current.hasTrack) 1 else 2))) {
                        TextButton(onClick = { editing = !editing }) {
                            ActionLabel(if (editing) R.drawable.ic_check else R.drawable.ic_reorder,
                                stringResource(if (editing) R.string.source_done else R.string.queue_edit))
                        }
                    }
                }
                if (editing && current.hasTrack) Text(stringResource(R.string.queue_session),
                    style = MaterialTheme.typography.bodySmall)
            }
            if (current.hasTrack && !current.downloading && current.removedTitle != null) item {
                Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
                    FlowRow(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.removed_upcoming, current.removedTitle), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { playback?.undoRemoval(current.playbackId) }) {
                            Text(stringResource(R.string.restore_upcoming))
                        }
                    }
                }
            }
            if (!home && current.connected && current.queue.isEmpty()) item {
                EmptyState(R.string.nothing_selected, R.string.queue_empty, R.drawable.ic_sections, R.string.queue_sources) {
                    destination = Destination.Sources
                }
            }
            items(current.queue, key = { it.source.id }) { entry ->
                val id = entry.source.id
                val editable = editing && !current.downloading && id in order
                val next = order.firstOrNull()
                val promote: (() -> Unit)? = if (current.hasTrack && !current.downloading && !editing &&
                    next != null && id != next && id in order) {
                    { move(id, next) }
                } else null
                SourceRow(entry, current.artworkLink, playNext = promote,
                    modifier = with(reorder) { Modifier.animateItem(placementSpec = if (dragged == id || settlingId == id) null
                        else androidx.compose.animation.core.spring()).dragFeedback(id, MaterialTheme.shapes.large) },
                    controls = {
                        if (editable) Column {
                            if (order.size > 1) ReorderHandle(entry.source.title, id, order, reorder, ::move)
                            if (current.hasTrack) IconButton(onClick = { playback?.editUpcoming(current.playbackId, id, null) }) {
                                Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.queue_remove, entry.source.title))
                            }
                        }
                    }) { action ->
                    if (entry.active && action != PlaybackActions.REPLAY) openPlayer()
                    else PlaybackActions.startSource(this@MainActivity, id, action)
                }
            }
            if (home && current.queue.isNotEmpty()) {
                item {
                    OutlinedButton(onClick = { destination = Destination.Sources },
                        modifier = Modifier.fillMaxWidth()) { ActionLabel(R.drawable.ic_add, stringResource(R.string.queue_sources)) }
                }
                item(key = "home-download-summary") {
                    // Only enumerate files while this card is on screen, never on player progress updates.
                    val editions = current.queue.map { it.source.id to it.updated }
                    val storage by produceState<Bulletins.Storage?>(null, editions, current.downloading, playback) {
                        val service = playback ?: return@produceState
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            val selected = SourceCatalog.get(applicationContext).selected()
                            value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                service.downloadStorage(selected)
                            }
                        }
                    }
                    storage?.let {
                        DownloadSummary(it, !current.downloading && !current.rescanning, { destination = Destination.Library }) { playback?.downloadAll() }
                    }
                }
            }
        }
    }

    @Composable
    private fun NowPlaying(current: PlayerScreen, requested: PlayerPanel, chapters: List<Cue>,
        updateChapters: (List<Cue>) -> Unit, select: (PlayerPanel) -> Unit, minimize: () -> Unit) {
        var showSpeed by remember(current.playbackId) { mutableStateOf(false) }
        var timerMenu by remember { mutableStateOf(false) }
        val links = remember(current.playbackId) { playback?.reading() }
        val transcript = key(current.playbackId) { transcriptAvailable(links, current.duration) }
        val panel = if (!transcript && requested == PlayerPanel.Transcript) PlayerPanel.Player else requested
        val queueList = rememberLazyListState()
        val header = Modifier.pointerInput(Unit) {
            var distance = 0f
            detectVerticalDragGestures(onDragStart = { distance = 0f },
                onDragEnd = { if (distance > 48.dp.toPx()) minimize() }) { change, delta ->
                change.consume()
                distance += delta
            }
        }
        HeadlinesScreen(if (panel == PlayerPanel.Player) stringResource(R.string.now_playing) else current.title,
            modifier = header, navigation = {
                IconButton(onClick = minimize) {
                    Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.minimize_player))
                }
            }, actions = {
                Box {
                    TextButton(onClick = { timerMenu = true }) {
                        Icon(painterResource(R.drawable.ic_schedule), stringResource(R.string.timer_title))
                        if (current.sleepMinutes == SleepTimer.END_OF_BULLETIN) Text(stringResource(R.string.timer_end_short))
                        else if (current.sleepMinutes > 0) Text(stringResource(R.string.timer_minutes, current.sleepMinutes))
                    }
                    DropdownMenu(expanded = timerMenu, onDismissRequest = { timerMenu = false }) {
                        for (minutes in listOf(SleepTimer.END_OF_BULLETIN, 10, 15, 30, 45, 60, 0)) {
                            DropdownMenuItem(text = {
                                Text(if (minutes == SleepTimer.END_OF_BULLETIN) stringResource(R.string.timer_end)
                                    else if (minutes == 0) stringResource(R.string.timer_off)
                                    else stringResource(R.string.timer_minutes, minutes))
                            }, onClick = {
                                timerMenu = false
                                playback?.setSleep(minutes)
                            })
                        }
                    }
                }
                PlayerOptions(playback?.pinnableEdition())
            }, bottomBar = {
                if (current.preview == null) {
                    Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
                        Column(Modifier.widthIn(max = 760.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                            if (panel == PlayerPanel.Player) PlaybackTimeline(current, position, chapters, { showSpeed = true }) { target ->
                                playback?.seek(target.toLong())
                                updatePosition()
                            } else playbackSlider(current.playbackId, current.duration, position, Modifier.fillMaxWidth()) {
                                playback?.seek(it.toLong())
                                updatePosition()
                            }
                            TransportControls(current)
                        }
                    }
                }
            }) {
            Column(Modifier.fillMaxSize()) {
                if (current.preview == null) PlayerTabs(panel, transcript) { target ->
                    select(target)
                    if (links != null && (target == PlayerPanel.Chapters || target == PlayerPanel.Transcript)) {
                        autoRead(this@MainActivity, links, current.duration, playback?.chapterPauses().orEmpty()) {
                            requireNotNull(playback).speechInput(current.playbackId)
                        }
                    }
                }
                when (panel) {
                    PlayerPanel.Player -> PlayerContent(current.cover,
                        current.queue.firstOrNull { it.active && current.artworkLink }?.source) {
                        PlayerBadge(current)
                        Text(current.title, style = MaterialTheme.typography.headlineSmall,
                            textAlign = TextAlign.Center, fontWeight = FontWeight.Bold)
                        current.times?.let { EditionStamp(it, current.playbackId) }
                        if (current.preview != null) {
                            PreviewControls(current, position) { playback?.returnFromPreview(current.playbackId) }
                        } else {
                            if (chapters.isNotEmpty()) ChapterControls(chapters, position, current.duration) { target ->
                                playback?.takeIf { it.playbackId() == current.playbackId }?.seek(target)
                                updatePosition()
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) { BriefingTime(current, position) }
                        }
                        DetectedSections(current, position, sectionProgress,
                            { playback?.returnFromPreview(current.playbackId) },
                            { playback?.previewSection(current.playbackId, it.start, it.end) },
                            { playback?.playAdSection(it) },
                            { playback?.skipAdSection(it) })
                    }
                    PlayerPanel.Queue -> QueueList(current, queueList, home = false) { select(PlayerPanel.Player) }
                    else -> key(current.playbackId, panel) {
                        Reading(links, position, current.duration, panel == PlayerPanel.Chapters,
                            current.playing, current.speedOverride ?: current.defaultSpeed, updateChapters, playhead = { playback?.position() ?: position }, pauses = { playback?.chapterPauses().orEmpty() },
                            input = { requireNotNull(playback).speechInput(current.playbackId) }) { target ->
                            playback?.takeIf { it.playbackId() == current.playbackId }?.seek(target)
                            updatePosition()
                        }
                    }
                }
            }
        }
        if (showSpeed && current.hasTrack) {
            SpeedDialog(
                title = stringResource(R.string.track_speed_title),
                selectedSpeed = current.speedOverride,
                defaultSpeed = current.defaultSpeed,
                dismiss = { showSpeed = false },
            ) {
                playback?.setTrackSpeed(current.playbackId, it)
                showSpeed = false
            }
        }
    }

    @OptIn(ExperimentalMaterial3ExpressiveApi::class)
    @Composable
    private fun TransportControls(current: PlayerScreen) {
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
            val radius by androidx.compose.animation.core.animateDpAsState(
                if (current.playing) 18.dp else 32.dp,
                animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
                label = "Play shape")
            FilledIconButton(
                onClick = { playback?.toggle() },
                enabled = current.hasTrack,
                modifier = Modifier.weight(1.4f).height(64.dp),
                shape = RoundedCornerShape(radius.coerceIn(0.dp, 32.dp)),
            ) {
                Icon(
                    painterResource(if (current.playing || current.preparing || current.waitingForFocus) R.drawable.ic_pause else R.drawable.ic_play),
                    if (current.waitingForFocus) stringResource(R.string.cancel_auto_resume)
                    else stringResource(if (current.playing || current.preparing) R.string.transport_pause else R.string.schedule_resume),
                    Modifier.size(32.dp),
                )
            }
            if (current.forward > 0) {
                JumpControl(R.drawable.ic_forward, "Forward", current.forward,
                    position < current.duration, Modifier.weight(1f)) {
                    playback?.skipAhead(current.forward)
                }
            }
            PlaybackIcon(R.drawable.ic_next, "Next", current.next, Modifier.weight(1f)) {
                playback?.next()
            }
        }
    }
}

private data class PlayerScreen(
    val artworkLink: Boolean = true,
    val showBudget: Boolean = true,
    val connected: Boolean = false,
    val rescanning: Boolean = false,
    val hasTrack: Boolean = false,
    val playing: Boolean = false,
    val preparing: Boolean = false,
    val waitingForFocus: Boolean = false,
    val downloading: Boolean = false,
    val next: Boolean = false,
    val removedTitle: String? = null,
    val times: Bulletins.EditionTimes? = null,
    val title: String = "Ready to listen",
    val status: String = "",
    val cover: Bitmap? = null,
    val duration: Int = 0,
    val playbackId: Int = 0,
    val sleepMinutes: Int = 0,
    val speedOverride: Float? = null,
    val defaultSpeed: Float = 1f,
    val forward: Int = PlayerSettings.DEFAULT_FORWARD,
    val back: Int = 0,
    val excluded: List<AudioProfile.Range> = emptyList(),
    val sections: List<SectionMarker> = emptyList(),
    val preview: AudioProfile.Range? = null,
    val returnPosition: Int = 0,
    val queue: List<QueueEntry> = emptyList(),
)

private data class SectionMarker(
    val start: Int,
    val end: Int,
    val label: String,
    val detail: String,
    val adId: Int? = null,
    val skipped: Boolean = false,
    val matchedAd: Boolean = false,
)

private fun detectedSections(service: PlaybackService): List<SectionMarker> = buildList {
    val duration = service.duration()
    val intro = service.detectedIntroEnd()
    if (intro > 0) add(SectionMarker(0, intro, "Intro", "Pattern match"))
    val skipped = service.skippedAds()
    for (ad in service.adBreaks()) {
        val start = service.adStart(ad)
        val end = service.adEnd(ad)
        if (end <= start) continue
        val label = if (ad.matchedPattern) "Ad break" else "Possible ad break"
        val detail = when {
            service.restored(ad) -> "Restored"
            ad.from in skipped -> "Skipped"
            ad.matchedPattern -> "Pattern match"
            ad.repeatedAudio -> service.getString(
                if (service.autoSkipsAd(ad)) R.string.ad_repeat_enabled else R.string.ad_repeat_for_review
            )
            else -> service.getString(R.string.break_estimate)
        }
        val skipStatus = if (!ad.repeatedAudio && !service.restored(ad) && ad.from !in skipped) {
            val state = if (service.autoSkipsAd(ad)) R.string.ad_auto_skip_on else R.string.ad_auto_skip_off
            "$detail · ${service.getString(state)}"
        } else detail
        add(SectionMarker(start, end, label, skipStatus, ad.from, ad.from in skipped, ad.matchedPattern))
    }
    val outro = service.detectedOutroStart()
    if (outro > 0) add(SectionMarker(outro, duration, "Outro", "Pattern match"))
}.sortedBy { it.start }

private data class QueueEntry(val source: SourceCatalog.Source, val updated: Long?, val label: Int, val active: Boolean,
    val seconds: Int, val speed: Float, val canResume: Boolean)

@Composable
private fun PlaybackIcon(icon: Int, label: String, enabled: Boolean, modifier: Modifier, action: () -> Unit) {
    FilledTonalIconButton(
        onClick = action,
        enabled = enabled,
        modifier = modifier.height(52.dp),
        shape = if (icon == R.drawable.ic_previous)
            RoundedCornerShape(28.dp, 10.dp, 10.dp, 28.dp) else RoundedCornerShape(10.dp, 28.dp, 28.dp, 10.dp),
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
        shape = RoundedCornerShape(10.dp),
        modifier = modifier.height(52.dp).semantics { contentDescription = "$direction $seconds seconds" },
        colors = IconButtonDefaults.filledTonalIconButtonColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), null, Modifier.size(28.dp))
            Text(seconds.toString(), Modifier.offset(y = 2.dp).clearAndSetSemantics {},
                fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun BriefingTime(screen: PlayerScreen, position: Int) {
    val index = screen.queue.indexOfFirst { it.active }
    if (screen.queue.isEmpty() || (screen.hasTrack && index < 0)) return
    val future = screen.queue.drop(index + 1)
    if (future.any { it.seconds <= 0 }) return
    val upcoming = future.sumOf { it.seconds * 1000.0 / it.speed }
    val remaining = if (index < 0) 0.0 else {
        val removed = screen.excluded.sumOf { (it.to - maxOf(position, it.from)).coerceAtLeast(0) }
        BriefingClock.remaining(screen.duration, position, removed, screen.queue[index].speed)
    }
    val millis = (upcoming + remaining).toLong()
    val label = if (screen.hasTrack) R.string.briefing_left else R.string.briefing_total
    Text(stringResource(label, DateUtils.formatElapsedTime((millis + 999) / 1000)),
        style = MaterialTheme.typography.bodyMedium)
    if (screen.hasTrack) {
        val end = Date(System.currentTimeMillis() + millis)
        val finish = stringResource(R.string.briefing_finish, DateFormat.getTimeInstance(DateFormat.SHORT).format(end))
        Text(finish, if (screen.playing) Modifier else Modifier.clearAndSetSemantics {}.alpha(0f),
            style = MaterialTheme.typography.bodySmall)
    }
}

private fun reportTime(position: Int, excluded: List<AudioProfile.Range>): String {
    val removed = excluded.sumOf { (position.coerceAtMost(it.to) - it.from).coerceAtLeast(0) }
    return clockTime((position - removed).coerceAtLeast(0) / 1000)
}

@Composable
internal fun playbackSlider(playbackId: Int, durationMs: Int, position: Int,
    modifier: Modifier = Modifier, seek: (Int) -> Unit): Int {
    val label = stringResource(R.string.position_label)
    var pending by remember(playbackId, durationMs) { mutableStateOf<Float?>(null) }
    val duration = durationMs.coerceAtLeast(1)
    val progress = (pending ?: position.toFloat()).coerceIn(0f, duration.toFloat())
    val slider = key(playbackId, duration) { rememberSliderState(trackRange = 0f..duration.toFloat()) }
    SideEffect { slider.value = progress }
    Slider(
        state = slider,
        onValueChange = { pending = it },
        onValueChangeFinished = {
            pending?.let { seek(it.toInt()) }
            pending = null
        },
        enabled = durationMs > 0,
        colors = SliderDefaults.colors(inactiveTrackColor = MaterialTheme.colorScheme.outline),
        modifier = modifier.semantics { contentDescription = label },
    )
    return progress.toInt()
}

@Composable
private fun ChapterControls(chapters: List<Cue>, position: Int, duration: Int, seek: (Long) -> Unit) {
    val timed = remember(chapters, duration) { chapters.filter { it.start in 0L until duration.toLong() }.distinctBy { it.start } }
    if (timed.isEmpty()) return
    val index = activeCue(timed, position)
    val previous = chapterTarget(timed, position, false)
    val next = chapterTarget(timed, position, true)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconButton(enabled = previous != null, onClick = { previous?.let(seek) }) {
            Icon(painterResource(R.drawable.ic_previous), stringResource(R.string.chapter_back))
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            if (index >= 0) Text(stringResource(R.string.chapter_index, index + 1, timed.size),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(timed.getOrNull(index)?.text ?: stringResource(R.string.chapters),
                style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        IconButton(enabled = next != null, onClick = { next?.let(seek) }) {
            Icon(painterResource(R.drawable.ic_next), stringResource(R.string.chapter_forward))
        }
    }
}

@Composable
private fun EditionStamp(times: Bulletins.EditionTimes, playbackId: Int) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var open by rememberSaveable(playbackId) { mutableStateOf(false) }
    var now by remember(playbackId) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(playbackId) {
        while (true) {
            delay(15_000)
            now = System.currentTimeMillis()
        }
    }
    val dates = listOf(
        R.string.edition_published_at to times.published(),
        R.string.edition_updated_at to times.modified(),
        R.string.edition_downloaded_at to times.downloaded(),
        R.string.edition_checked_at to times.checked(),
        R.string.edition_pinned_at to times.pinned()
    ).filter { it.second > 0 }
    val (label, time) = dates.firstOrNull() ?: return
    fun exact(value: Long) = DateUtils.formatDateTime(context, value, DateUtils.FORMAT_SHOW_TIME or
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_YEAR or DateUtils.FORMAT_ABBREV_MONTH)
    val age = when {
        !Bulletins.EditionTimes.relative(time, now) -> exact(time)
        now - time < DateUtils.MINUTE_IN_MILLIS -> stringResource(R.string.queue_just_now)
        else -> DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
    TextButton(onClick = { open = true }, contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)) {
        Text(stringResource(R.string.edition_stamp, stringResource(label), age),
            modifier = Modifier.weight(1f, fill = false), style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center)
        Spacer(Modifier.width(4.dp))
        Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.edition_details), Modifier.size(16.dp))
    }
    if (open) EditorDialog(R.string.edition_details, { open = false }) {
        dates.forEach { (name, value) ->
            item {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(name), color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge)
                    Text(exact(value), style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        if (times.published() <= 0 || times.modified() <= 0) item {
            Text(stringResource(R.string.edition_available_dates),
                color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PlayerBadge(screen: PlayerScreen) {
    val label = when {
        screen.preview != null -> R.string.section_playing
        screen.preparing -> R.string.transport_loading
        screen.waitingForFocus -> R.string.player_waiting
        screen.playing -> R.string.playing_now
        else -> R.string.widget_paused
    }
    val number = screen.queue.indexOfFirst { it.active } + 1
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
        Surface(shape = MaterialTheme.shapes.extraLarge, color = if (screen.preview != null)
            MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primaryContainer) {
            Text(stringResource(label), Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }, style = MaterialTheme.typography.labelMedium)
        }
        if (number > 0 && screen.preview == null) Text(stringResource(R.string.widget_order, number, screen.queue.size),
            style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun PreviewControls(screen: PlayerScreen, position: Int, onReturn: () -> Unit) {
    val range = screen.preview ?: return
    val total = (range.to - range.from).coerceAtLeast(1)
    val elapsed = previewElapsed(position, range.from, total)
    val title = screen.sections.firstOrNull { it.start == range.from && it.end == range.to }?.label
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(listOfNotNull(stringResource(R.string.section_playing), title).joinToString(" · "),
                style = MaterialTheme.typography.titleMedium)
            LinearProgressIndicator(progress = { elapsed.toFloat() / total }, modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.tertiary)
            Text("${clockTime(elapsed / 1000)} / ${clockTime((total + 999) / 1000)}   ·   " +
                stringResource(R.string.preview_return, clockTime(screen.returnPosition / 1000)),
                style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onReturn, modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary)) {
                Icon(painterResource(R.drawable.ic_back), null)
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.player_stop_preview))
            }
        }
    }
}

@Composable
private fun PlaybackTimeline(screen: PlayerScreen, position: Int, chapters: List<Cue>, showSpeed: () -> Unit, seek: (Int) -> Unit) {
    val duration = screen.duration.coerceAtLeast(1)
    val progress = playbackSlider(screen.playbackId, screen.duration, position, seek = seek)
    val adColor = MaterialTheme.colorScheme.error
    val edgeColor = MaterialTheme.colorScheme.primary
    Canvas(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(5.dp)) {
        for (chapter in chapters) {
            val x = size.width * chapter.start.toFloat() / duration
            drawLine(edgeColor, Offset(x, 0f), Offset(x, size.height), 2.dp.toPx())
        }
        for (marker in screen.sections) {
            val left = size.width * marker.start.coerceIn(0, duration) / duration
            val right = size.width * marker.end.coerceIn(0, duration) / duration
            val width = (right - left).coerceAtLeast(4.dp.toPx()).coerceAtMost(size.width)
            drawRoundRect(
                if (marker.adId == null) edgeColor else adColor,
                Offset(left.coerceAtMost(size.width - width), 0f),
                Size(width, size.height),
                CornerRadius(size.height / 2),
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("${clockTime(progress / 1000)} / ${clockTime((screen.duration + 500) / 1000)}",
                style = MaterialTheme.typography.labelMedium)
            if (screen.excluded.isNotEmpty()) {
                val elapsed = reportTime(progress, screen.excluded)
                val total = reportTime(screen.duration, screen.excluded)
                Text("($elapsed / $total)", Modifier.clearAndSetSemantics {
                    contentDescription = "Report time, $elapsed of $total"
                }, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall)
            }
        }
        FilledTonalButton(onClick = showSpeed, enabled = screen.hasTrack) {
            Text(stringResource(R.string.player_speed, PlayerSettings.label(screen.speedOverride ?: screen.defaultSpeed)))
        }
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun DetectedSections(
    screen: PlayerScreen,
    position: Int,
    progress: AudioProfile.Progress?,
    onReturn: () -> Unit,
    preview: (SectionMarker) -> Unit,
    restore: (Int) -> Unit,
    skip: (Int) -> Unit,
) {
    var expanded by rememberSaveable(screen.playbackId) { mutableStateOf(false) }
    val empty = screen.sections.isEmpty()
    val complete = progress?.stage() == AudioProfile.Stage.COMPLETE
    val actionable = !empty || screen.preview != null
    val matched = screen.sections.count { it.matchedAd }
    val possible = screen.sections.count { it.adId != null && !it.matchedAd }
    val skipped = screen.sections.count { it.skipped }
    val summary = listOfNotNull(
        if (skipped > 0) stringResource(R.string.ad_skipped_count, skipped) else null,
        if (!empty && complete && matched + possible == 0) stringResource(R.string.scan_done) else null,
        if (matched > 0) pluralStringResource(R.plurals.player_matched_ads, matched, matched) else null,
        if (possible > 0) pluralStringResource(R.plurals.player_possible_ads, possible, possible) else null,
    ).joinToString(" · ")
    val title = if (empty) stringResource(if (complete) R.string.scan_done else R.string.section_title)
        else pluralStringResource(R.plurals.player_detected_sections, screen.sections.size, screen.sections.size)
    val open = if (actionable) Modifier.clickable(role = Role.Button,
        onClickLabel = stringResource(R.string.player_show_sections)) { expanded = true } else Modifier
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Row(Modifier.fillMaxWidth().then(open)
            .padding(horizontal = 14.dp, vertical = 8.dp).heightIn(min = 44.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (progress != null && progress.active()) {
                val description = stringResource(R.string.section_scan_progress)
                val ring = Modifier.size(22.dp).semantics { contentDescription = description }
                if (progress.measured()) {
                    CircularProgressIndicator(progress = { progress.percent() / 100f }, modifier = ring,
                        strokeWidth = 2.dp, trackColor = MaterialTheme.colorScheme.surfaceVariant)
                } else CircularProgressIndicator(modifier = ring, strokeWidth = 2.dp)
            } else Icon(painterResource(if (empty && complete) R.drawable.ic_check else R.drawable.ic_sections),
                null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.labelLarge)
                val scanning = progress != null && progress.stage() != AudioProfile.Stage.COMPLETE
                val detail = when {
                    empty && complete -> stringResource(R.string.section_scan_empty)
                    progress == null -> stringResource(R.string.no_scan_for_pin)
                    progress.stage() == AudioProfile.Stage.FAILED -> scanLabel(progress)
                    empty && progress.measured() -> stringResource(R.string.scan_percent, progress.percent())
                    empty -> stringResource(R.string.scan_in_progress)
                    scanning && summary.isNotEmpty() && progress.percent() >= 0 -> "$summary · ${progress.percent()}%"
                    scanning -> scanLabel(progress)
                    else -> summary
                }
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (actionable) Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(20.dp))
        }
    }
    if (!expanded) return
    ModalBottomSheet(onDismissRequest = { expanded = false }) {
        if (screen.preview != null) PreviewControls(screen, position, onReturn)
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { expanded = false }) { Text(stringResource(R.string.player_hide_sections)) }
            }
            if (summary.isNotEmpty()) Text(summary)
            if (progress != null && (screen.sections.isEmpty() || progress.stage() != AudioProfile.Stage.COMPLETE)) {
                SectionScanStatus(progress)
            }
            SectionActions(screen, position, preview, restore, skip)
        }
    }
}

@Composable
private fun SectionActions(screen: PlayerScreen, position: Int, preview: (SectionMarker) -> Unit,
    restore: (Int) -> Unit, skip: (Int) -> Unit) {
    for (marker in screen.sections) {
        val active = screen.preview?.let { it.from == marker.start && it.to == marker.end } == true
        HorizontalDivider()
        Text(marker.label, style = MaterialTheme.typography.titleSmall)
        Text("${clockTime(marker.start / 1000)}–${clockTime((marker.end + 500) / 1000)} · ${marker.detail}",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = { preview(marker) },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = if (active) ButtonDefaults.buttonColors() else ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
            ) {
                Icon(
                    painterResource(if (active) R.drawable.ic_back else R.drawable.ic_play),
                    contentDescription = null,
                    modifier = Modifier.size(ButtonDefaults.IconSize),
                )
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(stringResource(if (active) R.string.player_stop_preview else R.string.player_preview))
            }
            marker.adId?.let { id ->
                if (marker.skipped) TextButton(onClick = { restore(id) }) { Text("Undo skip") }
                else if (position in marker.start until marker.end) {
                    TextButton(onClick = { skip(id) }) { Text("Skip section") }
                }
            }
        }
    }
}

@Composable
private fun DownloadProgress(status: String, cancel: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(status, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = cancel) { Text(stringResource(android.R.string.cancel)) }
        }
        LinearProgressIndicator(Modifier.fillMaxWidth())
    }
}

@Composable
private fun scanLabel(progress: AudioProfile.Progress): String {
    val label = when (progress.stage()) {
        AudioProfile.Stage.AUDIO -> R.string.checking_audio
        AudioProfile.Stage.PREPARING -> R.string.section_scan_preparing
        AudioProfile.Stage.OPENING -> R.string.section_scan_opening
        AudioProfile.Stage.CLOSING -> R.string.section_scan_closing
        AudioProfile.Stage.ADS_AND_OUTRO -> R.string.section_scan_ads_and_outro
        AudioProfile.Stage.ADS -> R.string.section_scan_ads
        AudioProfile.Stage.FINISHING -> R.string.section_scan_finishing
        AudioProfile.Stage.FAILED -> R.string.section_scan_failed
        AudioProfile.Stage.COMPLETE -> R.string.section_scan_empty
    }
    return stringResource(label)
}

@Composable
private fun SectionScanStatus(progress: AudioProfile.Progress) {
    val label = scanLabel(progress)
    val active = progress.active()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (active) {
            val description = if (progress.percent() >= 0) stringResource(R.string.section_scan_progress) else label
            val indicator = Modifier.fillMaxWidth().semantics { contentDescription = description }
            val track = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.18f)
            if (progress.percent() >= 0) {
                LinearProgressIndicator(progress = { progress.percent() / 100f }, modifier = indicator, trackColor = track)
            } else LinearProgressIndicator(modifier = indicator, trackColor = track)
        }
    }
}

@Composable
private fun DownloadSummary(storage: Bulletins.Storage, ready: Boolean, manage: () -> Unit, download: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val saved = Formatter.formatFileSize(context, storage.savedBytes())
    val estimated = Formatter.formatFileSize(context, storage.estimatedBytes())
    val hint = downloadHint(storage, saved, estimated)
    FlowRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.clickable(role = Role.Button, onClickLabel = stringResource(R.string.downloads_title)) {
            manage()
        }.heightIn(min = 48.dp).padding(end = 12.dp, top = 4.dp, bottom = 4.dp),
            verticalArrangement = Arrangement.Center) {
            Text(stringResource(R.string.manage_downloads, saved), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            if (hint != null) Text(stringResource(hint, estimated), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onClick = download, enabled = ready, modifier = Modifier.heightIn(min = 48.dp)) {
            ActionLabel(R.drawable.ic_download, stringResource(R.string.queue_download))
        }
    }
}

// Compare the displayed sizes because Android rounds file sizes for the current locale.
internal fun downloadHint(storage: Bulletins.Storage, saved: String, estimated: String): Int? = when {
    storage.unknownSources() > 0 -> R.string.queue_incomplete_size
    storage.estimatedBytes() > 0 && saved != estimated -> R.string.queue_estimate
    else -> null
}

@Composable
private fun SourceRow(entry: QueueEntry, artworkLink: Boolean, modifier: Modifier, playNext: (() -> Unit)?, controls: @Composable () -> Unit, play: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val secondary = if (entry.active) colors.onPrimaryContainer else colors.onSurfaceVariant
    Surface(modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (entry.active) colors.primaryContainer else colors.surfaceContainerLow,
    ) {
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button,
                onClickLabel = stringResource(
                    if (entry.canResume) R.string.queue_resume else R.string.queue_play, entry.source.title),
                onClick = { play(PlaybackActions.queueAction(entry.canResume)) })
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.artworkAction(entry.source.takeIf { artworkLink })) {
                SourceCover(entry.source, 52)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    Text(entry.source.title, Modifier.padding(end = 8.dp), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold)
                    if (entry.seconds > 0) {
                        val duration = if (entry.updated == null)
                            stringResource(R.string.queue_typical, (entry.seconds / 60).coerceAtLeast(1))
                        else clockTime(entry.seconds)
                        Text(duration, style = MaterialTheme.typography.labelLarge, color = secondary)
                    }
                }
                if (entry.source.description.isNotBlank()) {
                    Text(entry.source.description, style = MaterialTheme.typography.bodyMedium, color = secondary)
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                    itemVerticalAlignment = Alignment.CenterVertically) {
                    val badge = when (entry.label) {
                        R.string.queue_current -> colors.primary
                        R.string.queue_progress -> colors.tertiaryContainer
                        R.string.saved_label -> colors.secondaryContainer
                        R.string.queue_unavailable -> colors.errorContainer
                        else -> colors.surfaceContainerHighest
                    }
                    Surface(color = badge, shape = MaterialTheme.shapes.small) {
                        Text(stringResource(entry.label), Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            style = MaterialTheme.typography.labelMedium)
                    }
                    entry.updated?.let { updated ->
                        val now = System.currentTimeMillis()
                        val age = if (now - updated in 0 until DateUtils.MINUTE_IN_MILLIS)
                            stringResource(R.string.queue_just_now)
                        else DateUtils.getRelativeTimeSpanString(updated, now, DateUtils.MINUTE_IN_MILLIS,
                            DateUtils.FORMAT_ABBREV_RELATIVE).toString()
                        Text(stringResource(R.string.queue_edition, age),
                            style = MaterialTheme.typography.bodySmall, color = secondary)
                    }
                }
                if (entry.updated != null && !entry.active) FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (playNext != null) FilledTonalButton(onClick = playNext) {
                        Text(stringResource(R.string.play_next))
                    }
                    TextButton(onClick = { play(PlaybackActions.REPLAY) }) {
                        Text(stringResource(R.string.replay_saved))
                    }
                }
            }
            controls()
        }
    }
}

internal fun clockTime(seconds: Int): String =
    String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60)


@Composable
private fun Modifier.artworkAction(source: SourceCatalog.Source?): Modifier {
    if (source == null) return this
    val context = androidx.compose.ui.platform.LocalContext.current
    val label = stringResource(R.string.open_artwork, source.title)
    return this.semantics { contentDescription = label }.clickable(role = Role.Button) {
        context.startActivity(Intent(context, SourcesActivity::class.java).putExtra(SourcesActivity.DETAIL, source.id))
    }
}

// Measure the actual text and sections first. Scrolling is only needed if even the smallest
// cover and the controls no longer fit between the tabs and the transport bar.
@Composable
private fun PlayerContent(cover: Bitmap?, source: SourceCatalog.Source?, details: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        val viewport = constraints.maxHeight
        if (maxWidth >= 500.dp && maxWidth > maxHeight * 1.35f) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                val side = minOf(this@BoxWithConstraints.maxHeight - 12.dp, this@BoxWithConstraints.maxWidth * 0.4f).value.toInt()
                if (side >= 64) Cover(cover, side, Modifier.artworkAction(source))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp), content = details)
            }
            return@BoxWithConstraints
        }
        androidx.compose.ui.layout.Layout(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            content = {
                Cover(cover, 480, Modifier.artworkAction(source))
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp), content = details)
            }
        ) { children, bounds ->
            val info = children[1].measure(bounds.copy(minHeight = 0))
            val gap = 10.dp.roundToPx()
            val size = playerCoverSize(viewport, bounds.maxWidth, info.height, gap)
            val image = children[0].measure(androidx.compose.ui.unit.Constraints.fixed(size, size))
            val height = maxOf(viewport, size + info.height + 3 * gap)
            layout(bounds.maxWidth, height) {
                val top = (height - info.height - size - gap) / 2
                image.placeRelative((bounds.maxWidth - size) / 2, top)
                info.placeRelative(0, height - info.height - gap)
            }
        }
    }
}

internal fun playerCoverSize(viewport: Int, width: Int, details: Int, gap: Int): Int =
    (viewport - details - 3 * gap).coerceIn(minOf(width, 8 * gap), minOf(width, 48 * gap))
