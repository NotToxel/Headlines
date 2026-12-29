package uk.headlines.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

@Composable
internal fun EmptyState(title: Int, hint: Int, icon: Int = R.drawable.ic_search_source,
                       action: Int? = null, reset: () -> Unit = {}) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Icon(painterResource(icon), null, Modifier.padding(12.dp).size(24.dp))
            }
            Text(stringResource(title), Modifier.semantics { heading() }, textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium)
            Text(stringResource(hint), textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (action != null) FilledTonalButton(onClick = reset) { Text(stringResource(action)) }
        }
    }
}

@Composable
internal fun EditorDialog(title: Int, dismiss: () -> Unit, action: (@Composable () -> Unit)? = null,
                          content: LazyListScope.() -> Unit) {
    Dialog(dismiss, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(12.dp), contentAlignment = Alignment.Center) {
            Surface(Modifier.widthIn(max = 580.dp).fillMaxWidth(), shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainer) {
                BoxWithConstraints(Modifier.padding(horizontal = 18.dp, vertical = 12.dp)) {
                    val pin = maxHeight.value > 300 * LocalDensity.current.fontScale
                    Column {
                        LazyColumn(Modifier.weight(1f, fill = false),
                            verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            item {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(stringResource(title), Modifier.weight(1f).semantics { heading() },
                                        style = MaterialTheme.typography.headlineSmall)
                                    IconButton(onClick = dismiss) {
                                        Icon(painterResource(R.drawable.ic_close), stringResource(R.string.close_editor))
                                    }
                                }
                            }
                            content()
                            if (!pin && action != null) item { action() }
                        }
                        if (pin && action != null) {
                            Spacer(Modifier.height(12.dp))
                            action()
                        }
                    }
                }
            }
        }
    }
}
