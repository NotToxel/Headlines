package uk.headlines.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        headlinesContent {
            HeadlinesScreen(stringResource(R.string.about_title), wrapTitle = true, navigation = { BackControl(::finish) }) {
                AboutContent(::copyBuildDetails, ::openProject)
            }
        }
    }

    private fun copyBuildDetails() {
        val details = getString(
            R.string.build_details, getString(R.string.app_name), BuildConfig.VERSION_NAME,
            BuildConfig.VERSION_CODE.toString(), BuildConfig.BUILD_TYPE,
            BuildConfig.SOURCE_REVISION.ifEmpty { getString(R.string.commit_unknown) },
        )
        getSystemService(ClipboardManager::class.java).setPrimaryClip(
            ClipData.newPlainText(getString(R.string.app_name), details)
        )
        if (Build.VERSION.SDK_INT < 33) {
            Toast.makeText(this, R.string.build_details_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun openProject(path: String) {
        val url = getString(R.string.project_url) + path
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun AboutContent(copyDetails: () -> Unit, openProject: (String) -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(R.drawable.headlines), null, Modifier.size(88.dp))
        Text(stringResource(R.string.about_intro), textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium)
        val version = stringResource(R.string.about_version, BuildConfig.VERSION_NAME)
        val copyLabel = stringResource(R.string.copy_build_details, version)
        FilledTonalButton(onClick = copyDetails, modifier = Modifier.semantics { contentDescription = copyLabel }) {
            Text(version, Modifier.weight(1f, fill = false), textAlign = TextAlign.Center)
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(16.dp))
        }

        Surface(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(top = 8.dp),
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                AboutRow(R.string.about_guide) { openProject("/blob/main/docs/user-guide.md") }
                AboutDivider()
                AboutRow(R.string.about_project) { openProject("") }
            }
        }
        Surface(Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column {
                AboutDetail(R.string.about_privacy, R.string.about_privacy_detail)
                AboutDivider()
                AboutDetail(R.string.about_license, R.string.about_credits)
            }
        }
    }
}

@Composable
private fun AboutDivider() {
    HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
}

@Composable
private fun AboutDetail(title: Int, detail: Int) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    AboutRow(title, expanded) { expanded = !expanded }
    AnimatedVisibility(visible = expanded) {
        Text(stringResource(detail), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 18.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun AboutRow(title: Int, expanded: Boolean? = null, onClick: () -> Unit) {
    val state = expanded?.let { stringResource(if (it) R.string.about_expanded else R.string.about_collapsed) }
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
        .semantics { if (state != null) stateDescription = state }
        .heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val angle by animateFloatAsState(if (expanded == true) 180f else 0f, label = "Disclosure")
        Icon(painterResource(if (expanded == null) R.drawable.ic_external else R.drawable.ic_expand),
            null, Modifier.size(20.dp).rotate(angle), tint = MaterialTheme.colorScheme.primary)
    }
}
