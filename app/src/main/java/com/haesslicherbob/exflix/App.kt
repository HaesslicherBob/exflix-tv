package com.haesslicherbob.exflix

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.AppUpdate
import com.haesslicherbob.exflix.data.Profile
import com.haesslicherbob.exflix.data.json
import kotlinx.coroutines.launch

const val MOVIES = "movies"
const val SERIES = "series"

sealed interface Screen {
    data object Server : Screen
    /** Dieses Gerät ist beim Server noch nicht freigegeben: zeigt einen Code, den ein Administrator im Medienlotsen eingibt. */
    data object Device : Screen
    data object Profiles : Screen
    data class Pin(val profile: Profile) : Screen
    data object Home : Screen
    /** Die klassischen Reihen der Startseite (im Design „Kompass“ hinter „Alle Reihen“). */
    data object Catalog : Screen
    data class Browse(val kind: String) : Screen
    data class Library(val kind: String, val genre: String?) : Screen
    data object Favorites : Screen
    data object History : Screen
    data object Watchlist : Screen
    data object Wishes : Screen
    /** Geschmack lernen: Wischen oder zwei Titel zur Wahl. */
    data object Discover : Screen
    data object HomeLayout : Screen
    data object Live : Screen
    /** [catchupStart]: Beginn einer Sendung aus dem Archiv (Unix-Sekunden), sonst live. */
    data class LivePlayer(val id: String, val catchupStart: Double? = null) : Screen
    data object Search : Screen
    /** [episode]: Folge, die in der Serie vorgewählt ist (aus „Weiterschauen“). */
    data class Title(val id: String, val episode: String? = null) : Screen
    data class Person(val id: String) : Screen
    data class Update(val update: AppUpdate) : Screen
    data class Player(val id: String, val restart: Boolean, val version: String? = null) : Screen
}

/** Ein geöffneter Bildschirm. Daten, Rollstand und Fokus bleiben hier liegen, solange er im Stapel ist. */
class Entry(val screen: Screen) {
    private val kept = HashMap<String, Any>()
    var focusKey by mutableStateOf<String?>(null)
    var restoreFocus by mutableStateOf(true)

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> keep(key: String, make: () -> T): T = kept.getOrPut(key, make) as T
}

private val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
private fun background(block: suspend () -> Unit) { scope.launch { block() } }

/** Adresse des Servers, gewähltes Profil und der Stapel geöffneter Bildschirme. */
class App(context: Context) {
    private val prefs = context.getSharedPreferences("exflix", Context.MODE_PRIVATE)
    val stack = mutableStateListOf<Entry>()
    val server: String get() = prefs.getString("server", null) ?: BuildConfig.DEFAULT_SERVER

    /** Schlüssel dieses Geräts; gilt nur für den eingestellten Server. */
    private var token: String?
        get() = prefs.getString("token", null)?.takeIf { prefs.getString("token_server", null) == server }
        set(value) = prefs.edit { if (value == null) { remove("token"); remove("token_server") } else { putString("token", value); putString("token_server", server) } }
    val paired: Boolean get() = token != null

    var api by mutableStateOf(newApi(server))
        private set

    private fun newApi(address: String) = Api(address, token = { token }).also { a ->
        a.onRejected = { android.os.Handler(android.os.Looper.getMainLooper()).post { unpair() } }
        a.onLocked = { android.os.Handler(android.os.Looper.getMainLooper()).post { relock() } }
    }
    var profile by mutableStateOf<Profile?>(null)
        private set

    /** Zuletzt gezeigte Senderliste (mit Kategorie und Suche), in dieser Reihenfolge zappt Hoch/Runter. */
    var live: com.haesslicherbob.exflix.data.LiveList? = null
    var liveOrder: List<String> = emptyList()

    init {
        com.haesslicherbob.exflix.ui.Design.look = com.haesslicherbob.exflix.ui.Design.parse(prefs.getString("design", null))
        com.haesslicherbob.exflix.ui.Design.register(com.haesslicherbob.exflix.ui.Look.Kompass, com.haesslicherbob.exflix.ui.KompassSkin)
        com.haesslicherbob.exflix.ui.Design.brightness = com.haesslicherbob.exflix.ui.Design.parseBrightness(prefs.getString("brightness", null))
        profile = prefs.getString("profile", null)?.let { runCatching { json.decodeFromString<Profile>(it) }.getOrNull() }
        profile?.let { api.profileId = it.id }
        stack += Entry(if (!prefs.contains("server")) Screen.Server else if (!paired) Screen.Device else if (profile == null) Screen.Profiles else Screen.Home)
        // Bilder laden mit dem Schlüssel des Geräts (Coil bekommt sonst einen eigenen Client ohne ihn).
        coil3.SingletonImageLoader.setSafe { ctx ->
            coil3.ImageLoader.Builder(ctx).components {
                add(coil3.network.okhttp.OkHttpNetworkFetcherFactory(callFactory = { okhttp3.Call.Factory { request -> api.http.newCall(request) } }))
            }.build()
        }
    }

