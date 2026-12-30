package uk.headlines.app

import android.app.*
import android.content.*
import android.media.*
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import androidx.core.net.toUri
import java.net.URI

internal fun validStation(url: String) = url.length in 10..2048 && runCatching {
    val uri = URI(url)
    uri.scheme == "https" && !uri.host.isNullOrEmpty() && uri.rawUserInfo == null &&
        uri.fragment == null && uri.port in -1..65535
}.getOrDefault(false)

private fun Context.stations() = getSharedPreferences("live_radio", Context.MODE_PRIVATE)
private var station by mutableStateOf<String?>(null)
private var connecting by mutableStateOf(false)
private var failed by mutableStateOf(false)

internal fun playStation(context: Context, query: String): Boolean {
    val name = context.stations().all.keys.firstOrNull { it.equals(query.trim(), true) } ?: return false
    context.startForegroundService(Intent(context, RadioService::class.java).putExtra("station", name))
    return true
}

internal fun radioActive() = station != null

internal fun stopRadio(context: Context) {
    if (station != null) context.stopService(Intent(context, RadioService::class.java))
}


@Composable
internal fun RadioButtonMenu() {
    val context = LocalContext.current
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Icon(painterResource(R.drawable.ic_radio), stringResource(R.string.live_radio),
            tint = if (station != null) MaterialTheme.colorScheme.primary else LocalContentColor.current)
    }
    if (!open) return
    val prefs = remember { context.stations() }
    var names by remember { mutableStateOf(prefs.all.keys.sorted()) }
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    EditorDialog(R.string.live_radio, { open = false }) {
        if (failed) item { Text(stringResource(R.string.radio_failed), color = MaterialTheme.colorScheme.error) }
        if (names.isEmpty() && !adding) item {
            Text(stringResource(R.string.radio_welcome), style = MaterialTheme.typography.bodyMedium)
        }
        names.forEach { title ->
            item {
                Card {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(title, style = MaterialTheme.typography.titleMedium)
                            if (station == title) Text(stringResource(if (connecting) R.string.sample_loading else R.string.live_radio),
                                color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                        }
                        val active = station == title
                        FilledIconButton(onClick = {
                            val intent = Intent(context, RadioService::class.java).putExtra("station", title)
                            if (active) context.stopService(intent) else context.startForegroundService(intent)
                        }) {
                            Icon(painterResource(if (active) R.drawable.ic_stop else R.drawable.ic_play),
                                stringResource(if (active) R.string.widget_stop else R.string.listen_live))
                        }
                        if (!active) IconButton(onClick = {
                            prefs.edit { remove(title) }
                            names = prefs.all.keys.sorted()
                        }) { Icon(painterResource(R.drawable.ic_remove), stringResource(R.string.radio_remove)) }
                    }
                }
            }
        }
        item {
            if (!adding) OutlinedButton(onClick = { adding = true }) {
                ActionLabel(R.drawable.ic_add, stringResource(R.string.station_add))
            } else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.radio_help), style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(name, { name = it.take(60) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(R.string.station_name)) })
                OutlinedTextField(url, { url = it.trim() }, Modifier.fillMaxWidth(), singleLine = true,
                    isError = url.isNotEmpty() && !validStation(url), label = { Text(stringResource(R.string.station_url)) })
                Button(enabled = name.isNotBlank() && names.none { it.equals(name.trim(), true) } && validStation(url), onClick = {
                    prefs.edit { putString(name.trim(), url) }
                    names = prefs.all.keys.sorted()
                    adding = false
                    url = ""
                    name = ""
                }) { Text(stringResource(R.string.station_add)) }
                TextButton(onClick = { adding = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        }
        if (!adding) item {
            HorizontalDivider()
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.broadcaster_pages), style = MaterialTheme.typography.titleSmall)
                val pages = androidx.compose.ui.res.stringArrayResource(R.array.radio_pages)
                for (page in pages) {
                    OutlinedButton(onClick = {
                        try {
                            context.startActivity(Intent(Intent.ACTION_VIEW, page.substringAfter('|').toUri()))
                        } catch (_: ActivityNotFoundException) {
                            android.widget.Toast.makeText(context, R.string.browser_missing, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }, modifier = Modifier.fillMaxWidth()) {
                        Text(page.substringBefore('|'), Modifier.weight(1f))
                        Text("↗")
                    }
                }
            }
        }
    }
}

