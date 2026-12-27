package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.DownloadState
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.formatTime
import hu.csalad.zenetar.player.PlayerUi
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Date

@Composable
fun PlayerScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, onBack: () -> Unit) {
    val track = player.trackId?.let(data::track)
    val sleepAt by app.player.sleepAt.collectAsStateWithLifecycle()
    var dialog by remember { mutableStateOf<String?>(null) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val coverSize = minOf(maxWidth - 64.dp, maxHeight * 0.42f)
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onBack) { Icon(Icons.Rounded.Close, "Bezárás", Modifier.size(30.dp), palette.text) }
                Text(
                    when {
                        player.stationId != null -> "Rádió"
                        player.previewId != null -> "Belehallgatás"
                        else -> "Zenetár"
                    }, Modifier.weight(1f),
                    color = palette.muted, fontSize = 16.sp, textAlign = TextAlign.Center
                )
                IconButton({ dialog = "alvas" }) {
                    Icon(
                        Icons.Rounded.Bedtime, "Elalvásidőzítő",
                        tint = if (sleepAt != null) palette.accent else palette.text
                    )
                }
            }
            Cover(
                track, coverSize, 28.dp, pixels = 800,
                icon = if (player.stationId != null) Icons.Rounded.Radio else Icons.Rounded.MusicNote
            )
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    player.title, color = palette.text, fontSize = 26.sp, lineHeight = 32.sp, maxLines = 2,
                    fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis
                )
                Text(
                    player.error ?: player.subtitle, color = palette.muted, fontSize = 17.sp, maxLines = 2,
                    textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis
                )
            }
            if (player.durationMs > 0) SeekBar(app, player)
            Row(
                Modifier.fillMaxWidth(), Arrangement.SpaceEvenly, Alignment.CenterVertically
            ) {
                if (track != null) {
                    IconButton(app.player::toggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle, if (player.shuffle) "Keverés ki" else "Keverés be",
                            tint = if (player.shuffle) palette.accent else palette.muted
                        )
                    }
                    IconButton(app.player::previous, Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Előző", Modifier.size(38.dp), palette.text)
                    }
                }
                Box(
                    Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(palette.accent)
                        .clickable(role = Role.Button, onClick = app.player::toggle),
                    contentAlignment = Alignment.Center
                ) {
                    if (player.loading) {
                        CircularProgressIndicator(Modifier.size(64.dp), palette.onAccent)
                    }
                    Icon(
                        if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        if (player.playing) "Szünet" else "Lejátszás", Modifier.size(40.dp), palette.onAccent
                    )
                }
                if (track != null) {
                    IconButton(app.player::next, Modifier.size(56.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Következő", Modifier.size(38.dp), palette.text)
                    }
                    IconButton(app.player::cycleRepeat) {
                        Icon(
                            if (player.repeat == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            when (player.repeat) {
                                Player.REPEAT_MODE_ONE -> "Egy zene ismétlése"
                                Player.REPEAT_MODE_ALL -> "Minden ismétlése"
                                else -> "Nincs ismétlés"
                            },
                            tint = if (player.repeat != Player.REPEAT_MODE_OFF) palette.accent else palette.muted
                        )
                    }
                }
            }
            if (track != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    TextButton({ app.library.toggleFavorite(track.id) }) {
                        Icon(if (track.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder, null)
                        Text(" Kedvenc", fontSize = 16.sp)
                    }
                    TextButton({ dialog = "lista" }) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, null)
                        Text(" Listához", fontSize = 16.sp)
                    }
                }
            }
            player.previewId?.let { app.jamendo.known(it) }?.let { free ->
                val downloads by app.jamendo.downloads.collectAsStateWithLifecycle()
                val state = downloads[free.id]
                Button({ app.jamendo.download(free) }, enabled = state == null || state == DownloadState.FAILED) {
                    Icon(if (state == DownloadState.DONE) Icons.Rounded.CheckCircle else Icons.Rounded.Download, null)
                    Text(
                        when (state) {
                            null -> " Letöltés a zenetárba"
                            DownloadState.RUNNING -> " Letöltés…"
                            DownloadState.DONE -> " A zenetárban van"
                            DownloadState.FAILED -> " Nem sikerült, újra"
                        }, fontSize = 16.sp
                    )
                }
            }
            sleepAt?.let {
                Text(
                    "Leáll: ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(it))}",
                    Modifier.padding(bottom = 20.dp), color = palette.muted, fontSize = 15.sp
                )
            }
        }
    }

    when (dialog) {
        "alvas" -> SleepDialog(app, sleepAt != null) { dialog = null }
        "lista" -> if (track != null) AddToPlaylistDialog(app, data, track) { dialog = null }
    }
}

@Composable
private fun SeekBar(app: ZenetarApp, player: PlayerUi) {
    var position by remember { mutableLongStateOf(app.player.position()) }
    var dragged by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(player.trackId, player.previewId, player.playing) {
        while (true) {
            position = app.player.position()
            delay(500)
        }
    }
    val fraction = dragged ?: (position.toFloat() / player.durationMs).coerceIn(0f, 1f)
    Column(Modifier.fillMaxWidth()) {
        Slider(
            value = fraction,
            onValueChange = { dragged = it },
            colors = SliderDefaults.colors(inactiveTrackColor = palette.muted.copy(alpha = 0.28f)),
            onValueChangeFinished = {
                dragged?.let {
                    position = (it * player.durationMs).toLong()
                    app.player.seekTo(position)
                }
                dragged = null
            }
        )
        Row {
            Text(formatTime((fraction * player.durationMs).toLong()), Modifier.weight(1f), palette.muted, 14.sp)
            Text(formatTime(player.durationMs), color = palette.muted, fontSize = 14.sp)
        }
    }
}

@Composable
private fun SleepDialog(app: ZenetarApp, active: Boolean, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mikor álljon le a zene?") },
        text = {
            Column {
                listOf(15, 30, 45, 60, 90).forEach { minutes ->
                    TextButton({ app.player.sleepIn(minutes); onDismiss() }, Modifier.fillMaxWidth()) {
                        Text("$minutes perc múlva", fontSize = 17.sp)
                    }
                }
            }
        },
        confirmButton = {
            if (active) TextButton({ app.player.sleepIn(null); onDismiss() }) { Text("Kikapcsolás") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Mégse") } }
    )
}
