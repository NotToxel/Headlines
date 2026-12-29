package uk.headlines.app

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

internal enum class Destination(val label: Int, val icon: Int) {
    Home(R.string.home, R.drawable.ic_home),
    Sources(R.string.browse_sources, R.drawable.ic_search_source),
    Library(R.string.library, R.drawable.ic_download)
}

@Composable
internal fun AppNavigation(current: Destination, navigate: (Destination) -> Unit) {
    NavigationBar(windowInsets = WindowInsets(0)) {
        Destination.entries.forEach { destination ->
            NavigationBarItem(selected = current == destination, onClick = { navigate(destination) },
                icon = { Icon(painterResource(destination.icon), null) },
                label = { Text(stringResource(destination.label)) })
        }
    }
}

internal enum class PlayerPanel(val label: Int) {
    Player(R.string.player_tab), Chapters(R.string.chapters),
    Transcript(R.string.transcript), Queue(R.string.queue_title)
}

@Composable
internal fun PlayerTabs(panel: PlayerPanel, transcript: Boolean, select: (PlayerPanel) -> Unit) {
    val panels = PlayerPanel.entries.filter { transcript || it != PlayerPanel.Transcript }
    SecondaryScrollableTabRow(selectedTabIndex = panels.indexOf(panel), edgePadding = 4.dp, minTabWidth = 64.dp) {
        panels.forEach { item ->
            Tab(selected = panel == item, onClick = { select(item) }) {
                Text(stringResource(item.label), Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
                    style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
internal fun PlayerOptions(edition: Bulletins.Episode?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember(edition) { mutableStateOf(false) }
    var confirm by remember(edition) { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.player_options))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (edition != null) {
                DropdownMenuItem(text = { Text(stringResource(R.string.pin_audio)) }, enabled = !saving,
                    onClick = { open = false; confirm = true })
                if (edition.source.id in briefingMembers(context)) {
                    DropdownMenuItem(text = { Text(stringResource(R.string.source_playback)) }, onClick = {
                        open = false
                        context.startActivity(Intent(context, SettingsActivity::class.java)
                            .putExtra(SettingsActivity.SOURCE, edition.source.id))
                    })
                }
            }
            DropdownMenuItem(text = { Text(stringResource(R.string.settings_title)) }, onClick = {
                open = false
                context.startActivity(Intent(context, SettingsActivity::class.java))
            })
        }
    }
    if (confirm && edition != null) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text(stringResource(R.string.pin_confirm, edition.source.title)) },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(android.R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = {
                confirm = false
                saving = true
                scope.launch {
                    try {
                        val saved = withContext(Dispatchers.IO) {
                            val bulletins = Bulletins(context.applicationContext)
                            val source = edition.source
                            // Never pin a replacement downloaded while the original was playing.
                            try {
                                val candidate = bulletins.pinCandidate(source)
                                candidate != null && candidate.listeningId() == edition.listeningId &&
                                    bulletins.saved(source)?.editionKey == edition.editionKey &&
                                    bulletins.pinSaved(source, candidate, PinnedAudio.LIMIT)
                            } catch (_: IOException) { false }
                        }
                        Toast.makeText(context, if (saved) R.string.edition_pinned else R.string.pin_error,
                            Toast.LENGTH_SHORT).show()
                    } finally {
                        saving = false
                    }
                }
            }) { Text(stringResource(R.string.pin_audio)) }
        })
}
