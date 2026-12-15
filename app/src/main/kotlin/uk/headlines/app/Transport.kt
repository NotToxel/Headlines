package uk.headlines.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

private data class Transport(val title: String, val playing: Boolean, val next: Boolean, val loading: Boolean,
    val service: PlaybackService, val playbackId: Int)
private var transport by mutableStateOf<Transport?>(null)

internal fun publishTransport(context: Context, service: PlaybackService?) {
    val state = service?.let {
        Transport(it.title, it.isPlaying || it.waitingForAudioFocus(), it.canSkip(), !it.hasTrack(), it, it.playbackId())
    }
    if (transport == state) return
    transport = state
    refreshWidgets(context)
}

internal fun refreshWidgets(context: Context) {
    val manager = AppWidgetManager.getInstance(context)
    val ids = manager.getAppWidgetIds(ComponentName(context, HeadlinesWidget::class.java))
    if (ids.isNotEmpty()) renderWidget(context, manager, ids)
}

private fun Context.command(action: String) = Intent(this, PlaybackService::class.java).setAction(action)

internal enum class WidgetMode { IDLE, LOADING, ACTIVE }

internal fun widgetMode(hasSession: Boolean, loading: Boolean) = when {
    !hasSession -> WidgetMode.IDLE
    loading -> WidgetMode.LOADING
    else -> WidgetMode.ACTIVE
}

internal fun handleWidgetControl(context: Context, action: String) {
    // The launcher may still show a previous process’s controls. Do not
    // attempt a background service start when the foreground session is gone.
    val state = transport
    if (widgetMode(state != null, state?.loading == true) == WidgetMode.ACTIVE) {
        context.startService(context.command(action))
    } else {
        refreshWidgets(context)
    }
}

internal fun renderWidget(context: Context, manager: AppWidgetManager, ids: IntArray) {
    val state = transport
    val views = RemoteViews(context.packageName, R.layout.headlines_widget)
    fun control(id: Int, label: Int, action: String?, source: String? = null) {
        val text = context.getString(label)
        views.setTextViewText(id, if (source == null) text else context.getString(R.string.widget_source, text, source))
        val click = when (action) {
            null -> PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
            PlaybackActions.LATEST, PlaybackActions.FIRST -> PlaybackActions.pendingIntent(context, action)
            else -> PendingIntent.getBroadcast(context, 0,
                Intent(context, HeadlinesWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE)
        }
        views.setOnClickPendingIntent(id, click)
    }
    when (widgetMode(state != null, state?.loading == true)) {
        WidgetMode.IDLE -> {
            control(R.id.widget_latest, R.string.play_latest, PlaybackActions.LATEST)
            control(R.id.widget_first, R.string.play_first, PlaybackActions.FIRST)
        }
        WidgetMode.LOADING -> {
            control(R.id.widget_latest, R.string.transport_loading, null)
            control(R.id.widget_first, R.string.transport_open, null)
        }
        WidgetMode.ACTIVE -> {
            requireNotNull(state)
            control(R.id.widget_latest, if (state.playing) R.string.transport_pause else R.string.schedule_resume,
                PlaybackService.TOGGLE, state.title)
            if (state.next) control(R.id.widget_first, R.string.transport_next, PlaybackService.NEXT)
            else control(R.id.widget_first, R.string.transport_open, null)
        }
    }
    manager.updateAppWidget(ids, views)
}

@Composable
internal fun MiniPlayer() {
    val state = transport ?: return
    if (state.loading) return
    val context = LocalContext.current
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(top = 8.dp)) {
                Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleSmall)
                key(state.service, state.playbackId) { MiniTimeline(state) }
            }
            IconButton(onClick = { context.startService(context.command(PlaybackService.TOGGLE)) }) {
                Icon(painterResource(if (state.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    stringResource(if (state.playing) R.string.transport_pause else R.string.schedule_resume))
            }
            if (state.next) IconButton(onClick = { context.startService(context.command(PlaybackService.NEXT)) }) {
                Icon(painterResource(R.drawable.ic_next), stringResource(R.string.transport_next))
            }
        }
    }
}

@Composable
private fun MiniTimeline(state: Transport) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val service = state.service
    val duration = service.duration()
    var position by remember { mutableIntStateOf(service.position()) }
    LaunchedEffect(lifecycle, state.playing) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                position = service.position()
                delay(500)
            }
        }
    }
    FlowRow(verticalArrangement = Arrangement.Center, itemVerticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val elapsed = playbackSlider(state.playbackId, duration, position, Modifier.weight(1f).widthIn(min = 80.dp)) {
            if (transport?.service === service && service.playbackId() == state.playbackId) {
                service.seek(it.toLong())
                position = it
            }
        }
        Text("${clockTime(elapsed / 1000)} / ${clockTime(duration / 1000)}",
            style = MaterialTheme.typography.labelSmall)
    }
}
