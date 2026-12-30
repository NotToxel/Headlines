package uk.headlines.app

import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.ceil

internal fun widgetBriefings(context: Context) =
    context.getSharedPreferences("widget_briefings", Context.MODE_PRIVATE)

internal fun forgetWidgets(context: Context, ids: IntArray) {
    widgetBriefings(context).edit { ids.forEach { remove(it.toString()) } }
}

internal fun <T> widgetChoice(name: String?, current: List<T>, load: (String) -> List<T>): Pair<String?, List<T>> {
    if (name != null) {
        val copy = load(name)
        if (copy.isNotEmpty()) return name to copy
    }
    return null to current
}

internal fun listeningMinutes(durations: List<Pair<Int, Float>>): Int? {
    if (durations.isEmpty() || durations.any { (seconds, rate) -> seconds <= 0 || rate <= 0 || !rate.isFinite() }) return null
    return ceil(durations.sumOf { (seconds, rate) -> seconds.toDouble() / rate } / 60).toInt()
}

internal class BriefingEstimate(context: Context) {
    private val settings = PlayerSettings(context)
    private val bulletins = Bulletins(context)
    fun minutes(sources: List<SourceCatalog.Source>) = listeningMinutes(sources.map {
        bulletins.averageSeconds(it) to (settings.sourceSpeed(it.id) ?: settings.speed())
    })
}

@Composable
internal fun BriefingDetails(count: Int, minutes: Int?) {
    val size = pluralStringResource(R.plurals.source_count, count, count)
    Text(if (minutes == null) size else stringResource(R.string.briefing_duration, size, minutes),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private data class Choice(val name: String?, val sources: List<SourceCatalog.Source>, val minutes: Int?)

class WidgetBriefingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (id == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        headlinesContent {
            val choices by produceState<List<Choice>?>(null) {
                value = withContext(Dispatchers.IO) {
                    val catalog = SourceCatalog.get(applicationContext)
                    val library = Briefings(applicationContext)
                    val estimate = BriefingEstimate(applicationContext)
                    val current = catalog.selected()
                    listOf(Choice(null, current, estimate.minutes(current))) + library.names().mapNotNull { name ->
                        val sources = library.load(name, catalog)
                        if (sources.isEmpty()) null else Choice(name, sources, estimate.minutes(sources))
                    }
                }
            }
            EditorDialog(R.string.widget_choose, { finish() }) {
                val rows = choices
                if (rows == null) {
                    item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                } else {
                    val saved = widgetBriefings(applicationContext).getString(id.toString(), null)
                    val selected = saved?.takeIf { name -> rows.any { it.name == name } }
                    item { Text(stringResource(R.string.widget_choose_help), style = MaterialTheme.typography.bodyMedium) }
                    items(rows) { choice ->
                        val active = selected == choice.name
                        Card(onClick = {
                            widgetBriefings(applicationContext).edit { putString(id.toString(), choice.name) }
                            refreshWidgets(applicationContext)
                            finish()
                        }, colors = CardDefaults.cardColors(containerColor = if (active)
                            MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface)) {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                choice.sources.firstOrNull()?.let { SourceCover(it, 40) }
                                Column(Modifier.weight(1f)) {
                                    Text(choice.name ?: stringResource(R.string.widget_follow_home),
                                        style = MaterialTheme.typography.titleMedium)
                                    BriefingDetails(choice.sources.size, choice.minutes)
                                }
                                if (active) Icon(painterResource(R.drawable.ic_check), stringResource(R.string.widget_chosen))
                            }
                        }
                    }
                    if (rows.size == 1) item {
                        Text(stringResource(R.string.widget_save_hint), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}
