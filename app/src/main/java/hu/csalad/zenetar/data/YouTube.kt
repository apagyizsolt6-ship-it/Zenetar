package hu.csalad.zenetar.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import hu.csalad.zenetar.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest

data class Video(val id: String, val title: String, val channel: String)

/**
 * Hivatalos YouTube-keresés. Naponta 100 ingyenes keresés jut az egész családnak, ezért csak a
 * Keresés gombra indul, és az ugyanarra vonatkozó találatokat az app bezárásáig megjegyzi.
 */
class YouTube(private val context: Context) {
    private val cache = HashMap<String, List<Video>>()

    suspend fun search(query: String): List<Video> = withContext(Dispatchers.IO) {
        val key = query.searchable().trim()
        synchronized(cache) { cache[key] }?.let { return@withContext it }
        val videos = parse(
            get(
                "search?part=snippet&type=video&videoEmbeddable=true&videoCategoryId=10&regionCode=HU" +
                    "&maxResults=25&q=" + URLEncoder.encode(query.trim(), "UTF-8")
            )
        )
        synchronized(cache) { cache[key] = videos }
        videos
    }

    /**
     * A YouTube szabályai szerint a mentett adatokat 30 naponta frissíteni kell. Ez nem a napi 100
     * keresésből megy. A közben törölt videók kikerülnek a kedvencekből.
     */
    suspend fun refresh(saved: List<SavedVideo>): List<SavedVideo> = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val old = saved.filter { now - it.savedAt > REFRESH_AFTER }.take(50)
        if (old.isEmpty()) return@withContext saved
        val fresh = parse(get("videos?part=snippet&maxResults=50&id=" + old.joinToString(",") { it.video.id }))
            .associateBy { it.id }
        val oldIds = old.mapTo(HashSet()) { it.video.id }
        saved.mapNotNull { item ->
            if (item.video.id !in oldIds) item else fresh[item.video.id]?.let { SavedVideo(it, now) }
        }
    }

    private fun get(path: String): String {
        val connection = URL("https://www.googleapis.com/youtube/v3/$path").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 15_000
        // Fejlécben, hogy a kulcs ne kerüljön a címbe; a másik kettő az appra korlátozott kulcshoz kell
        connection.setRequestProperty("X-Goog-Api-Key", BuildConfig.YOUTUBE_API_KEY)
        connection.setRequestProperty("X-Android-Package", context.packageName)
        connection.setRequestProperty("X-Android-Cert", signature())
        try {
            if (connection.responseCode != 200) {
                val body = connection.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                throw IOException(explain(connection.responseCode, body))
            }
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    @Suppress("DEPRECATION")
    private fun signature(): String {
        val manager = context.packageManager
        val certificate = if (Build.VERSION.SDK_INT >= 28) {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                .signingInfo?.apkContentsSigners?.firstOrNull()
        } else {
            manager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES).signatures?.firstOrNull()
        } ?: return ""
        return MessageDigest.getInstance("SHA-1").digest(certificate.toByteArray())
            .joinToString("") { "%02X".format(it) }
    }

    companion object {
        val available get() = BuildConfig.YOUTUBE_API_KEY.isNotEmpty()
        private const val REFRESH_AFTER = 25L * 24 * 60 * 60 * 1000
        private val idPattern = Regex("[A-Za-z0-9_-]{6,20}")

        fun parse(text: String): List<Video> {
            val items = JSONObject(text).optJSONArray("items") ?: return emptyList()
            return List(items.length()) { items.getJSONObject(it) }.mapNotNull { item ->
                // Keresésnél az azonosító egy objektumban van, egyes videóknál magában
                val id = item.optJSONObject("id")?.optString("videoId") ?: item.optString("id")
                val snippet = item.optJSONObject("snippet") ?: return@mapNotNull null
                if (!idPattern.matches(id)) null
                else Video(id, snippet.optString("title").unescaped(), snippet.optString("channelTitle").unescaped())
            }
        }

        fun explain(code: Int, body: String): String = when {
            body.contains("quota", ignoreCase = true) ->
                "Mára elfogyott a napi 100 ingyenes keresés. Holnap délelőtt újra működik."
            code == 400 || code == 403 -> "A YouTube nem fogadta el az app kulcsát."
            else -> "A YouTube-keresés most nem érhető el ($code)."
        }
    }
}
