package uk.headlines.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.view.View
import android.widget.RemoteViews
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.LayoutDirection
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Transport(
    val title: String, val playing: Boolean, val waiting: Boolean, val next: Boolean, val loading: Boolean,
    val service: PlaybackService, val playbackId: Int, val art: android.graphics.Bitmap?,
    val preparing: Boolean = service.preparingPlayback(),
    val preview: AudioProfile.Range? = service.preview(),
    val back: Int = service.backSeconds(), val forward: Int = service.forwardSeconds(),
) {
    val showPause get() = playing || waiting || preparing
}
private var transport by mutableStateOf<Transport?>(null)

internal fun publishTransport(context: Context, service: PlaybackService?) {
    val state = service?.let {
        Transport(it.title, it.isPlaying, it.waitingForAudioFocus(), it.canSkip(), !it.hasTrack(),
            it, it.playbackId(), it.widgetCover())
    }
    if (transport == state) {
        if (state != null && !state.loading && !state.playing) updateProgress(state)
        return
    }
    transport?.service?.removeWidgetTick()
    transport = state
    refreshWidgets(context)
}

@JvmOverloads
internal fun refreshWidgets(context: Context, pending: BroadcastReceiver.PendingResult? = null) {
    val app = context.applicationContext
    CoroutineScope(Dispatchers.Main.immediate).launch {
        try {
            val manager = AppWidgetManager.getInstance(app)
            val provider = ComponentName(app, HeadlinesWidget::class.java)
            val ids = manager.getAppWidgetIds(provider)
            // A launcher update can cold-start the process. Load the catalogue off the UI thread.
            val catalog = if (transport == null && ids.isNotEmpty()) {
                withContext(Dispatchers.IO) { SourceCatalog.get(app) }
            } else null
            // Playback, selection or widget sizes may have changed during the load.
            renderWidget(app, manager, if (catalog == null) ids else manager.getAppWidgetIds(provider), catalog)
        } finally {
            pending?.finish()
        }
    }
}

private fun Context.command(action: String) = Intent(this, PlaybackService::class.java).setAction(action)

internal enum class WidgetMode { IDLE, LOADING, ACTIVE }

internal fun widgetMode(hasSession: Boolean, loading: Boolean) = when {
    !hasSession -> WidgetMode.IDLE
    loading -> WidgetMode.LOADING
    else -> WidgetMode.ACTIVE
}

private const val PREVIOUS = "uk.headlines.app.WIDGET_PREVIOUS"
private const val REWIND = "uk.headlines.app.WIDGET_REWIND"
private const val ADVANCE = "uk.headlines.app.WIDGET_ADVANCE"

internal fun isWidgetControl(action: String?) = when (action) {
    PREVIOUS, REWIND, ADVANCE, PlaybackService.TOGGLE, PlaybackService.NEXT, PlaybackService.STOP -> true
    else -> false
}

internal fun handleWidgetControl(context: Context, action: String) {
    // Old launchers can retain controls after the service process exits.
    val state = transport
    if (state == null || state.loading) {
        refreshWidgets(context)
        return
    }
    if (action == PlaybackService.TOGGLE && state.preview != null) {
        state.service.returnFromPreview(state.playbackId)
        return
    }
    when (action) {
        PREVIOUS -> state.service.previous()
        REWIND -> state.service.skipAhead(-state.back)
        ADVANCE -> state.service.skipAhead(state.forward)
        else -> context.startService(context.command(action))
    }
}

internal fun expandedWidget(height: Int) = height >= 112

private fun RemoteViews.timeline(service: PlaybackService) {
    val range = service.preview()
    val duration = range?.let { it.to - it.from } ?: service.duration().coerceAtLeast(0)
    val elapsed = previewElapsed(service.position(), range?.from ?: 0, duration)
    setTextViewText(R.id.widget_elapsed, clockTime(elapsed / 1000))
    setTextViewText(R.id.widget_duration, clockTime(duration / 1000))
    setProgressBar(R.id.widget_track, duration, elapsed, false)
    setProgressBar(R.id.widget_progress, duration, elapsed, false)
}

private var progressIds = intArrayOf()

private fun updateProgress(state: Transport) {
    if (progressIds.isEmpty()) return
    val service = state.service
    val views = RemoteViews(service.packageName, R.layout.headlines_widget)
    views.timeline(service)
    AppWidgetManager.getInstance(service).partiallyUpdateAppWidget(progressIds, views)
}

