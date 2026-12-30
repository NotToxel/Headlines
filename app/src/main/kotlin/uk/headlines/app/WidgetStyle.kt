package uk.headlines.app

import android.content.Context
import android.content.res.ColorStateList
import android.os.Build
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import androidx.compose.material3.ColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb

internal fun previewElapsed(position: Int, start: Int, duration: Int): Int =
    (position.toLong() - start).coerceIn(0, duration.coerceAtLeast(0).toLong()).toInt()

// The one-based bulletin number is the zero-based index of the following source.
internal fun widgetUpcoming(number: Int, size: Int, height: Int, fontScale: Float): IntRange {
    if (number !in 0 until size) return IntRange.EMPTY
    // Reserve the player, panel padding and heading before fitting up to three lines.
    val scale = fontScale.coerceAtLeast(1f)
    val reserved = if (number == 0) 148 + 24 * scale else 150 + 50 * scale
    val rows = ((height - reserved) / maxOf(48f, 22 * scale)).toInt().coerceIn(0, 3)
    return number until minOf(size, number + rows)
}

// Reserve a full touch target for the chooser and allow both launch labels to scale.
internal fun widgetIconLaunch(width: Int, scale: Float) = width < 84 + 176 * scale.coerceAtLeast(1f)

// Each secondary button needs 48dp plus margins. Play gets a quarter more width.
internal fun widgetJumps(width: Int, height: Int, back: Int, forward: Int, scale: Float): Boolean {
    val count = (if (back > 0) 1 else 0) + (if (forward > 0) 1 else 0)
    return height >= 136 && width >= 24 + 52 * (3.25f + count) && scale <= 1.3f
}

// The launcher can switch night mode without requesting a fresh widget.
@RequiresApi(Build.VERSION_CODES.S)
internal class WidgetPalette(context: Context) {
    private val light = headlinesColors(context, false)
    private val dark = headlinesColors(context, true)

    private fun RemoteViews.tint(id: Int, method: String, role: ColorScheme.() -> Color) {
        setColorStateList(id, method, ColorStateList.valueOf(light.role().toArgb()),
            ColorStateList.valueOf(dark.role().toArgb()))
    }

    fun applyTo(views: RemoteViews) = with(views) {
        for (id in listOf(android.R.id.background, R.id.widget_cover, R.id.widget_art)) {
            tint(id, "setBackgroundTintList") { surfaceContainerHigh }
        }
        for (id in listOf(R.id.widget_latest, R.id.widget_latest_icon, R.id.widget_toggle, R.id.widget_compact_toggle)) {
            tint(id, "setBackgroundTintList") { primary }
        }
        for (id in listOf(R.id.widget_first, R.id.widget_first_icon, R.id.widget_choose, R.id.widget_queue, R.id.widget_previous, R.id.widget_next,
            R.id.widget_minus, R.id.widget_plus)) {
            tint(id, "setBackgroundTintList") { surface }
        }
        for (id in listOf(R.id.widget_latest_icon, R.id.widget_toggle, R.id.widget_compact_toggle)) {
            tint(id, "setImageTintList") { onPrimary }
        }
        for (id in listOf(R.id.widget_choose, R.id.widget_first_icon, R.id.widget_stop, R.id.widget_compact_next)) {
            tint(id, "setImageTintList") { onSurface }
        }
        for (id in listOf(R.id.widget_previous, R.id.widget_next, R.id.widget_minus_icon, R.id.widget_plus_icon)) {
            tint(id, "setImageTintList") { onSurface }
        }
        for (id in listOf(R.id.widget_minus_seconds, R.id.widget_plus_seconds)) {
            tint(id, "setTextColor") { onSurface }
        }
        for (id in listOf(R.id.widget_track, R.id.widget_progress)) {
            tint(id, "setProgressTintList") { primary }
            tint(id, "setProgressBackgroundTintList") { surface }
        }
        tint(R.id.widget_latest, "setTextColor") { onPrimary }
        for (id in listOf(R.id.widget_elapsed,
            R.id.widget_first, R.id.widget_up_next)) {
            tint(id, "setTextColor") { primary }
        }
        tint(R.id.widget_order, "setBackgroundTintList") { primaryContainer }
        tint(R.id.widget_order, "setTextColor") { onPrimaryContainer }
        for (id in listOf(R.id.widget_title, R.id.widget_duration)) {
            tint(id, "setTextColor") { onSurface }
        }
    }

    fun applyToRow(row: RemoteViews) = with(row) {
        tint(R.id.widget_row_play, "setImageTintList") { primary }
        tint(R.id.widget_source, "setTextColor") { onSurface }
    }
}
