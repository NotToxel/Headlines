package uk.headlines.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.*

internal class SampleSession(val source: SourceCatalog.Source) {
    var elapsed by mutableIntStateOf(0)
    var duration by mutableIntStateOf(20_000)
    var started by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var job: Job? = null
    val request = DownloadCancellation()

    fun stop() {
        request.cancel()
        job?.cancel()
        if (sampleSession === this) sampleSession = null
    }
}

internal var sampleSession by mutableStateOf<SampleSession?>(null)
    private set

@Composable
internal fun SamplePlayer(sample: SampleSession, interrupted: String?) {
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.tertiaryContainer) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SourceCover(sample.source, 44)
                Column(Modifier.weight(1f)) {
                    Text(stringResource(when {
                        !sample.started -> R.string.sample_loading
                        sample.buffering -> R.string.sample_buffering
                        else -> R.string.sample_playing
                    }), Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        style = MaterialTheme.typography.labelLarge)
                    Text(sample.source.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium)
                }
                FilledIconButton(onClick = sample::stop, modifier = Modifier.size(48.dp),
                    shape = MaterialTheme.shapes.large) {
                    Icon(painterResource(R.drawable.ic_stop), stringResource(R.string.stop_sample))
                }
            }
            if (sample.started) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(progress = { sample.elapsed.toFloat() / sample.duration },
                        modifier = Modifier.weight(1f))
                    Text("${clockTime(sample.elapsed / 1000)} / ${clockTime((sample.duration + 999) / 1000)}",
                        style = MaterialTheme.typography.labelMedium)
                }
                Text(if (interrupted == null) stringResource(R.string.sample_separate)
                    else stringResource(R.string.sample_interrupted, interrupted),
                    maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            } else LinearProgressIndicator(Modifier.fillMaxWidth())
        }
    }
}

/** A separate transient focus owner lets Android restore the phone player. */
@Composable
internal fun SourcePreview(source: SourceCatalog.Source) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val active = sampleSession?.takeIf { it.source == source }
    var error by remember(source) { mutableStateOf(false) }
    LifecycleResumeEffect(source) {
        onPauseOrDispose { sampleSession?.takeIf { it.source == source }?.stop() }
    }
    FilledTonalButton(modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp), onClick = {
        if (active != null) {
            active.stop()
        } else {
            error = false
            sampleSession?.stop()
            val sample = SampleSession(source)
            sampleSession = sample
            sample.job = scope.launch {
                val manager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
                val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attributes)
                    .setOnAudioFocusChangeListener { if (it < 0) cancel() }.build()
                val player = MediaPlayer()
                val request = sample.request
                val finished = CompletableDeferred<Unit>()
                val ready = CompletableDeferred<Unit>()
                var acquired = false
                try {
                    player.setAudioAttributes(attributes)
                    player.setOnInfoListener { _, what, _ ->
                        when (what) {
                            MediaPlayer.MEDIA_INFO_BUFFERING_START -> sample.buffering = true
                            MediaPlayer.MEDIA_INFO_BUFFERING_END -> sample.buffering = false
                        }
                        false
                    }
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
                        sample.duration = player.duration.takeIf { it > 0 }?.coerceAtMost(20_000) ?: 20_000
                        sample.started = true
                        withTimeout(60_000) {
                            while (!finished.isCompleted && sample.elapsed < sample.duration) {
                                delay(100)
                                sample.elapsed = player.currentPosition.coerceIn(0, sample.duration)
                            }
                        }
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
                    if (sampleSession === sample) sampleSession = null
                }
            }
        }
    }) {
        Icon(painterResource(if (active == null) R.drawable.ic_play else R.drawable.ic_stop), null)
        Spacer(Modifier.width(8.dp))
        Text(stringResource(if (active == null) R.string.listen_sample else R.string.stop_sample))
    }
    if (error) Text(stringResource(R.string.sample_failed))
}
