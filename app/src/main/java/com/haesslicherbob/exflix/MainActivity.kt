package com.haesslicherbob.exflix

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key as composeKey
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.lifecycle.AndroidViewModel
import com.haesslicherbob.exflix.ui.Background
import com.haesslicherbob.exflix.ui.DetailScreen
import com.haesslicherbob.exflix.ui.DeviceScreen
import com.haesslicherbob.exflix.ui.DiscoverScreen
import com.haesslicherbob.exflix.ui.FavoritesScreen
import com.haesslicherbob.exflix.ui.HistoryScreen
import com.haesslicherbob.exflix.ui.HomeLayoutScreen
import com.haesslicherbob.exflix.ui.PinScreen
import com.haesslicherbob.exflix.ui.LiveScreen
import com.haesslicherbob.exflix.ui.LivePlayerScreen
import com.haesslicherbob.exflix.ui.WishesScreen
import com.haesslicherbob.exflix.ui.LibraryScreen
import com.haesslicherbob.exflix.ui.MenuFrame
import com.haesslicherbob.exflix.ui.PersonScreen
import com.haesslicherbob.exflix.ui.PlayerScreen
import com.haesslicherbob.exflix.ui.ProfileScreen
import com.haesslicherbob.exflix.ui.SearchScreen
import com.haesslicherbob.exflix.ui.ServerScreen
import com.haesslicherbob.exflix.ui.StartScreen
import com.haesslicherbob.exflix.ui.UpdateScreen

val LocalApp = staticCompositionLocalOf<App> { error("App fehlt") }
val LocalEntry = staticCompositionLocalOf<Entry> { error("Bildschirm fehlt") }

class Holder(application: android.app.Application) : AndroidViewModel(application) {
    val app = App(application)
}

class MainActivity : ComponentActivity() {
    private val holder: Holder by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val context = this
            androidx.compose.runtime.LaunchedEffect(Unit) { holder.app.watchUpdates(context) }
            // Alle Maße gelten für 960 dp Breite (1 Einheit = 1/96). Auf dem Tablet wird die Dichte so gesetzt, dass die Breite wieder 960 dp ergibt;
            // am Fernseher bleibt alles, wie es ist.
            val base = androidx.compose.ui.platform.LocalDensity.current
            val widthPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.let { maxOf(it.width, it.height) }
            val density = if (isTelevision(this)) base else androidx.compose.ui.unit.Density(designDensity(widthPx, base.density), base.fontScale)
            CompositionLocalProvider(LocalApp provides holder.app, androidx.compose.ui.platform.LocalDensity provides density) {
                Box(Modifier.fillMaxSize().background(Background)) { Current(holder.app) }
            }
        }
    }
}

/** Breite in dp, auf die alle Maße der Oberfläche ausgelegt sind. */
const val DESIGN_WIDTH_DP = 960f

/** Dichte, bei der eine Bildschirmbreite von [widthPx] genau [DESIGN_WIDTH_DP] ergibt; ohne Messung bleibt die Systemdichte. */
fun designDensity(widthPx: Int, fallback: Float) = if (widthPx > 0) widthPx / DESIGN_WIDTH_DP else fallback

/** Fernseher und Box (mit Fernbedienung) haben schon die richtige Dichte; Tablets und Handys nicht. */
fun isTelevision(context: android.content.Context): Boolean =
    (context.getSystemService(android.content.Context.UI_MODE_SERVICE) as? android.app.UiModeManager)?.currentModeType ==
        android.content.res.Configuration.UI_MODE_TYPE_TELEVISION

@Composable
private fun Current(app: App) {
    val entry = app.stack.last()
    val skin = com.haesslicherbob.exflix.ui.Design.skin
    BackHandler(app.stack.size > 1) { app.back() }
    // Wer schon selbst steuert, dem wird der Fokus nicht mehr versetzt.
    val watch = Modifier.onPreviewKeyEvent { if (it.type == KeyEventType.KeyDown && it.key != Key.Back) entry.restoreFocus = false; false }
    composeKey(entry) {
        CompositionLocalProvider(LocalEntry provides entry) {
            Box(Modifier.fillMaxSize().then(watch)) {
            when (val s = entry.screen) {
                Screen.Server -> ServerScreen()
                Screen.Device -> DeviceScreen()
                Screen.Profiles -> ProfileScreen()
                is Screen.Pin -> PinScreen(s.profile)
                Screen.Home -> skin.Frame(s) { skin.Start(null) }
                Screen.Catalog -> skin.Frame(s) { com.haesslicherbob.exflix.ui.StartScreen(null) }
                is Screen.Browse -> skin.Frame(s) { skin.Start(s.kind) }
                is Screen.Library -> skin.Frame(s) { LibraryScreen(s.kind, s.genre) }
                Screen.Favorites -> skin.Frame(s) { FavoritesScreen() }
                Screen.History -> skin.Frame(s) { HistoryScreen() }
                Screen.Watchlist -> skin.Frame(s) { FavoritesScreen(watchlist = true) }
                Screen.Wishes -> skin.Frame(s) { WishesScreen() }
                Screen.Discover -> skin.Frame(s) { DiscoverScreen() }
                Screen.HomeLayout -> skin.Frame(s) { HomeLayoutScreen() }
                Screen.Live -> skin.Frame(s) { LiveScreen() }
                is Screen.LivePlayer -> LivePlayerScreen(s.id, s.catchupStart)
                Screen.Search -> skin.Frame(s) { skin.Search() }
                is Screen.Title -> skin.Detail(s.id, s.episode)
                is Screen.Person -> PersonScreen(s.id)
                is Screen.Update -> UpdateScreen(s.update)
                is Screen.Player -> skin.Player(s.id, s.restart, s.version)
            }
            }
        }
    }
}
