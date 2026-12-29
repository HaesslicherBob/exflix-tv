package com.haesslicherbob.exflix.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Home
import kotlinx.coroutines.delay

/** „Start“, „Filme“ und „Serien“: großer Titel, der dem Fokus folgt, darunter Zeilen. */
@Composable
fun StartScreen(kind: String?) {
    val app = LocalApp.current
    val entry = LocalEntry.current
    var genre by entry.keep("genre") { mutableStateOf("") } as MutableState<String>
    val state = loaded("rows:$genre") { if (kind == null) app.api.home() else app.api.browse(kind, genre.ifEmpty { null }) }
    // Beim Wechsel des Genres bleibt die alte Seite stehen, bis die neue da ist.
    var shown by entry.keep("shown") { mutableStateOf<Home?>(null) } as MutableState<Home?>
    state.value?.let { shown = it }
    if (shown == null) return Content(state) {}
    val home = shown!!
    val stale = state.value == null

    var hero by entry.keep("hero") { mutableStateOf<Card?>(null) } as MutableState<Card?>
    var wanted by remember { mutableStateOf<Card?>(null) }
    // Abendlicht: „Weiter geht's“ steht vorn. Der erste Titel aus „Weiterschauen“ ist der große, schon fokussierte Titel.
    val first = if (evening && kind == null) home.rows.firstOrNull { it.id == "weiterschauen" }?.items?.firstOrNull() ?: home.hero else home.hero
    LaunchedEffect(first?.id, genre) { if (hero == null || wanted == null && entry.focusKey == "hero-play") hero = first }
    LaunchedEffect(wanted) { wanted?.let { delay(400); hero = it } }
    InitialFocus(if (first != null) "hero-play" else "genre:")

    Box(Modifier.fillMaxSize()) {
        Backdrop(hero?.images?.backdrop)
        hero?.let { h ->
            TitleText(h, Modifier.offset(MenuX, 2.6.u).width(50.u).height(13.u), 4.6.u, 24.u, 2.8f, 2)
            Row(Modifier.offset(MenuX, 15.8.u), Arrangement.spacedBy(1.u)) {
                TvButton(h.playLabel, Modifier.remembered("hero-play"), R.drawable.ic_play, primary = true) { app.go(Screen.Player(h.id, false)) }
                TvButton("Mehr Infos", Modifier.remembered("hero-info"), R.drawable.ic_info) { app.go(Screen.Title(h.id)) }
            }
        }
        FocusAtStart(3.4.u) {
            LazyColumn(Modifier.fillMaxSize().padding(top = 20.u), entry.keep("list") { LazyListState() }, PaddingValues(bottom = 18.u)) {
                if (kind != null) item("genres") {
                    CardRow("genres", null, gap = .9.u) {
                        item("all") { TvButton(home.allLabel ?: "Alle", Modifier.remembered("all"), R.drawable.ic_grid, small = true) { app.go(Screen.Library(kind, genre.ifEmpty { null })) } }
                        item("genre") { TvButton("Alle Genres", Modifier.remembered("genre:"), selected = genre.isEmpty(), small = true) { genre = "" } }
                        items(home.genres, { it }) { g -> TvButton(g, Modifier.remembered("genre:$g"), selected = g == genre, small = true) { genre = g } }
                    }
                }
                home.message?.let { item("message") { Heading(it, Modifier.padding(MenuX, 2.u)) } }
                items(home.rows, { it.id }) { r ->
                    TitleRow(r.id, r.title, r.items, onFocus = { wanted = it },
                        // langes OK spielt sofort ab; Serien (ohne gemerkte Folge) öffnen die Seite
                        onLongClick = { c -> app.go(if (c.type == "series") Screen.Title(c.id) else Screen.Player(c.id, false)) }) { app.go(Screen.Title(it.id)) }
                }
                if (kind == null) item("layout") {
                    CardRow("layout", null, SafeX) { item("layout-button") { TvButton("Startseite anpassen", Modifier.remembered("layout"), R.drawable.ic_filter, small = true) { app.go(Screen.HomeLayout) } } }
                }
            }
        }
        if (stale && state.error == null) Label("Wird geladen …", Modifier.align(Alignment.TopEnd).padding(SafeX, 2.4.u), color = Muted)
    }
}

@Composable
fun BoxScope.Backdrop(path: String?) {
    val api = LocalApp.current.api
    Box(Modifier.align(Alignment.TopEnd).fillMaxWidth(.78f).height(36.u)) {
        Crossfade(path, animationSpec = tween(450), label = "Hintergrund") {
            if (it != null) AsyncImage(api.image(it, 1280), null, Modifier.fillMaxSize(), alignment = Alignment.TopCenter, contentScale = ContentScale.Crop)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Background, .32f to Background.copy(alpha = .72f), .7f to Color.Transparent)))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.45f).background(Brush.verticalGradient(listOf(Color.Transparent, Background))))
    }
}
