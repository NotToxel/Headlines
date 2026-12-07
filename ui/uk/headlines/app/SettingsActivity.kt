package uk.headlines.app

import android.os.Bundle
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

class SettingsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = PlayerSettings(this)
        headlinesContent { Settings(settings, ::finish) }
    }
}

@Composable
private fun Settings(settings: PlayerSettings, back: () -> Unit) {
    var speed by remember { mutableFloatStateOf(settings.speed()) }
    var showSpeed by rememberSaveable { mutableStateOf(false) }
    HeadlinesScreen("Settings", navigation = { TextButton(onClick = back) { Text("Back") } }) {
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
                "Skips matched ad breaks and experimental detections. Acoustic guesses can skip reporting.")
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

