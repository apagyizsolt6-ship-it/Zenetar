package hu.csalad.zenetar.data

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File
import java.io.IOException
import java.io.InputStream

sealed interface ImportState {
    data object Idle : ImportState
    data class Running(val text: String, val done: Int = 0, val total: Int = 0) : ImportState
    data class Done(val added: Int, val known: Int, val failed: Int) : ImportState
    data class Failed(val message: String) : ImportState
}

/** Zenék felvétele a telefonról, mappából vagy a wifis feltöltésből. */
class Importer(
    private val context: Context,
    private val library: Library,
    private val scope: CoroutineScope
) {
    private val resolver = context.contentResolver
    private val mutableState = MutableStateFlow<ImportState>(ImportState.Idle)
    val state: StateFlow<ImportState> = mutableState.asStateFlow()
    private var job: Job? = null

    fun dismiss() {
        job?.cancel()
        mutableState.value = ImportState.Idle
    }

    private fun start(text: String, block: suspend CoroutineScope.() -> ImportState) {
        if (job?.isActive == true) return
        mutableState.value = ImportState.Running(text)
        job = scope.launch(Dispatchers.IO) {
            val result = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ImportState.Failed(e.message ?: "Ismeretlen hiba.")
            }
            ensureActive()
            mutableState.value = result
        }
    }

    /** A telefonon lévő zenéket a helyükön hagyja, csak felveszi a listába. */
    fun scanPhone() = start("Zenék keresése…") {
        val found = ArrayList<Track>()
        val now = System.currentTimeMillis()
        resolver.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
            arrayOf(
                MediaStore.Audio.Media._ID, MediaStore.Audio.Media.DISPLAY_NAME,
                MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.YEAR, MediaStore.Audio.Media.DURATION
            ),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, null
        )?.use { c ->
            while (c.moveToNext()) {
                ensureActive()
                val fileName = c.getString(1) ?: continue
                val (fileArtist, fileTitle) = namesFromFile(fileName)
                val storedTitle = c.getString(3).realName()
                val storedArtist = c.getString(4).realName()
                // Címke nélküli fájlnál a rendszer a fájlnevet adja címnek
                val noTag = storedTitle.isEmpty() ||
                    (storedArtist.isEmpty() && storedTitle == fileName.substringBeforeLast('.'))
                found += Track(
                    id = 0,
                    uri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, c.getLong(0)
                    ).toString(),
                    fileKey = "$fileName|${c.getLong(2)}",
                    title = if (noTag) fileTitle else storedTitle,
                    artist = storedArtist.ifEmpty { fileArtist },
                    album = c.getString(5).realName(),
                    year = parseYear(c.getString(6)),
                    durationMs = c.getLong(7),
                    addedAt = now
                )
            }
        } ?: throw IOException("A telefon zenéi most nem olvashatók.")
        val added = library.add(found)
        ImportState.Done(added, found.size - added, 0)
    }

    fun importFolder(tree: Uri) = start("Mappa átnézése…") {
        val root = DocumentFile.fromTreeUri(context, tree) ?: throw IOException("A mappa nem nyitható meg.")
        val files = ArrayList<Source>()
        val folders = ArrayDeque(listOf(root))
        while (folders.isNotEmpty()) {
            for (item in folders.removeFirst().listFiles()) {
                ensureActive()
                val name = item.name ?: continue
                if (item.isDirectory) folders.add(item)
                else if (audioType(name) != null) files += Source(item.uri, name, item.length())
            }
        }
        copyAll(files)
    }

    fun importFiles(uris: List<Uri>) = start("Zenék másolása…") {
        copyAll(uris.map { uri ->
            var name = "zene.mp3"
            var size = 0L
            resolver.query(
                uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null
            )?.use { if (it.moveToFirst()) { name = it.getString(0) ?: name; size = it.getLong(1) } }
            Source(uri, name, size)
        })
    }

    private class Source(val uri: Uri, val name: String, val size: Long)

    private fun CoroutineScope.copyAll(files: List<Source>): ImportState {
        var added = 0
        var known = 0
        var failed = 0
        files.forEachIndexed { index, file ->
            ensureActive()
            mutableState.value = ImportState.Running(file.name, index, files.size)
            try {
                val isNew = store(file.name, file.size) {
                    resolver.openInputStream(file.uri) ?: throw IOException("Nem olvasható.")
                }
                if (isNew) added++ else known++
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failed++
            }
        }
        return ImportState.Done(added, known, failed)
    }

    /**
     * Bemásolja a fájlt a telefon Music/Zenetár mappájába, és felveszi a zenetárba.
     * Hamis, ha már megvolt.
     */
    fun store(rawName: String, size: Long, open: () -> InputStream): Boolean {
        val name = safeFileName(rawName)
        val type = audioType(name) ?: throw IOException("Nem zenefájl: $name")
        if (library.data.value.tracks.any { it.fileKey == "$name|$size" }) return false

        val uri = if (Build.VERSION.SDK_INT >= 29) saveShared(name, type, open) else savePrivate(name, open)
        return library.add(listOf(describe(uri, name, size))) > 0
    }

    private fun saveShared(name: String, type: String, open: () -> InputStream): Uri {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, name)
            put(MediaStore.Audio.Media.MIME_TYPE, type)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MUSIC}/Zenetár")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val target = resolver.insert(collection, values) ?: throw IOException("Nem menthető a zene.")
        try {
            (resolver.openOutputStream(target) ?: throw IOException("Nem menthető a zene.")).use { output ->
                open().use { it.copyTo(output, 64 * 1024) }
            }
            resolver.update(
                target, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null
            )
        } catch (e: Exception) {
            resolver.delete(target, null, null)
            throw e
        }
        return ContentUris.withAppendedId(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, ContentUris.parseId(target)
        )
    }

    private fun savePrivate(name: String, open: () -> InputStream): Uri {
        val folder = context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: context.filesDir
        var target = File(folder, name)
        var number = 2
        while (target.exists()) {
            target = File(folder, "${name.substringBeforeLast('.')} ($number).${name.substringAfterLast('.')}")
            number++
        }
        try {
            target.outputStream().use { output -> open().use { it.copyTo(output, 64 * 1024) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
        return Uri.fromFile(target)
    }

    private fun describe(uri: Uri, name: String, size: Long): Track {
        val (fileArtist, fileTitle) = namesFromFile(name)
        val retriever = MediaMetadataRetriever()
        fun read(key: Int): String? = runCatching { retriever.extractMetadata(key) }.getOrNull()
        try {
            runCatching { retriever.setDataSource(context, uri) }
            return Track(
                id = 0,
                uri = uri.toString(),
                fileKey = "$name|$size",
                title = read(MediaMetadataRetriever.METADATA_KEY_TITLE).realName().ifEmpty { fileTitle },
                artist = read(MediaMetadataRetriever.METADATA_KEY_ARTIST).realName().ifEmpty { fileArtist },
                album = read(MediaMetadataRetriever.METADATA_KEY_ALBUM).realName(),
                year = parseYear(read(MediaMetadataRetriever.METADATA_KEY_YEAR))
                    ?: parseYear(read(MediaMetadataRetriever.METADATA_KEY_DATE)),
                durationMs = read(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
                addedAt = System.currentTimeMillis()
            )
        } finally {
            retriever.release()
        }
    }
}
