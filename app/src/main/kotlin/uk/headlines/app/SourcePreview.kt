package uk.headlines.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*

/** A separate transient focus owner lets Android restore the phone player. */
@Composable
internal fun SourcePreview(source: SourceCatalog.Source) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var job by remember(source) { mutableStateOf<Job?>(null) }
    var error by remember(source) { mutableStateOf(false) }
    LifecycleResumeEffect(source) {
        onPauseOrDispose { job?.cancel(); job = null }
    }
    OutlinedButton(onClick = {
        if (job != null) {
            job?.cancel()
        } else {
            error = false
            job = scope.launch {
                val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener { if (it < 0) cancel() }.build()
                val player = MediaPlayer()
                val request = DownloadCancellation()
                val finished = CompletableDeferred<Unit>()
                val ready = CompletableDeferred<Unit>()
                var acquired = false
                try {
                    player.setAudioAttributes(attributes)
                    player.setOnCompletionListener { finished.complete(Unit) }
                    player.setOnPreparedListener { ready.complete(Unit) }
                    player.setOnErrorListener { _, _, _ ->
                        error = true
                        cancel()
                        true
                    }
                    val address = withContext(Dispatchers.IO) {
                        Bulletins(context.applicationContext).previewAddress(source, request)
                    }
                    withContext(Dispatchers.IO) { player.setDataSource(address) }
                    player.prepareAsync()
                    withTimeout(20_000) { ready.await() }
                    acquired = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
                    if (acquired) {
                        player.start()
                        withTimeoutOrNull(20_000) { finished.await() }
                    } else error = true
                } catch (_: TimeoutCancellationException) {
                    error = true
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    error = true
                } finally {
                    request.cancel()
                    player.release()
                    if (acquired) manager.abandonAudioFocusRequest(focus)
                    job = null
                }
            }
        }
    }) { Text(stringResource(if (job == null) R.string.listen_sample else R.string.stop_sample)) }
    if (error) Text(stringResource(R.string.sample_failed))
}
