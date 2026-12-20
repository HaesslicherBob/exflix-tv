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

const val MOVIES = "movies"
const val SERIES = "series"

sealed interface Screen {
    data object Server : Screen
    data object Profiles : Screen
    data class Pin(val profile: Profile) : Screen
    data object Home : Screen
    data class Browse(val kind: String) : Screen
    data class Library(val kind: String, val genre: String?) : Screen
    data object Favorites : Screen
    data object Watchlist : Screen
    data object Wishes : Screen
    data object Live : Screen
    /** [catchupStart]: Beginn einer Sendung aus dem Archiv (Unix-Sekunden), sonst live. */
    data class LivePlayer(val id: String, val catchupStart: Double? = null) : Screen
    data object Search : Screen
    data class Title(val id: String) : Screen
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

/** Adresse des Servers, gewähltes Profil und der Stapel geöffneter Bildschirme. */
class App(context: Context) {
    private val prefs = context.getSharedPreferences("exflix", Context.MODE_PRIVATE)
    val stack = mutableStateListOf<Entry>()
    val server: String get() = prefs.getString("server", null) ?: BuildConfig.DEFAULT_SERVER
    var api by mutableStateOf(Api(server))
        private set
    var profile by mutableStateOf<Profile?>(null)
        private set

    /** Zuletzt gezeigte Senderliste (mit Kategorie und Suche), in dieser Reihenfolge zappt Hoch/Runter. */
    var live: com.haesslicherbob.exflix.data.LiveList? = null
    var liveOrder: List<String> = emptyList()

    init {
        profile = prefs.getString("profile", null)?.let { runCatching { json.decodeFromString<Profile>(it) }.getOrNull() }
        profile?.let { api.profileId = it.id }
        stack += Entry(if (!prefs.contains("server")) Screen.Server else if (profile == null) Screen.Profiles else Screen.Home)
    }

    /** Sucht eine neuere App-Version auf dem Server. */
    suspend fun findUpdate(context: Context): AppUpdate? = Updater.newer(api.appUpdate(context.packageName), BuildConfig.VERSION_CODE)

    private var checked = false

    /** Einmal je Start: gibt es etwas Neues, erscheint der Hinweis, solange noch niemand etwas geöffnet hat. */
    suspend fun checkUpdateOnce(context: Context) {
        if (checked) return
        checked = true
        val found = runCatching { findUpdate(context) }.getOrNull() ?: return
        if (stack.size == 1 && stack[0].screen.let { it == Screen.Home || it == Screen.Profiles }) go(Screen.Update(found))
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
        api = Api(address).apply { profileId = profile?.id.orEmpty() }
        stack.clear()
        stack += Entry(if (profile == null) Screen.Profiles else Screen.Home)
    }
}
