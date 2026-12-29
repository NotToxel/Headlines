package uk.headlines.app

import android.os.Bundle
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import android.media.MediaRouter
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlin.math.roundToInt
import androidx.compose.ui.semantics.contentDescription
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
    var page by rememberSaveable { mutableIntStateOf(0) }
    val scroll = rememberScrollState()
    BackHandler(enabled = page != 0) { page = 0 }
    AnimatedContent(targetState = page, label = "Settings navigation", transitionSpec = {
        val direction = if (targetState == 0) AnimatedContentTransitionScope.SlideDirection.End
            else AnimatedContentTransitionScope.SlideDirection.Start
        (slideIntoContainer(direction, tween(300)) { it / 4 } + fadeIn(tween(220, 60)))
            .togetherWith(slideOutOfContainer(direction, tween(250)) { it / 5 } + fadeOut(tween(140)))
    }) { destination ->
        if (destination == 0) {
            SettingsMenu(settings, back, about, scroll) { page = it }
        } else {
            val title = if (destination == 1) R.string.scheduled_downloads else R.string.backup_title
            HeadlinesScreen(stringResource(title), navigation = { BackControl { page = 0 } }) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (destination == 1) DownloadSettings(schedule)
                    else BackupControls { page = 0 }
                }
            }
        }
    }
}

@Composable
private fun SettingsMenu(settings: PlayerSettings, back: () -> Unit,
    about: () -> Unit, scroll: androidx.compose.foundation.ScrollState, navigate: (Int) -> Unit) {
    var speed by remember { mutableFloatStateOf(settings.speed()) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    HeadlinesScreen(stringResource(R.string.settings_title), navigation = { BackControl(back) }) {
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            SettingsGroup(R.string.settings_offline) {
                NavigationRow(R.string.downloads_title, R.drawable.ic_download, R.string.downloads_subtitle) {
                    context.startActivity(Intent(context, DownloadsActivity::class.java))
                }
                NavigationRow(R.string.scheduled_downloads, R.drawable.ic_schedule, R.string.schedule_subtitle) {
                    navigate(1)
                }
                NavigationRow(R.string.backup_title, R.drawable.ic_copy, R.string.backup_summary) { navigate(2) }
            }
            SettingsGroup(R.string.settings_playback) {
                SettingSwitch(settings, PlayerSettings.PLAY_ON_OPEN, false, R.string.play_on_open, R.string.play_on_open_detail)
                ListItem(
                    modifier = Modifier.clickable(role = Role.Button) { showSpeed = true },
                    colors = rowColors(),
                    trailingContent = { ChoiceValue(PlayerSettings.label(speed)) },
                ) { Text(stringResource(R.string.default_speed_title)) }
                VolumeSettings(settings)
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
private fun VolumeSettings(settings: PlayerSettings) {
    VolumeSlider(settings, PlayerSettings.PLAYER_VOLUME, R.string.player_volume, settings.playerVolume(), 0)
    SettingSwitch(settings, PlayerSettings.SET_MEDIA_VOLUME, false,
        R.string.set_media_volume, R.string.media_volume_detail) {
        VolumeSlider(settings, PlayerSettings.MEDIA_VOLUME, R.string.media_volume, settings.mediaVolume(), 5)
        SettingSwitch(settings, PlayerSettings.OUTPUT_VOLUMES, false,
            R.string.output_volumes, R.string.output_volumes_detail) {
            OutputVolumes(settings)
        }
        SettingSwitch(settings, PlayerSettings.RESTORE_MEDIA_VOLUME, false,
            R.string.restore_media_volume, R.string.restore_media_volume_detail)
    }
}

@Composable
private fun OutputVolumes(settings: PlayerSettings) {
    val context = LocalContext.current
    var output by remember { mutableStateOf(MediaOutput.current(context)) }
    var car by remember { mutableStateOf(settings.carOutput()) }
    LifecycleResumeEffect(context) {
        val router = context.getSystemService(MediaRouter::class.java)
        val callback = object : MediaRouter.SimpleCallback() {
            override fun onRouteSelected(router: MediaRouter, type: Int, route: MediaRouter.RouteInfo) {
                output = MediaOutput.current(context)
            }

            override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) {
                output = MediaOutput.current(context)
            }
        }
        router.addCallback(MediaRouter.ROUTE_TYPE_LIVE_AUDIO, callback)
        output = MediaOutput.current(context)
        onPauseOrDispose { router.removeCallback(callback) }
    }
    val preset = when (output.volumeKey(true, car)) {
        PlayerSettings.SPEAKER_VOLUME -> R.string.speaker_volume
        PlayerSettings.BLUETOOTH_VOLUME -> R.string.bluetooth_volume
        PlayerSettings.CAR_VOLUME -> R.string.car_volume
        else -> R.string.other_volume
    }
    Text(stringResource(R.string.output_preset, stringResource(preset)),
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    VolumeSlider(settings, PlayerSettings.SPEAKER_VOLUME, R.string.speaker_volume, 5)
    VolumeSlider(settings, PlayerSettings.BLUETOOTH_VOLUME, R.string.bluetooth_volume, 5)
    VolumeSlider(settings, PlayerSettings.CAR_VOLUME, R.string.car_volume, 5)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        if (car.isNotEmpty()) {
            Text(stringResource(R.string.car_assigned, car.substringAfter(':')))
            TextButton(onClick = {
                settings.values.edit { remove(PlayerSettings.CAR_OUTPUT) }
                car = ""
            }) { Text(stringResource(R.string.car_forget)) }
        }
        val candidate = output.carKey()
        if (candidate.isNotEmpty() && candidate != car) {
            TextButton(onClick = {
                car = candidate
                settings.values.edit { putString(PlayerSettings.CAR_OUTPUT, candidate) }
            }) { Text(stringResource(R.string.car_assign, output.name())) }
        } else if (car.isEmpty()) {
            Text(stringResource(R.string.car_instructions), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun VolumeSlider(settings: PlayerSettings, key: String, label: Int, minimum: Int) {
    VolumeSlider(settings, key, label, settings.values.getInt(key, settings.mediaVolume()), minimum)
}

@Composable
private fun VolumeSlider(settings: PlayerSettings, key: String, label: Int, initial: Int, minimum: Int) {
    var value by remember(key) { mutableIntStateOf(initial) }
    val title = stringResource(label)
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, Modifier.weight(1f))
            Text(stringResource(R.string.volume_percent, value), color = MaterialTheme.colorScheme.primary)
        }
        val slider = rememberSliderState(trackRange = minimum.toFloat()..100f, steps = (100 - minimum) / 5 - 1)
        SideEffect { slider.value = value.toFloat() }
        Slider(
            state = slider,
            onValueChange = { value = it.roundToInt() },
            onValueChangeFinished = { settings.values.edit { putInt(key, value) } },
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
}

@Composable
private fun SettingSwitch(
    settings: PlayerSettings, key: String, default: Boolean, title: Int, detail: Int? = null,
    whenEnabled: @Composable () -> Unit = {},
) {
    var enabled by remember { mutableStateOf(settings.values.getBoolean(key, default)) }
    ListItem(
        modifier = Modifier.toggleable(value = enabled, role = Role.Switch, onValueChange = {
            enabled = it
            settings.setSwitch(key, it)
        }),
        colors = rowColors(),
        supportingContent = detail?.let { { Text(stringResource(it)) } },
        trailingContent = { Switch(checked = enabled, onCheckedChange = null) },
    ) { Text(stringResource(title)) }
    if (enabled) whenEnabled()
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
internal fun NavigationRow(title: Int, icon: Int, subtitle: Int?, click: () -> Unit) {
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
