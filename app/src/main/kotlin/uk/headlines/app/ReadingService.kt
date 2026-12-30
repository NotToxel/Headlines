package uk.headlines.app

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow

internal fun remainingSpeechSeconds(elapsedMs: Long, count: Int, total: Int): Long? {
    if (count < 2 || count >= total || elapsedMs < 2000) return null
    return ((elapsedMs * (total - count) / count + 999) / 1000).coerceAtLeast(1)
}

internal data class ReadingRequest(
    val links: Bulletins.Links, val duration: Int, val pauses: List<Int>,
    val summarize: Boolean, val input: ParcelFileDescriptor? = null, val english: Boolean = false, val rebuild: Boolean = false,
) {
    val key get() = links.key() + if (english) "#english" else "#system"
}

internal data class ReadingData(
    val transcript: List<Cue> = emptyList(), val publisher: Boolean = false,
    val chapters: List<Cue> = emptyList(), val suggestions: List<Chapter> = emptyList(),
    val upgrade: Boolean = false,
)

internal data class ReadingState(
    val key: String = "", val running: Boolean = false, val data: ReadingData? = null,
    val progress: String = "", val fraction: Float? = null, val message: Int = 0, val engine: Int = 0,
)

internal fun loadReading(context: Context, request: ReadingRequest, loadChapters: Boolean): ReadingData {
    val links = request.links
    val cache = ReadingCache(context.cacheDir, links.key(), request.english)
    val chapters = if (loadChapters) cache.publisher(links.chapters(), true).filter { it.start < request.duration }
        else emptyList()
    // A publisher can supply both chapter markers and the text needed for a manual summary.
    val published = cache.publisher(links.transcript(), false).flatMap(::captions)
    val generated = if (published.none { it.start >= 0 }) cache.generated(request.duration) else emptyList()
    val rows = generated.ifEmpty { published.ifEmpty { cache.legacy(request.duration) } }
    return ReadingData(rows, published.isNotEmpty() && generated.isEmpty(), chapters,
        upgrade = generated.isEmpty() && published.isEmpty() && rows.isNotEmpty())
}

internal fun ReadingData.withSuggestions(context: Context, request: ReadingRequest): ReadingData {
    val sections = if (chapters.isEmpty()) {
        planChapters(request.duration, request.pauses, transcript) { context.getString(R.string.local_chapter, it) }
    } else chapters.mapIndexed { i, chapter ->
        val end = chapters.getOrNull(i + 1)?.start ?: request.duration.toLong()
        Chapter(chapter.start, chapter.text, transcript.filter { it.start in chapter.start until end }
            .joinToString(" ") { it.text })
    }
    val summaries = compareReports(context, request.links.key(), sections.map { it.extractive() })
    return copy(suggestions = if (request.summarize) summaries.map { cachedSummary(context, it) } else summaries)
}

/** The activity hands off an edition-specific duplicate descriptor, never the playback service or UI. */
class ReadingService : Service() {
    companion object {
        private const val CHANNEL = "reading"
        private const val ID = 571
        internal val state = MutableStateFlow(ReadingState())
        private var pending: ReadingRequest? = null
        private var runningJob: Job? = null

        internal fun start(context: Context, request: ReadingRequest) {
            if (state.value.running) {
                request.input?.close()
                return
            }
            pending = request
            state.value = ReadingState(request.key, running = true)
            try {
                context.startForegroundService(Intent(context, ReadingService::class.java))
            } catch (_: RuntimeException) {
                pending = null
                request.input?.close()
                state.value = state.value.copy(running = false, message = R.string.reading_start_failed)
            }
        }

        internal fun cancel() {
            runningJob?.cancel()
            pending?.input?.close()
            pending = null
        }
    }

    override fun onBind(intent: Intent?) = null

