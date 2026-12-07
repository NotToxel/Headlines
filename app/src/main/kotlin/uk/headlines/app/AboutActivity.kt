package uk.headlines.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp

class AboutActivity : ComponentActivity() {
    @Suppress("DEPRECATION")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val version = packageManager.getPackageInfo(packageName, 0).versionName
        headlinesContent {
            HeadlinesScreen("About Headlines", navigation = { BackControl(::finish) }) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        androidx.compose.foundation.Image(painterResource(R.drawable.headlines), null, Modifier.size(56.dp))
                        Column {
                            Text("Headlines", style = MaterialTheme.typography.headlineSmall)
                            Text("Version $version", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    SectionTitle("Your news briefing")
                    Text("Build a queue from publisher bulletins, download episodes for offline listening and play them with Android media controls.")
                    SectionTitle("Audio and privacy")
                    Text("Headlines fetches audio and artwork directly from publisher URLs. No account is required. Audio detection runs on your device and keeps the original downloads intact.")
                    SectionTitle("Publisher credits")
                    Text("Audio, artwork and programme names belong to their respective publishers. Headlines is an independent player.")
                    SectionTitle("Android package")
                    SelectionContainer { Text(packageName, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}
