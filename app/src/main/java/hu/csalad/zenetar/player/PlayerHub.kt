package hu.csalad.zenetar.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import hu.csalad.zenetar.data.FreeTrack
import hu.csalad.zenetar.data.Station
import hu.csalad.zenetar.data.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class PlayerUi(
    val trackId: Long? = null,
    val stationId: String? = null,
    /** Belehallgatás egy még le nem töltött ingyenes dalba. */
    val previewId: String? = null,
    val title: String = "",
    val subtitle: String = "",
    val playing: Boolean = false,
    val loading: Boolean = false,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeat: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null
) {
    val active get() = trackId != null || stationId != null || previewId != null
}

/** Hol hagyta abba: a sor, az éppen szóló zene és a helye. */
data class Session(
    val trackIds: List<Long>,
    val trackId: Long,
    val positionMs: Long,
    val label: String,
    val shuffle: Boolean
)

/** A képernyők ezen keresztül vezérlik a lejátszó szolgáltatást. */
class PlayerHub(private val context: Context, private val scope: CoroutineScope) {
    private var controller: MediaController? = null
    private var connecting = false
    private val waiting = ArrayList<(MediaController) -> Unit>()
    private val mutableUi = MutableStateFlow(PlayerUi())
    val ui: StateFlow<PlayerUi> = mutableUi.asStateFlow()

    private val prefs = context.getSharedPreferences("lejatszo", Context.MODE_PRIVATE)
    private val mutableSession = MutableStateFlow(loadSession())
    val session: StateFlow<Session?> = mutableSession.asStateFlow()
    private var savedState: Pair<Long?, Boolean>? = null

    private val mutableStarts = MutableStateFlow(0)
    /** Minden kézi indításnál nő: ebből tudja a képernyő, honnan indult a zene. */
    val starts: StateFlow<Int> = mutableStarts.asStateFlow()

    init {
        scope.launch {
            while (true) {
                delay(10_000)
                if (mutableUi.value.playing) savePosition()
            }
        }
    }

    private fun loadSession(): Session? {
        val ids = prefs.getString("sor", null)?.split(',')?.mapNotNull { it.toLongOrNull() }.orEmpty()
        val id = prefs.getLong("zene", -1)
        if (id !in ids) return null
        return Session(
            ids, id, prefs.getLong("hely", 0), prefs.getString("lista", null).orEmpty(), prefs.getBoolean("keveres", false)
        )
    }

    private fun savePosition() {
        val id = mutableUi.value.trackId ?: return
        val current = mutableSession.value?.takeIf { id in it.trackIds } ?: return
        val next = current.copy(trackId = id, positionMs = position(), shuffle = mutableUi.value.shuffle)
        mutableSession.value = next
        prefs.edit().putLong("zene", id).putLong("hely", next.positionMs).putBoolean("keveres", next.shuffle).apply()
    }

    private var sleepJob: Job? = null
    private val mutableSleepAt = MutableStateFlow<Long?>(null)
    /** Mikor álljon meg a zene, vagy null. */
    val sleepAt: StateFlow<Long?> = mutableSleepAt.asStateFlow()

    fun connect() = withPlayer { }