internal fun tickWidget(service: PlaybackService) {
    val state = transport ?: return
    if (state.service !== service || !service.isPlaying || progressIds.isEmpty()) return
    if (service.getSystemService(PowerManager::class.java).isInteractive) updateProgress(state)
    service.scheduleWidgetTick()
}

private fun renderWidget(context: Context, manager: AppWidgetManager, ids: IntArray, catalog: SourceCatalog?) {
    val state = transport
    val mode = widgetMode(state != null, state?.loading == true)
    val active = mode == WidgetMode.ACTIVE
    val idle = mode == WidgetMode.IDLE
    val current = state?.takeIf { active }
    val palette = if (Build.VERSION.SDK_INT >= 31) WidgetPalette(context) else null
    val shared = if (ids.isEmpty()) emptyList() else when (mode) {
        WidgetMode.ACTIVE -> requireNotNull(current).service.queueSources()
        WidgetMode.IDLE -> catalog?.selected().orEmpty()
        WidgetMode.LOADING -> emptyList()
    }
    val library = if (idle && catalog != null) Briefings(context) else null
    for (id in ids) {
        val preferred = if (idle) widgetBriefings(context).getString(id.toString(), null) else null
        val (name, sources) = widgetChoice(preferred, shared) { key ->
            if (library != null && catalog != null) library.load(key, catalog) else emptyList()
        }
        val options = manager.getAppWidgetOptions(id)
        val landscape = context.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val height = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
            else AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
        val width = options.getInt(if (landscape) AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
            else AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
        val expanded = expandedWidget(height)
        val scale = context.resources.configuration.fontScale
        val large = height >= 176 && width >= 240
        val roomy = height >= 136 && scale <= 1.3f
        val upcoming = widgetUpcoming(current?.service?.queueNumber() ?: 0, sources.size, height, scale)
        val playerHeight = height - if (upcoming.isEmpty()) 0 else 42 + 48 * upcoming.count()
        val fullCover = playerHeight >= (if (active) 182 else 144)
        val views = RemoteViews(context.packageName, R.layout.headlines_widget)
        if (Build.VERSION.SDK_INT >= 31) {
            palette?.applyTo(views)
            val size = if (fullCover) 64f else 48f
            views.setViewLayoutWidth(R.id.widget_cover, size, android.util.TypedValue.COMPLEX_UNIT_DIP)
            views.setViewLayoutHeight(R.id.widget_cover, size, android.util.TypedValue.COMPLEX_UNIT_DIP)
        }
        fun show(view: Int, visible: Boolean) =
            views.setViewVisibility(view, if (visible) View.VISIBLE else View.GONE)
        fun command(view: Int, action: String) {
            views.setOnClickPendingIntent(view, PendingIntent.getBroadcast(context, 0,
                Intent(context, HeadlinesWidget::class.java).setAction(action), PendingIntent.FLAG_IMMUTABLE))
        }
        show(R.id.widget_header, expanded || !idle)
        show(R.id.widget_space, expanded)
        show(R.id.widget_launch, idle)
        show(R.id.widget_compact, active && !expanded)
        show(R.id.widget_controls, active && expanded)
        show(R.id.widget_art, !large && (expanded || (width >= 320 && height >= 56)))
        show(R.id.widget_cover, large && width >= 280)
        show(R.id.widget_stop, active && expanded && width >= 280)
        show(R.id.widget_timeline, active && large)
        show(R.id.widget_progress, active && !large && (scale <= 1.3f || height >= 136))
        show(R.id.widget_order, (mode == WidgetMode.LOADING && (expanded || scale <= 1.2f)) ||
            (large && scale <= 1.3f) || (idle && roomy))
        views.setInt(R.id.widget_title, "setMaxLines", if (large && playerHeight >= 190 && scale <= 1.1f) 2 else 1)
        views.setTextViewTextSize(R.id.widget_title, android.util.TypedValue.COMPLEX_UNIT_SP,
            if (large && width >= 320) 20f else 16f)
        val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        show(R.id.widget_queue, !upcoming.isEmpty())
        views.removeAllViews(R.id.widget_rows)
        for (index in upcoming) {
            val row = RemoteViews(context.packageName, R.layout.widget_queue_row)
            if (Build.VERSION.SDK_INT >= 31) palette?.applyToRow(row)
            val source = sources[index]
            row.setTextViewText(R.id.widget_source, source.title)
            row.setContentDescription(R.id.widget_row, context.getString(R.string.queue_play, source.title))
            row.setOnClickPendingIntent(R.id.widget_row, if (name == null) PlaybackActions.pendingSource(context, source.id)
                else PlaybackActions.widgetPlay(context, id, PlaybackActions.SOURCE, name, source.id))
            views.addView(R.id.widget_rows, row)
        }
        views.setOnClickPendingIntent(R.id.widget_header, open)
        views.setOnClickPendingIntent(R.id.widget_timeline, open)
        views.setContentDescription(R.id.widget_timeline, context.getString(R.string.transport_open))
        views.setTextViewText(R.id.widget_title, if (current?.preview != null)
            context.getString(R.string.preview_widget, current.title) else current?.title ?: name ?: context.getString(
            if (mode == WidgetMode.LOADING && !expanded && scale > 1.2f) R.string.transport_loading else R.string.app_name))
        views.setTextViewText(R.id.widget_order, when (mode) {
            WidgetMode.IDLE -> if (name == null) context.getString(R.string.player_briefing_title)
                else context.resources.getQuantityString(R.plurals.source_count, sources.size, sources.size)
            WidgetMode.LOADING -> context.getString(R.string.transport_loading)
            WidgetMode.ACTIVE -> with(requireNotNull(current).service) {
                when {
                    current.preview != null -> getString(R.string.preview_return, clockTime(previewReturnPosition() / 1000))
                    current.preparing -> getString(R.string.transport_loading)
                    current.waiting -> getString(R.string.audio_focus_waiting)
                    !current.playing -> getString(R.string.widget_paused)
                    else -> getString(R.string.playing_now) + " · " +
                        getString(R.string.widget_order, queueNumber(), queueSize())
                }
            }
        })
        val art = if (large) R.id.widget_cover else R.id.widget_art
        if (current?.art != null) views.setImageViewBitmap(art, current.art)
        else views.setImageViewResource(art, R.drawable.headlines)
        if (idle) {
            val compact = widgetIconLaunch(width, scale)
            show(R.id.widget_latest, !compact)
            show(R.id.widget_first, !compact)
            show(R.id.widget_latest_icon, compact)
            show(R.id.widget_first_icon, compact)
            val latest = if (compact) R.id.widget_latest_icon else R.id.widget_latest
            val first = if (compact) R.id.widget_first_icon else R.id.widget_first
            views.setOnClickPendingIntent(latest, PlaybackActions.widgetPlay(context, id, PlaybackActions.LATEST, name, null))
            views.setOnClickPendingIntent(first, PlaybackActions.widgetPlay(context, id, PlaybackActions.FIRST, name, null))
            views.setOnClickPendingIntent(R.id.widget_choose, PendingIntent.getActivity(context, id,
                Intent(context, WidgetBriefingActivity::class.java).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id),
                PendingIntent.FLAG_IMMUTABLE))
        } else if (active) {
            requireNotNull(state)
            views.timeline(state.service)
            val toggle = if (expanded) R.id.widget_toggle else R.id.widget_compact_toggle
            views.setImageViewResource(toggle, when {
                state.preview != null -> R.drawable.ic_back
                state.showPause -> R.drawable.ic_pause
                else -> R.drawable.ic_play
            })
            views.setContentDescription(toggle, context.getString(when {
                state.preview != null -> R.string.player_stop_preview
                state.showPause -> R.string.transport_pause
                else -> R.string.schedule_resume
            }))
            command(toggle, PlaybackService.TOGGLE)
            command(R.id.widget_stop, PlaybackService.STOP)
            if (expanded) {
                val back = state.back
                val forward = state.forward
                val jumps = state.preview == null && widgetJumps(width, height, back, forward, scale)
                show(R.id.widget_previous, width >= 200)
                command(R.id.widget_previous, PREVIOUS)
                show(R.id.widget_minus, jumps && back > 0)
                show(R.id.widget_plus, jumps && forward > 0)
                views.setTextViewText(R.id.widget_minus_seconds, back.toString())
                views.setTextViewText(R.id.widget_plus_seconds, forward.toString())
                views.setContentDescription(R.id.widget_minus, context.resources.getQuantityString(R.plurals.widget_back, back, back))
                views.setContentDescription(R.id.widget_plus, context.resources.getQuantityString(R.plurals.widget_forward, forward, forward))
                command(R.id.widget_minus, REWIND)
                command(R.id.widget_plus, ADVANCE)
                if (Build.VERSION.SDK_INT >= 31) {
                    views.setViewLayoutHeight(toggle, if (roomy) 56f else 48f, android.util.TypedValue.COMPLEX_UNIT_DIP)
                }
                views.setBoolean(R.id.widget_next, "setEnabled", state.next)
                views.setInt(R.id.widget_next, "setImageAlpha", if (state.next) 255 else 90)
                command(R.id.widget_next, PlaybackService.NEXT)
            } else {
                show(R.id.widget_compact_next, state.next && width >= 244)
                command(R.id.widget_compact_next, PlaybackService.NEXT)
            }
        }
        manager.updateAppWidget(id, views)
    }
    progressIds = if (active) ids else intArrayOf()
    if (active && state?.playing == true && progressIds.isNotEmpty()) state.service.scheduleWidgetTick()
}