    private fun notification(text: String): Notification {
        val cancel = PendingIntent.getService(this, ID, Intent(this, ReadingService::class.java)
            .setAction("cancel"), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_sections)
            .setContentTitle(getString(R.string.reading_job)).setContentText(text).setOnlyAlertOnce(true)
            .setOngoing(true).addAction(Notification.Action.Builder(null, getString(android.R.string.cancel), cancel).build())
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "cancel") {
            cancel()
            if (runningJob == null) stopSelf()
            return START_NOT_STICKY
        }
        val request = pending
        pending = null
        if (request == null) {
            if (runningJob == null) {
                state.value = ReadingState()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, getString(R.string.reading_job),
            NotificationManager.IMPORTANCE_LOW))
        val notice = notification(getString(R.string.speech_progress))
        try {
            if (Build.VERSION.SDK_INT >= 29) startForeground(ID, notice,
                if (Build.VERSION.SDK_INT >= 35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else startForeground(ID, notice)
        } catch (_: RuntimeException) {
            request.input?.close()
            state.value = state.value.copy(running = false, message = R.string.reading_start_failed)
            stopSelf()
            return START_NOT_STICKY
        }
        runningJob = CoroutineScope(Dispatchers.Main).launch {
            try {
                process(request)
            } catch (cancelled: CancellationException) {
                state.value = ReadingState()
                throw cancelled
            } catch (_: Exception) {
                state.value = state.value.copy(data = state.value.data?.copy(upgrade = true),
                    message = if (request.english) R.string.zip_failed else R.string.speech_failed)
            } finally {
                request.input?.close()
                state.value = state.value.copy(running = false, progress = "")
                runningJob = null
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun process(request: ReadingRequest) {
        var data = withContext(Dispatchers.IO) { loadReading(applicationContext, request, true) }
        state.value = state.value.copy(data = data)
        if (request.input != null && (data.transcript.isEmpty() || data.upgrade || request.rebuild && !data.publisher) && Build.VERSION.SDK_INT >= 33) {
            val cache = ReadingCache(cacheDir, request.links.key(), request.english)
            val started = android.os.SystemClock.elapsedRealtime()
            val result = transcribe(applicationContext, request.input, request.duration, request.pauses,
                request.english, cache, request.rebuild) { count, total, rows, engine ->
                val label = getString(R.string.section_progress, count, total)
                val eta = remainingSpeechSeconds(android.os.SystemClock.elapsedRealtime() - started, count, total)
                val progress = if (eta == null) label else getString(R.string.eta_progress, label,
                    android.text.format.DateUtils.formatElapsedTime(eta))
                state.value = state.value.copy(progress = progress, data = data.copy(transcript = rows),
                    fraction = count.toFloat() / total, engine = engine)
                if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                    android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    getSystemService(NotificationManager::class.java).notify(ID, notification(progress))
                }
            }
            if (!result.complete && data.transcript.isNotEmpty() && !data.upgrade) {
                val original = withContext(Dispatchers.IO) { data.withSuggestions(applicationContext, request) }
                state.value = state.value.copy(data = original, message = R.string.rebuild_kept)
                return
            }
            check(result.rows.isNotEmpty())
            data = data.copy(transcript = result.rows, publisher = false, upgrade = !result.complete)
            if (result.complete) withContext(Dispatchers.IO) { cache.store(result.rows) }
            else state.value = state.value.copy(message = R.string.speech_partial)
        }
        data = withContext(Dispatchers.IO) { data.withSuggestions(applicationContext, request) }
        state.value = state.value.copy(data = data)
        if (request.summarize && data.suggestions.any { it.passage.isNotBlank() }) {
            state.value = state.value.copy(progress = getString(R.string.ai_busy), fraction = null)
            val message = try {
                withTimeoutOrNull(120_000) {
                    labelChapters(applicationContext, data.suggestions) {
                        state.value = state.value.copy(data = data.copy(suggestions = it))
                    }
                } ?: R.string.ai_fallback
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) { R.string.ai_fallback }
            if (!data.upgrade) state.value = state.value.copy(message = message)
        }
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        cancel()
        stopSelf()
    }

    override fun onDestroy() {
        runningJob?.cancel()
        super.onDestroy()
    }
}
