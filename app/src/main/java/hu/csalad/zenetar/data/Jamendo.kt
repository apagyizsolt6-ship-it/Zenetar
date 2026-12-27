package hu.csalad.zenetar.data

import android.content.Context
import hu.csalad.zenetar.BuildConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class FreeTrack(
    val id: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val streamUrl: String,
    val downloadUrl: String,
    val pageUrl: String
) {
    val fileName get() = safeFileName("${artist.replace('/', ' ')} - ${title.replace('/', ' ')}.mp3")
}

enum class DownloadState { RUNNING, DONE, FAILED }

/** Szabadon letölthető dalok a Jamendóról. Csak azt mutatja, amelyiknél az előadó engedi a letöltést. */
class Jamendo(private val context: Context, private val importer: Importer, private val scope: CoroutineScope) {
    private val mutableDownloads = MutableStateFlow<Map<String, DownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, DownloadState>> = mutableDownloads.asStateFlow()
    private val slots = Semaphore(2)
    private val seen = java.util.concurrent.ConcurrentHashMap<String, FreeTrack>()

    /** Egy korábban már listázott dal, a belehallgatás képernyőjéhez. */
    fun known(id: String): FreeTrack? = seen[id]

    /** A keresőszó elsőbbséget élvez; nélküle a műfaj legnépszerűbb dalai jönnek. */
    suspend fun search(query: String, tag: String?): List<FreeTrack> = withContext(Dispatchers.IO) {
        val filter = when {
            query.isNotBlank() -> "&search=" + URLEncoder.encode(query.trim(), "UTF-8")
            tag != null -> "&order=popularity_month&tags=" + URLEncoder.encode(tag, "UTF-8")
            else -> "&order=popularity_month"
        }
        val connection = open(
            "https://api.jamendo.com/v3.0/tracks/?client_id=${BuildConfig.JAMENDO_CLIENT_ID}" +
                "&format=json&limit=60&audioformat=mp32&audiodlformat=mp32$filter"
        )
        try {
            parse(connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() })
                .onEach { seen[it.id] = it }
        } finally {
            connection.disconnect()
        }
    }

    fun download(track: FreeTrack) {
        if (mutableDownloads.value[track.id] in setOf(DownloadState.RUNNING, DownloadState.DONE)) return
        mutableDownloads.update { it + (track.id to DownloadState.RUNNING) }
        scope.launch(Dispatchers.IO) {
            val result = slots.withPermit { runCatching { fetch(track) } }
            mutableDownloads.update {
                it + (track.id to if (result.isSuccess) DownloadState.DONE else DownloadState.FAILED)
            }
        }
    }

    private fun fetch(track: FreeTrack) {
        // Előbb átmeneti fájlba, hogy megszakadt letöltés ne kerüljön a zenetárba
        val temporary = File.createTempFile("jamendo", ".mp3", context.cacheDir)
        try {
            val connection = open(track.downloadUrl)
            try {
                val expected = connection.contentLengthLong
                connection.inputStream.use { input -> temporary.outputStream().use { input.copyTo(it) } }
                if (temporary.length() == 0L || (expected > 0 && temporary.length() != expected)) {
                    throw IOException("Megszakadt a letöltés.")
                }
            } finally {
                connection.disconnect()
            }
            importer.store(track.fileName, temporary.length()) { temporary.inputStream() }
        } finally {
            temporary.delete()
        }
    }

    private fun open(url: String): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        val code = connection.responseCode
        if (code != 200) {
            connection.disconnect()
            throw IOException("A Jamendo most nem érhető el ($code).")
        }
        return connection
    }

    companion object {
        val available get() = BuildConfig.JAMENDO_CLIENT_ID.isNotEmpty()

        fun parse(text: String): List<FreeTrack> {
            val root = JSONObject(text)
            val headers = root.optJSONObject("headers")
            if (headers != null && headers.optInt("code") != 0) {
                throw IOException("A Jamendo hibát jelzett: ${headers.optString("error_message")}")
            }
            val items = root.optJSONArray("results") ?: return emptyList()
            return List(items.length()) { items.getJSONObject(it) }
                .filter { it.optBoolean("audiodownload_allowed") }
                .filter { it.optString("audiodownload").startsWith("https://") }
                .map {
                    FreeTrack(
                        id = it.getString("id"),
                        title = it.optString("name").unescaped(),
                        artist = it.optString("artist_name").unescaped(),
                        durationMs = it.optLong("duration") * 1000,
                        streamUrl = it.optString("audio"),
                        downloadUrl = it.optString("audiodownload"),
                        pageUrl = it.optString("shareurl")
                    )
                }
        }
    }
}
