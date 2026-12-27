package hu.csalad.zenetar.data

import hu.csalad.zenetar.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Rádióadók a közösségi, ingyenes Radio Browser adatbázisból. Kulcs nem kell hozzá. */
object Radio {
    private val servers = listOf(
        "de1.api.radio-browser.info", "fi1.api.radio-browser.info", "all.api.radio-browser.info"
    )

    /** Üres keresésnél a legnépszerűbb magyar adók, különben névre keres, minden országban. */
    suspend fun search(query: String): List<Station> = withContext(Dispatchers.IO) {
        val filter = if (query.isBlank()) "countrycode=HU"
        else "name=" + URLEncoder.encode(query.trim(), "UTF-8")
        val path = "/json/stations/search?$filter&hidebroken=true&order=clickcount&reverse=true&limit=80"
        var error: Exception? = null
        for (server in servers) {
            try {
                return@withContext parse(get("https://$server$path"))
            } catch (e: Exception) {
                error = e
            }
        }
        throw IOException("A rádiólista most nem érhető el.", error)
    }

    fun parse(text: String): List<Station> {
        val array = JSONArray(text)
        return List(array.length()) { array.getJSONObject(it) }.mapNotNull { o ->
            val url = o.optString("url_resolved").ifBlank { o.optString("url") }
            val name = o.optString("name").trim()
            if (url.isBlank() || name.isEmpty()) return@mapNotNull null
            Station(
                id = o.getString("stationuuid"),
                name = name,
                url = url,
                tags = o.optString("tags").split(',').map { it.trim() }
                    .filter { it.isNotEmpty() }.take(3).joinToString(", "),
                hls = o.optInt("hls") == 1
            )
        }.distinctBy { it.name.searchable() }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.connectTimeout = 8_000
        connection.readTimeout = 12_000
        connection.setRequestProperty("User-Agent", "Zenetar/${BuildConfig.VERSION_NAME}")
        try {
            if (connection.responseCode != 200) throw IOException("HTTP ${connection.responseCode}")
            return connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
