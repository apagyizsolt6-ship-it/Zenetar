package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.HomeStyle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.Group
import hu.csalad.zenetar.data.HomeTile
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.Track
import hu.csalad.zenetar.data.matches
import hu.csalad.zenetar.data.searchable
import hu.csalad.zenetar.player.PlayerUi
import java.time.LocalDate

@Composable
fun HomeScreen(app: ZenetarApp, data: LibraryData, counts: Map<String, Int>, player: PlayerUi, nav: NavModel) {
    val query by nav.query.collectAsStateWithLifecycle()
    val style by app.homeStyle.collectAsStateWithLifecycle()
    Column {
        Header("Zenetáram") {
            IconButton({ nav.open(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Beállítások", tint = palette.text) }
            Button({ nav.open(Screen.Add) }) {
                Icon(Icons.Rounded.Add, null)
                Text(" Zene", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        SearchField(query, "Dal, előadó vagy album") { nav.query.value = it }

        if (query.isNotBlank()) {
            val found = remember(data.tracks, query) { data.tracks.filter { it.matches(query) } }
            TrackList(app, data, found, player.trackId, "Nincs ilyen zene a zenetárban.", "Keresés")
        } else if (style == HomeStyle.CHIPS && data.tracks.isNotEmpty()) {
            ChipHome(app, data, player, nav)
        } else {
            TileHome(app, data, counts, player, nav)
        }
    }
}

@Composable
private fun TileHome(app: ZenetarApp, data: LibraryData, counts: Map<String, Int>, player: PlayerUi, nav: NavModel) {
    val recent = remember(data.tracks) {
        data.tracks.sortedWith(compareByDescending<Track> { it.addedAt }.thenByDescending { it.id }).take(20)
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "folytatas") { ResumeCard(app, data, player) }
        item(key = "csempek") {
            Column {
                TileBoard(app, data, counts, editing = false) { nav.open(screenOf(it)) }
                TextButton({ nav.open(Screen.Tiles) }) { Text("Csempék szerkesztése", fontSize = 15.sp) }
            }
        }
        if (data.tracks.isEmpty()) {
            item(key = "ures") {
                EmptyText("Még nincs benne zene. Nyomd meg a „+ Zene” gombot, és vedd fel a telefonodon lévőket. Addig a Rádió fülön szólnak a slágerek.")
            }
        } else {
            item(key = "cim") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "Legutóbb hozzáadva", Modifier.weight(1f), color = palette.text,
                        fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    TextButton({ nav.open(Screen.All) }) { Text("Összes (${data.tracks.size})", fontSize = 15.sp) }
                }
            }
            itemsIndexed(recent, key = { _, track -> track.id }) { index, track ->
                TrackRow(app, data, track, track.id == player.trackId) {
                    app.player.play(recent, index, label = "Legutóbb hozzáadva")
                }
            }
        }
    }
}

/** Felül a chipek, alattuk rögtön a kiválasztott gyűjtemény zenéi. */
@Composable
private fun ChipHome(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel) {
    val chosen by nav.chip.collectAsStateWithLifecycle()
    val tiles = data.visibleTiles()
    val selected = chosen?.takeIf { key -> tiles.any { it.key == key } } ?: tiles.firstOrNull()?.key
    val year = LocalDate.now().year
    val tracks = remember(data, selected) { selected?.let { data.tileTracks(it, year) } ?: data.tracks }
    val playlistId = selected?.let { HomeTile.playlistId(it) }
    val reorder: ((List<Long>) -> Unit)? = when {
        playlistId != null -> { ids -> app.library.changePlaylist(playlistId) { it.copy(trackIds = ids) } }
        selected == HomeTile.FAVORITES -> { ids -> app.library.setFavoriteOrder(ids) }
        else -> null
    }
    val title = selected?.let { data.tileTitle(it) } ?: "Minden zene"
    key(selected) {
        TrackList(
            app, data, tracks, player.trackId, "Itt még nincs zene.", title, playlistId, reorder
        ) {
            item(key = "folytatas") { ResumeCard(app, data, player) }
            item(key = "chipek") { ChipBoard(app, data, selected.orEmpty()) { nav.chip.value = it } }
            item(key = "cim") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        title, Modifier.weight(1f), color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold
                    )
                    TextButton({ nav.open(Screen.All) }) { Text("Összes (${data.tracks.size})", fontSize = 15.sp) }
                }
            }
        }
    }
}

