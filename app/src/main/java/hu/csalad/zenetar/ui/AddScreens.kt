package hu.csalad.zenetar.ui

import android.Manifest
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.WindowManager
import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.ImportState

@Composable
fun AddScreen(app: ZenetarApp, nav: NavModel) {
    val context = LocalContext.current
    var refused by remember { mutableStateOf(false) }
    val permission = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
    else Manifest.permission.READ_EXTERNAL_STORAGE
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) app.importer.scanPhone() else refused = true
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) app.importer.importFolder(uri)
    }
    val pickFiles = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) app.importer.importFiles(uris)
    }

    Column {
        Header("Zene hozzáadása", nav::back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Honnan jöjjenek a zenék?", color = palette.muted, fontSize = 16.sp)
            OptionCard(
                Icons.Rounded.PhoneAndroid, palette.tiles[0], "A telefonon lévő zenék",
                "Megkeresi az összeset, és egyszerre felveszi"
            ) {
                if (ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED) {
                    app.importer.scanPhone()
                } else {
                    askPermission.launch(permission)
                }
            }
            OptionCard(
                Icons.Rounded.Folder, palette.tiles[1], "Mappa vagy pendrive",
                "Kiválasztod, honnan másolja be"
            ) { pickFolder.launch(null) }
            OptionCard(
                Icons.Rounded.AudioFile, palette.tiles[3], "Néhány fájl",
                "Egyesével kijelölt zenék"
            ) { pickFiles.launch(arrayOf("audio/*")) }
            OptionCard(
                Icons.Rounded.Wifi, palette.tiles[2], "Számítógépről, wifin",
                "A CD-kről átmásolt zenékhez, kábel nélkül"
            ) { nav.open(Screen.Wifi) }
            OptionCard(
                Icons.Rounded.Download, palette.tiles[3], "Ingyenes zenék letöltése",
                "Kevésbé ismert, független előadók dalai"
            ) { nav.open(Screen.Free) }
            Text(
                "A bemásolt zenék a telefon Music/Zenetár mappájába kerülnek. A hiányzó címet és előadót az app " +
                    "a fájlnévből próbálja kitölteni. Ha nem jó, a zene ⋮ menüjében átírhatod.",
                Modifier.padding(bottom = 16.dp), color = palette.muted, fontSize = 15.sp, lineHeight = 21.sp
            )
        }
    }

    if (refused) {
        AlertDialog(
            onDismissRequest = { refused = false },
            title = { Text("Engedély kell hozzá") },
            text = { Text("A telefon zenéit csak akkor látja az app, ha engedélyezed. A beállításokban az Engedélyek között találod.") },
            confirmButton = {
                TextButton({
                    refused = false
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                    )
                }) { Text("Beállítások") }
            },
            dismissButton = { TextButton({ refused = false }) { Text("Mégse") } }
        )
    }
}

@Composable
fun ImportDialog(app: ZenetarApp) {
    val state by app.importer.state.collectAsStateWithLifecycle()
    when (val current = state) {
        ImportState.Idle -> Unit
        is ImportState.Running -> AlertDialog(
            onDismissRequest = {},
            title = { Text("Zenék felvétele") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (current.total > 0) {
                        LinearProgressIndicator({ current.done.toFloat() / current.total }, Modifier.fillMaxWidth())
                        Text("${current.done + 1} / ${current.total}")
                    } else {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    }
                    Text(current.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(app.importer::dismiss) { Text("Leállítás") } }
        )
        is ImportState.Done -> AlertDialog(
            onDismissRequest = app.importer::dismiss,
            title = { Text(if (current.added > 0) "${current.added} új zene" else "Nincs új zene") },
            text = {
                Column {
                    if (current.known > 0) Text("${current.known} már benne volt.")
                    if (current.failed > 0) Text("${current.failed} fájlt nem sikerült bemásolni.")
                    if (current.added == 0 && current.known == 0 && current.failed == 0) Text("Itt nem találtam zenefájlt.")
                }
            },
            confirmButton = { TextButton(app.importer::dismiss) { Text("Rendben") } }
        )
        is ImportState.Failed -> AlertDialog(
            onDismissRequest = app.importer::dismiss,
            title = { Text("Nem sikerült") },
            text = { Text(current.message) },
            confirmButton = { TextButton(app.importer::dismiss) { Text("Rendben") } }
        )
    }
}

@Composable
fun WifiScreen(app: ZenetarApp, nav: NavModel) {
    val state by app.wifi.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    DisposableEffect(Unit) {
        // Küldés közben ne aludjon el a telefon
        val window = context.activity()?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        app.wifi.start()
        onDispose {
            app.wifi.stop()
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }
    Column {
        Header("Számítógépről, wifin", nav::back)
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val error = state.error
            val address = state.address
            when {
                error != null -> Text(error, color = palette.text, fontSize = 17.sp, lineHeight = 24.sp)
                address == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                else -> {
                    Text(
                        "A gép ugyanazon a wifin legyen, mint a telefon. Írd be a böngészőjébe ezt a címet:",
                        color = palette.text, fontSize = 17.sp, lineHeight = 24.sp
                    )
                    BigValue(address)
                    Text("Majd ezt a kódot:", color = palette.text, fontSize = 17.sp)
                    BigValue(state.code)
                    Text(
                        if (state.received == 0) "Várom a zenéket. Hagyd nyitva ezt a képernyőt."
                        else "${state.received} zene megérkezett. Utolsó: ${state.lastName}",
                        color = palette.muted, fontSize = 16.sp, lineHeight = 23.sp
                    )
                }
            }
        }
    }
}

@Composable
private fun BigValue(text: String) {
    Text(
        text,
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(palette.card).padding(18.dp),
        color = palette.accent, fontSize = 23.sp, fontWeight = FontWeight.Bold
    )
}

internal tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}
