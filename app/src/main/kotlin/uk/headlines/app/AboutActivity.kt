package uk.headlines.app

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

class AboutActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        headlinesContent {
            HeadlinesScreen(stringResource(R.string.about_title), navigation = { BackControl(::finish) }) {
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

    private fun openProject() {
        val url = getString(R.string.project_url)
        try {
            startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, url, Toast.LENGTH_LONG).show()
        }
    }
}

@Composable
private fun AboutContent(copyDetails: () -> Unit, openProject: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(R.drawable.headlines), null, Modifier.size(80.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        val version = stringResource(R.string.about_version, BuildConfig.VERSION_NAME)
        val copyLabel = stringResource(R.string.copy_build_details, version)
        TextButton(onClick = copyDetails, modifier = Modifier.semantics { contentDescription = copyLabel }) {
            Text(version)
            Spacer(Modifier.width(8.dp))
            Icon(painterResource(R.drawable.ic_copy), null, Modifier.size(16.dp))
        }
        Text(
            stringResource(R.string.about_intro),
            Modifier.widthIn(max = 400.dp).padding(bottom = 12.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyLarge,
        )
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainer,
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AboutSection(stringResource(R.string.about_privacy), stringResource(R.string.about_privacy_detail))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                AboutSection(stringResource(R.string.about_audio), stringResource(R.string.about_audio_detail))
            }
        }
        FilledTonalButton(onClick = openProject) {
            Text(stringResource(R.string.about_project))
        }
        Text(
            stringResource(R.string.about_credits),
            Modifier.padding(8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun AboutSection(title: String, detail: String) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionTitle(title)
        Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
    }
}
