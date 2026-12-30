package uk.headlines.app

import androidx.compose.ui.res.painterResource
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelFileDescriptor
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun supportsSpeech(duration: Int) = Build.VERSION.SDK_INT >= 33 && duration in 1..7_200_000
private fun Context.readingPrefs() = getSharedPreferences("reading_preferences", Context.MODE_PRIVATE)
private fun Context.englishSpeech() = SpeechPack.state.value.status == PackStatus.Installed &&
    readingPrefs().getBoolean("english_speech", true)
private fun Context.permitted() = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

@Composable
internal fun transcriptAvailable(links: Bulletins.Links?, duration: Int): Boolean {
    if (links == null) return false
    if (links.transcript().isNotBlank() || supportsSpeech(duration)) return true
    val context = LocalContext.current
    val cached by produceState(false, links, duration) {
        value = withContext(Dispatchers.IO) {
            val cache = ReadingCache(context.cacheDir, links.key())
            cache.generated(duration).isNotEmpty() || cache.legacy(duration).isNotEmpty()
        }
    }
    return cached
}

// Only called by an explicit tab tap. A queue change or activity restoration is not a request.
internal fun autoRead(context: Context, links: Bulletins.Links, duration: Int, pauses: List<Int>,
    input: () -> ParcelFileDescriptor) {
    val prefs = context.readingPrefs()
    if (!prefs.getBoolean("auto_read", false) || ReadingService.state.value.running) return
    val descriptor = if (supportsSpeech(duration) && (context.englishSpeech() || context.permitted())) runCatching(input).getOrNull() else null
    if (descriptor != null || links.transcript().isNotBlank()) {
        ReadingService.start(context, ReadingRequest(links, duration, pauses, true, descriptor, context.englishSpeech()))
    }
}

