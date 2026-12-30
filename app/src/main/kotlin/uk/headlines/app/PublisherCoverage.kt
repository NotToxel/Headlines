package uk.headlines.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal enum class Coverage(val label: Int) {
    Both(R.string.coverage_both), Transcript(R.string.transcript), Chapters(R.string.chapters),
    Neither(R.string.coverage_none), Failed(R.string.coverage_failed), Unsupported(R.string.coverage_other)
}

internal fun coverage(transcript: String, chapters: String) = when {
    transcript.isNotBlank() && chapters.isNotBlank() -> Coverage.Both
    transcript.isNotBlank() -> Coverage.Transcript
    chapters.isNotBlank() -> Coverage.Chapters
    else -> Coverage.Neither
}

@Composable
internal fun PublisherCoverage(listings: List<SourceListing>, bulletins: Bulletins, close: () -> Unit) {
    val sources = remember(listings) { listings.map { it.source }.sortedBy { it.title.lowercase() } }
    val feeds = remember(sources) { sources.filter { it.format == SourceCatalog.Format.RSS }.groupBy { it.url } }
    val results = remember(feeds) { mutableStateMapOf<String, Coverage>() }
    var checking by remember { mutableStateOf(false) }
    if (checking) {
        val cancel = remember { DownloadCancellation() }
        DisposableEffect(cancel) { onDispose { cancel.cancel() } }
        LaunchedEffect(feeds) {
            val slots = Semaphore(3)
            coroutineScope {
                for (url in feeds.keys) launch {
                    slots.withPermit {
                        results[url] = withContext(Dispatchers.IO) {
                            try {
                                val episode = bulletins.latestFeedAudio(url, cancel)
                                coverage(episode.transcript, episode.chapters)
                            } catch (e: CancellationException) { throw e }
                            catch (_: Exception) { Coverage.Failed }
                        }
                    }
                }
            }
            checking = false
        }
    }
    AlertDialog(onDismissRequest = close, title = { Text(stringResource(R.string.publisher_text)) },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text(stringResource(R.string.coverage_intro, feeds.size))
                    if (checking) LinearProgressIndicator(progress = { results.size.toFloat() / feeds.size },
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp))
                }
                for (status in Coverage.entries) {
                    val group = sources.filter {
                        if (it.format == SourceCatalog.Format.RSS) results[it.url] == status
                        else status == Coverage.Unsupported
                    }
                    if (group.isEmpty()) continue
                    item {
                        Text(stringResource(status.label) + " (" + group.size + ")",
                            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    items(group, key = { it.id }) { Text(it.title, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = feeds.isNotEmpty(), onClick = {
                if (!checking) results.clear()
                checking = !checking
            }) {
                Text(stringResource(if (checking) android.R.string.cancel else R.string.coverage_check))
            }
        },
        dismissButton = { TextButton(onClick = close) { Text(stringResource(android.R.string.ok)) } })
}
