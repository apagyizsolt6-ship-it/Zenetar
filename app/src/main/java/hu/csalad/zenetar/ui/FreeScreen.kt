package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.DownloadState
import hu.csalad.zenetar.data.FreeTrack
import hu.csalad.zenetar.data.Jamendo
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.formatTime
import hu.csalad.zenetar.player.PlayerUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

private val genres = listOf(
    "Népszerű" to null, "Pop" to "pop", "Rock" to "rock", "Dance" to "dance", "Elektronikus" to "electronic",
    "Hiphop" to "hiphop", "Nyugis" to "chillout", "Jazz" to "jazz", "Klasszikus" to "classical"
)

@Composable
fun FreeScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel) {
    val context = LocalContext.current
    val downloads by app.jamendo.downloads.collectAsStateWithLifecycle()
    val query by nav.freeQuery.collectAsStateWithLifecycle()
    val genre by nav.freeGenre.collectAsStateWithLifecycle()
    val tracks by nav.freeTracks.collectAsStateWithLifecycle()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, genre, attempt) {
        val wanted = "$genre|$query"
        if (!Jamendo.available || nav.freeLoaded == wanted) return@LaunchedEffect
        loading = true
        error = null
        if (query.isNotEmpty()) delay(600)
        try {
            nav.freeTracks.value = app.jamendo.search(query, genres[genre].second)
            nav.freeLoaded = wanted
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.net.UnknownHostException) {
            error = "Nincs internetkapcsolat."
        } catch (e: Exception) {
            error = e.message ?: "Nem sikerült a keresés."
        }
        loading = false
    }

    Column {
        Header("Ingyenes zenék", nav::back)
        if (!Jamendo.available) return@Column EmptyText("Az ingyenes zenék letöltése ebben a verzióban még nincs bekapcsolva.")
        SearchField(query, "Dal, előadó vagy stílus") { nav.freeQuery.value = it }
        if (query.isBlank()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
                Arrangement.spacedBy(8.dp)
            ) { genres.forEachIndexed { i, (name, _) -> Chip(name, i == genre) { nav.freeGenre.value = i } } }
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message ->
                item {
                    Column {
                        EmptyText(message)
                        TextButton({ attempt++ }) { Text("Újra") }
                    }
                }
            }
            if (tracks.isEmpty() && !loading && error == null) item { EmptyText("Nincs találat.") }
            items(tracks) { track ->
                val state = downloads[track.id]
                    ?: DownloadState.DONE.takeIf { data.tracks.any { it.fileKey.startsWith(track.fileName + "|") } }
                FreeRow(app, track, state, player.previewId == track.id)
            }
            if (tracks.isNotEmpty()) item {
                TextButton({ context.openLink("https://www.jamendo.com") }) {
                    Text("A dalok forrása: Jamendo. Családi, saját hallgatásra.", fontSize = 14.sp)
                }
            }
        }
    }
}

@Composable
private fun FreeRow(app: ZenetarApp, track: FreeTrack, state: DownloadState?, current: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .clickable(onClickLabel = "Belehallgatás") { app.player.preview(track) }
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (current) Icons.Rounded.GraphicEq else Icons.Rounded.PlayArrow, null, Modifier.size(26.dp),
            tint = if (current) palette.accent else palette.muted
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                track.title, color = if (current) palette.accent else palette.text, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                "${track.artist} · ${formatTime(track.durationMs)}", color = palette.muted, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        when (state) {
            DownloadState.RUNNING -> Box(Modifier.size(48.dp), Alignment.Center) {
                CircularProgressIndicator(Modifier.size(24.dp))
            }
            DownloadState.DONE -> Box(Modifier.size(48.dp), Alignment.Center) {
                Icon(Icons.Rounded.CheckCircle, "A zenetárban van", tint = palette.accent)
            }
            else -> IconButton({ app.jamendo.download(track) }) {
                Icon(
                    if (state == DownloadState.FAILED) Icons.Rounded.Refresh else Icons.Rounded.Download,
                    if (state == DownloadState.FAILED) "Nem sikerült, újra" else "Letöltés a zenetárba",
                    tint = palette.accent
                )
            }
        }
    }
}