@Composable
internal fun Reading(links: Bulletins.Links?, position: Int, duration: Int, chapters: Boolean, playing: Boolean, speed: Float,
    updateChapters: (List<Cue>) -> Unit, playhead: () -> Int, pauses: () -> List<Int>,
    input: () -> ParcelFileDescriptor, seek: (Long) -> Unit) {
    if (links == null) return
    val context = LocalContext.current
    val prefs = remember { context.readingPrefs() }
    var leadMs by remember { mutableIntStateOf(prefs.getInt("lead_ms", 300)) }
    var rebuild by rememberSaveable { mutableStateOf(false) }
    var auto by remember { mutableStateOf(prefs.getBoolean("auto_read", false)) }
    var ai by remember { mutableStateOf(prefs.getBoolean("ai_titles", false)) }
    var options by remember { mutableStateOf(false) }
    var consent by remember { mutableStateOf(false) }
    var enableAuto by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    val work by ReadingService.state.collectAsState()
    val pack by SpeechPack.state.collectAsState()
    val importModel = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { file ->
        if (file != null) SpeechPack.change(context, false, file)
    }
    var english by remember(pack.status) { mutableStateOf(context.englishSpeech()) }
    val request = remember(links, duration, ai, english) {
        ReadingRequest(links, duration, pauses().toList(), ai, english = english)
    }
    val mine = work.takeIf { it.key == request.key }
    val loaded by produceState<ReadingData?>(null, request, chapters, mine?.running, mine?.key) {
        if (mine?.running != true && mine?.data == null) {
            value = null
            value = withContext(Dispatchers.IO) {
                val data = loadReading(context, request, chapters)
                if (chapters) data.withSuggestions(context, request) else data
            }
        }
    }
    val data = mine?.data ?: loaded
    val needSpeech = data != null && (data.transcript.isEmpty() || data.upgrade)
    val canSpeak = supportsSpeech(duration)
    val real = data?.chapters.orEmpty()
    val suggestions = data?.suggestions.orEmpty()
    val single = real.isEmpty() && suggestions.size == 1
    val rows = remember(data, chapters) {
        when {
            !chapters -> data?.transcript.orEmpty()
            real.isNotEmpty() -> real
            single -> listOf(Cue(-1, suggestions.first().title))
            else -> suggestions.map { Cue(it.start, it.title) }
        }
    }
    // Only real publisher chapters become chapter ticks and a chapter title in the player.
    LaunchedEffect(real, chapters) { if (chapters && data != null) updateChapters(real) }

    fun generate(speech: Boolean, summarize: Boolean) {
        message = 0
        val descriptor = if (speech) runCatching(input).getOrNull() else null
        if (speech && descriptor == null) {
            message = R.string.speech_failed
            return
        }
        ReadingService.start(context, request.copy(input = descriptor, summarize = summarize, rebuild = speech && rebuild))
    }
    fun approved() {
        if (enableAuto) {
            auto = true
            ai = true
            prefs.edit { putBoolean("auto_read", true); putBoolean("ai_titles", true) }
        }
        generate((needSpeech || rebuild) && canSpeak, ai)
        rebuild = false
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) approved() else message = R.string.speech_denied
    }
    val focus = LocalFocusManager.current
    var query by rememberSaveable { mutableStateOf("") }
    val matches = remember(rows, query) { matchingCues(rows, query) }
    val hasTime = remember(rows) { rows.any { it.start >= 0 } }
    val wordTiming = remember(rows) { rows.any { it.words.isNotEmpty() } }
    val estimated = remember(rows) { rows.any { it.estimated } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var precise by remember { mutableIntStateOf(position) }
    LaunchedEffect(lifecycle, playing, chapters) {
        if (playing) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                precise = playhead()
                delay(if (chapters) 200 else 50)
            }
        }
    }
    val time = followTime(if (playing) precise else position, duration, playing && !chapters, speed, leadMs)
    val index = remember(matches) { CueIndex(matches) }
    val active = index.at(time)
    val list = rememberLazyListState()
    var follow by remember { mutableStateOf(true) }
    val dragging by list.interactionSource.collectIsDraggedAsState()
    LaunchedEffect(dragging) { if (dragging) follow = false }
    LaunchedEffect(query) {
        if (query.isNotBlank()) {
            follow = false
            list.scrollToItem(0)
        }
    }
    LaunchedEffect(active, follow, query) {
        if (follow && active >= 0 && query.isBlank()) {
            val target = active + 1
            val offset = -(list.layoutInfo.viewportSize.height / 5)
            val visible = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == target }
            val height = list.layoutInfo.viewportSize.height
            if (visible == null || visible.offset < 0 || visible.offset + visible.size > height * 0.75f) {
                list.scrollToItem(target, offset)
            }
        }
    }
    Column(Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp)) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically) {
            val label = when {
                chapters && real.isNotEmpty() -> R.string.publisher_reading
                chapters && single -> R.string.summary_label
                chapters && rows.isNotEmpty() -> R.string.local_markers
                chapters -> R.string.chapters
                wordTiming && !estimated -> R.string.word_time
                estimated -> R.string.approximate_time
                data?.publisher == true -> R.string.publisher_reading
                else -> R.string.machine_text
            }
            Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
            if (hasTime) TextButton(onClick = {
                focus.clearFocus()
                query = ""
                follow = !follow
            }) { Text(stringResource(if (follow) R.string.read_freely else R.string.follow_audio)) }
            TextButton(onClick = { options = true }) { Text(stringResource(R.string.reading_options_short)) }
        }
        if (work.running) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (mine == null) stringResource(R.string.reading_other)
                    else work.progress.ifEmpty { stringResource(R.string.speech_progress) },
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                if (mine != null) TextButton(onClick = { ReadingService.cancel() }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        }
        if (data == null || mine?.running == true) {
            val fraction = mine?.fraction
            if (fraction == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
        }
        val status = if (message != 0) message else mine?.message ?: 0
        if (status != 0 && status != R.string.ai_done) Text(stringResource(status),
            style = MaterialTheme.typography.bodySmall)
        if (!chapters && rows.isNotEmpty()) OutlinedTextField(value = query, onValueChange = { query = it },
            singleLine = true, label = { Text(stringResource(R.string.search_transcript)) },
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { focus.clearFocus() }),
            modifier = Modifier.fillMaxWidth())
        LazyColumn(state = list, modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (chapters && links.description().isNotBlank()) {
                        var open by rememberSaveable(links.key()) { mutableStateOf(false) }
                        Card(onClick = { open = !open }, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(R.string.episode_notes), Modifier.weight(1f),
                                        style = MaterialTheme.typography.titleSmall)
                                    Icon(painterResource(if (open) R.drawable.ic_remove else R.drawable.ic_expand), null)
                                }
                                Text(links.description(), maxLines = if (open) Int.MAX_VALUE else 3,
                                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    val empty = data != null && rows.isEmpty() && mine?.running != true
                    val create = !work.running && needSpeech && canSpeak
                    val begin = { enableAuto = false; rebuild = false; consent = true }
                    if (empty) {
                        val linked = (if (chapters) links.chapters() else links.transcript()).isNotBlank()
                        val title = when {
                            linked -> R.string.reading_problem
                            chapters -> R.string.empty_chapter_title
                            else -> R.string.empty_transcript_title
                        }
                        val hint = when {
                            linked -> R.string.reading_failed
                            needSpeech && !canSpeak -> if (duration > 7_200_000) R.string.speech_limit else R.string.speech_unavailable
                            chapters && !needSpeech -> R.string.empty_chapter_plain
                            chapters -> R.string.empty_chapter_hint
                            else -> R.string.empty_transcript_hint
                        }
                        EmptyState(title, hint, if (chapters) R.drawable.ic_sections else R.drawable.ic_search_source,
                            action = if (create) R.string.make_transcript else null, reset = begin)
                    }
                    if (single) Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(painterResource(R.drawable.ic_sections), null, tint = MaterialTheme.colorScheme.primary)
                            Text(stringResource(R.string.no_breaks), style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    if (create) {
                        if (!empty) Button(onClick = begin) {
                            Text(stringResource(if (data?.upgrade == true) R.string.regenerate_text else R.string.make_transcript))
                        }
                        if (pack.status != PackStatus.Installed) TextButton(onClick = { options = true },
                            modifier = Modifier.align(Alignment.CenterHorizontally)) {
                            Text(stringResource(R.string.pack_options))
                        }
                    } else if (!work.running && chapters && !needSpeech && !ai && suggestions.any { !it.ai }) {
                        OutlinedButton(onClick = {
                            ai = true
                            prefs.edit { putBoolean("ai_titles", true) }
                            generate(false, true)
                        }) { Text(stringResource(R.string.manual_summary)) }
                    }
                }
            }
            itemsIndexed(matches) { index, cue ->
                val selected = index == active
                val detail = if (chapters) suggestions.getOrNull(index) else null
                val end = rows.getOrNull(index + 1)?.start ?: duration.toLong()
                ReadingRow(cue, detail, chapters, selected, if (selected) time else 0, end) { focus.clearFocus(); seek(cue.start) }
            }
            if (!chapters && query.isNotBlank() && matches.isEmpty()) item {
                EmptyState(R.string.no_passages, R.string.search_hint_empty, action = R.string.source_clear_search) {
                    focus.clearFocus()
                    query = ""
                    follow = true
                }
            }
        }
    }
    if (options) AlertDialog(onDismissRequest = { options = false },
        title = { Text(stringResource(R.string.reading_options)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (!chapters) {
                    val leadLabel = stringResource(R.string.caption_lead, leadMs)
                    Text(leadLabel, style = MaterialTheme.typography.titleMedium)
                    val slider = rememberSliderState(trackRange = 0f..600f, steps = 29)
                    SideEffect { slider.value = leadMs.toFloat() }
                    Slider(state = slider, onValueChange = { leadMs = Math.round(it) },
                        onValueChangeFinished = { prefs.edit { putInt("lead_ms", leadMs) } },
                        modifier = Modifier.semantics { contentDescription = leadLabel })
                    Text(stringResource(R.string.caption_lead_help), style = MaterialTheme.typography.bodySmall)
                    HorizontalDivider()
                }
                val label = stringResource(R.string.auto_read)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, Modifier.weight(1f))
                    Switch(checked = auto, modifier = Modifier.semantics { contentDescription = label },
                        enabled = !work.running, onCheckedChange = { value ->
                            if (value) {
                                enableAuto = true
                                rebuild = false
                                options = false
                                consent = true
                            } else {
                                auto = false
                                prefs.edit { putBoolean("auto_read", false) }
                            }
                        })
                }
                Text(stringResource(R.string.auto_hint))
                if (canSpeak) {
                    HorizontalDivider()
                    val zip = stringResource(R.string.engine_zip)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(zip, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                        if (pack.status == PackStatus.Installed) Switch(english,
                            modifier = Modifier.semantics { contentDescription = zip },
                            enabled = !work.running, onCheckedChange = {
                                english = it
                                prefs.edit { putBoolean("english_speech", it) }
                            })
                    }
                    Text(stringResource(R.string.zip_detail), style = MaterialTheme.typography.bodySmall)
                    when (pack.status) {
                        PackStatus.Installing -> {
                            LinearProgressIndicator(progress = { pack.progress / 100f }, modifier = Modifier.fillMaxWidth())
                            TextButton(onClick = SpeechPack::cancel) { Text(stringResource(android.R.string.cancel)) }
                        }
                        PackStatus.Checking, PackStatus.Removing -> LinearProgressIndicator(Modifier.fillMaxWidth())
                        PackStatus.Installed -> TextButton(enabled = !work.running,
                            onClick = { SpeechPack.change(context, true) }) { Text(stringResource(R.string.pack_remove)) }
                        else -> {
                            if (pack.status == PackStatus.Failed) Text(stringResource(R.string.pack_error),
                                color = MaterialTheme.colorScheme.error)
                            OutlinedButton(enabled = !work.running, onClick = { SpeechPack.change(context, false) }) {
                                Text(stringResource(R.string.pack_get))
                            }
                            TextButton(enabled = !work.running, onClick = {
                                importModel.launch(arrayOf("application/zip", "application/x-zip-compressed"))
                            }) { Text(stringResource(R.string.pack_import)) }
                        }
                    }
                }
                if (canSpeak && !work.running && data != null && !data.publisher && !needSpeech) {
                    OutlinedButton(onClick = {
                        enableAuto = false
                        rebuild = true
                        options = false
                        consent = true
                    }) { Text(stringResource(R.string.rebuild_text)) }
                }
                if (chapters && real.isEmpty()) Text(stringResource(R.string.marker_detail))
                if (mine != null && mine.engine != 0) Text(stringResource(mine.engine))
                if (suggestions.any { it.ai }) Text(stringResource(R.string.ai_done))
                if (!work.running && !needSpeech && data != null) TextButton(onClick = {
                    options = false
                    ai = true
                    prefs.edit { putBoolean("ai_titles", true) }
                    generate(false, true)
                }) { Text(stringResource(R.string.ai_titles)) }
                if (needSpeech && !canSpeak) Text(stringResource(R.string.ai_needs_text))
            }
        }, confirmButton = { TextButton(onClick = { options = false }) { Text(stringResource(android.R.string.ok)) } })
    if (consent) AlertDialog(onDismissRequest = { consent = false },
        title = { Text(stringResource(if (enableAuto) R.string.auto_read else if (rebuild) R.string.rebuild_text else R.string.make_transcript)) },
        text = { Text(stringResource(if (!canSpeak) R.string.auto_hint else if (english) R.string.zip_consent else R.string.speech_detail),
            Modifier.verticalScroll(rememberScrollState())) },
        dismissButton = { TextButton(onClick = { consent = false }) { Text(stringResource(android.R.string.cancel)) } },
        confirmButton = { Button(onClick = {
            consent = false
            if (canSpeak && !english && !context.permitted()) permission.launch(Manifest.permission.RECORD_AUDIO)
            else approved()
        }) { Text(stringResource(if (enableAuto) R.string.reading_apply else if (rebuild) R.string.rebuild_text else R.string.make_transcript)) } })
}

