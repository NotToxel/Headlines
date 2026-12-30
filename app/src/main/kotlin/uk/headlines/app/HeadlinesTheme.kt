@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package uk.headlines.app

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first

internal fun headlinesColors(context: Context, dark: Boolean): ColorScheme = when {
    Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(context)
    Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(context)
    dark -> darkColorScheme(primary = Color(0xFFA0D5B6), onPrimary = Color(0xFF083823))
    else -> lightColorScheme(primary = Color(0xFF266848), onPrimary = Color.White)
}

internal fun ComponentActivity.headlinesContent(content: @Composable () -> Unit) {
    enableEdgeToEdge()
    setContent {
        val colors = headlinesColors(LocalContext.current, isSystemInDarkTheme())
        MaterialExpressiveTheme(colorScheme = colors, motionScheme = MotionScheme.expressive(), content = content)
    }
}

internal val LocalExpandPlayer = androidx.compose.runtime.compositionLocalOf<(() -> Unit)?> { null }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HeadlinesScreen(
    title: String,
    modifier: Modifier = Modifier,
    wrapTitle: Boolean = false,
    navigation: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomBar: @Composable () -> Unit = {},
    content: @Composable () -> Unit,
) {
    Scaffold(
        topBar = {
            if (wrapTitle) {
                Row(modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .heightIn(min = 64.dp).padding(end = 12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    navigation()
                    Text(title, Modifier.weight(1f).padding(vertical = 8.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleLarge)
                    actions()
                }
            } else TopAppBar(
                modifier = modifier,
                title = { Text(title, Modifier.semantics { heading() }, maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) },
                navigationIcon = navigation,
                actions = { actions(); Spacer(Modifier.width(12.dp)) },
            )
        },
        bottomBar = {
            Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))) {
                if (LocalContext.current !is MainActivity || LocalExpandPlayer.current != null) MiniPlayer(LocalExpandPlayer.current)
                bottomBar()
            }
        },
        contentWindowInsets = WindowInsets.safeDrawing,
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            Box(Modifier.widthIn(max = 760.dp).fillMaxSize().align(androidx.compose.ui.Alignment.TopCenter)) {
                content()
            }
        }
    }
}

@Composable
internal fun BackControl(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.padding(start = 4.dp, end = 4.dp),
    ) {
        Icon(painterResource(R.drawable.ic_back), "Back")
    }
}

@Composable
internal fun ActionLabel(icon: Int, label: String) {
    Icon(painterResource(icon), null, Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(label)
}

@Composable
internal fun SourceCover(source: SourceCatalog.Source, size: Int, browseList: LazyListState? = null) {
    val artwork = Artwork.get(LocalContext.current)
    val thumbnail = size <= 56
    val cached = remember(source.id, thumbnail) { artwork.cached(source, thumbnail) }
    val bitmap by produceState<Bitmap?>(cached, source.id, thumbnail, browseList) {
        value = cached
        if (cached == null) {
            // A fling can take a row out of composition before it needs any I/O.
            if (thumbnail) delay(150)
            if (browseList != null) snapshotFlow { browseList.isScrollInProgress }.first { !it }
            val unsubscribe = artwork.load(source, thumbnail) { value = it }
            awaitDispose { unsubscribe.run() }
        }
    }
    Cover(bitmap, size)
}

@Composable
internal fun Cover(bitmap: Bitmap?, size: Int, modifier: Modifier = Modifier) {
    val cover = modifier.size(size.dp).clip(RoundedCornerShape(16.dp))
    if (bitmap == null) {
        Image(painterResource(R.drawable.headlines), null, cover)
    } else {
        Image(bitmap.asImageBitmap(), null, cover, contentScale = ContentScale.Crop)
    }
}

@Composable
internal fun SectionTitle(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
}

@Composable
internal fun SpeedDialog(
    title: String,
    selectedSpeed: Float?,
    defaultSpeed: Float? = null,
    dismiss: () -> Unit,
    select: (Float?) -> Unit,
) {
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.selectableGroup().verticalScroll(rememberScrollState())) {
                if (defaultSpeed != null) {
                    Text(stringResource(R.string.track_speed_detail), Modifier.padding(bottom = 8.dp))
                    SpeedOption(
                        stringResource(R.string.use_default_speed, PlayerSettings.label(defaultSpeed)),
                        selectedSpeed == null,
                    ) { select(null) }
                }
                PlayerSettings.SPEEDS.forEach { speed ->
                    SpeedOption(PlayerSettings.label(speed), selectedSpeed == speed) { select(speed) }
                }
            }
        },
        confirmButton = { FilledTonalButton(onClick = dismiss) { Text("Close") } },
    )
}

@Composable
private fun SpeedOption(label: String, selected: Boolean, select: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = select),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label, Modifier.padding(start = 12.dp))
    }
}