    /** Letzte „Kompass“-Wahl je Profil und Wochentag (Abend-Assistent). */
    fun kompassDay(key: String): String? = prefs.getString(key, null)
    fun setKompassDay(key: String, value: String) = prefs.edit { putString(key, value) }

    /** Helligkeit des Designs „Kompass“ weiterschalten und merken. */
    fun nextBrightness() {
        val next = com.haesslicherbob.exflix.ui.Design.nextBrightness
        com.haesslicherbob.exflix.ui.Design.brightness = next
        prefs.edit { putString("brightness", next.id) }
    }

    /** Nächstes Design wählen und merken. */
    fun nextDesign() {
        val next = com.haesslicherbob.exflix.ui.Design.next
        com.haesslicherbob.exflix.ui.Design.look = next
        prefs.edit { putString("design", next.id) }
    }

    /** Der Server kennt dieses Gerät nicht (mehr): Schlüssel vergessen, neuen Code anfordern. */
    fun unpair() {
        token = null
        profile = null
        prefs.edit { remove("profile") }
        api = newApi(server)
        if (stack.lastOrNull()?.screen != Screen.Device && stack.lastOrNull()?.screen != Screen.Server) { stack.clear(); stack += Entry(Screen.Device) }
    }

    /** Das Profil verlangt auf diesem Gerät die PIN (z. B. nach Ablauf): zurück zur Profilauswahl. */
    fun relock() {
        profile = null
        prefs.edit { remove("profile") }
        api.profileId = ""
        if (stack.lastOrNull()?.screen != Screen.Profiles) { stack.clear(); stack += Entry(Screen.Profiles) }
    }

    /** Der Schlüssel wurde freigegeben und abgeholt. */
    fun pairWith(newToken: String) {
        token = newToken
        api = newApi(server)
        stack.clear()
        stack += Entry(Screen.Profiles)
    }

    /** Sucht eine neuere App-Version auf dem Server. */
    suspend fun findUpdate(context: Context): AppUpdate? = Updater.newer(api.appUpdate(context.packageName), BuildConfig.VERSION_CODE)

    private var announced = 0

    /**
     * Fragt beim Start und danach alle [Updater.CHECK_INTERVAL_MS] nach einer neueren Version.
     * Steht die App noch ganz vorn (Start, Profilwahl, Gerät), öffnet sich der Update-Bildschirm; sonst erscheint einmal je Version ein Hinweis
     * (nie während der Wiedergabe, dann beim nächsten Durchlauf).
     */
    suspend fun watchUpdates(context: Context) {
        while (true) {
            val found = runCatching { findUpdate(context) }.getOrNull()
            if (found != null) announce(context, found)
            kotlinx.coroutines.delay(Updater.CHECK_INTERVAL_MS)
        }
    }

    private fun announce(context: Context, found: AppUpdate) {
        if (found.versionCode <= announced) return
        val top = stack.lastOrNull()?.screen
        if (Updater.canInterrupt(stack.map { it.screen })) { announced = found.versionCode; go(Screen.Update(found)); return }
        if (top is Screen.Player || top is Screen.LivePlayer || top is Screen.Update) return
        announced = found.versionCode
        android.widget.Toast.makeText(context, "Neue Version ${found.versionName} verfügbar: Einstellungen, Nach Update suchen", android.widget.Toast.LENGTH_LONG).show()
    }

    fun go(screen: Screen) { stack += Entry(screen) }
    fun replace(screen: Screen) { stack[stack.lastIndex] = Entry(screen) }

    /** Menüpunkt: „Start“ bleibt immer darunter, dort endet „Zurück“. */
    fun root(screen: Screen) {
        val home = stack.firstOrNull { it.screen == Screen.Home } ?: Entry(Screen.Home)
        stack.clear()
        stack += home
        if (screen != Screen.Home) stack += Entry(screen)
        stack.last().restoreFocus = true
    }

    fun back(): Boolean {
        if (stack.size < 2) return false
        stack.removeAt(stack.lastIndex)
        stack.last().restoreFocus = true
        return true
    }

    fun choose(next: Profile) {
        val left = profile
        if (left != null && left.pin && left.id != next.id) background { runCatching { api.lockProfile(left.id) } }     // das verlassene Profil mit PIN wieder sperren
        profile = next
        api.profileId = next.id
        prefs.edit { putString("profile", json.encodeToString(next)) }
        stack.clear()
        stack += Entry(Screen.Home)
    }

    /** Neuer Server: Profile sind dort andere. */
    fun connect(address: String) {
        val changed = address != server
        prefs.edit { putString("server", address); if (changed) remove("profile") }
        if (changed) profile = null
        api = newApi(address).apply { profileId = profile?.id.orEmpty() }
        stack.clear()
        stack += Entry(if (!paired) Screen.Device else if (profile == null) Screen.Profiles else Screen.Home)
    }
}