@Composable
private fun ReadingRow(cue: Cue, detail: Chapter?, chapters: Boolean, selected: Boolean,
    time: Int, end: Long, seek: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    var expanded by remember(cue.start) { mutableStateOf(false) }
    val bg = when {
        selected -> colors.primaryContainer
        chapters -> colors.surfaceContainer
        else -> colors.surface
    }
    val content = @Composable {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (cue.start >= 0) {
                val start = DateUtils.formatElapsedTime(cue.start / 1000)
                val stamp = if (chapters && end > cue.start) stringResource(R.string.chapter_duration,
                    start, DateUtils.formatElapsedTime((end - cue.start) / 1000)) else start
                Text(if (detail?.ai == true) stringResource(R.string.ai_time, stamp) else stamp,
                    style = typography.labelMedium, color = colors.primary)
            }
            val active = if (selected) cue.activeWord(time) else -1
            val text = buildAnnotatedString {
                if (active < 0) append(cue.text) else cue.words.forEachIndexed { i, word ->
                    if (i > 0) append(" ")
                    if (i == active) withStyle(SpanStyle(background = colors.primary, color = colors.onPrimary,
                        fontWeight = FontWeight.Bold)) { append(word.text) } else append(word.text)
                }
            }
            Text(text, style = if (chapters) typography.titleMedium else typography.bodyLarge,
                fontWeight = if (chapters) FontWeight.SemiBold else FontWeight.Normal)
            if (detail != null) {
                detail.similar?.let { Text(stringResource(R.string.similar_story, it),
                    style = typography.labelMedium, color = colors.primary) }
                if (!detail.ai && detail.summary.isNotBlank()) Text(stringResource(R.string.extract_label),
                    style = typography.labelSmall, color = colors.primary)
                if (detail.summary.isNotBlank()) Text(detail.summary, style = typography.bodyMedium)
                if (detail.passage.isNotBlank() && detail.passage != cue.text) {
                    TextButton(onClick = { expanded = !expanded }) {
                        Text(stringResource(if (expanded) R.string.hide_detail else R.string.show_detail))
                    }
                    if (expanded) Text(detail.passage, style = typography.bodyMedium)
                }
            }
        }
    }
    if (cue.start >= 0) Surface(onClick = seek, shape = MaterialTheme.shapes.large, color = bg, content = content)
    else Surface(shape = MaterialTheme.shapes.large, color = bg, content = content)
}

