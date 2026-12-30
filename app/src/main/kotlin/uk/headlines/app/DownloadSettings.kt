package uk.headlines.app

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

@Composable
internal fun DownloadSettings(schedule: DownloadSchedule) {
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val catalog = SourceCatalog.get(context)
    var routines by remember { mutableStateOf<List<DownloadSchedule.Routine>>(schedule.routines()) }
    var unmetered by remember { mutableStateOf(schedule.unmetered()) }
    var lastRun by remember { mutableLongStateOf(schedule.values.getLong(DownloadSchedule.LAST_RUN, 0)) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editId by rememberSaveable { mutableStateOf<String?>(null) }
    var waiting by remember { mutableStateOf(routines.associate { it.id() to schedule.waiting(it.id()) }) }
    var pausedIds by remember { mutableStateOf(routines.filter { schedule.paused(it.id()) }.map { it.id() }.toSet()) }
    var deleteId by rememberSaveable { mutableStateOf<String?>(null) }
    var restricted by remember { mutableStateOf(schedule.backgroundRestricted()) }
    var notificationsEnabled by remember { mutableStateOf(true) }
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        notificationsEnabled = BriefingNotification.enabled(context)
    }

    DisposableEffect(schedule, lifecycle) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key?.startsWith(DownloadSchedule.WAITING) == true)
                waiting = schedule.routines().associate { it.id() to schedule.waiting(it.id()) }
            if (key == DownloadSchedule.LAST_RUN) lastRun = prefs.getLong(key, 0)
            if (key?.startsWith("paused.") == true) {
                pausedIds = schedule.routines().filter { schedule.paused(it.id()) }.map { it.id() }.toSet()
            }
        }
        val resume = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                restricted = schedule.backgroundRestricted()
                if (routines.any { it.notifyWhenReady() }) {
                    notificationsEnabled = BriefingNotification.enabled(context)
                }
            }
        }
        schedule.values.registerOnSharedPreferenceChangeListener(listener)
        lifecycle.addObserver(resume)
        onDispose {
            lifecycle.removeObserver(resume)
            schedule.values.unregisterOnSharedPreferenceChangeListener(listener)
        }
    }

    fun save(updated: List<DownloadSchedule.Routine>) {
        schedule.save(updated)
        routines = schedule.routines()
    }

    if (routines.isEmpty()) EmptyState(R.string.nothing_scheduled, R.string.schedule_hint, R.drawable.ic_schedule)
    FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = { editId = null; showEditor = true }) {
        ActionLabel(R.drawable.ic_add, stringResource(R.string.schedule_add))
    }
    for (routine in routines) {
        val paused = routine.id() in pausedIds
        Card(onClick = { editId = routine.id(); showEditor = true }, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatRoutineTime(routine.minutes(), locale), Modifier.weight(1f),
                        style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.schedule_edit), Modifier.rotate(180f))
                }
                if (routine.name().isNotBlank()) Text(routine.name(), style = MaterialTheme.typography.titleMedium)
                Text(dayLabel(routine.days(), locale), style = MaterialTheme.typography.bodyMedium)
                val sourceLabel = routine.sourceIds()?.let { sourceCount(routine.sources(catalog).size) }
                    ?: stringResource(R.string.schedule_default_sources)
                Text(sourceLabel + if (routine.notifyWhenReady()) " · " + stringResource(R.string.schedule_notification_label) else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!paused) {
                    val pending = waiting[routine.id()].orEmpty().mapNotNull { catalog.find(it)?.title }
                    val next = routine.next(java.time.ZonedDateTime.now())
                    val format = DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.SHORT).withLocale(locale)
                    Text(if (pending.isEmpty()) stringResource(R.string.next_download, next.format(format))
                        else stringResource(R.string.checking_late, pending.joinToString()),
                        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
                if (paused) {
                    Text(stringResource(R.string.schedule_paused))
                    FilledTonalButton(onClick = { schedule.resume(routine.id()) }) {
                        Text(stringResource(R.string.schedule_resume))
                    }
                }
            }
        }
    }
    if (routines.isNotEmpty()) {
        Text(stringResource(R.string.schedule_delay), style = MaterialTheme.typography.bodySmall)
        if (routines.any { it.notifyWhenReady() } && !notificationsEnabled) {
            Text("Allow briefing notifications to get a Play button when audio is ready.",
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                val manager = BriefingNotification.manager(context)
                val intent = if (manager.areNotificationsEnabled()) {
                    Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_CHANNEL_ID, BriefingNotification.CHANNEL)
                } else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                context.startActivity(intent.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName))
            }) { Text("Notification settings") }
        }
        if (restricted) {
            Text("Android is restricting Headlines in the background. Check its battery setting if downloads are delayed.",
                style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = {
                context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.fromParts("package", context.packageName, null)))
            }) { Text("Open app settings") }
        }
        ListItem(
            modifier = Modifier.toggleable(unmetered, role = Role.Switch, onValueChange = {
                schedule.setUnmetered(it)
                unmetered = it
            }),
            supportingContent = { Text("Use Wi-Fi or another unmetered connection by default.") },
            trailingContent = { Switch(checked = unmetered, onCheckedChange = null) },
        ) { Text("Unmetered networks only") }
        if (lastRun > 0) {
            val ago = DateUtils.getRelativeTimeSpanString(lastRun)
            val ready = schedule.values.getInt(DownloadSchedule.LAST_READY, 0)
            val total = schedule.values.getInt(DownloadSchedule.LAST_TOTAL, 0)
            Text("Last run $ago · $ready of $total editions available", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (showEditor) {
        val edited = routines.firstOrNull { it.id() == editId }
        RoutineEditor(edited, catalog, { showEditor = false }, {
            showEditor = false
            deleteId = edited?.id()
        }) {
            save(routines.filter { routine -> routine.id() != editId } + it)
            showEditor = false
            if (it.notifyWhenReady()) {
                notificationsEnabled = BriefingNotification.enabled(context)
                if (edited?.notifyWhenReady() != true && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
    deleteId?.let { id ->
        AlertDialog(
            onDismissRequest = { deleteId = null },
            title = { Text(stringResource(R.string.schedule_delete_title)) },
            confirmButton = {
                TextButton(onClick = {
                    save(routines.filter { it.id() != id })
                    deleteId = null
                }) { Text(stringResource(R.string.schedule_delete_confirm)) }
            },
            dismissButton = { TextButton(onClick = { deleteId = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun formatRoutineTime(minutes: Int, locale: Locale): String {
    val context = LocalContext.current
    val format = DateFormat.getBestDateTimePattern(locale,
        if (DateFormat.is24HourFormat(context)) "Hm" else "hm")
    return LocalTime.of(minutes / 60, minutes % 60)
        .format(DateTimeFormatter.ofPattern(format, locale))
}

private fun dayLabel(days: Int, locale: Locale): String = when (days) {
    DownloadSchedule.DAILY -> "Daily"
    DownloadSchedule.WEEKDAYS -> "Weekdays"
    DownloadSchedule.WEEKENDS -> "Weekends"
    else -> DayOfWeek.entries.filter { days and (1 shl (it.value - 1)) != 0 }
        .joinToString(", ") { it.getDisplayName(TextStyle.SHORT, locale) }
}

private fun sourceCount(count: Int) = if (count == 1) "1 source" else "$count sources"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineEditor(
    routine: DownloadSchedule.Routine?,
    catalog: SourceCatalog,
    dismiss: () -> Unit,
    delete: () -> Unit,
    save: (DownloadSchedule.Routine) -> Unit,
) {
    var minutes by rememberSaveable { mutableIntStateOf(routine?.minutes() ?: 7 * 60) }
    val context = LocalContext.current
    val locale = LocalConfiguration.current.locales[0]
    var name by rememberSaveable { mutableStateOf(routine?.name().orEmpty()) }
    var days by rememberSaveable { mutableIntStateOf(routine?.days() ?: DownloadSchedule.DAILY) }
    var customDays by rememberSaveable { mutableStateOf(days !in listOf(DownloadSchedule.DAILY, DownloadSchedule.WEEKDAYS, DownloadSchedule.WEEKENDS)) }
    var notifications by rememberSaveable { mutableStateOf(routine?.notifyWhenReady() ?: false) }
    var window by rememberSaveable { mutableIntStateOf(routine?.window() ?: 0) }
    var pauseUnused by rememberSaveable { mutableStateOf(routine?.pauseWhenUnused() ?: true) }
    var sources by rememberSaveable { mutableStateOf<List<String>?>(routine?.sources(catalog)?.map { it.id }?.let { ArrayList(it) }
        ?.takeIf { routine.sourceIds() != null }) }
    var network by rememberSaveable { mutableStateOf(routine?.network() ?: DownloadSchedule.Network.DEFAULT) }
    var advanced by rememberSaveable { mutableStateOf(network != DownloadSchedule.Network.DEFAULT) }
    var chooseSources by rememberSaveable { mutableStateOf(false) }
    if (chooseSources) {
        BriefingSources(catalog, sources, { chooseSources = false }) {
            sources = it
            chooseSources = false
        }
        return
    }
    EditorDialog(if (routine == null) R.string.schedule_new_title else R.string.schedule_edit_title, dismiss, action = {
        Button(modifier = Modifier.fillMaxWidth(), enabled = days != 0 && sources?.isEmpty() != true, onClick = {
            save(DownloadSchedule.Routine(routine?.id(), minutes, days, name.trim(),
                sources, notifications, network, pauseUnused, window))
        }) { Text(stringResource(R.string.schedule_save_action)) }
    }) {
        item {
            val focus = LocalFocusManager.current
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { if (it.length <= 60) name = it }, Modifier.fillMaxWidth(),
                    label = { Text("Name (optional)") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done))
                Surface(onClick = {
                    focus.clearFocus()
                    android.app.TimePickerDialog(context, { _, hour, minute -> minutes = hour * 60 + minute },
                        minutes / 60, minutes % 60, DateFormat.is24HourFormat(context)).show()
                }, shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(painterResource(R.drawable.ic_schedule), null)
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.schedule_time), style = MaterialTheme.typography.labelLarge)
                            Text(formatRoutineTime(minutes, locale), style = MaterialTheme.typography.headlineSmall)
                        }
                        Icon(painterResource(R.drawable.ic_expand), stringResource(R.string.schedule_edit))
                    }
                }
                Text(stringResource(R.string.schedule_repeat), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(DownloadSchedule.DAILY, DownloadSchedule.WEEKDAYS, DownloadSchedule.WEEKENDS).forEach { preset ->
                        FilterChip(selected = !customDays && days == preset,
                            onClick = { focus.clearFocus(); days = preset; customDays = false }, label = { Text(dayLabel(preset, locale)) })
                    }
                    FilterChip(selected = customDays, onClick = { focus.clearFocus(); customDays = true }, label = { Text("Custom days") })
                }
                if (customDays) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DayOfWeek.entries.forEach { day ->
                        val bit = 1 shl (day.value - 1)
                        FilterChip(
                            selected = days and bit != 0,
                            onClick = { focus.clearFocus(); days = days xor bit },
                            label = { Text(day.getDisplayName(TextStyle.SHORT, locale)) },
                            modifier = Modifier.semantics { contentDescription = day.getDisplayName(TextStyle.FULL, locale) },
                        )
                    }
                }
                if (days == 0) Text("Choose at least one day.", style = MaterialTheme.typography.bodySmall)
                HorizontalDivider()
                FilledTonalButton(modifier = Modifier.fillMaxWidth(), onClick = { chooseSources = true }) {
                    Text(sources?.let { "Choose sources · ${sourceCount(it.size)}" } ?: "Choose sources · My briefing")
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(notifications, role = Role.Switch) { notifications = it },
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Notify when ready to play", Modifier.weight(1f))
                    Switch(notifications, onCheckedChange = null)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(window > 0, role = Role.Switch) { window = if (it) 30 else 0 },
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.late_title), Modifier.weight(1f))
                    Switch(window > 0, onCheckedChange = null)
                }
                if (window > 0) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (value in listOf(30, 45)) FilterChip(selected = window == value,
                            onClick = { window = value }, label = { Text(stringResource(R.string.late_until, value)) })
                    }
                    Text(stringResource(R.string.late_hint), style = MaterialTheme.typography.bodySmall)
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .toggleable(pauseUnused, role = Role.Switch) { pauseUnused = it },
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.schedule_pause_unused))
                        Text(stringResource(R.string.schedule_pause_unused_detail), style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(pauseUnused, onCheckedChange = null)
                }
                TextButton(onClick = { advanced = !advanced }) {
                    Text(if (advanced) "Hide network options" else "Network options")
                }
                if (advanced) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DownloadSchedule.Network.entries.forEach { option ->
                        FilterChip(selected = network == option, onClick = { network = option },
                            label = { Text(option.label) })
                    }
                }
                if (routine != null) TextButton(onClick = delete) {
                    Text(stringResource(R.string.schedule_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
}

@Composable
private fun BriefingSources(
    catalog: SourceCatalog,
    current: List<String>?,
    dismiss: () -> Unit,
    done: (List<String>?) -> Unit,
) {
    var useDefault by rememberSaveable { mutableStateOf(current == null) }
    var selected by rememberSaveable { mutableStateOf<List<String>>(current ?: ArrayList(catalog.selected().map { it.id })) }
    val locale = LocalConfiguration.current.locales[0]
    val available = remember(catalog, locale) { catalog.all().sortedBy { it.title.lowercase(locale) } }
    EditorDialog(R.string.schedule_source_title, dismiss, action = {
        Button(modifier = Modifier.fillMaxWidth(), enabled = useDefault || selected.isNotEmpty(),
            onClick = { done(if (useDefault) null else selected) }) {
            Text(stringResource(android.R.string.ok))
        }
    }) {
        item {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(useDefault, role = Role.Switch) { useDefault = it },
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Use My briefing sources", Modifier.weight(1f))
                Switch(useDefault, onCheckedChange = null)
            }
            if (useDefault) {
                Text("Follows your current source selection and playback order.", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (!useDefault) {
            if (selected.isNotEmpty()) item { Text("Playback order", style = MaterialTheme.typography.titleSmall) }
            items(selected.mapNotNull { catalog.find(it) }, key = { it.id }) { source ->
                val index = selected.indexOf(source.id)
                Column(Modifier.fillMaxWidth()) {
                    Text(source.title, style = MaterialTheme.typography.titleMedium)
                    Row {
                        for (step in listOf(-1, 1)) {
                            IconButton(enabled = index + step in selected.indices, onClick = {
                                selected = ArrayList(selected).apply { add(index + step, removeAt(index)) }
                            }) {
                                val direction = if (step < 0) "up" else "down"
                                Icon(painterResource(R.drawable.ic_back), "Move ${source.title} $direction",
                                    Modifier.rotate(if (step < 0) 90f else -90f))
                            }
                        }
                        IconButton(onClick = { selected = ArrayList(selected - source.id) }) {
                            Icon(painterResource(R.drawable.ic_remove), "Remove ${source.title}")
                        }
                    }
                }
            }
            item {
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text("Add sources", style = MaterialTheme.typography.titleSmall)
            }
            items(available.filterNot { it.id in selected }, key = { it.id }) { source ->
                TextButton(onClick = { selected = ArrayList(selected + source.id) }) {
                    ActionLabel(R.drawable.ic_add, source.title)
                }
            }
        }
    }
}
