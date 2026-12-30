package uk.headlines.app

import android.content.ComponentName
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.IBinder
import android.text.format.Formatter
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.text.DateFormat
import java.util.Date

private data class Recovery(val file: PinnedAudio.Loose, val source: SourceCatalog.Source?)
private enum class RecoveryAction { Restore, Export, Delete }

private data class DownloadRow(
    val file: SavedDownload,
    val source: SourceCatalog.Source?,
    val candidate: PinnedAudio.Pin?,
    val scanAds: Boolean,
    val matched: Int?,
    val possible: Int,
    val listeningState: Int?,
) {
    val title get() = source?.title ?: file.id()
}

class DownloadsActivity : ComponentActivity() {
    private var service by mutableStateOf<PlaybackService?>(null)
    private val library = LibraryState(this) { service }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = (binder as PlaybackService.LocalBinder).service()
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null }
    }
    private var bound = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
        headlinesContent {
            library.Screen { target ->
                if (target == Destination.Sources) startActivity(Intent(this, SourcesActivity::class.java))
                finish()
            }
        }
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
    }

}

internal class LibraryState(private val host: ComponentActivity, private val connected: () -> PlaybackService?) {
    private val applicationContext get() = host.applicationContext
    private val filesDir get() = host.filesDir
    private val cacheDir get() = host.cacheDir
    private val lifecycleScope get() = host.lifecycleScope
    private val service get() = connected()
    private var rows by mutableStateOf(emptyList<DownloadRow>())
    private var busy by mutableStateOf(false)
    private var loaded by mutableStateOf(false)
    private var refreshing by mutableStateOf(false)
    private var message by mutableIntStateOf(0)
    private val storage by lazy { PinnedAudio(filesDir, PinnedAudio.LIMIT) }
    private var pins by mutableStateOf(emptyList<PinnedAudio.Pin>())
    private var recovery by mutableStateOf(emptyList<Recovery>())
    private var usage by mutableLongStateOf(0)
    private val bulletins by lazy { Bulletins(applicationContext) }

    @Composable
    fun Screen(navigate: (Destination) -> Unit) {
        androidx.activity.compose.BackHandler { navigate(Destination.Home) }
        HeadlinesScreen(stringResource(R.string.library), navigation = { BackControl { navigate(Destination.Home) } },
            bottomBar = { AppNavigation(Destination.Library) { if (it != Destination.Library) navigate(it) } }) {
            val work by OfflineJob.state.collectAsState()
            LaunchedEffect(service, work.running) {
                if (service != null && !work.running) {
                    if (!busy) update(emptyList(), false)
                    if (service?.canCancelDownload() == true) {
                        while (service?.canCancelDownload() == true || busy) delay(300)
                        update(emptyList(), false)
                    }
                }
            }
            DownloadList(rows, !loaded || (busy && !refreshing) || work.running, work.percent,
                if (work.running || message == 0) work.message else message,
                work.candidates, service != null && !busy, pins, usage, recovery, ::recover, ::changePin, ::update)
        }
    }

    private suspend fun reloadPins() {
        val snapshot = withContext(Dispatchers.IO) {
            val catalog = SourceCatalog.get(applicationContext)
            Triple(storage.list(), storage.usage(), storage.looseFiles().map {
                Recovery(it, it.original()?.let { item -> catalog.find(item.id()) })
            })
        }
        pins = snapshot.first
        usage = snapshot.second
        recovery = snapshot.third
    }

