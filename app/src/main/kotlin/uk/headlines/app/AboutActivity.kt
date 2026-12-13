package uk.headlines.app

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri

class AboutActivity : ComponentActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val info = packageManager.getPackageInfo(packageName, 0)
        headlinesContent {
            HeadlinesScreen(stringResource(R.string.about_title), navigation = { BackControl(::finish) }) {
                val version = stringResource(R.string.about_version, info.versionName.orEmpty(), info.versionCode)
                AboutContent(version, ::openProject)
            }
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
private fun AboutContent(version: String, openProject: () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(R.drawable.headlines), null, Modifier.size(80.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineLarge)
        SelectionContainer {
            Text(version, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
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
