package hu.csalad.zenetar.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

data class Tile(val background: Color, val content: Color)

/** A rajzokon választott két kinézet: A (világos) és D (sötét). */
data class Palette(
    val background: Color,
    val text: Color,
    val card: Color,
    val muted: Color,
    val accent: Color,
    val onAccent: Color,
    val bar: Color,
    val mini: Color,
    val onMini: Color,
    val miniMuted: Color,
    val miniButton: Color,
    val onMiniButton: Color,
    val tiles: List<Tile>
)

private val Light = Palette(
    background = Color(0xFFEEF1F6), text = Color(0xFF131A2B), card = Color.White,
    muted = Color(0xFF566079), accent = Color(0xFF2347C5), onAccent = Color.White,
    bar = Color.White, mini = Color(0xFF131A2B), onMini = Color.White, miniMuted = Color(0xFFBCC5DA),
    miniButton = Color.White, onMiniButton = Color(0xFF131A2B),
    tiles = listOf(
        Tile(Color(0xFF2347C5), Color.White), Tile(Color(0xFFFFC53D), Color(0xFF2E2000)),
        Tile(Color(0xFF0F7F6C), Color.White), Tile(Color(0xFFF6A5C0), Color(0xFF3B0A1E))
    )
)

private val Dark = Palette(
    background = Color(0xFF10131A), text = Color.White, card = Color(0xFF1D212C),
    muted = Color(0xFFB4BCCD), accent = Color(0xFFC9F24D), onAccent = Color(0xFF141A05),
    bar = Color(0xFF181B24), mini = Color(0xFF1D212C), onMini = Color.White, miniMuted = Color(0xFFC9F24D),
    miniButton = Color(0xFFC9F24D), onMiniButton = Color(0xFF141A05),
    tiles = listOf(
        Tile(Color(0xFFC9F24D), Color(0xFF141A05)), Tile(Color(0xFFFFB84D), Color(0xFF2E1C00)),
        Tile(Color(0xFF5FD6C4), Color(0xFF06302A)), Tile(Color(0xFFFF9DB0), Color(0xFF3D0A17))
    )
)

private val LocalPalette = staticCompositionLocalOf { Light }

val palette: Palette
    @Composable get() = LocalPalette.current

@Composable
fun ZenetarTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) Dark else Light
    val base = if (dark) darkColorScheme() else lightColorScheme()
    val scheme = base.copy(
        primary = p.accent, onPrimary = p.onAccent, background = p.background, onBackground = p.text,
        surface = p.card, onSurface = p.text, onSurfaceVariant = p.muted,
        surfaceContainer = p.card, surfaceContainerHigh = p.card, surfaceContainerLow = p.card
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
