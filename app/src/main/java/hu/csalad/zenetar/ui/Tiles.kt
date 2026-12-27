package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.UnfoldLess
import androidx.compose.material.icons.rounded.UnfoldMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.HomeTile
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.moved

@Composable
fun tileColor(key: String): Tile {
    val index = when (key) {
        HomeTile.FRESH -> 0
        HomeTile.HU_RETRO -> 1
        HomeTile.INT_RETRO -> 2
        HomeTile.FAVORITES -> 3
        else -> ((HomeTile.playlistId(key) ?: 0L) % 4).toInt()
    }
    return palette.tiles[index]
}

fun screenOf(key: String): Screen = when (key) {
    HomeTile.FAVORITES -> Screen.Favorites
    else -> HomeTile.playlistId(key)?.let { Screen.OfPlaylist(it) } ?: Screen.OfGroup(HomeTile.group(key))
}

/** A csempék; nyomva tartva áthúzhatók. Szerkesztéskor szélesíteni és elvenni is lehet őket. */
@Composable
fun TileBoard(app: ZenetarApp, data: LibraryData, counts: Map<String, Int>, editing: Boolean, onOpen: (String) -> Unit) {
    val stored = remember(data.tiles, data.playlists) { data.visibleTiles() }
    var tiles by remember(stored) { mutableStateOf(stored) }
    val drag = rememberBoardDrag(
        tiles.map { it.key },
        { from, to -> tiles = tiles.moved(tiles.indexOfFirst { it.key == from }, tiles.indexOfFirst { it.key == to }) },
        { app.library.setTiles(tiles) }
    )
    // A széles csempe egy egész sort kap
    val rows = remember(tiles) {
        val result = ArrayList<List<HomeTile>>()
        var half: HomeTile? = null
        for (tile in tiles) {
            val waiting = half
            if (tile.wide) {
                if (waiting != null) result += listOf(waiting)
                half = null
                result += listOf(tile)
            } else if (waiting == null) {
                half = tile
            } else {
                result += listOf(waiting, tile)
                half = null
            }
        }
        half?.let { result += listOf(it) }
        result
    }
    Column(Modifier.dragBoard(drag), Arrangement.spacedBy(10.dp)) {
        rows.forEach { row ->
            Row(
                Modifier.zIndex(if (row.any { it.key == drag.key }) 1f else 0f),
                Arrangement.spacedBy(10.dp)
            ) {
                row.forEach { tile ->
                    key(tile.key) {
                        TileCard(app, data, tile, counts[tile.key] ?: 0, editing, Modifier.weight(1f).boardItem(drag, tile.key)) {
                            if (!drag.active && !editing) onOpen(tile.key)
                        }
                    }
                }
                if (row.size == 1 && !row[0].wide) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TileCard(
    app: ZenetarApp, data: LibraryData, tile: HomeTile, count: Int, editing: Boolean,
    modifier: Modifier, onClick: () -> Unit
) {
    val color = tileColor(tile.key)
    Column(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(color.background)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 96.dp)
            .padding(horizontal = 15.dp, vertical = 13.dp),
        verticalArrangement = Arrangement.Bottom
    ) {
        if (editing) {
            Row(Modifier.fillMaxWidth(), Arrangement.End, Alignment.CenterVertically) {
                Icon(Icons.Rounded.DragHandle, null, tint = color.content)
                Spacer(Modifier.weight(1f))
                IconButton({ app.library.changeTile(tile.key) { it.copy(wide = !it.wide) } }) {
                    Icon(
                        if (tile.wide) Icons.Rounded.UnfoldLess else Icons.Rounded.UnfoldMore,
                        if (tile.wide) "Keskeny legyen" else "Széles legyen", Modifier.rotate(90f), color.content
                    )
                }
                IconButton({ app.library.removeTile(tile.key) }) {
                    Icon(Icons.Rounded.Close, "Csempe elvétele", tint = color.content)
                }
            }
        }
        Text(
            data.tileTitle(tile.key), color = color.content, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        Text(
            if (count == 0) "Még üres" else "$count zene", color = color.content,
            fontSize = 14.sp, fontWeight = FontWeight.Medium
        )
    }
}

/** Ugyanazok a gyűjtemények kis chipekként; nyomva tartva áthúzhatók. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipBoard(app: ZenetarApp, data: LibraryData, selected: String, onSelect: (String) -> Unit) {
    val stored = remember(data.tiles, data.playlists) { data.visibleTiles() }
    var tiles by remember(stored) { mutableStateOf(stored) }
    val drag = rememberBoardDrag(
        tiles.map { it.key },
        { from, to -> tiles = tiles.moved(tiles.indexOfFirst { it.key == from }, tiles.indexOfFirst { it.key == to }) },
        { app.library.setTiles(tiles) }
    )
    FlowRow(
        Modifier.fillMaxWidth().dragBoard(drag),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        tiles.forEach { tile ->
            key(tile.key) {
                Chip(data.tileTitle(tile.key), tile.key == selected, Modifier.boardItem(drag, tile.key)) {
                    if (!drag.active) onSelect(tile.key)
                }
            }
        }
    }
}

@Composable
fun TilesScreen(app: ZenetarApp, data: LibraryData, counts: Map<String, Int>, nav: NavModel) {
    var adding by remember { mutableStateOf(false) }
    Column {
        Header("Csempék", nav::back) { Button(nav::back) { Text("Kész", fontSize = 16.sp) } }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
            Arrangement.spacedBy(14.dp)
        ) {
            Text(
                "Tartsd nyomva, és húzd bárhová. A saját listáidból is lehet csempe.",
                color = palette.muted, fontSize = 15.sp, lineHeight = 21.sp
            )
            TileBoard(app, data, counts, editing = true) {}
            Button({ adding = true }, Modifier.fillMaxWidth().padding(bottom = 20.dp)) {
                Icon(Icons.Rounded.Add, null)
                Text(" Új csempe", fontSize = 16.sp)
            }
        }
    }
    if (adding) {
        val missing = data.missingTiles()
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("Melyikből legyen csempe?") },
            text = {
                if (missing.isEmpty()) Text("Már mindegyik kint van. Készíts új listát a Listák fülön.")
                LazyColumn {
                    items(missing) { key ->
                        TextButton({ app.library.addTile(key); adding = false }, Modifier.fillMaxWidth()) {
                            Text(data.tileTitle(key), fontSize = 17.sp)
                        }
                    }
                }
            },
            confirmButton = { TextButton({ adding = false }) { Text("Mégse") } }
        )
    }
}
