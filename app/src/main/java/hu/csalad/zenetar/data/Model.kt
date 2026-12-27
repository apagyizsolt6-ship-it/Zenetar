package hu.csalad.zenetar.data

import org.json.JSONArray
import org.json.JSONObject

/** A kezdőképernyő csempéi. A NONE kézzel választva azt jelenti: egyikbe se kerüljön. */
enum class Group(val title: String) {
    FRESH("Friss"),
    HU_RETRO("Magyar retró"),
    INT_RETRO("Külföldi retró"),
    NONE("Egyik sem")
}

data class Track(
    val id: Long,
    val uri: String,
    /** Fájlnév és méret: ebből látszik, ha ugyanaz a fájl már benne van. */
    val fileKey: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val year: Int? = null,
    val durationMs: Long = 0,
    val addedAt: Long = 0,
    val favorite: Boolean = false,
    /** Kézzel választott csoport; null esetén az évből és a nyelvből számolja. */
    val manualGroup: Group? = null
)

data class Playlist(val id: Long, val name: String, val trackIds: List<Long>)

data class Station(
    val id: String,
    val name: String,
    val url: String,
    val tags: String = "",
    val hls: Boolean = false
)

data class LibraryData(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val stations: List<Station> = emptyList()
) {
    private val byId by lazy { tracks.associateBy { it.id } }

    fun track(id: Long): Track? = byId[id]
    fun tracksOf(playlist: Playlist): List<Track> = playlist.trackIds.mapNotNull(byId::get)

    /** Hozzáadja az új zenéket; ami fájlnév és méret szerint már megvan, azt kihagyja. */
    fun withNew(incoming: List<Track>): LibraryData {
        val keys = tracks.mapTo(HashSet()) { it.fileKey }
        var nextId = (tracks.maxOfOrNull { it.id } ?: 0L) + 1
        val fresh = incoming.filter { keys.add(it.fileKey) }.map { it.copy(id = nextId++) }
        return if (fresh.isEmpty()) this else copy(tracks = tracks + fresh)
    }

    fun withoutTrack(id: Long) = copy(
        tracks = tracks.filterNot { it.id == id },
        playlists = playlists.map { it.copy(trackIds = it.trackIds - id) }
    )

    fun withTrack(id: Long, change: (Track) -> Track) =
        copy(tracks = tracks.map { if (it.id == id) change(it) else it })

    fun toJson(): String = JSONObject()
        .put("tracks", JSONArray(tracks.map { t ->
            JSONObject()
                .put("id", t.id).put("uri", t.uri).put("key", t.fileKey)
                .put("title", t.title).put("artist", t.artist).put("album", t.album)
                .put("year", t.year ?: 0).put("duration", t.durationMs)
                .put("added", t.addedAt).put("fav", t.favorite)
                .put("group", t.manualGroup?.name.orEmpty())
        }))
        .put("playlists", JSONArray(playlists.map { p ->
            JSONObject().put("id", p.id).put("name", p.name).put("tracks", JSONArray(p.trackIds))
        }))
        .put("stations", JSONArray(stations.map { s ->
            JSONObject().put("id", s.id).put("name", s.name).put("url", s.url)
                .put("tags", s.tags).put("hls", s.hls)
        }))
        .toString()

    companion object {
        fun fromJson(text: String): LibraryData {
            val root = JSONObject(text)
            return LibraryData(
                tracks = root.objects("tracks").map { o ->
                    Track(
                        id = o.getLong("id"),
                        uri = o.getString("uri"),
                        fileKey = o.getString("key"),
                        title = o.getString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        year = o.optInt("year").takeIf { it > 0 },
                        durationMs = o.optLong("duration"),
                        addedAt = o.optLong("added"),
                        favorite = o.optBoolean("fav"),
                        manualGroup = Group.entries.firstOrNull { it.name == o.optString("group") }
                    )
                },
                playlists = root.objects("playlists").map { o ->
                    val ids = o.getJSONArray("tracks")
                    Playlist(o.getLong("id"), o.getString("name"), List(ids.length()) { ids.getLong(it) })
                },
                stations = root.objects("stations").map { o ->
                    Station(
                        o.getString("id"), o.getString("name"), o.getString("url"),
                        o.optString("tags"), o.optBoolean("hls")
                    )
                }
            )
        }

        private fun JSONObject.objects(name: String): List<JSONObject> {
            val array = optJSONArray(name) ?: return emptyList()
            return List(array.length()) { array.getJSONObject(it) }
        }
    }
}
