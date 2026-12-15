package uk.headlines.app

import android.os.Bundle
import android.content.Intent
import androidx.core.content.edit
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.rotate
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    val context = LocalContext.current
    HeadlinesScreen(stringResource(R.string.settings_title), navigation = { BackControl(back) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsGroup(R.string.settings_offline) {
                NavigationRow(R.string.downloads_title, R.drawable.ic_download, R.string.downloads_subtitle) {
                    context.startActivity(Intent(context, DownloadsActivity::class.java))
                }
                NavigationRow(R.string.scheduled_downloads, R.drawable.ic_schedule, R.string.schedule_subtitle) {
                    showDownloads = true
                }
            }
            SettingsGroup(R.string.settings_playback) {
                SettingSwitch(settings, PlayerSettings.PLAY_ON_OPEN, false, R.string.play_on_open, R.string.play_on_open_detail)
                ListItem(
                    modifier = Modifier.clickable(role = Role.Button) { showSpeed = true },
                    colors = rowColors(),
                    trailingContent = { ChoiceValue(PlayerSettings.label(speed)) },
                ) { Text(stringResource(R.string.default_speed_title)) }
                SettingSwitch(settings, PlayerSettings.NORMALIZE, true, R.string.normalize, R.string.normalize_detail)
                IntervalSetting(settings, PlayerSettings.FORWARD, stringResource(R.string.forward_setting),
                    PlayerSettings.DEFAULT_FORWARD, listOf(0, 5, 10, 15, 20, 30, 45, 60))
                IntervalSetting(settings, PlayerSettings.BACK, stringResource(R.string.back_setting), 0,
                    listOf(0, 5, 10, 15, 20, 30, 45, 60))
            }
            SettingsGroup(R.string.settings_edits) {
                SettingSwitch(settings, PlayerSettings.INTRO, false, R.string.intro_setting)
                SettingSwitch(settings, PlayerSettings.OUTRO, false, R.string.outro_setting)
                SettingSwitch(settings, PlayerSettings.SILENCE, false, R.string.silence_setting)
                TrimSetting(settings)
            }
            SettingsGroup(R.string.settings_ads) {
                SettingSwitch(settings, PlayerSettings.ADS, false, R.string.skip_ads_title, R.string.skip_ads_detail)
                SettingSwitch(settings, PlayerSettings.REPEATED_ADS, false, R.string.skip_repeated_ads_title,
                    R.string.skip_repeated_ads_detail)
                IntervalSetting(settings, PlayerSettings.AD_LEAD, stringResource(R.string.ad_lead), PlayerSettings.DEFAULT_AD_LEAD,
                    (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
                IntervalSetting(settings, PlayerSettings.AD_TAIL, stringResource(R.string.ad_tail), PlayerSettings.DEFAULT_AD_TAIL,
                    (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
            }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
                NavigationRow(R.string.about_title, R.drawable.headlines, null, about)
            }
        }
    }
    if (showSpeed) {
        SpeedDialog(
            title = stringResource(R.string.default_speed_title),
            selectedSpeed = speed,
            dismiss = { showSpeed = false },
        ) {
            if (it != null) {
                settings.values.edit { putFloat(PlayerSettings.SPEED, it) }
                speed = it
            }
            showSpeed = false
        }
    }
}

@Composable
private fun SettingSwitch(settings: PlayerSettings, key: String, default: Boolean, title: Int, detail: Int? = null) {
    var enabled by remember { mutableStateOf(settings.values.getBoolean(key, default)) }
    ListItem(
        modifier = Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = {
            enabled = it
            settings.values.edit { putBoolean(key, it) }
        }),
        colors = rowColors(),
        supportingContent = detail?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
    ) { Text(stringResource(title)) }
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
        colors = rowColors(),
        trailingContent = { ChoiceValue(intervalLabel(seconds, zeroLabel)) },
    ) { Text(title) }
    if (expanded) {
        val choices = remember(options, seconds) { (options + seconds).distinct().sorted() }
        AlertDialog(
            onDismissRequest = { expanded = false },
            title = { Text(title) },
            text = {
                LazyColumn(
                    modifier = Modifier.heightIn(max = 320.dp).selectableGroup(),
                ) {
                    items(choices) { option ->
                        val selected = option == seconds
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, role = Role.RadioButton) {
                                    seconds = option
                                    settings.values.edit { putInt(key, option) }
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

@Composable
private fun rowColors() = ListItemDefaults.colors(containerColor = Color.Transparent)

@Composable
private fun ChoiceValue(value: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsGroup(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), Modifier.padding(start = 12.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.titleSmall)
        Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Column(content = content)
        }
    }
}

@Composable
private fun NavigationRow(title: Int, icon: Int, subtitle: Int?, click: () -> Unit) {
    ListItem(
        modifier = Modifier.clickable(role = Role.Button, onClick = click),
        colors = rowColors(),
        leadingContent = {
            Icon(painterResource(icon), null, Modifier.size(24.dp),
                tint = if (icon == R.drawable.headlines) Color.Unspecified else MaterialTheme.colorScheme.primary)
        },
        supportingContent = subtitle?.let { { Text(stringResource(it)) } },
        trailingContent = { Icon(painterResource(R.drawable.ic_back), null, Modifier.rotate(180f).size(20.dp)) },
    ) { Text(stringResource(title)) }
}

@Composable
private fun TrimSetting(settings: PlayerSettings) {
    var start by remember { mutableIntStateOf(settings.trimStart() / 1000) }
    var end by remember { mutableIntStateOf(settings.trimEnd() / 1000) }
    var open by rememberSaveable { mutableStateOf(false) }
    ListItem(
        modifier = Modifier.clickable(role = Role.Button) { open = true },
        colors = rowColors(),
        supportingContent = { Text(if (start + end == 0) stringResource(R.string.interval_off)
            else stringResource(R.string.trim_summary, start, end)) },
        trailingContent = { Icon(painterResource(R.drawable.ic_expand), null) },
    ) { Text(stringResource(R.string.trim_title)) }
    if (!open) return
    var first by rememberSaveable { mutableStateOf(start.toString()) }
    var last by rememberSaveable { mutableStateOf(end.toString()) }
    val valid = first.toIntOrNull() in 0..300 && last.toIntOrNull() in 0..300
    AlertDialog(
        onDismissRequest = { open = false },
        title = { Text(stringResource(R.string.trim_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.trim_detail))
                TrimField(R.string.trim_start, first) { first = it }
                TrimField(R.string.trim_end, last) { last = it }
                TextButton(onClick = { first = "0"; last = "0" }) { Text(stringResource(R.string.reset_choice)) }
            }
        },
        confirmButton = {
            Button(enabled = valid, onClick = {
                start = first.toInt()
                end = last.toInt()
                settings.values.edit { putInt(PlayerSettings.START, start).putInt(PlayerSettings.END, end) }
                open = false
            }) { Text(stringResource(R.string.trim_save)) }
        },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) } },
    )
}

@Composable
private fun TrimField(label: Int, value: String, change: (String) -> Unit) {
    OutlinedTextField(
        value = value, onValueChange = {
            if (it.length <= 4 && it.all(Char::isDigit)) {
                val digits = it.trimStart('0')
                if (digits.length <= 3) change(if (it.isEmpty()) "" else digits.ifEmpty { "0" })
            }
        },
        label = { Text(stringResource(label)) }, singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        isError = value.isNotEmpty() && value.toIntOrNull() !in 0..300,
    )
}

@Composable
private fun intervalLabel(seconds: Int, zeroLabel: String): String =
    if (seconds == 0) zeroLabel else androidx.compose.ui.res.pluralStringResource(R.plurals.interval_seconds, seconds, seconds)
