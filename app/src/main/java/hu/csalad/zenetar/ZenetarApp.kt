package hu.csalad.zenetar

import android.app.Application
import android.content.Context
import hu.csalad.zenetar.data.Importer
import hu.csalad.zenetar.data.Library
import hu.csalad.zenetar.data.WifiServer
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
    private lateinit var mutableTheme: MutableStateFlow<ThemeMode>
    lateinit var theme: StateFlow<ThemeMode>
        private set

    private val prefs get() = getSharedPreferences("beallitasok", Context.MODE_PRIVATE)

    override fun onCreate() {
        super.onCreate()
        CrashLog.install(this)
        library = Library(this, scope)
        importer = Importer(this, library, scope)
        player = PlayerHub(this, scope)
        wifi = WifiServer(importer::store)
        val saved = prefs.getString("tema", null)
        mutableTheme = MutableStateFlow(ThemeMode.entries.firstOrNull { it.name == saved } ?: ThemeMode.SYSTEM)
        theme = mutableTheme.asStateFlow()
    }

    fun chooseTheme(mode: ThemeMode) {
        mutableTheme.value = mode
        prefs.edit().putString("tema", mode.name).apply()
    }
}
