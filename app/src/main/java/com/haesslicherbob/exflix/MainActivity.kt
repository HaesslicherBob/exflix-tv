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
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.AndroidViewModel
import com.haesslicherbob.exflix.ui.Background
import com.haesslicherbob.exflix.ui.DetailScreen
import com.haesslicherbob.exflix.ui.FavoritesScreen
import com.haesslicherbob.exflix.ui.LibraryScreen
import com.haesslicherbob.exflix.ui.MenuFrame
import com.haesslicherbob.exflix.ui.PlayerScreen
import com.haesslicherbob.exflix.ui.ProfileScreen
import com.haesslicherbob.exflix.ui.SearchScreen
import com.haesslicherbob.exflix.ui.ServerScreen
import com.haesslicherbob.exflix.ui.StartScreen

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
            CompositionLocalProvider(LocalApp provides holder.app) {
                Box(Modifier.fillMaxSize().background(Background)) { Current(holder.app) }
            }
        }
    }
}

@Composable
private fun Current(app: App) {
    val entry = app.stack.last()
    BackHandler(app.stack.size > 1) { app.back() }
    key(entry) {
        CompositionLocalProvider(LocalEntry provides entry) {
            when (val s = entry.screen) {
                Screen.Server -> ServerScreen()
                Screen.Profiles -> ProfileScreen()
                Screen.Home -> MenuFrame(s) { StartScreen(null) }
                is Screen.Browse -> MenuFrame(s) { StartScreen(s.kind) }
                is Screen.Library -> MenuFrame(s) { LibraryScreen(s.kind, s.genre) }
                Screen.Favorites -> MenuFrame(s) { FavoritesScreen() }
                Screen.Search -> MenuFrame(s) { SearchScreen() }
                is Screen.Title -> DetailScreen(s.id)
                is Screen.Player -> PlayerScreen(s.id, s.restart)
            }
        }
    }
}
