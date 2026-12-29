package uk.headlines.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.content.edit
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.os.Build
import android.os.ParcelFileDescriptor
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

private fun canTranscribe(context: android.content.Context, duration: Int): Boolean =
    Build.VERSION.SDK_INT >= 33 && duration in 1..1_800_000 &&
        SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

@Composable
internal fun transcriptAvailable(links: Bulletins.Links?, duration: Int): Boolean {
    if (links == null) return false
    val context = LocalContext.current
    if (links.transcript().isNotBlank() || remember(duration) { canTranscribe(context, duration) }) return true
    val cached by produceState(false, links, duration) {
        value = withContext(Dispatchers.IO) {
            val cache = ReadingCache(context.cacheDir, links.key())
            cache.generated(duration).isNotEmpty() || cache.legacy().isNotEmpty()
        }
    }
    return cached
}

@Composable
internal fun Reading(links: Bulletins.Links?, position: Int, duration: Int,
    chapters: Boolean, updateChapters: (List<Cue>) -> Unit,
    pauses: () -> List<Int>, input: () -> ParcelFileDescriptor, seek: (Long) -> Unit) {
    if (links == null) return
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    val cache = remember(links) { ReadingCache(context.cacheDir, links.key()) }
    val published by produceState<List<Cue>?>(null, cache, chapters) {
        value = withContext(Dispatchers.IO) {
            if (chapters) cache.publisher(links.chapters(), true)
            else cache.publisher(links.transcript(), false)
        }
    }
    val missing = published?.isEmpty() == true
    val captions by produceState<List<Cue>>(emptyList(), cache, chapters, missing) {
        if (chapters && missing) value = withContext(Dispatchers.IO) {
            cache.publisher(links.transcript(), false)
        }
    }
    var local by remember(cache, duration) { mutableStateOf<List<Cue>?>(null) }
    LaunchedEffect(cache, duration) {
        local = withContext(Dispatchers.IO) { cache.generated(duration).ifEmpty { cache.legacy() } }
    }
    val speech = local.orEmpty()
    val timed = remember(captions, speech) { when {
        captions.any { it.start >= 0 } -> captions
        speech.any { it.start >= 0 } -> speech
        else -> captions.ifEmpty { speech }
    } }
    val boundaries = remember(cache, duration, missing) {
        if (missing && chapters) pauses().toList() else emptyList()
    }
    val starts = remember(timed, speech, boundaries) {
        if (timed === speech && speech.firstOrNull()?.start == 0L) speech.map { it.start.toInt() }
        else boundaries
    }
    val plan = remember(duration, starts, timed, missing, chapters, resources.configuration.locales) {
        if (chapters && missing) planChapters(duration, starts, timed) {
            resources.getString(R.string.local_chapter, it)
        } else emptyList()
    }
    val prefs = remember { context.getSharedPreferences("reading_preferences", 0) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("ai_titles", false)) }
    var labeled by remember(plan, enabled) { mutableStateOf(plan) }
    var labeling by remember(plan, enabled) { mutableStateOf(false) }
    val hasText = plan.any { it.passage.isNotBlank() }
    LaunchedEffect(enabled, plan) {
        if (enabled && hasText) {
            labeling = true
            try {
                withTimeoutOrNull(60_000) { labelChapters(context, plan) { labeled = it } }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Retain local excerpts and any completed titles on unsupported devices.
            } finally {
                labeling = false
            }
        }
    }
    val needSpeech = missing && local != null && timed.none { it.start >= 0 } &&
        (if (chapters) !hasText else speech.isEmpty())
    val supported = remember(needSpeech, duration) {
        needSpeech && canTranscribe(context, duration)
    }
    var consent by remember { mutableStateOf(false) }
    var running by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    var progress by remember { mutableStateOf("") }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        message = if (it) null else R.string.speech_denied
        running = it
    }
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_STOP) {
        running = false
    }
    LaunchedEffect(running, cache, duration) {
        if (running && Build.VERSION.SDK_INT >= 33) {
            try {
                val sections = chapterStarts(duration, pauses())
                val result = transcribe(context, input(), duration, sections) { i, total ->
                    progress = resources.getString(R.string.section_progress, i, total)
                }
                if (result.isEmpty()) message = R.string.speech_failed
                else {
                    local = result
                    withContext(Dispatchers.IO) { cache.store(result) }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = R.string.speech_failed
            } finally {
                running = false
                progress = ""
            }
        }
    }
    val rows = remember(published, labeled, speech, chapters) {
        published.orEmpty().ifEmpty {
            if (chapters) labeled.map { Cue(it.start, it.title) } else speech
        }
    }
    LaunchedEffect(rows) {
        if (chapters && rows.isNotEmpty()) updateChapters(rows)
    }
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(rows, query) { matchingCues(rows, query) }
    val active = activeCue(matches, position)
    val list = rememberLazyListState()
    var follow by remember(missing) { mutableStateOf(!(chapters && missing)) }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) follow = false }
    LaunchedEffect(query) {
        if (query.isNotBlank()) {
            follow = false
            list.scrollToItem(0)
        }
    }
    LaunchedEffect(active, follow, query) {
        if (follow && active >= 0 && query.isBlank()) list.scrollToItem(active + 1)
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        if (rows.isNotEmpty()) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text(stringResource(when {
                    !missing -> R.string.publisher_reading
                    chapters -> R.string.local_markers
                    else -> R.string.machine_text
                }), Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.labelMedium)
                if (rows.any { it.start >= 0 }) TextButton(onClick = {
                    focus.clearFocus()
                    query = ""
                    follow = !follow
                }) {
                    Text(stringResource(if (follow) R.string.read_freely else R.string.follow_audio))
                }
            }
            if (!chapters) OutlinedTextField(value = query, onValueChange = { query = it },
                singleLine = true, label = { Text(stringResource(R.string.search_transcript)) },
                keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
                modifier = Modifier.fillMaxWidth())
        }
        LazyColumn(state = list, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (published == null || (missing && local == null)) LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (missing && rows.isEmpty()) Text(stringResource(
                        if ((if (chapters) links.chapters() else links.transcript()).isBlank())
                            R.string.no_publisher_text else R.string.reading_failed))
                    if (chapters && missing) {
                        Text(stringResource(R.string.marker_detail))
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            val label = stringResource(R.string.ai_titles)
                            Text(label, Modifier.weight(1f))
                            Switch(modifier = Modifier.semantics { contentDescription = label }, checked = enabled, onCheckedChange = {
                                enabled = it
                                prefs.edit { putBoolean("ai_titles", it) }
                            })
                        }
                        if (enabled) Text(stringResource(when {
                            !hasText -> R.string.ai_needs_text
                            labeling -> R.string.ai_busy
                            labeled.any { it.passage.isNotBlank() && !it.ai } -> R.string.ai_fallback
                            else -> R.string.ai_done
                        }), style = MaterialTheme.typography.bodySmall)
                    }
                    if (running) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                        Text(progress.ifEmpty { stringResource(R.string.speech_progress) })
                    } else if (needSpeech) {
                        if (supported) Button(onClick = { consent = true }) {
                            Text(stringResource(R.string.make_transcript))
                        }
                        if (!supported || message != null) Text(stringResource(message ?:
                            if (duration > 1_800_000) R.string.speech_limit else R.string.speech_unavailable))
                    }
                }
            }
            itemsIndexed(matches) { index, cue ->
                if (cue.start < 0) Text(cue.text, Modifier.padding(vertical = 6.dp))
                else Surface(onClick = { focus.clearFocus(); seek(cue.start) }, modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large, color = if (active == index)
                        MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh) {
                    Column(Modifier.padding(14.dp)) {
                        val start = android.text.format.DateUtils.formatElapsedTime(cue.start / 1000)
                        val length = (rows.getOrNull(index + 1)?.start ?: duration.toLong()) - cue.start
                        val time = if (chapters && length > 0) stringResource(R.string.chapter_duration,
                            start, android.text.format.DateUtils.formatElapsedTime(length / 1000)) else start
                        Text(if (labeled.getOrNull(index)?.ai == true) stringResource(R.string.ai_time, time)
                            else time, style = MaterialTheme.typography.labelMedium)
                        Text(cue.text, style = if (chapters) MaterialTheme.typography.titleSmall
                            else MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (query.isNotBlank() && matches.isEmpty()) item { Text(stringResource(R.string.no_passages)) }
        }
    }
    if (consent) AlertDialog(onDismissRequest = { consent = false },
        title = { Text(stringResource(R.string.make_transcript)) },
        text = { Text(stringResource(R.string.speech_detail)) },
        dismissButton = { TextButton(onClick = { consent = false }) { Text(stringResource(android.R.string.cancel)) } },
        confirmButton = { Button(onClick = {
            consent = false
            permission.launch(android.Manifest.permission.RECORD_AUDIO)
        }) { Text(stringResource(R.string.make_transcript)) } })
}

internal fun activeCue(rows: List<Cue>, position: Int): Int =
    rows.indexOfLast { it.start >= 0 && it.start <= position && position < it.end }

internal fun matchingCues(rows: List<Cue>, query: String): List<Cue> {
    val term = query.trim()
    return if (term.isEmpty()) rows else rows.filter { it.text.contains(term, ignoreCase = true) }
}