    private fun withPlayer(action: (MediaController) -> Unit) {
        controller?.takeIf { it.isConnected }?.let { return action(it) }
        waiting += action
        if (connecting) return
        connecting = true
        controller?.release()
        controller = null
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val ready = runCatching { future.get() }.getOrNull()
            val actions = waiting.toList()
            waiting.clear()
            if (ready == null) {
                mutableUi.value = mutableUi.value.copy(error = "A lejátszó nem indult el.")
            } else {
                controller = ready
                ready.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) = refresh(player)
                })
                refresh(ready)
                actions.forEach { it(ready) }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun refresh(player: Player) {
        val id = player.currentMediaItem?.mediaId.orEmpty()
        val item = player.currentMediaItem?.mediaMetadata
        val live = player.mediaMetadata
        val station = id.takeIf { it.startsWith(STATION) }?.removePrefix(STATION)
        val stationName = item?.station?.toString().orEmpty()
        val liveTitle = live.title?.toString()?.trim().orEmpty()
        mutableUi.value = PlayerUi(
            trackId = id.takeIf { it.startsWith(TRACK) }?.removePrefix(TRACK)?.toLongOrNull(),
            stationId = station,
            previewId = id.takeIf { it.startsWith(PREVIEW) }?.removePrefix(PREVIEW),
            title = if (station != null) liveTitle.ifEmpty { stationName } else item?.title?.toString().orEmpty(),
            subtitle = if (station != null) "$stationName, élő adás" else item?.artist?.toString().orEmpty(),
            playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED &&
                player.playbackState != Player.STATE_IDLE,
            loading = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
            durationMs = player.duration.takeIf { it != C.TIME_UNSET && station == null } ?: 0,
            shuffle = player.shuffleModeEnabled,
            repeat = player.repeatMode,
            error = player.playerError?.let { describe(it, station != null) }
        )
        val state = mutableUi.value.trackId to mutableUi.value.playing
        if (state != savedState) {
            savedState = state
            savePosition()
        }
    }

    private fun describe(error: PlaybackException, radio: Boolean): String = when {
        radio -> "Ez az adó most nem érhető el."
        error.errorCode == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            error.errorCode == PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
            "Ez a zene már nincs a telefonon."
        else -> "Ezt a zenét nem sikerült lejátszani."
    }

    fun play(tracks: List<Track>, index: Int = 0, shuffle: Boolean = false, label: String = "") {
        if (tracks.isEmpty()) return
        begin(tracks, if (shuffle) tracks.indices.random() else index, 0, shuffle, label)
    }

    /** Onnan folytatja, ahol legutóbb abbamaradt. A közben kivett zenéket kihagyja. */
    fun resume(session: Session, tracks: List<Track>) {
        val index = tracks.indexOfFirst { it.id == session.trackId }
        if (index < 0) return
        // Ha a végéig szólt, elölről induljon
        val length = tracks[index].durationMs
        val position = if (length > 0 && session.positionMs > length - 3_000) 0 else session.positionMs
        begin(tracks, index, position, session.shuffle, session.label)
    }

    private fun begin(tracks: List<Track>, start: Int, positionMs: Long, shuffle: Boolean, label: String) {
        mutableStarts.value++
        val session = Session(tracks.map { it.id }, tracks[start].id, positionMs, label, shuffle)
        mutableSession.value = session
        prefs.edit()
            .putString("sor", session.trackIds.joinToString(",")).putString("lista", label)
            .putLong("zene", session.trackId).putLong("hely", positionMs).putBoolean("keveres", shuffle)
            .apply()
        withPlayer { c ->
            c.shuffleModeEnabled = shuffle
            c.setMediaItems(tracks.map(::item), start, positionMs)
            c.prepare()
            c.play()
        }
    }

    fun playNext(track: Track) = withPlayer { c ->
        if (mutableUi.value.trackId == null) {
            c.setMediaItem(item(track))
            c.prepare()
            c.play()
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, item(track))
        }
    }

    fun play(station: Station) = withPlayer { c ->
        mutableStarts.value++
        c.shuffleModeEnabled = false
        c.setMediaItem(
            MediaItem.Builder()
                .setMediaId(STATION + station.id)
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(station.url)).build()
                )
                .setMimeType(if (station.hls) MimeTypes.APPLICATION_M3U8 else null)
                .setMediaMetadata(
                    // A címet üresen hagyjuk: azt az adó küldi az éppen szóló számmal
                    MediaMetadata.Builder().setStation(station.name).setArtist(station.name).build()
                )
                .build()
        )
        c.prepare()
        c.play()
    }

    fun preview(track: FreeTrack) = withPlayer { c ->
        mutableStarts.value++
        c.shuffleModeEnabled = false
        c.setMediaItem(
            MediaItem.Builder()
                .setMediaId(PREVIEW + track.id)
                .setRequestMetadata(
                    MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(track.streamUrl)).build()
                )
                .setMediaMetadata(MediaMetadata.Builder().setTitle(track.title).setArtist(track.artist).build())
                .build()
        )
        c.prepare()
        c.play()
    }

    fun pause() = withPlayer { it.pause() }

    private fun item(track: Track) = MediaItem.Builder()
        .setMediaId(TRACK + track.id)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(track.uri)).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist.ifEmpty { "Ismeretlen előadó" })
                .setAlbumTitle(track.album.ifEmpty { null })
                .build()
        )
        .build()

    fun toggle() = withPlayer { c ->
        when {
            mutableUi.value.playing -> c.pause()
            else -> {
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition()
                // Megállított rádiónál az élő adás folytatódjon, ne a régi hang
                if (mutableUi.value.stationId != null) c.seekToDefaultPosition()
                c.play()
            }
        }
    }

    fun next() = withPlayer { it.seekToNextMediaItem() }
    fun previous() = withPlayer { it.seekToPrevious() }
    fun seekTo(ms: Long) = withPlayer { it.seekTo(ms) }
    fun toggleShuffle() = withPlayer { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withPlayer {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun position(): Long = controller?.currentPosition ?: 0

    /** null vagy 0 kikapcsolja. */
    fun sleepIn(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            mutableSleepAt.value = null
            return
        }
        val end = System.currentTimeMillis() + minutes * 60_000L
        mutableSleepAt.value = end
        sleepJob = scope.launch {
            // Rövid lépésekben, mert alvó telefonon a hosszú várakozás késhet
            while (System.currentTimeMillis() < end) {
                delay((end - System.currentTimeMillis()).coerceIn(1, 15_000))
            }
            controller?.pause()
            mutableSleepAt.value = null
        }
    }

    private companion object {
        const val TRACK = "zene:"
        const val STATION = "radio:"
        const val PREVIEW = "minta:"
    }
}