/** A live stream has no edition, seek position, transcript or download. */
class RadioService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val audio by lazy { getSystemService(AudioManager::class.java) }
    private val session by lazy { MediaSession(this, "Live radio") }
    private val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes)
        .setOnAudioFocusChangeListener({ if (it < 0) stopSelf() }, main).build()
    private var player: MediaPlayer? = null
    private val noisy = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { stopSelf() }
    }

    override fun onBind(intent: Intent?) = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("live", getString(R.string.live_radio), NotificationManager.IMPORTANCE_LOW))
        ContextCompat.registerReceiver(this, noisy, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
            ContextCompat.RECEIVER_NOT_EXPORTED)
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlayFromSearch(query: String?, extras: android.os.Bundle?) {
                PlaybackActions.search(this@RadioService, query)
            }
            override fun onPause() = stopSelf()
            override fun onStop() = stopSelf()
        })
    }

    private fun show(title: String, loading: Boolean) {
        connecting = loading
        val stop = PendingIntent.getService(this, 0, Intent(this, RadioService::class.java).setAction("stop"),
            PendingIntent.FLAG_IMMUTABLE)
        session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build())
        session.setPlaybackState(PlaybackState.Builder().setActions(PlaybackState.ACTION_STOP or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_FROM_SEARCH)
            .setState(if (loading) PlaybackState.STATE_BUFFERING else PlaybackState.STATE_PLAYING,
                PlaybackState.PLAYBACK_POSITION_UNKNOWN, if (loading) 0f else 1f).build())
        session.isActive = true
        startForeground(82, Notification.Builder(this, "live").setSmallIcon(R.drawable.ic_radio)
            .setContentTitle(title).setContentText(getString(if (loading) R.string.sample_loading else R.string.live_radio))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken).setShowActionsInCompactView(0))
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.ic_stop),
                getString(R.string.widget_stop), stop).build()).setOngoing(true).build())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val name = intent?.getStringExtra("station")
        val url = name?.let { stations().getString(it, null) }
        if (name == null || url == null || !validStation(url)) {
            stopSelf()
            return START_NOT_STICKY
        }
        clear()
        failed = false
        station = name
        show(name, true)
        fun fail() {
            failed = true
            stopSelf(startId)
        }
        try {
            val stream = MediaPlayer()
            player = stream
            stream.setAudioAttributes(attributes)
            stream.setOnErrorListener { _, _, _ -> if (player === stream) fail(); true }
            stream.setOnCompletionListener { stopSelf(startId) }
            stream.setOnPreparedListener {
                if (player !== stream) return@setOnPreparedListener
                main.removeCallbacksAndMessages(null)
                if (audio.requestAudioFocus(focus) != AudioManager.AUDIOFOCUS_REQUEST_GRANTED) fail()
                else try {
                    stream.start()
                    show(name, false)
                } catch (_: RuntimeException) { fail() }
            }
            main.postDelayed({ if (player === stream && connecting) fail() }, 25_000)
            stream.setDataSource(url)
            stream.prepareAsync()
        } catch (_: Exception) { fail() }
        return START_NOT_STICKY
    }

    private fun clear() {
        main.removeCallbacksAndMessages(null)
        val previous = player
        player = null
        if (previous != null) {
            audio.abandonAudioFocusRequest(focus)
            java.util.concurrent.CompletableFuture.runAsync { previous.release() }
        }
    }

    override fun onDestroy() {
        clear()
        unregisterReceiver(noisy)
        session.release()
        station = null
        super.onDestroy()
    }
}
