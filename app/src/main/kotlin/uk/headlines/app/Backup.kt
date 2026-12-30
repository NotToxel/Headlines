package uk.headlines.app

import androidx.core.content.edit
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.InputStream

internal fun backupName(at: java.time.LocalDateTime = java.time.LocalDateTime.now()): String =
    "Headlines-" + at.format(java.time.format.DateTimeFormatter.ofPattern("uuuu-MM-dd-HHmmss", java.util.Locale.ROOT)) + ".json"

internal const val BACKUP_LIMIT = 512 * 1024

internal fun boundedBackup(input: InputStream): String {
    val buffer = ByteArray(BACKUP_LIMIT + 1)
    var size = 0
    while (size < buffer.size) {
        val count = input.read(buffer, size, buffer.size - size)
        if (count < 0) break
        require(count > 0)
        size += count
    }
    require(size in 1..BACKUP_LIMIT)
    return buffer.decodeToString(0, size, throwOnInvalidSequence = true)
}

/** Only portable preferences. No credentials, URLs, volume overrides or experimental opt-ins. */
private data class Backup(
    val selected: List<SourceCatalog.Source>,
    val copies: Map<String, List<SourceCatalog.Source>>,
    val routines: List<DownloadSchedule.Routine>,
    val speed: Float,
    val overrides: Map<String, Float>,
) {
    fun restore(context: Context) {
        SourceCatalog.get(context).setSelected(selected)
        context.getSharedPreferences("named_briefings", Context.MODE_PRIVATE).edit {
            clear()
            copies.forEach { (name, sources) -> putString(name, JSONArray(sources.map { it.id }).toString()) }
        }
        val prefs = PlayerSettings(context).values
        prefs.edit {
            putFloat(PlayerSettings.SPEED, speed)
            prefs.all.keys.filter { it.startsWith("source_speed.") }.forEach { remove(it) }
            overrides.forEach { (id, rate) -> putFloat("source_speed.$id", rate) }
        }
        val widgets = widgetBriefings(context)
        widgets.edit { widgets.all.filterValues { it !is String || it !in copies.keys }.keys.forEach { remove(it) } }
        DownloadSchedule(context).save(routines)
        refreshWidgets(context)
    }

    companion object {
        fun export(context: Context): ByteArray {
            val catalog = SourceCatalog.get(context)
            val library = Briefings(context)
            val settings = PlayerSettings(context)
            val copies = JSONObject()
            for (name in library.names()) copies.put(name, JSONArray(library.load(name, catalog).map { it.id }))
            val speeds = JSONObject()
            for (source in catalog.all()) settings.sourceSpeed(source.id)?.let { speeds.put(source.id, it) }
            val routines = JSONArray()
            DownloadSchedule(context).routines().forEach { routines.put(it.write()) }
            val json = JSONObject().put("version", 1).put("createdAt", java.time.Instant.now().toString())
                .put("selected", JSONArray(catalog.selected().map { it.id }))
                .put("copies", copies).put("routines", routines).put("speed", settings.speed())
                .put("overrides", speeds).toString()
            require(json.toByteArray().size <= BACKUP_LIMIT)
            parse(context, json)
            return json.toByteArray()
        }

        fun parse(context: Context, text: String): Backup {
            val catalog = SourceCatalog.get(context)
            val root = JSONObject(text)
            require(root.get("version") == 1)
            fun sources(ids: JSONArray): List<SourceCatalog.Source> {
                require(ids.length() <= catalog.all().size)
                return List(ids.length()) { requireNotNull(catalog.find(ids.get(it) as String)) }
                    .also { require(it.distinct().size == it.size) }
            }
            fun rate(value: Any): Float = (value as Number).toFloat().also { require(PlayerSettings.SPEEDS.any { allowed -> allowed == it }) }
            val copies = root.getJSONObject("copies")
            val lists = copies.keys().asSequence().associateWith { name ->
                require(name.isNotBlank() && name.length <= 48)
                sources(copies.getJSONArray(name)).also { require(it.isNotEmpty()) }
            }
            val overrides = root.getJSONObject("overrides")
            val speeds = overrides.keys().asSequence().associateWith {
                requireNotNull(catalog.find(it))
                rate(overrides.get(it))
            }
            val entries = root.getJSONArray("routines")
            require(entries.length() <= 256)
            val routines = List(entries.length()) { index ->
                val row = entries.getJSONObject(index)
                if (row.has("sources")) sources(row.getJSONArray("sources"))
                if (row.has("window")) require(row.get("window") is Int)
                if (row.has("pauseWhenUnused")) require(row.get("pauseWhenUnused") is Boolean)
                require(row.get("notify") is Boolean && row.get("days") is Int && row.get("minutes") is Int)
                DownloadSchedule.Routine.read(row).also {
                    require(it.id().matches(Regex("[A-Za-z0-9_,.-]{1,100}")) && it.name().length <= 256)
                }
            }
            require(routines.distinctBy { it.id() }.size == routines.size)
            return Backup(sources(root.getJSONArray("selected")), lists, routines, rate(root.get("speed")), speeds)
        }
    }
}

@Composable
internal fun BackupControls(onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Backup?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableIntStateOf(0) }
    fun transfer(task: suspend () -> Unit) {
        busy = true
        message = 0
        scope.launch {
            try {
                task()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = R.string.backup_failed
            } finally {
                busy = false
            }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) transfer {
            val bytes = withContext(Dispatchers.Default) { Backup.export(context) }
            withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
            }
            message = R.string.backup_saved
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) transfer {
            val text = withContext(Dispatchers.IO) {
                requireNotNull(context.contentResolver.openInputStream(uri)).use(::boundedBackup)
            }
            pending = withContext(Dispatchers.Default) { Backup.parse(context, text) }
        }
    }
    Text(stringResource(R.string.backup_detail), Modifier.padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            NavigationRow(R.string.backup, R.drawable.ic_copy, R.string.export_hint) {
                if (!busy) save.launch(backupName())
            }
            HorizontalDivider(Modifier.padding(horizontal = 16.dp))
            NavigationRow(R.string.restore, R.drawable.ic_download, R.string.import_hint) {
                if (!busy) load.launch(arrayOf("application/json", "text/plain"))
            }
        }
    }
    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (message != 0) Text(stringResource(message))
    pending?.let { data ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(stringResource(R.string.restore)) },
            text = { Text(stringResource(R.string.restore_warning, androidx.compose.ui.res.pluralStringResource(R.plurals.source_count, data.selected.size, data.selected.size), data.copies.size, data.routines.size),
                Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = { TextButton(onClick = {
                pending = null
                data.restore(context)
                onRestored()
            }) { Text(stringResource(R.string.restore)) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(stringResource(android.R.string.cancel)) } })
    }
}
