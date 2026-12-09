package uk.headlines.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.Locale

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = PlayerSettings(this)
        val schedule = DownloadSchedule(this)
        headlinesContent {
            Settings(settings, schedule, ::finish) { startActivity(Intent(this, AboutActivity::class.java)) }
        }
    }
}

@Composable
private fun Settings(settings: PlayerSettings, schedule: DownloadSchedule, back: () -> Unit, about: () -> Unit) {
    var speed by remember { mutableFloatStateOf(settings.speed()) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    var showDownloads by rememberSaveable { mutableStateOf(false) }
    BackHandler(enabled = showDownloads) { showDownloads = false }
    if (showDownloads) {
        HeadlinesScreen(stringResource(R.string.scheduled_downloads), navigation = { BackControl { showDownloads = false } }) {
            Column(
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) { DownloadSettings(schedule) }
        }
        return
    }
    HeadlinesScreen("Settings", navigation = { BackControl(back) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedButton(onClick = { showDownloads = true }) {
                ActionLabel(R.drawable.ic_schedule, stringResource(R.string.scheduled_downloads))
            }
            SectionTitle("Playback")
            SettingSwitch(settings, PlayerSettings.PLAY_ON_OPEN, false, "Play on open",
                "Start the latest briefing when you launch Headlines from the app icon.")
            FilledTonalButton(onClick = { showSpeed = true }) {
                Text(stringResource(R.string.default_speed_setting, PlayerSettings.label(speed)))
            }
            SettingSwitch(settings, PlayerSettings.NORMALIZE, true, "Normalize volume",
                "Brings bulletins closer to the same listening level.")
            IntervalSetting(settings, PlayerSettings.FORWARD, "Forward button", PlayerSettings.DEFAULT_FORWARD,
                listOf(5, 10, 15, 20, 30, 45, 60))
            IntervalSetting(settings, PlayerSettings.BACK, "Skip-back button", 0,
                listOf(0, 5, 10, 15, 20, 30, 45, 60))
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            SectionTitle("Playback edits")
            SettingSwitch(settings, PlayerSettings.INTRO, false, "Skip detected intros",
                "Skips openings when the audio matches a known pattern.")
            SettingSwitch(settings, PlayerSettings.OUTRO, false, "Skip detected outros",
                "Skips sign-offs when the audio matches a known pattern.")
            SettingSwitch(settings, PlayerSettings.SILENCE, false, "Skip long silences",
                "Shortens pauses of about one second or longer.")
            SettingSwitch(settings, PlayerSettings.ADS, false, stringResource(R.string.skip_ads_title),
                stringResource(R.string.skip_ads_detail))
            SettingSwitch(settings, PlayerSettings.REPEATED_ADS, false, stringResource(R.string.skip_repeated_ads_title),
                stringResource(R.string.skip_repeated_ads_detail))
            IntervalSetting(settings, PlayerSettings.AD_LEAD, "Start skipping ads earlier", PlayerSettings.DEFAULT_AD_LEAD,
                (0..5).toList(), zeroLabel = "0 seconds")
            IntervalSetting(settings, PlayerSettings.AD_TAIL, "Resume later after ads", PlayerSettings.DEFAULT_AD_TAIL,
                (0..5).toList(), zeroLabel = "0 seconds")
            SectionTitle("Manual trim")
            TrimSetting(settings, PlayerSettings.START, "Cut from start")
            TrimSetting(settings, PlayerSettings.END, "Cut from end")
            Text("Playback edits keep the original downloads intact.", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            FilledTonalButton(onClick = about) { Text("About Headlines") }
        }
    }
    if (showSpeed) {
        SpeedDialog(
            title = stringResource(R.string.default_speed_title),
            selectedSpeed = speed,
            dismiss = { showSpeed = false },
        ) {
            if (it != null) {
                settings.values.edit().putFloat(PlayerSettings.SPEED, it).apply()
                speed = it
            }
            showSpeed = false
        }
    }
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
private fun IntervalSetting(
    settings: PlayerSettings,
    key: String,
    title: String,
    default: Int,
    options: List<Int>,
    zeroLabel: String = "Off",
) {
    var seconds by remember { mutableIntStateOf(settings.values.getInt(key, default)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    fun label(value: Int) = when (value) {
        0 -> zeroLabel
        1 -> "1 second"
        else -> "$value seconds"
    }
    Box {
        ListItem(
            modifier = Modifier.clickable(role = Role.Button) { expanded = true },
            trailingContent = { Text(label(seconds), style = MaterialTheme.typography.bodyMedium) },
        ) { Text(title) }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(text = { Text(label(option)) }, onClick = {
                    seconds = option
                    settings.values.edit().putInt(key, option).apply()
                    expanded = false
                }, leadingIcon = {
                    if (option == seconds) Icon(painterResource(R.drawable.ic_check), "Selected")
                })
            }
        }
    }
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
