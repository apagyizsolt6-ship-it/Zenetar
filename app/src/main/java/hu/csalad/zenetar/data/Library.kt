package hu.csalad.zenetar.data

import android.content.Context
import android.util.AtomicFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

/** A zenetár adatai egyetlen fájlban. A zenefájlok a telefon tárhelyén maradnak. */
class Library(context: Context, private val scope: CoroutineScope) {
    private val file = File(context.filesDir, "zenetar.json")
    private val atomic = AtomicFile(file)
    private val writeLock = Mutex()
    private val mutableData = MutableStateFlow(load())
    val data: StateFlow<LibraryData> = mutableData.asStateFlow()

    private fun load(): LibraryData {
        if (!file.exists()) return LibraryData()
        return try {
            LibraryData.fromJson(atomic.readFully().toString(Charsets.UTF_8))
        } catch (e: Exception) {
            // A sérült fájl megmarad, hogy ne vesszen el nyom nélkül
            file.copyTo(File(file.path + ".hibas"), overwrite = true)
            LibraryData()
        }
    }

    fun update(change: (LibraryData) -> LibraryData) {
        mutableData.update(change)
        scope.launch(Dispatchers.IO) {
            writeLock.withLock {
                val stream = atomic.startWrite()
                try {
                    stream.write(mutableData.value.toJson().toByteArray(Charsets.UTF_8))
                    atomic.finishWrite(stream)
                } catch (e: Exception) {
                    atomic.failWrite(stream)
                }
            }
        }
    }

    /** Visszaadja, hány új zene került be. */
    fun add(tracks: List<Track>): Int {
        val before = mutableData.value.tracks.size
        update { it.withNew(tracks) }
        return mutableData.value.tracks.size - before
    }

    fun toggleFavorite(id: Long) = update { d -> d.withTrack(id) { it.copy(favorite = !it.favorite) } }

    fun createPlaylist(name: String, trackIds: List<Long> = emptyList()) = update { d ->
        val id = (d.playlists.maxOfOrNull { it.id } ?: 0L) + 1
        d.copy(playlists = d.playlists + Playlist(id, name, trackIds))
    }

    fun changePlaylist(id: Long, change: (Playlist) -> Playlist) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) change(it) else it })
    }

    fun deletePlaylist(id: Long) = update { d ->
        d.copy(playlists = d.playlists.filterNot { it.id == id })
    }

    fun toggleStation(station: Station) = update { d ->
        val rest = d.stations.filterNot { it.id == station.id }
        d.copy(stations = if (rest.size == d.stations.size) rest + station else rest)
    }
}
