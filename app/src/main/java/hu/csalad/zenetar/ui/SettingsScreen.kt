package hu.csalad.zenetar.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.BuildConfig
import hu.csalad.zenetar.CrashLog
import hu.csalad.zenetar.ThemeMode
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.update.UpdateViewModel

@Composable
fun SettingsScreen(app: ZenetarApp, updates: UpdateViewModel, onBack: () -> Unit) {
    val context = LocalContext.current
    val theme by app.theme.collectAsStateWithLifecycle()
    var crash by remember { mutableStateOf(CrashLog.read(context)) }
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Header("Beállítások", onBack)
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), Arrangement.spacedBy(12.dp)) {
            Text("Kinézet", color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            ThemeMode.entries.forEach { mode ->
                Chip(mode.title, theme == mode) { app.chooseTheme(mode) }
            }
            OptionCard(
                Icons.Rounded.SystemUpdate, palette.tiles[0], "Frissítés keresése",
                "Telepített verzió: ${BuildConfig.VERSION_NAME}", updates::checkManually
            )
            crash?.let { text ->
                OptionCard(
                    Icons.Rounded.BugReport, palette.tiles[1], "Hibanapló küldése",
                    "Az app legutóbb váratlanul bezárult"
                ) {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text),
                            "Hibanapló küldése"
                        )
                    )
                    CrashLog.clear(context)
                    crash = null
                }
            }
        }
    }
}
