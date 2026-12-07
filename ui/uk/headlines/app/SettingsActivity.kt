package uk.headlines.app

import android.os.Bundle
import android.content.SharedPreferences
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = PlayerSettings(this)
        val schedule = DownloadSchedule(this)
        headlinesContent { Settings(settings, schedule, ::finish) }
    }
}

@Composable
private fun Settings(settings: PlayerSettings, schedule: DownloadSchedule, back: () -> Unit) {
    var speed by remember { mutableFloatStateOf(settings.speed()) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    HeadlinesScreen("Settings", navigation = { BackControl(back) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SectionTitle("Playback")
            FilledTonalButton(onClick = { showSpeed = true }) { Text("Playback speed · " + PlayerSettings.label(speed)) }
            SettingSwitch(settings, PlayerSettings.NORMALIZE, true, "Normalize volume",
                "Brings bulletins closer to the same listening level.")
            SettingSwitch(settings, PlayerSettings.SILENCE, false, "Skip long silences",
                "Shortens pauses of about one second or longer.")
            SettingSwitch(settings, PlayerSettings.ADS, false, "Skip possible ad breaks",
                "Skips matched and likely ad breaks. Use Undo skip to replay a section.")
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            DownloadSettings(schedule)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            SectionTitle("Trim audio")
            TrimSetting(settings, PlayerSettings.START, "Cut from start")
            TrimSetting(settings, PlayerSettings.END, "Cut from end")
            Text("Playback edits keep the original downloads intact.", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            SectionTitle("About")
            Text("Headlines plays publisher audio on this device. Background playback uses Android media controls.")
            Text("Artwork and audio come from publisher feeds where available.")
        }
    }
    if (showSpeed) SpeedDialog(settings, { showSpeed = false }) {
        settings.values.edit().putFloat(PlayerSettings.SPEED, it).apply()
        speed = it
        showSpeed = false
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DownloadSettings(schedule: DownloadSchedule) {
    var routines by remember { mutableStateOf(schedule.routines()) }
    var unmetered by remember { mutableStateOf(schedule.unmetered()) }
    var lastRun by remember { mutableLongStateOf(schedule.values.getLong(DownloadSchedule.LAST_RUN, 0)) }
    var showEditor by rememberSaveable { mutableStateOf(false) }
    var editKey by rememberSaveable { mutableStateOf<String?>(null) }
    val edited = routines.firstOrNull { it.key() == editKey }

    DisposableEffect(schedule) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
            if (key == DownloadSchedule.LAST_RUN) lastRun = prefs.getLong(key, 0)
        }
        schedule.values.registerOnSharedPreferenceChangeListener(listener)
        onDispose { schedule.values.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    fun save(updated: List<DownloadSchedule.Routine>) {
        schedule.save(updated)
        routines = schedule.routines()
    }

    SectionTitle("Scheduled downloads")
    Text(
        if (routines.isEmpty()) "Off. Add a routine to download your selected sources automatically."
        else "Downloads start after the scheduled time when Android allows and the network is available.",
        style = MaterialTheme.typography.bodyMedium,
    )
    for (routine in routines) {
        val time = formatRoutineTime(routine.minutes)
        ListItem(
            leadingContent = { Icon(painterResource(R.drawable.ic_schedule), null) },
            supportingContent = { Text(routine.days.label) },
            trailingContent = {
                FilledTonalIconButton(onClick = { save(routines.filter { it.key() != routine.key() }) }) {
                    Icon(painterResource(R.drawable.ic_remove), "Remove $time, ${routine.days.label}")
                }
            },
        ) {
            FilledTonalButton(onClick = {
                editKey = routine.key()
                showEditor = true
            }) { Text(time) }
        }
    }
    FilledTonalButton(
        onClick = { editKey = null; showEditor = true },
        shapes = ButtonDefaults.shapes(),
    ) { ActionLabel(R.drawable.ic_add, "Add download routine") }
    if (routines.isNotEmpty()) {
        ListItem(
            modifier = Modifier.toggleable(unmetered, role = Role.Switch, onValueChange = {
                schedule.setUnmetered(it)
                unmetered = it
            }),
            supportingContent = { Text("Use Wi-Fi or another unmetered connection.") },
            trailingContent = { Switch(checked = unmetered, onCheckedChange = null) },
        ) { Text("Unmetered networks only") }
        if (lastRun > 0) {
            val ago = DateUtils.getRelativeTimeSpanString(lastRun)
            val ready = schedule.values.getInt("last_ready", 0)
            val total = schedule.values.getInt("last_total", 0)
            Text("Last run $ago · $ready of $total editions available", style = MaterialTheme.typography.bodyMedium)
        }
    }
    if (showEditor) {
        RoutineEditor(edited, { showEditor = false }) {
            save(routines.filter { it.key() != editKey } + it)
            showEditor = false
        }
    }
}

private fun formatRoutineTime(minutes: Int): String =
    LocalTime.of(minutes / 60, minutes % 60).format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT))

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RoutineEditor(
    routine: DownloadSchedule.Routine?,
    dismiss: () -> Unit,
    save: (DownloadSchedule.Routine) -> Unit,
) {
    val minutes = routine?.minutes ?: 7 * 60
    val time = rememberTimePickerState(minutes / 60, minutes % 60, DateFormat.is24HourFormat(LocalContext.current))
    var days by rememberSaveable { mutableStateOf(routine?.days ?: DownloadSchedule.Days.DAILY) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(if (routine == null) "New download routine" else "Edit download routine") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                TimeInput(time)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DownloadSchedule.Days.values().forEach { option ->
                        FilterChip(selected = days == option, onClick = { days = option }, label = { Text(option.label) })
                    }
                }
            }
        },
        confirmButton = { Button(onClick = { save(DownloadSchedule.Routine(time.hour * 60 + time.minute, days)) }) {
            ActionLabel(R.drawable.ic_check, "Save routine")
        } },
        dismissButton = { TextButton(onClick = dismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SettingSwitch(settings: PlayerSettings, key: String, default: Boolean, title: String, detail: String) {
    var enabled by remember { mutableStateOf(settings.values.getBoolean(key, default)) }
    ListItem(
        modifier = Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = {
            enabled = it
            settings.values.edit().putBoolean(key, it).apply()
        }),
        supportingContent = { Text(detail) },
        trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
    ) { Text(title) }
}

@Composable
private fun TrimSetting(settings: PlayerSettings, key: String, title: String) {
    var seconds by remember { mutableIntStateOf(settings.values.getInt(key, 0)) }
    fun adjust(delta: Int) {
        seconds = (seconds + delta).coerceIn(0, 300)
        settings.values.edit().putInt(key, seconds).apply()
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f))
        FilledTonalIconButton(onClick = { adjust(-5) }, enabled = seconds > 0,
            modifier = Modifier.semantics { contentDescription = "$title, subtract five seconds" }) { Text("−") }
        Text("$seconds s", Modifier.padding(horizontal = 8.dp), style = MaterialTheme.typography.labelLarge)
        FilledTonalIconButton(onClick = { adjust(5) }, enabled = seconds < 300,
            modifier = Modifier.semantics { contentDescription = "$title, add five seconds" }) { Text("+") }
    }
}

