package hu.csalad.zenetar.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SmartDisplay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import hu.csalad.zenetar.ZenetarApp
import hu.csalad.zenetar.data.FreeTrack
import hu.csalad.zenetar.data.Group
import hu.csalad.zenetar.data.LibraryData
import hu.csalad.zenetar.data.Station
import hu.csalad.zenetar.data.Video
import hu.csalad.zenetar.player.PlayerUi
import hu.csalad.zenetar.update.UpdateDialog
import hu.csalad.zenetar.update.UpdateViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDate

sealed interface Screen {
    enum class Tab(val label: String, val icon: ImageVector) : Screen {
        HOME("Zenetár", Icons.Rounded.MusicNote),
        LISTS("Listák", Icons.AutoMirrored.Rounded.QueueMusic),
        RADIO("Rádió", Icons.Rounded.Radio),
        YOUTUBE("YouTube", Icons.Rounded.SmartDisplay)
    }

    data object All : Screen
    data object Favorites : Screen
    data class OfGroup(val group: Group) : Screen
    data class OfPlaylist(val id: Long) : Screen
    data object Add : Screen
    data object Wifi : Screen
    data object Free : Screen
    data object Tiles : Screen
    data object Settings : Screen
    data object Player : Screen
}

/** A képernyők sorrendje és a keresők szövege; elforgatáskor is megmarad. */
class NavModel : ViewModel() {
    val stack = MutableStateFlow<List<Screen>>(listOf(Screen.Tab.HOME))
    val query = MutableStateFlow("")
    val radioQuery = MutableStateFlow("")
    val stations = MutableStateFlow<List<Station>>(emptyList())
    val videoQuery = MutableStateFlow("")
    /** null, amíg nem volt keresés */
    val videos = MutableStateFlow<List<Video>?>(null)
    val video = MutableStateFlow<Video?>(null)
    /** A kiválasztott chip a chipes kezdőképernyőn */
    val chip = MutableStateFlow<String?>(null)
    val freeQuery = MutableStateFlow("")
    val freeGenre = MutableStateFlow(0)
    val freeTracks = MutableStateFlow<List<FreeTrack>>(emptyList())
    /** Mire vonatkoznak a letöltött listák; visszalépéskor így nem kell újra keresni. */
    var freeLoaded: String? = null
    var radioLoaded: String? = null

    // Ahonnan az éppen szóló zene indult: a lejátszó bezárásakor oda lép vissza
    private var origin: List<Screen>? = null
    private var seenStarts = 0

    fun playbackStarted(count: Int) {
        if (count == seenStarts) return
        seenStarts = count
        if (stack.value.last() != Screen.Player) origin = stack.value
    }

    fun closePlayer() {
        stack.value = origin ?: stack.value.filterNot { it == Screen.Player }
    }

    fun open(screen: Screen) {
        if (stack.value.last() != screen) stack.value += screen
    }

    fun back() {
        if (stack.value.size > 1) stack.value = stack.value.dropLast(1)
    }

    fun tab(tab: Screen.Tab) {
        // Más fülre lépve a videó leáll, visszatérve ne induljon el magától
        if (tab != Screen.Tab.YOUTUBE) video.value = null
        stack.value = if (tab == Screen.Tab.HOME) listOf(tab) else listOf(Screen.Tab.HOME, tab)
    }
}

@Composable
fun Root(app: ZenetarApp) {
    val nav: NavModel = viewModel()
    val updates: UpdateViewModel = viewModel()
    val stack by nav.stack.collectAsStateWithLifecycle()
    val data by app.library.data.collectAsStateWithLifecycle()
    val player by app.player.ui.collectAsStateWithLifecycle()
    val screen = stack.last()

    val starts by app.player.starts.collectAsStateWithLifecycle()
    // A képernyők görgetése és szűrői visszatéréskor is megmaradnak
    val saved = rememberSaveableStateHolder()
    val counts = remember(data) {
        val year = LocalDate.now().year
        data.tiles.associate { it.key to data.tileTracks(it.key, year).size }
    }
    LaunchedEffect(starts) { nav.playbackStarted(starts) }

    BackHandler(stack.size > 1) { if (screen == Screen.Player) nav.closePlayer() else nav.back() }
    UpdateDialog(updates)
    ImportDialog(app)

    if (screen == Screen.Player) {
        Box(Modifier.fillMaxSize().background(palette.background).statusBarsPadding().navigationBarsPadding()) {
            PlayerScreen(app, data, player, nav::closePlayer)
        }
        return
    }

    Column(Modifier.fillMaxSize().background(palette.background).statusBarsPadding().imePadding()) {
        Box(Modifier.weight(1f).fillMaxWidth()) {
            saved.SaveableStateProvider(screen.toString()) { when (screen) {
                Screen.Tab.HOME -> HomeScreen(app, data, counts, player, nav)
                Screen.Tab.LISTS -> PlaylistsScreen(app, data, nav)
                Screen.Tab.RADIO -> RadioScreen(app, data, player, nav)
                Screen.Tab.YOUTUBE -> YouTubeScreen(app, data, nav)
                Screen.Settings -> SettingsScreen(app, updates, nav)
                Screen.Free -> FreeScreen(app, data, player, nav)
                Screen.All -> AllTracksScreen(app, data, player, nav)
                Screen.Favorites -> GroupScreen(app, data, player, nav, null)
                is Screen.OfGroup -> GroupScreen(app, data, player, nav, screen.group)
                is Screen.OfPlaylist -> PlaylistScreen(app, data, player, nav, screen.id)
                Screen.Add -> AddScreen(app, nav)
                Screen.Wifi -> WifiScreen(app, nav)
                Screen.Tiles -> TilesScreen(app, data, counts, nav)
                Screen.Player -> Unit
            } }
        }
        if (player.active) MiniPlayer(app, data, player) { nav.open(Screen.Player) }
        TabBar(stack.last { it is Screen.Tab } as Screen.Tab, nav::tab)
    }
}

@Composable
private fun TabBar(selected: Screen.Tab, onSelect: (Screen.Tab) -> Unit) {
    Row(Modifier.fillMaxWidth().background(palette.bar).navigationBarsPadding()) {
        Screen.Tab.entries.forEach { tab ->
            val color = if (tab == selected) palette.accent else palette.muted
            Column(
                Modifier
                    .weight(1f)
                    .clickable(role = Role.Tab) { onSelect(tab) }
                    .heightIn(min = 64.dp)
                    .padding(vertical = 8.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(tab.icon, null, tint = color)
                Text(
                    tab.label, color = color, fontSize = 13.sp, maxLines = 1,
                    fontWeight = if (tab == selected) FontWeight.Bold else FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun MiniPlayer(app: ZenetarApp, data: LibraryData, player: PlayerUi, onOpen: () -> Unit) {
    Row(
        Modifier
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(palette.mini)
            .clickable(onClickLabel = "Lejátszó megnyitása", onClick = onOpen)
            .padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Cover(
            player.trackId?.let(data::track), 46.dp, 12.dp,
            icon = if (player.stationId != null) Icons.Rounded.Radio else Icons.Rounded.MusicNote
        )
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(
                player.title, color = palette.onMini, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                player.error ?: player.subtitle, color = palette.miniMuted, fontSize = 14.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        if (player.trackId != null) {
            IconButton(app.player::next) { Icon(Icons.Rounded.SkipNext, "Következő", tint = palette.onMini) }
        }
        Box(
            Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(palette.miniButton)
                .clickable(role = Role.Button, onClick = app.player::toggle),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                if (player.playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                if (player.playing) "Szünet" else "Lejátszás", tint = palette.onMiniButton
            )
        }
    }
}
