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

/** Csempe vagy chip a kezdőképernyőn: beépített csoport, a kedvencek vagy egy saját lista. */
data class HomeTile(val key: String, val wide: Boolean = false) {
    companion object {
        const val FRESH = "FRESH"
        const val HU_RETRO = "HU_RETRO"
        const val INT_RETRO = "INT_RETRO"
        const val FAVORITES = "FAVORITES"
        val builtIn = listOf(FRESH, HU_RETRO, INT_RETRO, FAVORITES)

        fun of(playlist: Playlist) = "lista:${playlist.id}"
        fun playlistId(key: String): Long? = key.substringAfter("lista:", "").toLongOrNull()
        fun group(key: String): Group = Group.entries.firstOrNull { it.name == key } ?: Group.NONE
    }
}

/** Elmentett YouTube-videó. A savedAt óta eltelt idő alapján frissül a címe. */
data class SavedVideo(val video: Video, val savedAt: Long)

data class LibraryData(
    val tracks: List<Track> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val stations: List<Station> = emptyList(),
    val tiles: List<HomeTile> = HomeTile.builtIn.map { HomeTile(it) },
    val videos: List<SavedVideo> = emptyList(),
    /** A kedvencek kézzel beállított sorrendje */
    val favoriteOrder: List<Long> = emptyList()
) {
    private val byId by lazy { tracks.associateBy { it.id } }

    fun track(id: Long): Track? = byId[id]
    fun tracksOf(playlist: Playlist): List<Track> = playlist.trackIds.mapNotNull(byId::get)

    fun favorites(): List<Track> {
        val place = favoriteOrder.withIndex().associate { it.value to it.index }
        return tracks.filter { it.favorite }.sortedBy { place[it.id] ?: Int.MAX_VALUE }
    }

    /** A törölt listák csempéi nélkül. */
    fun visibleTiles(): List<HomeTile> = tiles.filter { tile ->
        val id = HomeTile.playlistId(tile.key)
        id == null || playlists.any { it.id == id }
    }

    fun missingTiles(): List<String> =
        (HomeTile.builtIn + playlists.map { HomeTile.of(it) }) - tiles.map { it.key }.toSet()

    fun tileTitle(key: String): String = when (key) {
        HomeTile.FAVORITES -> "Kedvencek"
        else -> HomeTile.playlistId(key)?.let { id -> playlists.firstOrNull { it.id == id }?.name.orEmpty() }
            ?: HomeTile.group(key).title
    }

    fun tileTracks(key: String, currentYear: Int): List<Track> {
        if (key == HomeTile.FAVORITES) return favorites()
        val id = HomeTile.playlistId(key)
        if (id != null) return playlists.firstOrNull { it.id == id }?.let(::tracksOf).orEmpty()
        val group = HomeTile.group(key)
        return tracks.filter { it.group(currentYear) == group }.sortedBy { it.title.searchable() }
    }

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
        .put("tiles", JSONArray(tiles.map { JSONObject().put("key", it.key).put("wide", it.wide) }))
        .put("videos", JSONArray(videos.map {
            JSONObject().put("id", it.video.id).put("title", it.video.title)
                .put("channel", it.video.channel).put("saved", it.savedAt)
        }))
        .put("favoriteOrder", JSONArray(favoriteOrder))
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
                },
                // A korábbi verziók mentésében még nincsenek csempék
                tiles = if (root.has("tiles")) {
                    root.objects("tiles").map { HomeTile(it.getString("key"), it.optBoolean("wide")) }
                } else {
                    HomeTile.builtIn.map { HomeTile(it) }
                },
                videos = root.objects("videos").map { o ->
                    SavedVideo(
                        Video(o.getString("id"), o.optString("title"), o.optString("channel")), o.optLong("saved")
                    )
                },
                favoriteOrder = root.optJSONArray("favoriteOrder")
                    ?.let { a -> List(a.length()) { a.getLong(it) } }.orEmpty()
            )
        }

        private fun JSONObject.objects(name: String): List<JSONObject> {
            val array = optJSONArray(name) ?: return emptyList()
            return List(array.length()) { array.getJSONObject(it) }
        }
    }
}