@Composable
internal fun MiniPlayer(expand: (() -> Unit)? = null) {
    sampleSession?.let {
        SamplePlayer(it, transport?.takeIf { state -> state.waiting }?.title)
        return
    }
    val state = transport ?: return
    if (state.loading) return
    val context = LocalContext.current
    Surface(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), shape = MaterialTheme.shapes.extraLarge,
        color = if (state.preview == null) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.tertiaryContainer) {
        Row(Modifier.fillMaxWidth().clickable(onClickLabel = stringResource(R.string.transport_open)) {
            if (expand != null) expand()
            else context.startActivity(Intent(context, MainActivity::class.java).setAction(MainActivity.OPEN_PLAYER))
        }.padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Cover(state.art ?: state.service.cover(), 44)
            key(state.service, state.playbackId) {
                MiniTimeline(state, Modifier.weight(1f).padding(start = 10.dp, top = 8.dp, bottom = 8.dp))
            }
            if (state.preview != null) {
                FilledTonalButton(onClick = { state.service.returnFromPreview(state.playbackId) }) {
                    Text(stringResource(R.string.player_stop_preview))
                }
            } else FilledIconButton(onClick = { context.startService(context.command(PlaybackService.TOGGLE)) },
                shape = if (state.showPause) MaterialTheme.shapes.medium else MaterialTheme.shapes.extraLarge) {
                Icon(painterResource(if (state.showPause) R.drawable.ic_pause else R.drawable.ic_play),
                    stringResource(if (state.showPause) R.string.transport_pause else R.string.schedule_resume))
            }
            if (state.next && state.preview == null) IconButton(onClick = { context.startService(context.command(PlaybackService.NEXT)) }) {
                Icon(painterResource(R.drawable.ic_next), stringResource(R.string.transport_next))
            }
        }
    }
}