    private fun recover(row: Recovery, action: RecoveryAction, uri: android.net.Uri?) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    when (action) {
                        RecoveryAction.Restore -> row.source?.let {
                            storage.restore(row.file, it.title, it.provider)
                        } == true
                        RecoveryAction.Export -> uri != null && host.contentResolver.openOutputStream(uri)?.use {
                            storage.export(row.file, it)
                        } == true
                        RecoveryAction.Delete -> storage.discard(row.file)
                    }
                }
                reloadPins()
                message = when {
                    !success -> R.string.pin_error
                    action == RecoveryAction.Export -> R.string.pin_exported
                    action == RecoveryAction.Restore -> R.string.pin_restored
                    else -> 0
                }
            } catch (_: IOException) {
                message = R.string.pin_error
            } catch (_: SecurityException) {
                message = R.string.pin_error
            } finally {
                busy = false
            }
        }
    }

    private fun changePin(pin: PinnedAudio.Pin, remove: Boolean) {
        if (busy) return
        if (remove) service?.removingPin(pin.item())
        busy = true
        lifecycleScope.launch {
            try {
                val changed = withContext(Dispatchers.IO) {
                    if (remove) storage.remove(pin)
                    else SourceCatalog.get(applicationContext).find(pin.item().id())?.let {
                        bulletins.pinSaved(it, pin, PinnedAudio.LIMIT)
                    } == true
                }
                reloadPins()
                message = if (changed) 0 else R.string.pin_error
            } catch (_: IOException) {
                message = R.string.pin_error
            } finally {
                busy = false
            }
        }
    }

    private fun update(targets: List<DownloadRow>, rescan: Boolean) {
        if (busy) return
        if (targets.isNotEmpty()) {
            val player = service ?: return
            if (player.canCancelDownload()) {
                message = R.string.downloads_wait
                return
            }
            if (rescan) {
                message = if (OfflineJob.rescan(host, targets.single().file)) 0 else R.string.downloads_changed
                return
            }
            player.prepareRemoval(targets.map { it.file.id() }.toSet())
        }
        refreshing = targets.isEmpty()
        busy = true
        message = 0
        val catalog = SourceCatalog.get(host)
        lifecycleScope.launch {
            try {
                val success = withContext(Dispatchers.IO) {
                    targets.map { bulletins.remove(it.file) }.all { it }
                }
                if (targets.isNotEmpty()) service?.downloadsChanged()
                message = when {
                    !success -> R.string.downloads_changed
                    targets.isNotEmpty() -> R.string.downloads_removed
                    else -> 0
                }
                reloadPins()
                rows = withContext(Dispatchers.IO) {
                    val preferences = PlayerSettings(applicationContext).values
                    SavedDownload.list(filesDir).map { file ->
                        val source = catalog.find(file.id())
                        val episode = source?.let { bulletins.saved(it) }
                        val state = episode?.let {
                            val id = it.source.id
                            val checkpoint = preferences.getString("position.$id", null)
                            val heard = ListeningHistory.read(preferences.getStringSet("history.$id", null),
                                preferences.getString("heard.$id", null))
                            when {
                                EditionPosition.restore(checkpoint, it.editionKey, it.listeningId, Int.MAX_VALUE) > 0 ->
                                    R.string.queue_progress
                                it.listeningId in heard -> R.string.heard
                                else -> null
                            }
                        }
                        val scanAds = source?.let { DownloadAnalysis.scanAds(applicationContext, it) } ?: true
                        val profile = episode?.let {
                            AudioProfileCache.read(cacheDir, file.id(), DownloadAnalysis.key(it, scanAds))
                        }
                        val matched = profile?.ads?.count { it.matchedPattern }
                        DownloadRow(file, source, source?.let { bulletins.pinCandidate(it) }?.takeIf { it.item() == file }, scanAds, matched, (profile?.ads?.size ?: 0) - (matched ?: 0), state)
                    }
                }
            } catch (_: IOException) {
                message = R.string.downloads_changed
            } catch (_: IllegalStateException) {
                message = R.string.downloads_changed
            } finally {
                loaded = true
                refreshing = false
                busy = false
            }
        }
    }
}

