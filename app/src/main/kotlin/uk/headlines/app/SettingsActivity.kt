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
    companion object { const val SOURCE = "settings_source" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val catalog = SourceCatalog.get(this)
        val id = intent.getStringExtra(SOURCE)
        val source = id?.takeIf { it in briefingMembers(this) }?.let { catalog.find(it) }
        if (id != null && source == null) {
            finish()
            return
        }
        val settings = PlayerSettings(this).forSource(id)
        val schedule = DownloadSchedule(this)
        headlinesContent { Settings(settings, schedule, source, ::finish) }
    }
}

private enum class Page(val title: Int) {
    ROOT(R.string.settings_title),
    SOURCES(R.string.source_options),
    PLAYBACK(R.string.settings_playback),
    SOUND(R.string.settings_sound),
    EDITS(R.string.settings_edits),
    ADS(R.string.settings_ads),
    SCHEDULE(R.string.scheduled_downloads),
    BACKUP(R.string.backup_title)
}

@Composable
private fun Settings(settings: PlayerSettings, schedule: DownloadSchedule, source: SourceCatalog.Source?, back: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(Page.ROOT) }
    val scroll = rememberScrollState()
    // A player speed change or a restore can happen outside this screen.
    var revision by remember { mutableIntStateOf(0) }
    DisposableEffect(settings) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == null || PlayerSettings.SOURCE_KEYS.any { changed == it || changed.startsWith("source_$it.") }) {
                revision++
            }
        }
        settings.values.registerOnSharedPreferenceChangeListener(listener)
        onDispose { settings.values.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    val current = remember(revision) { settings.forSource(source?.id) }
    fun up() { if (page == Page.ROOT) back() else page = Page.ROOT }
    BackHandler(enabled = page != Page.ROOT) { up() }
    // Keep the opaque scaffold, app bar and mini-player mounted across page transitions.
    val title = if (page == Page.ROOT && source != null) R.string.source_playback else page.title
    HeadlinesScreen(stringResource(title), wrapTitle = true, navigation = { BackControl { up() } }) {
        AnimatedContent(targetState = page, modifier = Modifier.fillMaxSize(),
            label = "Settings navigation", transitionSpec = {
                val direction = if (targetState == Page.ROOT) AnimatedContentTransitionScope.SlideDirection.End
                    else AnimatedContentTransitionScope.SlideDirection.Start
                (slideIntoContainer(direction, tween(300)) { it / 4 } + fadeIn(tween(240)))
                    .togetherWith(slideOutOfContainer(direction, tween(250)) { it / 5 } + fadeOut(tween(200)))
            }) { destination ->
            if (destination == Page.SOURCES) {
                SourceDirectory(current)
            } else {
                val state = if (destination == Page.ROOT) scroll else rememberScrollState()
                Column(Modifier.fillMaxSize().verticalScroll(state).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (source != null) SourceHeader(current, source, destination == Page.ROOT)
                    when (destination) {
                        Page.ROOT -> SettingsMenu(current) { page = it }
                        Page.SCHEDULE -> DownloadSettings(schedule)
                        Page.BACKUP -> BackupControls { up() }
                        Page.PLAYBACK -> PlaybackSettings(current)
                        Page.SOUND -> {
                            SettingsGroup(R.string.settings_sound) {
                                VolumeSlider(current, PlayerSettings.PLAYER_VOLUME, R.string.player_volume, current.playerVolume(), 0)
                                SettingSwitch(current, PlayerSettings.NORMALIZE, true, R.string.normalize, R.string.normalize_detail)
                            }
                            if (source == null) SettingsGroup(R.string.settings_device) { VolumeSettings(current) }
                        }
                        Page.EDITS -> SettingsGroup(R.string.settings_edits) {
                            SettingSwitch(current, PlayerSettings.INTRO, false, R.string.intro_setting)
                            SettingSwitch(current, PlayerSettings.OUTRO, false, R.string.outro_setting)
                            SettingSwitch(current, PlayerSettings.SILENCE, false, R.string.silence_setting)
                            if (source == null) TrimSetting(current) else {
                                SourceTrim(current, PlayerSettings.START, R.string.trim_start)
                                SourceTrim(current, PlayerSettings.END, R.string.trim_end)
                            }
                        }
                        Page.ADS -> SettingsGroup(R.string.settings_ads) {
                            if (source != null) {
                                SettingSwitch(current, PlayerSettings.SCAN_ADS, source.scanAds,
                                    R.string.scan_ads, R.string.scan_ads_hint)
                            }
                            if (source != null && !current.flag(PlayerSettings.SCAN_ADS, source.scanAds)) {
                                Text(stringResource(R.string.scan_disabled), Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium)
                            } else {
                                SettingSwitch(current, PlayerSettings.ADS, false, R.string.skip_ads_title, R.string.skip_ads_detail)
                                SettingSwitch(current, PlayerSettings.REPEATED_ADS, false, R.string.skip_repeated_ads_title,
                                    R.string.skip_repeated_ads_detail)
                                IntervalSetting(current, PlayerSettings.AD_LEAD, stringResource(R.string.ad_lead), PlayerSettings.DEFAULT_AD_LEAD,
                                    (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
                                IntervalSetting(current, PlayerSettings.AD_TAIL, stringResource(R.string.ad_tail), PlayerSettings.DEFAULT_AD_TAIL,
                                    (0..5).toList(), zeroLabel = stringResource(R.string.interval_zero_seconds))
                            }
                        }
                        Page.SOURCES -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsMenu(settings: PlayerSettings, navigate: (Page) -> Unit) {
    val context = LocalContext.current
    val global = settings.sourceId == null
    if (global) SettingsGroup(R.string.settings_custom) {
        NavigationRow(R.string.source_options, R.drawable.ic_search_source, R.string.source_help) { navigate(Page.SOURCES) }
    }
    SettingsGroup(if (global) R.string.settings_defaults else R.string.source_playback) {
        NavigationRow(R.string.settings_playback, R.drawable.ic_play,
            if (global) R.string.settings_controls else R.string.source_controls) { navigate(Page.PLAYBACK) }
        NavigationRow(R.string.settings_sound, R.drawable.ic_settings,
            if (global) R.string.settings_sound_detail else R.string.source_sound) { navigate(Page.SOUND) }
        NavigationRow(R.string.settings_edits, R.drawable.ic_sections, R.string.settings_trim_detail) { navigate(Page.EDITS) }
        NavigationRow(R.string.settings_ads, R.drawable.ic_forward, R.string.settings_ads_detail) { navigate(Page.ADS) }
    }
    if (!global) return
    SettingsGroup(R.string.settings_offline) {
        NavigationRow(R.string.downloads_title, R.drawable.ic_download, R.string.downloads_subtitle) {
            context.startActivity(Intent(context, DownloadsActivity::class.java))
        }
        NavigationRow(R.string.scheduled_downloads, R.drawable.ic_schedule, R.string.schedule_subtitle) { navigate(Page.SCHEDULE) }
    }
    SettingsGroup(R.string.settings_app) {
        NavigationRow(R.string.backup_title, R.drawable.ic_copy, R.string.backup_summary) { navigate(Page.BACKUP) }
        NavigationRow(R.string.about_title, R.drawable.headlines, null) {
            context.startActivity(Intent(context, AboutActivity::class.java))
        }
    }
}

@Composable
private fun SourceDirectory(settings: PlayerSettings) {
    val context = LocalContext.current
    val catalog = remember { SourceCatalog.get(context) }
    var query by rememberSaveable { mutableStateOf("") }
    var custom by rememberSaveable { mutableStateOf(false) }
    val sources = remember(settings) {
        briefingMembers(context).mapNotNull(catalog::find)
            .map { it to settings.forSource(it.id).overrideCount() }
    }
    if (sources.isEmpty()) {
        Box(Modifier.padding(16.dp)) { EmptyState(R.string.nothing_selected, R.string.source_settings_empty, R.drawable.ic_settings) }
        return
    }
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val rows = sources.filter { (source, count) ->
        (!custom || count > 0) && (source.title + " " + source.provider).contains(query.trim(), true)
    }
    LazyColumn(Modifier.fillMaxSize().imePadding(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item {
            OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(), singleLine = true,
                shape = MaterialTheme.shapes.large, label = { Text(stringResource(R.string.source_search_settings)) })
            FilterChip(custom, { custom = !custom }, label = { Text(stringResource(R.string.source_custom_only)) })
        }
        if (rows.isEmpty()) item {
            EmptyState(if (custom && query.isBlank()) R.string.no_custom else R.string.source_no_matches,
                R.string.reset_hint, action = R.string.reset_results) {
                focus.clearFocus()
                query = ""
                custom = false
            }
        }
        items(rows, key = { it.first.id }) { (source, count) ->
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow,
                onClick = { context.startActivity(Intent(context, SettingsActivity::class.java)
                    .putExtra(SettingsActivity.SOURCE, source.id)) }) {
                ListItem(colors = rowColors(), leadingContent = { SourceCover(source, 44) },
                    supportingContent = { Text(if (count > 0) stringResource(R.string.source_count_custom, count)
                        else stringResource(R.string.settings_defaults)) },
                    trailingContent = { Icon(painterResource(R.drawable.ic_back), null, Modifier.rotate(180f)) }
                ) { Text(source.title) }
            }
        }
    }
}

@Composable
private fun SourceHeader(settings: PlayerSettings, source: SourceCatalog.Source, root: Boolean) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val count = settings.overrideCount()
    Surface(shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SourceCover(source, 48)
                Column(Modifier.weight(1f)) {
                    Text(source.title, style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.source_count_custom, count), style = MaterialTheme.typography.labelLarge)
                }
            }
            if (root) {
                Text(stringResource(R.string.source_instructions), style = MaterialTheme.typography.bodyMedium)
                if (count > 0) TextButton(onClick = { confirm = true }) { Text(stringResource(R.string.source_reset_all)) }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.source_reset_confirm, source.title)) },
        confirmButton = { TextButton(onClick = { settings.reset(*PlayerSettings.SOURCE_KEYS); confirm = false }) {
            Text(stringResource(R.string.source_reset_all))
        } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun Inheritance(settings: PlayerSettings, key: String) {
    if (settings.sourceId == null) return
    val global = settings.forSource(null)
    val value = when (key) {
        PlayerSettings.SPEED -> PlayerSettings.label(global.speed())
        PlayerSettings.PLAYER_VOLUME -> stringResource(R.string.volume_percent, global.playerVolume())
        else -> {
            val seconds = when (key) {
                PlayerSettings.FORWARD -> global.forward()
                PlayerSettings.BACK -> global.back()
                PlayerSettings.AD_LEAD -> global.adLead() / 1000
                PlayerSettings.AD_TAIL -> global.adTail() / 1000
                PlayerSettings.START -> global.trimStart() / 1000
                else -> global.trimEnd() / 1000
            }
            intervalLabel(seconds, stringResource(R.string.interval_off))
        }
    }
    if (settings.overridden(key)) {
        Surface(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.secondaryContainer) {
            FlowRow(Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.source_override), Modifier.padding(end = 8.dp),
                    style = MaterialTheme.typography.labelLarge)
                FilledTonalButton(onClick = { settings.reset(key) },
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = MaterialTheme.colorScheme.surface)) {
                    ActionLabel(R.drawable.ic_rewind, stringResource(R.string.source_default, value))
                }
            }
        }
    } else Text(stringResource(R.string.source_inherit, value), Modifier.padding(start = 16.dp, bottom = 12.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PlaybackSettings(settings: PlayerSettings) {
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    val source = settings.sourceId
    val speed = if (source == null) settings.speed() else settings.sourceSpeed(source)
    val label = if (source == null) R.string.default_speed_title else R.string.track_speed_title
    SettingsGroup(R.string.settings_playback) {
        if (source == null) SettingSwitch(settings, PlayerSettings.RESUME_CONTEXT, false,
            R.string.resume_context, R.string.resume_context_hint)
        if (source == null) SettingSwitch(settings, PlayerSettings.FINISH_CHIME, false,
            R.string.finish_chime, R.string.finish_chime_detail)
        if (source == null) SettingSwitch(settings, PlayerSettings.ARTWORK_LINK, true, R.string.artwork_link)
        if (source == null) SettingSwitch(settings, PlayerSettings.SHOW_BUDGET, true, R.string.show_budget)
        if (source == null) SettingSwitch(settings, PlayerSettings.PLAY_ON_OPEN, false, R.string.play_on_open, R.string.play_on_open_detail)
        SettingChoice(stringResource(label), PlayerSettings.label(speed ?: settings.speed())) { showSpeed = true }
        Inheritance(settings, PlayerSettings.SPEED)
        val options = listOf(0, 5, 10, 15, 20, 30, 45, 60)
        IntervalSetting(settings, PlayerSettings.FORWARD, stringResource(R.string.forward_setting), PlayerSettings.DEFAULT_FORWARD, options)
        IntervalSetting(settings, PlayerSettings.BACK, stringResource(R.string.back_setting), 0, options)
    }
    if (showSpeed) SpeedDialog(stringResource(label), speed, if (source != null) settings.speed() else null,
        dismiss = { showSpeed = false }) { chosen ->
        if (chosen == null) settings.reset(PlayerSettings.SPEED)
        else settings.values.edit { putFloat(settings.key(PlayerSettings.SPEED), chosen) }
        showSpeed = false
    }
}

@Composable
private fun SourceTrim(settings: PlayerSettings, key: String, label: Int) {
    var open by rememberSaveable { mutableStateOf(false) }
    val seconds = settings.number(key, 0)
    SettingChoice(stringResource(label), intervalLabel(seconds, stringResource(R.string.interval_off))) { open = true }
    Inheritance(settings, key)
    if (!open) return
    var value by rememberSaveable { mutableStateOf(seconds.toString()) }
    AlertDialog(onDismissRequest = { open = false }, title = { Text(stringResource(label)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.source_trim_hint))
            TrimField(label, value) { value = it }
        } },
        confirmButton = { Button(enabled = value.toIntOrNull() in 0..300, onClick = {
            settings.values.edit { putInt(settings.key(key), value.toInt()) }
            open = false
        }) { Text(stringResource(R.string.trim_save)) } },
        dismissButton = { TextButton(onClick = { open = false }) { Text(stringResource(android.R.string.cancel)) } })
}

@Composable
private fun VolumeSettings(settings: PlayerSettings) {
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
    var value by remember(key, initial) { mutableIntStateOf(initial) }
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
            onValueChangeFinished = { settings.values.edit { putInt(settings.key(key), value) } },
            modifier = Modifier.semantics { contentDescription = title },
        )
    }
    Inheritance(settings, key)
}

@Composable
private fun SourceSwitch(settings: PlayerSettings, key: String, default: Boolean, title: Int, detail: Int?) {
    val inherited = !settings.overridden(key)
    val enabled = settings.flag(key, default)
    val global = settings.values.getBoolean(key, default)
    val on = stringResource(R.string.source_on)
    val off = stringResource(R.string.interval_off)
    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
        if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodySmall)
        if (!inherited) Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(stringResource(R.string.source_override), Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                style = MaterialTheme.typography.labelMedium)
        }
        Text(stringResource(if (key == PlayerSettings.SCAN_ADS) R.string.scan_default else R.string.source_global_value, if (global) on else off),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val stacked = maxWidth.value < 244 * androidx.compose.ui.platform.LocalDensity.current.fontScale
            FlowRow(Modifier.fillMaxWidth().selectableGroup(), maxItemsInEachRow = if (stacked) 1 else 3,
                horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (option in listOf(null, true, false)) {
                    val selected = if (inherited) option == null else option == enabled
                    val shape = MaterialTheme.shapes.large
                    Surface(Modifier.weight(if (option == null) 1.5f else 1f)
                        .selectable(selected, role = Role.RadioButton) {
                            if (option == null) settings.reset(key) else settings.setSwitch(key, option)
                        }, shape = shape, color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Box(Modifier.heightIn(min = 48.dp).padding(6.dp), contentAlignment = Alignment.Center) {
                            Text(when (option) {
                                null -> stringResource(R.string.default_option)
                                true -> on
                                false -> off
                            }, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingSwitch(
    settings: PlayerSettings, key: String, default: Boolean, title: Int, detail: Int? = null,
    whenEnabled: @Composable () -> Unit = {},
) {
    if (settings.sourceId != null) {
        SourceSwitch(settings, key, default, title, detail)
        return
    }
    var enabled by remember(settings, key) { mutableStateOf(settings.flag(key, default)) }
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(enabled, role = Role.Switch) {
        enabled = it
        settings.setSwitch(key, it)
    }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title))
            if (detail != null) Text(stringResource(detail), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(enabled, onCheckedChange = null)
    }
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
    var seconds by remember(settings, key) { mutableIntStateOf(settings.number(key, default)) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    SettingChoice(title, intervalLabel(seconds, zeroLabel)) { expanded = true }
    Inheritance(settings, key)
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
                                    settings.values.edit { putInt(settings.key(key), option) }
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
private fun SettingChoice(title: String, value: String, edit: () -> Unit) {
    FlowRow(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = edit)
        .padding(horizontal = 16.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.padding(end = 12.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(value, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Icon(painterResource(R.drawable.ic_expand), null, Modifier.size(18.dp))
        }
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
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = click)
        .padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.secondaryContainer) {
            Icon(painterResource(icon), null, Modifier.padding(10.dp).size(22.dp),
                tint = if (icon == R.drawable.headlines) Color.Unspecified else MaterialTheme.colorScheme.onSecondaryContainer)
        }
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(stringResource(subtitle), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(painterResource(R.drawable.ic_back), null, Modifier.rotate(180f).size(20.dp))
    }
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