@Composable
private fun MiniTimeline(state: Transport, modifier: Modifier) {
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
    var pending by remember { mutableStateOf<Int?>(null) }
    fun seek(target: Int): Boolean {
        if (transport?.service !== service || service.playbackId() != state.playbackId ||
            service.preview() != null || duration <= 0) return false
        service.seek(target.toLong())
        position = target
        return true
    }
    val preview = state.preview
    val length = if (preview == null) duration else preview.to - preview.from
    val elapsed = if (preview == null) pending ?: position else previewElapsed(position, preview.from, length)
    val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
    val scrubbing = if (preview != null || duration <= 0) Modifier else Modifier
        .semantics { setProgress { seek((it.coerceIn(0f, 1f) * duration).toInt()) } }
        .pointerInput(duration, direction) {
            detectHorizontalDragGestures(
                onDragCancel = { pending = null },
                onDragEnd = { pending?.let { seek(it) }; pending = null },
            ) { change, _ ->
                change.consume()
                val fraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                pending = ((if (direction == LayoutDirection.Rtl) 1f - fraction else fraction) * duration).toInt()
            }
        }
    Column(modifier.then(scrubbing)) {
        val status = stringResource(when {
            preview != null -> R.string.section_playing
            state.preparing -> R.string.transport_loading
            state.waiting -> R.string.player_waiting
            state.playing -> R.string.playing_now
            else -> R.string.widget_paused
        })
        Text("$status · ${clockTime(elapsed / 1000)} / ${clockTime(length / 1000)}",
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        Text(state.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
        LinearProgressIndicator(
            progress = { (elapsed.toFloat() / length.coerceAtLeast(1)).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp, end = 8.dp),
        )
    }
}
