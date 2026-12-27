package hu.csalad.zenetar.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.Radio as RadioApi
import hu.csalad.zenetar.data.Station
import hu.csalad.zenetar.player.PlayerUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun RadioScreen(app: ZenetarApp, data: LibraryData, player: PlayerUi, nav: NavModel) {
    val query by nav.radioQuery.collectAsStateWithLifecycle()
    val stations by nav.stations.collectAsStateWithLifecycle()
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }

    LaunchedEffect(query, attempt) {
        if (nav.radioLoaded == query) return@LaunchedEffect
        loading = true
        error = null
        // Gépelés közben ne keressen minden betűnél
        if (query.isNotEmpty()) delay(500)
        try {
            nav.stations.value = RadioApi.search(query)
            nav.radioLoaded = query
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message
        }
        loading = false
    }

    Column {
        Header("Rádió")
        SearchField(query, "Adó keresése") { nav.radioQuery.value = it }
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (data.stations.isNotEmpty() && query.isBlank()) {
                item { Section("Kedvenc adók") }
                items(data.stations) { StationRow(app, it, true, it.id == player.stationId) }
            }
            item { Section(if (query.isBlank()) "Magyar adók" else "Találatok") }
            if (loading) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
            error?.let { message ->
                item {
                    Column {
                        EmptyText(message)
                        TextButton({ attempt++ }) { Text("Újra") }
                    }
                }
            }
            val shown = stations.filter { s -> query.isNotBlank() || data.stations.none { it.id == s.id } }
            if (shown.isEmpty() && !loading && error == null) item { EmptyText("Nincs ilyen adó.") }
            items(shown) { station ->
                StationRow(app, station, data.stations.any { it.id == station.id }, station.id == player.stationId)
            }
        }
    }
}

@Composable
private fun Section(text: String) {
    Text(
        text, Modifier.padding(top = 6.dp, bottom = 2.dp), color = palette.text,
        fontSize = 18.sp, fontWeight = FontWeight.Bold
    )
}

@Composable
private fun StationRow(app: ZenetarApp, station: Station, favorite: Boolean, current: Boolean) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(palette.card)
            .clickable { app.player.play(station) }
            .padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (current) Icons.Rounded.GraphicEq else Icons.Rounded.Radio, null, Modifier.size(26.dp),
            tint = if (current) palette.accent else palette.muted
        )
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(
                station.name, color = if (current) palette.accent else palette.text, fontSize = 16.sp,
                fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (station.tags.isNotEmpty()) {
                Text(
                    station.tags, color = palette.muted, fontSize = 14.sp,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton({ app.library.toggleStation(station) }) {
            Icon(
                if (favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                if (favorite) "Kedvenc adó, levétel" else "Kedvenc adónak jelölöm",
                tint = if (favorite) palette.accent else palette.muted
            )
        }
    }
}
