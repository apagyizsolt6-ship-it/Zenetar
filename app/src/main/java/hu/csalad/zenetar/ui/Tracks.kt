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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.Group
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.Track
import hu.csalad.zenetar.data.moved

@Composable
fun TrackRow(
    app: ZenetarApp,
    data: LibraryData,
    track: Track,
    current: Boolean,
    playlistId: Long? = null,
    movable: Boolean = false,
    onClick: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .clickable(onClick = onClick)
            .padding(start = 9.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(track, 46.dp, 11.dp)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                track.title, color = if (current) palette.accent else palette.text, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                track.artist.ifEmpty { "Ismeretlen előadó" }, color = palette.muted, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (movable) {
            Icon(Icons.Rounded.DragHandle, null, tint = palette.muted)
        } else IconButton({ app.library.toggleFavorite(track.id) }) {
            Icon(
                if (track.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (track.favorite) "Kedvenc, levétel" else "Kedvencnek jelölöm",
                tint = if (track.favorite) palette.accent else palette.muted
            )
        }
        Box {
            IconButton({ menu = true }) {
                Icon(Icons.Rounded.MoreVert, "További lehetőségek", tint = palette.muted)
            }
            DropdownMenu(menu, { menu = false }) {
                @Composable
                fun entry(text: String, action: () -> Unit) =
                    DropdownMenuItem({ Text(text) }, { menu = false; action() })
                entry("Ez legyen a következő") { app.player.playNext(track) }
                entry("Listához adom") { dialog = "lista" }
                entry(if (track.favorite) "Kiveszem a kedvencekből" else "Kedvencnek jelölöm") {
                    app.library.toggleFavorite(track.id)
                }
                entry("Szerkesztés") { dialog = "szerkesztes" }
                if (playlistId != null) {
                    entry("Kiveszem a listából") {
                        app.library.changePlaylist(playlistId) { it.copy(trackIds = it.trackIds - track.id) }
                    }
                }
                entry("Kiveszem a zenetárból") { dialog = "torles" }
            }
        }
    }
    when (dialog) {
        "lista" -> AddToPlaylistDialog(app, data, track) { dialog = null }
        "szerkesztes" -> EditTrackDialog(app, track) { dialog = null }
        "torles" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Kiveszed a zenetárból?") },
            text = { Text("„${track.title}” eltűnik az appból, de a fájl a telefonon marad.") },
            confirmButton = {
                TextButton({ dialog = null; app.library.update { it.withoutTrack(track.id) } }) { Text("Kiveszem") }
            },
            dismissButton = { TextButton({ dialog = null }) { Text("Mégse") } }
        )
    }
}

/**
 * Zenelista a tetején Lejátszás és Keverés gombbal. Ha van onReorder, a zenék nyomva tartva
 * áthelyezhetők, és elengedéskor az új sorrend azonosítóit kapja meg.
 */
@Composable
fun TrackList(
    app: ZenetarApp,
    data: LibraryData,
    tracks: List<Track>,
    currentId: Long?,
    emptyText: String,
    label: String,
    playlistId: Long? = null,
    onReorder: ((List<Long>) -> Unit)? = null,
    header: LazyListScope.() -> Unit = {}
) {
    var order by remember(tracks) { mutableStateOf(tracks) }
    val list = rememberLazyListState()
    val drag = rememberListDrag(
        list,
        canMove = { it is Long },
        move = { from, to -> order = order.moved(order.indexOfFirst { it.id == from }, order.indexOfFirst { it.id == to }) },
        drop = { if (order != tracks) onReorder?.invoke(order.map { it.id }) }
    )
    LazyColumn(
        if (onReorder != null) Modifier.fillMaxSize().dragArea(drag) else Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        header()
        if (order.isEmpty()) {
            item(key = "ures") { EmptyText(emptyText) }
            return@LazyColumn
        }
        item(key = "gombok") {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button({ app.player.play(order, label = label) }, Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PlayArrow, null)
                        Text(" Lejátszás", fontSize = 16.sp)
                    }
                    Button({ app.player.play(order, shuffle = true, label = label) }, Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Shuffle, null)
                        Text(" Keverés", fontSize = 16.sp)
                    }
                }
                if (onReorder != null && order.size > 1) {
                    Text("Nyomva tartva áthelyezheted a zenéket.", color = palette.muted, fontSize = 14.sp)
                }
            }
        }
        itemsIndexed(order, key = { _, track -> track.id }) { index, track ->
            Box(dragItem(drag, track.id)) {
                TrackRow(app, data, track, track.id == currentId, playlistId, movable = onReorder != null) {
                    if (!drag.active) app.player.play(order, index, label = label)
                }
            }
        }
    }
}

@Composable
fun NameDialog(title: String, initial: String, confirm: String, onDismiss: () -> Unit, onDone: (String) -> Unit) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(60) }, label = { Text("Név") }, singleLine = true) },
        confirmButton = {
            TextButton({ onDone(name.trim()) }, enabled = name.isNotBlank()) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Mégse") } }
    )
}

@Composable
fun AddToPlaylistDialog(app: ZenetarApp, data: LibraryData, track: Track, onDismiss: () -> Unit) {
    var creating by remember { mutableStateOf(data.playlists.isEmpty()) }
    if (creating) {
        NameDialog("Új lista", "", "Létrehozás", onDismiss) { name ->
            app.library.createPlaylist(name, listOf(track.id))
            onDismiss()
        }
        return
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Melyik listához?") },
        text = {
            LazyColumn {
                items(data.playlists) { playlist ->
                    TextButton({
                        app.library.changePlaylist(playlist.id) {
                            if (track.id in it.trackIds) it else it.copy(trackIds = it.trackIds + track.id)
                        }
                        onDismiss()
                    }, Modifier.fillMaxWidth()) { Text(playlist.name, fontSize = 17.sp) }
                }
            }
        },
        confirmButton = { TextButton({ creating = true }) { Text("Új lista") } },
        dismissButton = { TextButton(onDismiss) { Text("Mégse") } }
    )
}

@Composable
private fun EditTrackDialog(app: ZenetarApp, track: Track, onDismiss: () -> Unit) {
    var title by remember { mutableStateOf(track.title) }
    var artist by remember { mutableStateOf(track.artist) }
    var album by remember { mutableStateOf(track.album) }
    var year by remember { mutableStateOf(track.year?.toString().orEmpty()) }
    var group by remember { mutableStateOf(track.manualGroup) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Szerkesztés") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Cím") })
                OutlinedTextField(artist, { artist = it }, label = { Text("Előadó") })
                OutlinedTextField(album, { album = it }, label = { Text("Album") })
                OutlinedTextField(
                    year, { text -> year = text.filter { it.isDigit() }.take(4) }, label = { Text("Megjelenés éve") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                Text("Melyik csempére kerüljön?", color = palette.text)
                FilterChip(group == null, { group = null }, { Text("Az év alapján, magától") })
                Group.entries.forEach { g ->
                    FilterChip(group == g, { group = g }, { Text(g.title) })
                }
            }
        },
        confirmButton = {
            TextButton({
                app.library.update { d ->
                    d.withTrack(track.id) {
                        it.copy(
                            title = title.trim(), artist = artist.trim(), album = album.trim(),
                            year = year.toIntOrNull()?.takeIf { y -> y in 1900..2100 }, manualGroup = group
                        )
                    }
                }
                onDismiss()
            }, enabled = title.isNotBlank()) { Text("Mentés") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Mégse") } }
    )
}
