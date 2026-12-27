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

    fun toggleFavorite(id: Long) = update { d ->
        d.withTrack(id) { it.copy(favorite = !it.favorite) }.copy(favoriteOrder = d.favoriteOrder - id + id)
    }

    fun setFavoriteOrder(ids: List<Long>) = update { it.copy(favoriteOrder = ids) }

    fun setTiles(tiles: List<HomeTile>) = update { it.copy(tiles = tiles) }
    fun addTile(key: String) = update { d ->
        if (d.tiles.any { it.key == key }) d else d.copy(tiles = d.tiles + HomeTile(key))
    }
    fun removeTile(key: String) = update { d -> d.copy(tiles = d.tiles.filterNot { it.key == key }) }
    fun changeTile(key: String, change: (HomeTile) -> HomeTile) = update { d ->
        d.copy(tiles = d.tiles.map { if (it.key == key) change(it) else it })
    }

    fun toggleVideo(video: Video) = update { d ->
        val rest = d.videos.filterNot { it.video.id == video.id }
        d.copy(
            videos = if (rest.size == d.videos.size) rest + SavedVideo(video, System.currentTimeMillis()) else rest
        )
    }
    fun setVideos(videos: List<SavedVideo>) = update { it.copy(videos = videos) }

    fun createPlaylist(name: String, trackIds: List<Long> = emptyList()) = update { d ->
        val id = (d.playlists.maxOfOrNull { it.id } ?: 0L) + 1
        d.copy(playlists = d.playlists + Playlist(id, name, trackIds))
    }

    fun changePlaylist(id: Long, change: (Playlist) -> Playlist) = update { d ->
        d.copy(playlists = d.playlists.map { if (it.id == id) change(it) else it })
    }

    fun deletePlaylist(id: Long) = update { d ->
        d.copy(
            playlists = d.playlists.filterNot { it.id == id },
            tiles = d.tiles.filterNot { HomeTile.playlistId(it.key) == id }
        )
    }

    fun toggleStation(station: Station) = update { d ->
        val rest = d.stations.filterNot { it.id == station.id }
        d.copy(stations = if (rest.size == d.stations.size) rest + station else rest)
    }
}
