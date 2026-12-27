package hu.csalad.zenetar

import android.app.Application
import android.content.Context
import hu.csalad.zenetar.data.Importer
import hu.csalad.zenetar.data.Jamendo
import hu.csalad.zenetar.data.Library
import hu.csalad.zenetar.data.WifiServer
import hu.csalad.zenetar.data.YouTube
import hu.csalad.zenetar.data.searchable
import hu.csalad.zenetar.player.PlayerHub
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val title: String) {
    SYSTEM("A telefon szerint"), LIGHT("Világos"), DARK("Sötét")
}

enum class HomeStyle(val title: String) {
    TILES("Csempék"), CHIPS("Chipek és zenelista")
}

class ZenetarApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var library: Library
        private set
    lateinit var importer: Importer
        private set
    lateinit var player: PlayerHub
        private set
    lateinit var wifi: WifiServer
        private set
    lateinit var jamendo: Jamendo
        private set
    lateinit var youTube: YouTube
        private set
    private val mutableSearches = MutableStateFlow<List<String>>(emptyList())
    /** A legutóbbi YouTube-keresések, a legfrissebb elöl. */
    val recentSearches: StateFlow<List<String>> = mutableSearches.asStateFlow()
    private lateinit var mutableTheme: MutableStateFlow<ThemeMode>
    lateinit var theme: StateFlow<ThemeMode>
        private set

    private val mutableHome = MutableStateFlow(HomeStyle.TILES)
    val homeStyle: StateFlow<HomeStyle> = mutableHome.asStateFlow()

    private val prefs get() = getSharedPreferences("beallitasok", Context.MODE_PRIVATE)

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        library = Library(this, scope)
        importer = Importer(this, library, scope)
        player = PlayerHub(this, scope)
        wifi = WifiServer(importer::store)
        jamendo = Jamendo(this, importer, scope)
        youTube = YouTube(this)
        mutableSearches.value = prefs.getString("keresesek", null)?.split('\n')?.filter { it.isNotBlank() }.orEmpty()
        val saved = prefs.getString("tema", null)
        mutableTheme = MutableStateFlow(ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM)
        theme = mutableTheme.asStateFlow()
        val home = prefs.getString("kezdokepernyo", null)
        mutableHome.value = HomeStyle.entries.firstOrNull { it.name == home } ?: HomeStyle.TILES
    }

    fun rememberSearch(text: String) {
        val clean = text.replace('\n', ' ').trim()
        val rest = mutableSearches.value.filterNot { it.searchable() == clean.searchable() }
        mutableSearches.value = (listOf(clean) + rest).take(10)
        prefs.edit().putString("keresesek", mutableSearches.value.joinToString("\n")).apply()
    }

    fun chooseHome(style: HomeStyle) {
        mutableHome.value = style
        prefs.edit().putString("kezdokepernyo", style.name).apply()
    }

    fun chooseTheme(mode: ThemeMode) {
        mutableTheme.value = mode
        prefs.edit().putString("tema", mode.name).apply()
    }
}