@Composable
private fun ResumeCard(app: ZenetarApp, data: LibraryData, player: PlayerUi) {
    val session by app.player.session.collectAsStateWithLifecycle()
    val saved = session ?: return
    val track = data.track(saved.trackId) ?: return
    if (player.active) return
    val resume = { app.player.resume(saved, saved.trackIds.mapNotNull(data::track)) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(palette.mini)
            .clickable(role = Role.Button, onClickLabel = "Folytatás", onClick = resume)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Itt hagytad abba", color = palette.miniMuted, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Cover(track, 60.dp, 16.dp)
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text(
                    track.title, color = palette.onMini, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
                Text(
                    listOf(track.artist, saved.label).filter { it.isNotEmpty() }.joinToString(" · "),
                    color = palette.miniMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            Box(
                Modifier.size(54.dp).clip(CircleShape).background(palette.miniButton),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.PlayArrow, null, Modifier.size(30.dp), palette.onMiniButton) }
        }
        if (track.durationMs > 0) {
            LinearProgressIndicator(
                { (saved.positionMs.toFloat() / track.durationMs).coerceIn(0f, 1f) }, Modifier.fillMaxWidth(),
                color = palette.tiles[1].background, trackColor = palette.onMini.copy(alpha = 0.22f), drawStopIndicator = {}
            )
        }
    }
}

@Composable
fun AllTracksScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel) {
    var order by rememberSaveable { mutableStateOf("Cím") }
    val sorted = remember(data.tracks, order) {
        when (order) {
            "Előadó" -> data.tracks.sortedWith(compareBy({ it.artist.isEmpty() }, { it.artist.searchable() }, { it.title.searchable() }))
            "Legújabb" -> data.tracks.sortedByDescending { it.addedAt }
            else -> data.tracks.sortedBy { it.title.searchable() }
        }
    }
    Column {
        Header("Minden zene", nav::back)
        Row(Modifier.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp)) {
            listOf("Cím", "Előadó", "Legújabb").forEach { Chip(it, it == order) { order = it } }
        }
        TrackList(app, data, sorted, player.trackId, "Még nincs zene.", "Minden zene")
    }
}

/** Egy csempe zenéi; group nélkül a kedvencek, azok sorrendje kézzel állítható. */
@Composable
fun GroupScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel, group: Group?) {
    val key = group?.name ?: HomeTile.FAVORITES
    val tracks = remember(data, key) { data.tileTracks(key, LocalDate.now().year) }
    val title = data.tileTitle(key)
    Column {
        Header(title, nav::back)
        TrackList(
            app, data, tracks, player.trackId,
            if (group == null) "Még nincs kedvenc. A zene melletti szívvel jelölheted meg."
            else "Még nincs ide való zene. Az app a megjelenés éve és a nyelv alapján válogat. " +
                "Ha valamit nem talált el, a zene ⋮ menüjében a Szerkesztésnél ide teheted.",
            title,
            onReorder = if (group == null) ({ ids -> app.library.setFavoriteOrder(ids) }) else null
        )
    }
}

@Composable
fun PlaylistsScreen(app: ZenetarApp, data: LibraryData, nav: NavModel) {
    var creating by remember { mutableStateOf(false) }
    Column {
        Header("Listáim") {
            Button({ creating = true }) {
                Icon(Icons.Rounded.Add, null)
                Text(" Új lista", fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (data.playlists.isEmpty()) EmptyText("Még nincs listád. Készíthetsz például egyet az autóba vagy bulihoz.")
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(data.playlists) { playlist ->
                OptionCard(
                    Icons.AutoMirrored.Rounded.QueueMusic, palette.tiles[(playlist.id % 4).toInt()],
                    playlist.name, "${playlist.trackIds.size} zene"
                ) { nav.open(Screen.OfPlaylist(playlist.id)) }
            }
        }
    }
    if (creating) {
        NameDialog("Új lista", "", "Létrehozás", { creating = false }) {
            app.library.createPlaylist(it)
            creating = false
        }
    }
}

@Composable
fun PlaylistScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel, id: Long) {
    val playlist = data.playlists.firstOrNull { it.id == id }
    if (playlist == null) {
        LaunchedEffect(Unit) { nav.back() }
        return
    }
    val tracks = remember(data, id) { data.tracksOf(playlist) }
    var dialog by remember { mutableStateOf<String?>(null) }
    Column {
        Header(playlist.name, nav::back) {
            IconButton({ dialog = "nev" }) { Icon(Icons.Rounded.Edit, "Átnevezés", tint = palette.text) }
            IconButton({ dialog = "torles" }) { Icon(Icons.Rounded.Delete, "Lista törlése", tint = palette.text) }
        }
        TrackList(
            app, data, tracks, player.trackId,
            "Ez a lista még üres. A zenetárban a zene ⋮ menüjében válaszd a „Listához adom” sort.",
            playlist.name, id,
            onReorder = { ids -> app.library.changePlaylist(id) { it.copy(trackIds = ids) } }
        )
    }
    when (dialog) {
        "nev" -> NameDialog("Átnevezés", playlist.name, "Mentés", { dialog = null }) { name ->
            app.library.changePlaylist(id) { it.copy(name = name) }
            dialog = null
        }
        "torles" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Törlöd a listát?") },
            text = { Text("A zenék a zenetárban maradnak.") },
            confirmButton = {
                TextButton({ nav.back(); app.library.deletePlaylist(id) }) { Text("Törlés") }
            },
            dismissButton = { TextButton({ dialog = null }) { Text("Mégse") } }
        )
    }
}
