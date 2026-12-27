package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.Group
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.Track
import hu.csalad.zenetar.data.group
import hu.csalad.zenetar.data.matches
import hu.csalad.zenetar.data.searchable
import hu.csalad.zenetar.player.PlayerUi
import java.time.LocalDate

@Composable
fun HomeScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel) {
    val query by nav.query.collectAsStateWithLifecycle()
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
            TrackList(app, data, found, player.trackId, "Nincs ilyen zene a zenetárban.")
            return@Column
        }

        val counts = remember(data.tracks) {
            val year = LocalDate.now().year
            data.tracks.groupingBy { it.group(year) }.eachCount()
        }
        val recent = remember(data.tracks) {
            data.tracks.sortedWith(compareByDescending<Track> { it.addedAt }.thenByDescending { it.id })
                .take(20)
        }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                fun count(n: Int?) = if (n == null || n == 0) "Még üres" else "$n zene"
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigTile("Friss", count(counts[Group.FRESH]), palette.tiles[0], Modifier.weight(1f)) {
                            nav.open(Screen.OfGroup(Group.FRESH))
                        }
                        BigTile("Magyar retró", count(counts[Group.HU_RETRO]), palette.tiles[1], Modifier.weight(1f)) {
                            nav.open(Screen.OfGroup(Group.HU_RETRO))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        BigTile("Külföldi retró", count(counts[Group.INT_RETRO]), palette.tiles[2], Modifier.weight(1f)) {
                            nav.open(Screen.OfGroup(Group.INT_RETRO))
                        }
                        BigTile("Kedvencek", count(data.tracks.count { it.favorite }), palette.tiles[3], Modifier.weight(1f)) {
                            nav.open(Screen.Favorites)
                        }
                    }
                }
            }
            if (data.tracks.isEmpty()) {
                item {
                    EmptyText("Még nincs benne zene. Nyomd meg a „+ Zene” gombot, és vedd fel a telefonodon lévőket. Addig a Rádió fülön szólnak a slágerek.")
                }
            } else {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Legutóbb hozzáadva", Modifier.weight(1f), color = palette.text,
                            fontSize = 18.sp, fontWeight = FontWeight.Bold
                        )
                        TextButton({ nav.open(Screen.All) }) {
                            Text("Összes (${data.tracks.size})", fontSize = 15.sp)
                        }
                    }
                }
                itemsIndexed(recent) { index, track ->
                    TrackRow(app, data, track, track.id == player.trackId) { app.player.play(recent, index) }
                }
            }
        }
    }
}

@Composable
private fun BigTile(title: String, text: String, tile: Tile, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(tile.background)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 96.dp)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        Text(title, color = tile.content, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
        Text(text, color = tile.content, fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
        TrackList(app, data, sorted, player.trackId, "Még nincs zene.")
    }
}

/** Egy csempe zenéi; group nélkül a kedvencek. */
@Composable
fun GroupScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel, group: Group?) {
    val tracks = remember(data.tracks, group) {
        val year = LocalDate.now().year
        data.tracks.filter { if (group == null) it.favorite else it.group(year) == group }
            .sortedBy { it.title.searchable() }
    }
    Column {
        Header(group?.title ?: "Kedvencek", nav::back)
        TrackList(
            app, data, tracks, player.trackId,
            if (group == null) "Még nincs kedvenc. A zene melletti szívvel jelölheted meg."
            else "Még nincs ide való zene. Az app a megjelenés éve és a nyelv alapján válogat. " +
                "Ha valamit nem talált el, a zene ⋮ menüjében a Szerkesztésnél ide teheted."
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
    val playlist = data.playlists.firstOrNull { it.id == id } ?: return
    var dialog by remember { mutableStateOf<String?>(null) }
    Column {
        Header(playlist.name, nav::back) {
            IconButton({ dialog = "nev" }) { Icon(Icons.Rounded.Edit, "Átnevezés", tint = palette.text) }
            IconButton({ dialog = "torles" }) { Icon(Icons.Rounded.Delete, "Lista törlése", tint = palette.text) }
        }
        TrackList(
            app, data, data.tracksOf(playlist), player.trackId,
            "Ez a lista még üres. A zenetárban a zene ⋮ menüjében válaszd a „Listához adom” sort.", id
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
