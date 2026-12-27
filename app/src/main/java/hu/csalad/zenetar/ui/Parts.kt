package hu.csalad.zenetar.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import hu.csalad.zenetar.data.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun Header(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().padding(start = if (onBack == null) 20.dp else 8.dp, end = 12.dp).heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onBack) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Vissza", tint = palette.text)
            }
        }
        Text(
            title, Modifier.weight(1f), color = palette.text, fontSize = 27.sp, lineHeight = 32.sp,
            fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis
        )
        actions()
    }
}

@Composable
fun SearchField(value: String, hint: String, onSearch: (() -> Unit)? = null, onChange: (String) -> Unit) {
    TextField(
        value = value,
        onValueChange = onChange,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        placeholder = { Text(hint) },
        leadingIcon = { Icon(Icons.Rounded.Search, null) },
        trailingIcon = {
            if (value.isNotEmpty()) IconButton({ onChange("") }) { Icon(Icons.Rounded.Close, "Törlés") }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { if (onSearch != null) onSearch() else defaultKeyboardAction(ImeAction.Done) }),
        colors = TextFieldDefaults.colors(
            focusedContainerColor = palette.card,
            unfocusedContainerColor = palette.card,
            focusedIndicatorColor = Color.Transparent,
            unfocusedIndicatorColor = Color.Transparent
        )
    )
}

@Composable
fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(if (selected) palette.accent else palette.card)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text, color = if (selected) palette.onAccent else palette.text,
            fontSize = 15.sp, fontWeight = FontWeight.SemiBold
        )
    }
}

/** Nagy kártya ikonnal: a hozzáadásnál és a beállításoknál. */
@Composable
fun OptionCard(icon: ImageVector, tile: Tile, title: String, text: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(palette.card)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(tile.background),
            contentAlignment = Alignment.Center
        ) { Icon(icon, null, Modifier.size(28.dp), tint = tile.content) }
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.text, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(text, color = palette.muted, fontSize = 15.sp, lineHeight = 20.sp)
        }
    }
}

@Composable
fun EmptyText(text: String) {
    Text(
        text, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
        color = palette.muted, fontSize = 16.sp, lineHeight = 23.sp
    )
}

private object Covers {
    private val none = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    fun cached(key: String): Bitmap? = cache.get(key)?.takeIf { it !== none }

    /** A zenefájlba ágyazott borító, kicsinyítve. */
    fun load(context: Context, uri: String, pixels: Int): Bitmap? {
        val key = "$pixels|$uri"
        cache.get(key)?.let { return if (it === none) null else it }
        val retriever = MediaMetadataRetriever()
        val bitmap = try {
            retriever.setDataSource(context, Uri.parse(uri))
            retriever.embeddedPicture?.let { bytes ->
                val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
                var sample = 1
                while (minOf(size.outWidth, size.outHeight) / (sample * 2) >= pixels) sample *= 2
                BitmapFactory.decodeByteArray(
                    bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
                )
            }
        } catch (e: Exception) {
            null
        } finally {
            retriever.release()
        }
        cache.put(key, bitmap ?: none)
        return bitmap
    }
}

@SuppressLint("ProduceStateDoesNotAssignValue") // Téves jelzés: a value értéket kap
@Composable
fun Cover(track: Track?, size: Dp, corner: Dp, pixels: Int = 160, icon: ImageVector = Icons.Rounded.MusicNote) {
    val context = LocalContext.current
    val uri = track?.uri
    val bitmap by produceState(uri?.let { Covers.cached("$pixels|$it") }, uri, pixels) {
        val loaded = uri?.let { withContext(Dispatchers.IO) { Covers.load(context, it, pixels) } }
        value = loaded
    }
    val tile = palette.tiles[((track?.id ?: 1L) % 4).toInt()]
    Box(
        Modifier.size(size).clip(RoundedCornerShape(corner)).background(tile.background),
        contentAlignment = Alignment.Center
    ) {
        val image = bitmap
        if (image != null) {
            Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Icon(icon, null, Modifier.size(size / 2), tint = tile.content)
        }
    }
}
