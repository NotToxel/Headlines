package uk.headlines.app

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.IOException

/** User-requested offline work survives closing the activity. Only one request at a time. */
class OfflineJob : JobService() {
    internal data class State(val running: Boolean = false, val scanning: Boolean = false,
        val percent: Int = -1, val candidates: Int = 0, val message: Int = 0)

    companion object {
        private const val ID = 518
        internal val state = MutableStateFlow(State())
        private var listener: Runnable? = null

        @JvmStatic fun observe(context: Context, callback: Runnable?) {
            listener = callback
            if (callback != null && !state.value.running) {
                context.getSystemService(JobScheduler::class.java).getPendingJob(ID)?.let {
                    state.value = pending(it.extras)
                }
            }
        }

        private fun pending(extras: PersistableBundle) = if (extras.containsKey("savedAt"))
            State(true, true, message = R.string.scan_background)
        else State(true, message = R.string.download_background)

        @JvmStatic fun message() = if (state.value.scanning) 0 else state.value.message
        @JvmStatic fun scanning() = state.value.running && state.value.scanning
        @JvmStatic fun downloading() = state.value.running && !state.value.scanning

        @JvmStatic fun cancelDownload(context: Context) {
            if (!downloading()) return
            context.getSystemService(JobScheduler::class.java).cancel(ID)
            state.value = State()
        }

        @JvmStatic fun download(context: Context, ids: Array<String>) =
            enqueue(context, PersistableBundle().apply { putStringArray("ids", ids) })

        internal fun rescan(context: Context, file: SavedDownload) =
            enqueue(context, PersistableBundle().apply {
                putString("id", file.id())
                putLong("bytes", file.bytes())
                putLong("savedAt", file.savedAt())
            })

        private fun enqueue(context: Context, extras: PersistableBundle): Boolean {
            if (state.value.running) return false
            val request = JobInfo.Builder(ID, ComponentName(context, OfflineJob::class.java))
                .setExtras(extras).setOverrideDeadline(0).build()
            val scheduler = context.getSystemService(JobScheduler::class.java)
            try {
                if (scheduler.schedule(request) != JobScheduler.RESULT_SUCCESS) return false
            } catch (_: IllegalStateException) {
                return false
            }
            state.value = pending(extras)
            listener?.run()
            return true
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var task: Job? = null
    private var cancellation: DownloadCancellation? = null

    override fun onStartJob(params: JobParameters): Boolean {
        val data = params.extras
        val current = pending(data)
        state.value = current
        listener?.run()
        val catalog = SourceCatalog.get(this)
        val token = DownloadCancellation()
        cancellation = token
        task = scope.launch {
            val result = try {
                withContext(Dispatchers.IO) {
                    val files = Bulletins(applicationContext)
                    if (current.scanning) {
                        val file = SavedDownload(data.getString("id"), data.getLong("bytes"), data.getLong("savedAt"))
                        val source = catalog.find(file.id())
                        val success = source != null && runInterruptible {
                            files.rescan(file, source, { progress ->
                                if (progress.percent() >= 0) launch(Dispatchers.Main) {
                                    state.value = state.value.copy(percent = progress.percent())
                                }
                            }, { count ->
                                launch(Dispatchers.Main) { state.value = state.value.copy(candidates = count) }
                            })
                        }
                        if (success) R.string.rescan_complete else R.string.downloads_changed
                    } else {
                        val sources = data.getStringArray("ids").orEmpty().mapNotNull { catalog.find(it) }
                        val pool = Dispatchers.IO.limitedParallelism(4)
                        val results = sources.map { source ->
                            async(pool) {
                                runInterruptible { files.refresh(source, false, token) }
                            }
                        }.awaitAll()
                        when {
                            results.isEmpty() || results.any { it.episode == null } -> R.string.downloads_changed
                            results.any { it.savedCopy } -> R.string.download_fallback
                            else -> R.string.download_ready
                        }
                    }
                }
            } catch (_: IOException) {
                R.string.downloads_changed
            } catch (error: RuntimeException) {
                if (error is CancellationException) throw error
                R.string.downloads_changed
            }
            state.value = State(scanning = current.scanning, message = result)
            jobFinished(params, false)
            listener?.run()
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        cancellation?.cancel()
        task?.cancel()
        return state.value.running
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