// Find the latest started cue in logarithmic time. Overlapping captions need the original precedence.
internal class CueIndex(private val rows: List<Cue>) {
    private val ordered = (1 until rows.size).all { rows[it - 1].start <= rows[it].start }
    private val latestEnd = LongArray(rows.size).also { ends ->
        for (i in rows.indices) ends[i] = maxOf(rows[i].end, if (i > 0) ends[i - 1] else 0L)
    }
    fun at(position: Int): Int {
        if (!ordered) return activeCue(rows, position)
        var low = 0
        var high = rows.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (rows[mid].start <= position) low = mid + 1 else high = mid
        }
        for (i in low - 1 downTo 0) {
            val cue = rows[i]
            if (cue.start < 0 || latestEnd[i] <= position) break
            if (position < cue.end) return i
        }
        return -1
    }
}

internal fun activeCue(rows: List<Cue>, position: Int): Int =
    rows.indexOfLast { it.start >= 0 && it.start <= position && position < it.end }

internal fun matchingCues(rows: List<Cue>, query: String): List<Cue> {
    val term = query.trim()
    return if (term.isEmpty()) rows else rows.filter { it.text.contains(term, ignoreCase = true) }
}


internal fun followTime(position: Int, duration: Int, playing: Boolean, speed: Float, leadMs: Int = 220): Int =
    if (!playing) position else minOf(position + (leadMs * speed).toInt(), (duration - 1).coerceAtLeast(0))
