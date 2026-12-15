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

private data class DownloadRow(
    val file: SavedDownload,
    val source: SourceCatalog.Source?,
    val matched: Int?,
    val possible: Int,
) {
    val title get() = source?.title ?: file.id()
}

class DownloadsActivity : ComponentActivity() {
    private var rows by mutableStateOf(emptyList<DownloadRow>())
    private var busy by mutableStateOf(false)
    private var message by mutableIntStateOf(0)
    private var service by mutableStateOf<PlaybackService?>(null)
    private val bulletins by lazy { Bulletins(applicationContext) }
    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName, binder: IBinder) {
            service = (binder as PlaybackService.LocalBinder).service()
            if (service?.canCancelDownload() == true) lifecycleScope.launch {
                while (service?.canCancelDownload() == true || busy) delay(500)
                update(emptyList(), false)
            }
        }
        override fun onServiceDisconnected(name: ComponentName) { service = null }
    }
    private var bound = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        bound = bindService(Intent(this, PlaybackService::class.java), connection, BIND_AUTO_CREATE)
        headlinesContent {
            HeadlinesScreen(stringResource(R.string.downloads_title), navigation = { BackControl(::finish) }) {
                val work by OfflineJob.state.collectAsState()
                LaunchedEffect(work.running) {
                    if (!work.running && work.message != 0) {
                        while (busy) delay(100)
                        update(emptyList(), false)
                    }
                }
                DownloadList(rows, busy || work.running, work.percent,
                    if (work.running || message == 0) work.message else message,
                    work.candidates, service != null, ::update)
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!busy) update(emptyList(), false)
    }

    override fun onDestroy() {
        if (bound) unbindService(connection)
        super.onDestroy()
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
                message = if (OfflineJob.rescan(this, targets.single().file)) 0 else R.string.downloads_changed
                return
            }
            player.prepareRemoval(targets.map { it.file.id() }.toSet())
        }
        busy = true
        message = 0
        val catalog = SourceCatalog.get(this)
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
                rows = withContext(Dispatchers.IO) {
                    SavedDownload.list(filesDir).map { file ->
                        val source = catalog.find(file.id())
                        val profile = source?.let { bulletins.saved(it) }?.let {
                            AudioProfileCache.read(cacheDir, file.id(), DownloadAnalysis.key(it))
                        }
                        val matched = profile?.ads?.count { it.matchedPattern }
                        DownloadRow(file, source, matched, (profile?.ads?.size ?: 0) - (matched ?: 0))
                    }
                }
            } catch (_: IOException) {
                message = R.string.downloads_changed
            } catch (_: IllegalStateException) {
                message = R.string.downloads_changed
            } finally {
                busy = false
            }
        }
    }
}

@Composable
private fun DownloadList(
    rows: List<DownloadRow>, busy: Boolean, percent: Int, message: Int, candidates: Int, connected: Boolean,
    update: (List<DownloadRow>, Boolean) -> Unit,
) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<List<DownloadRow>>(emptyList()) }
    val enabled = !busy && connected
    Column {
        if (busy && percent >= 0) {
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        } else if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message != 0) Text(if (candidates > 0) stringResource(R.string.scan_early,
            pluralStringResource(R.plurals.player_possible_ads, candidates, candidates)) else stringResource(message), Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SectionTitle(pluralStringResource(R.plurals.saved_editions, rows.size, rows.size,
                    Formatter.formatFileSize(context, rows.sumOf { it.file.bytes() })))
                Spacer(Modifier.height(6.dp))
                Text(stringResource(if (rows.isEmpty() && !busy) R.string.downloads_empty else R.string.downloads_detail),
                    style = MaterialTheme.typography.bodyMedium)
                if (rows.isNotEmpty()) {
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
                            row.matched == null -> stringResource(R.string.unscanned)
                            row.matched + row.possible == 0 -> stringResource(R.string.no_ads)
                            else -> stringResource(R.string.scan_counts, row.matched, row.possible)
                        }, style = MaterialTheme.typography.bodyMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
