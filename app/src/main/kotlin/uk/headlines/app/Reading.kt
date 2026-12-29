package uk.headlines.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@Composable
internal fun Reading(links: Bulletins.Links?, position: Int, seek: (Long) -> Unit) {
    if (links == null) return
    val context = LocalContext.current
    var kind by remember(links) { mutableStateOf<String?>(null) }
    FlowRow {
        if (links.chapters().isNotEmpty()) TextButton(onClick = { kind = "chapters" }) {
            Text(stringResource(R.string.chapters))
        }
        if (links.transcript().isNotEmpty()) TextButton(onClick = { kind = "transcript" }) {
            Text(stringResource(R.string.transcript))
        }
    }
    val selected = kind ?: return
    val chapters = selected == "chapters"
    val cues by produceState<List<Cue>?>(null, links, selected) {
        value = withContext(Dispatchers.IO) {
            val url = if (chapters) links.chapters() else links.transcript()
            val key = java.util.UUID.nameUUIDFromBytes((links.key() + "|" + url).toByteArray())
            val file = File(context.cacheDir, "reading-$key")
            try {
                val body = if (file.isFile) file.readText() else PublisherText.fetch(url)
                val parsed = if (chapters) PublisherText.chapters(body) else PublisherText.transcript(body)
                if (parsed.isNotEmpty() && !file.exists()) {
                    runCatching {
                        val pending = File.createTempFile("reading-", ".part", context.cacheDir)
                        try {
                            pending.writeText(body)
                            pending.renameTo(file)
                        } finally {
                            pending.delete()
                        }
                    }
                }
                parsed
            } catch (_: Exception) {
                emptyList()
            }
        }
    }
    val rows = cues.orEmpty()
    val active = rows.indexOfLast { it.start >= 0 && it.start <= position && position < it.end }
    val list = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(active, follow) { if (follow && active >= 0) list.scrollToItem(active) }
    AlertDialog(onDismissRequest = { kind = null },
        title = { Text(stringResource(if (chapters) R.string.chapters else R.string.transcript)) },
        text = {
            when {
                cues == null -> CircularProgressIndicator()
                rows.isEmpty() -> Text(stringResource(R.string.reading_failed))
                else -> LazyColumn(state = list, modifier = Modifier.heightIn(max = 420.dp)) {
                    itemsIndexed(rows) { index, cue ->
                        if (cue.start < 0) Text(cue.text, Modifier.padding(vertical = 6.dp))
                        else TextButton(onClick = { seek(cue.start) }, modifier = Modifier.fillMaxWidth()) {
                            Text(android.text.format.DateUtils.formatElapsedTime(cue.start / 1000) + "  " + cue.text,
                                Modifier.fillMaxWidth(), color = if (active == index) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (rows.firstOrNull()?.start?.let { it >= 0 } == true) TextButton(onClick = { follow = !follow }) {
                Text(stringResource(if (follow) R.string.read_freely else R.string.follow_audio))
            }
        },
        confirmButton = { TextButton(onClick = { kind = null }) { Text(stringResource(android.R.string.ok)) } })
}
