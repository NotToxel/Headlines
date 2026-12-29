package uk.headlines.app

import android.content.Context
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.json.JSONArray

/** Keep the current queue first, followed by sources unique to saved copies and routines. */
internal fun briefingSourceIds(
    current: List<String>, named: List<List<String>>, scheduled: List<List<String>?>
): Set<String> = linkedSetOf<String>().apply {
    addAll(current)
    named.forEach { addAll(it) }
    // A null source list follows the current queue, already included above.
    scheduled.filterNotNull().forEach { addAll(it) }
}

internal fun briefingMembers(context: Context): Set<String> {
    val catalog = SourceCatalog.get(context)
    val copies = Briefings(context)
    return briefingSourceIds(
        catalog.selected().map { it.id },
        copies.names().map { name -> copies.load(name, catalog).map { it.id } },
        DownloadSchedule(context).routines().map { it.sourceIds() }
    )
}

/** Named copies are independent of the editable working queue and scheduled source lists. */
internal class Briefings(context: Context) {
    private val prefs = context.getSharedPreferences("named_briefings", Context.MODE_PRIVATE)
    fun names() = prefs.all.keys.sortedWith(String.CASE_INSENSITIVE_ORDER)
    fun save(name: String, sources: List<SourceCatalog.Source>) {
        prefs.edit().putString(name, JSONArray(sources.map { it.id }).toString()).apply()
    }
    fun remove(name: String) = prefs.edit().remove(name).apply()
    fun load(name: String, catalog: SourceCatalog): List<SourceCatalog.Source> {
        val ids = JSONArray(prefs.getString(name, "[]"))
        return (0 until ids.length()).mapNotNull { catalog.find(ids.getString(it)) }.distinct()
    }
}

@Composable
internal fun BriefingPicker(modifier: Modifier, playing: Boolean, onChanged: () -> Unit) {
    val context = LocalContext.current
    val library = remember { Briefings(context) }
    val catalog = remember { SourceCatalog.get(context) }
    var open by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var names by remember { mutableStateOf(library.names()) }
    var deleting by remember { mutableStateOf<String?>(null) }
    FilledTonalButton(modifier = modifier.heightIn(min = 52.dp), shape = MaterialTheme.shapes.large,
        contentPadding = PaddingValues(8.dp), onClick = { names = library.names(); open = true }) {
        Icon(painterResource(R.drawable.ic_sections), null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.briefing_library))
    }
    if (!open) return
    var saving by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf<String?>(null) }
    val current = remember(catalog) { catalog.selected() }
    EditorDialog(R.string.briefing_library, { open = false }) {
        item {
            if (playing) Text(stringResource(R.string.next_selection), color = MaterialTheme.colorScheme.primary)
            if (!saving) FilledTonalButton(modifier = Modifier.fillMaxWidth(), enabled = current.isNotEmpty(),
                onClick = { saving = true }) {
                ActionLabel(R.drawable.ic_add, stringResource(R.string.save_current_order))
            } else {
                OutlinedTextField(name, { if (it.length <= 48) name = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.briefing_name)) })
                val key = name.trim()
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = key.isNotEmpty() && current.isNotEmpty(), onClick = {
                        library.save(key, current)
                        names = library.names()
                        expanded = key
                        name = ""
                        saving = false
                    }) { Text(stringResource(if (key in names) R.string.replace_list else R.string.save_list)) }
                    TextButton(onClick = { saving = false }) { Text(stringResource(android.R.string.cancel)) }
                }
            }
        }
        if (names.isEmpty() && !saving) item {
            if (current.isEmpty()) EmptyState(R.string.nothing_selected, R.string.source_briefing_empty, R.drawable.ic_sections)
            else EmptyState(R.string.no_lists, R.string.save_order, R.drawable.ic_sections)
        }
        if (names.isNotEmpty()) item {
            Text(stringResource(R.string.briefing_help), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(names, key = { it }) { title ->
            val sources = library.load(title, catalog)
            val show = expanded == title
            Card(onClick = { expanded = if (show) null else title }, modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    sources.firstOrNull()?.let { SourceCover(it, 40) }
                    Column(Modifier.weight(1f)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        Text(pluralStringResource(R.plurals.source_count, sources.size, sources.size),
                            style = MaterialTheme.typography.bodySmall)
                    }
                    Icon(painterResource(if (show) R.drawable.ic_remove else R.drawable.ic_expand), null)
                }
                if (show) Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    sources.forEachIndexed { index, source ->
                        Text((index + 1).toString() + ". " + source.title, style = MaterialTheme.typography.bodyMedium)
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(enabled = sources.isNotEmpty(), onClick = {
                            catalog.setSelected(sources)
                            onChanged()
                            open = false
                        }) { Text(stringResource(R.string.use_list)) }
                        TextButton(onClick = { deleting = title }) {
                            Text(stringResource(R.string.delete_list), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
    deleting?.let { title ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(title) },
            confirmButton = { TextButton(onClick = {
                library.remove(title)
                names = library.names()
                deleting = null
            }) { Text(stringResource(R.string.delete_list)) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
}

@Composable
internal fun BudgetPicker(modifier: Modifier, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    val context = LocalContext.current
    FilledTonalButton(modifier = modifier.heightIn(min = 52.dp), enabled = enabled,
        shape = MaterialTheme.shapes.large, contentPadding = PaddingValues(8.dp), onClick = { open = true }) {
        Icon(painterResource(R.drawable.ic_schedule), null, Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(stringResource(R.string.budget_title))
    }
    if (open) AlertDialog(onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.budget_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.budget_help))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (minutes in listOf(5, 10, 15, 30)) {
                        FilledTonalButton(onClick = {
                            open = false
                            context.startForegroundService(android.content.Intent(context, PlaybackService::class.java)
                                .setAction(PlaybackActions.BUDGET).putExtra("minutes", minutes))
                        }) { Text(stringResource(R.string.budget_minutes, minutes)) }
                    }
                }
            }
        }, confirmButton = {
            TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) }
        })
}
