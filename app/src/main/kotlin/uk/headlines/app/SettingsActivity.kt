package uk.headlines.app

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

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
                (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
            IntervalSetting(settings, PlayerSettings.AD_TAIL, "Resume later after ads", PlayerSettings.DEFAULT_AD_TAIL,
                (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
            SectionTitle("Manual trim")
            IntervalSetting(settings, PlayerSettings.START, "Cut from start", 0, TrimOptions)
            IntervalSetting(settings, PlayerSettings.END, "Cut from end", 0, TrimOptions)
            Text("Playback edits keep the original downloads intact.", style = MaterialTheme.typography.bodyMedium)
            HorizontalDivider(Modifier.padding(vertical = 6.dp))
            FilledTonalButton(onClick = about) { Text(stringResource(R.string.about_title)) }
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
    zeroLabel: String = stringResource(R.string.interval_off),
) {
    var seconds by remember { mutableIntStateOf(settings.values.getInt(key, default)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button) { expanded = true },
        trailingContent = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(intervalLabel(seconds, zeroLabel), style = MaterialTheme.typography.bodyMedium)
                Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp))
            }
        },
    ) { Text(title) }
    if (expanded) {
        val choices = remember(options, seconds) { (options + seconds).distinct().sorted() }
        val initialIndex = if (choices.size <= 8) 0 else (choices.indexOf(seconds) - 2).coerceAtLeast(0)
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(title) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp).selectableGroup(),
                    state = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex),
                ) {
                    items(choices) { option ->
                        val selected = option == seconds
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) {
                                    seconds = option
                                    settings.values.edit().putInt(key, option).apply()
                                    expanded = false
                                },
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = null)
                            Text(intervalLabel(option, zeroLabel), Modifier.padding(start = 12.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { expanded = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
}

private val TrimOptions = (0..300 step 5).toList()

@Composable
private fun intervalLabel(seconds: Int, zeroLabel: String): String =
    if (seconds == 0) zeroLabel else androidx.compose.ui.res.pluralStringResource(R.plurals.interval_seconds, seconds, seconds)