@Composable
private fun DownloadList(
    rows: List<DownloadRow>, busy: Boolean, percent: Int, message: Int, candidates: Int, connected: Boolean,
    pins: List<PinnedAudio.Pin>, usage: Long, recovery: List<Recovery>,
    recover: (Recovery, RecoveryAction, android.net.Uri?) -> Unit,
    changePin: (PinnedAudio.Pin, Boolean) -> Unit,
    update: (List<DownloadRow>, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var discard by remember { mutableStateOf<Recovery?>(null) }
    discard?.let { row ->
        AlertDialog(onDismissRequest = { discard = null },
            title = { Text(stringResource(R.string.pin_delete_title)) },
            text = { Text(stringResource(R.string.pin_delete_body, row.file.name())) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { discard = null; recover(row, RecoveryAction.Delete, null) }) {
                    Text(stringResource(R.string.pin_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { discard = null }) { Text(stringResource(android.R.string.cancel)) }
            })
    }
    var exportRow by remember { mutableStateOf<Recovery?>(null) }
    val save = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("audio/mpeg")
    ) { uri ->
        if (uri != null) exportRow?.let { recover(it, RecoveryAction.Export, uri) }
        exportRow = null
    }
    var selection by remember { mutableStateOf<Pair<PinnedAudio.Pin, Boolean>?>(null) }
    selection?.let { (pin, remove) ->
        AlertDialog(onDismissRequest = { selection = null },
            title = { Text(stringResource(if (remove) R.string.pin_remove else R.string.pin_confirm, pin.title())) },
            confirmButton = {
                TextButton(enabled = !busy, onClick = { selection = null; changePin(pin, remove) }) {
                    Text(stringResource(if (remove) R.string.unpin else R.string.pin_audio))
                }
            },
            dismissButton = {
                TextButton(onClick = { selection = null }) { Text(stringResource(android.R.string.cancel)) }
            })
    }
    var pending by remember { mutableStateOf<List<DownloadRow>>(emptyList()) }
    val enabled = !busy && connected
    var page by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    var managing by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val downloadsList = androidx.compose.foundation.lazy.rememberLazyListState()
    val pinnedList = androidx.compose.foundation.lazy.rememberLazyListState()
    val historyList = androidx.compose.foundation.lazy.rememberLazyListState()
    Column {
        SecondaryScrollableTabRow(selectedTabIndex = page, edgePadding = 4.dp) {
            listOf(R.string.downloads_title, R.string.tab_pinned, R.string.tab_history).forEachIndexed { index, label ->
                Tab(selected = page == index, onClick = { page = index }, text = { Text(stringResource(label)) })
            }
        }
        if (busy && percent >= 0) {
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        } else if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message != 0) Text(if (candidates > 0) stringResource(R.string.scan_early,
            pluralStringResource(R.plurals.player_possible_ads, candidates, candidates)) else stringResource(message), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        if (page == 2) {
            val played = rows.filter { it.listeningState != null }
            LazyColumn(state = historyList, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                item {
                    val stats = remember(rows) {
                        val catalog = SourceCatalog.get(context)
                        PlayerSettings(context).values.all.mapNotNull { (key, value) ->
                            if (!key.startsWith("listened_ms.") || value !is Long || value <= 0) null
                            else catalog.find(key.substringAfter('.'))?.title?.let { it to value }
                        }.sortedByDescending { it.second }
                    }
                    if (stats.isNotEmpty() || played.isNotEmpty()) {
                        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (stats.isNotEmpty()) {
                                    Text(stringResource(R.string.listened_time,
                                        android.text.format.DateUtils.formatElapsedTime(stats.sumOf { it.second } / 1000)),
                                        style = MaterialTheme.typography.titleLarge)
                                    Text(stringResource(R.string.most_played, stats.first().first),
                                        style = MaterialTheme.typography.bodyMedium)
                                }
                                val finished = played.count { it.listeningState == R.string.heard }
                                if (played.isNotEmpty()) Text(stringResource(R.string.saved_stats, finished, played.size - finished),
                                    style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }
                if (played.isEmpty() && !busy) item { EmptyState(R.string.nothing_played, R.string.history_empty, R.drawable.ic_play) }
                items(played, key = { it.file.id() }) { row ->
                    val resume = row.listeningState == R.string.queue_progress
                    Card(Modifier.fillMaxWidth()) {
                        Row(Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            row.source?.let { SourceCover(it, 44) }
                            Column(Modifier.weight(1f)) {
                                Text(row.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(requireNotNull(row.listeningState)), style = MaterialTheme.typography.labelMedium)
                                TextButton(enabled = enabled, onClick = {
                                    PlaybackActions.startSource(context, row.file.id(),
                                        if (resume) PlaybackActions.RESUME else PlaybackActions.REPLAY)
                                }) { Text(stringResource(if (resume) R.string.schedule_resume else R.string.replay_saved)) }
                            }
                        }
                    }
                }
                if (played.isNotEmpty()) item {
                    Text(stringResource(R.string.saved_history), style = MaterialTheme.typography.bodySmall)
                }
            }
        } else if (page == 1) LazyColumn(state = pinnedList,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                if (pins.isEmpty() && recovery.isEmpty() && busy) return@item
                if (pins.isEmpty() && recovery.isEmpty()) EmptyState(R.string.nothing_pinned, R.string.pin_hint, R.drawable.ic_download)
                else {
                    Text(stringResource(R.string.pin_usage, Formatter.formatFileSize(context, usage),
                        Formatter.formatFileSize(context, PinnedAudio.LIMIT)), style = MaterialTheme.typography.labelLarge)
                    LinearProgressIndicator(progress = { usage.toFloat() / PinnedAudio.LIMIT },
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                }
            }
            items(recovery) { row ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.pin_missing), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary)
                        Text(row.source?.title ?: row.file.name(), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.saved_file, Formatter.formatFileSize(context, row.file.bytes()),
                            DateFormat.getDateTimeInstance().format(Date(row.file.original()?.savedAt() ?: row.file.modified()))))
                        Text(stringResource(if (row.source != null) R.string.pin_repair_hint else R.string.pin_export_hint),
                            style = MaterialTheme.typography.bodyMedium)
                        FlowRow {
                            if (row.source != null) FilledTonalButton(enabled = enabled, onClick = {
                                recover(row, RecoveryAction.Restore, null)
                            }) { Text(stringResource(R.string.pin_restore)) }
                            TextButton(enabled = enabled, onClick = {
                                exportRow = row
                                save.launch(row.file.name())
                            }) { Text(stringResource(R.string.pin_export)) }
                            TextButton(enabled = enabled, onClick = { discard = row }) {
                                Text(stringResource(R.string.pin_delete), color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
            items(pins) { pin ->
                val file = pin.item()
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(pin.title(), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.saved_file, Formatter.formatFileSize(context, file.bytes()),
                            DateFormat.getDateTimeInstance().format(Date(file.savedAt()))))
                        FlowRow {
                            FilledTonalButton(enabled = enabled, onClick = {
                                context.startForegroundService(Intent(context, PlaybackService::class.java)
                                    .setAction(PlaybackService.PIN).putExtra(PlaybackActions.SOURCE_ID, file.id())
                                    .putExtra("bytes", file.bytes()).putExtra("saved", file.savedAt()))
                            }) { Text(stringResource(R.string.pin_play)) }
                            TextButton(enabled = enabled, onClick = { selection = pin to true }) {
                                Text(stringResource(R.string.unpin))
                            }
                        }
                    }
                }
            }
        } else LazyColumn(state = downloadsList, contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (rows.isEmpty() && !busy) item {
                EmptyState(R.string.nothing_saved, R.string.downloads_empty, R.drawable.ic_download)
            }
            if (rows.isNotEmpty()) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(pluralStringResource(R.plurals.saved_editions, rows.size, rows.size,
                        Formatter.formatFileSize(context, rows.sumOf { it.file.bytes() })),
                        Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { managing = !managing }) {
                        Text(stringResource(if (managing) R.string.close_editor else R.string.manage_library))
                    }
                }
                if (managing) {
                    Text(stringResource(R.string.downloads_detail), style = MaterialTheme.typography.bodyMedium)
                    TextButton(onClick = { pending = rows }, enabled = enabled) {
                        Text(stringResource(R.string.clear_downloads), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            items(rows, key = { it.file.id() }) { row ->
                Card(shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            row.source?.let { SourceCover(it, 44) }
                            Column {
                                Text(row.title, style = MaterialTheme.typography.titleMedium)
                                Text(stringResource(R.string.saved_file,
                                    Formatter.formatFileSize(context, row.file.bytes()),
                                    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(row.file.savedAt()))),
                                    style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        Text(when {
                            !row.scanAds -> stringResource(R.string.scan_disabled)
                            row.matched == null -> stringResource(R.string.unscanned)
                            row.matched + row.possible == 0 -> stringResource(R.string.no_ads)
                            else -> stringResource(R.string.scan_counts, row.matched, row.possible)
                        }, style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.candidate?.takeUnless { it in pins }?.let { candidate ->
                                TextButton(enabled = enabled, onClick = { selection = candidate to false }) {
                                    Text(stringResource(R.string.pin_audio))
                                }
                            }
                            if (row.source != null) FilledTonalButton(onClick = { update(listOf(row), true) }, enabled = enabled) {
                                Text(stringResource(R.string.rescan))
                            }
                            TextButton(onClick = { pending = listOf(row) }, enabled = enabled) {
                                Text(stringResource(R.string.remove_download))
                            }
                        }
                    }
                }
            }
        }
    }
    if (pending.isNotEmpty()) AlertDialog(
        onDismissRequest = { pending = emptyList() },
        title = { Text(if (pending.size == 1) stringResource(R.string.remove_edition, pending.first().title)
            else stringResource(R.string.clear_downloads)) },
        text = { Text(stringResource(R.string.remove_download_detail)) },
        confirmButton = {
            Button(onClick = { update(pending, false); pending = emptyList() }, enabled = enabled,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
                Text(stringResource(R.string.remove_download))
            }
        },
        dismissButton = { TextButton(onClick = { pending = emptyList() }) { Text(stringResource(android.R.string.cancel)) } },
    )
}
