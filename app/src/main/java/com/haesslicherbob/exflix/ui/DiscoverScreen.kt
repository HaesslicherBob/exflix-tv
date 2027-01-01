package com.haesslicherbob.exflix.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.TasteState
import kotlinx.coroutines.launch

/**
 * „Entdecken“: Das System lernt den Geschmack. Wischen (Interessiert mich / Kein Interesse) oder zwei Titel zur Wahl.
 * Gesteuert wird mit den Knöpfen unten (links/rechts wählen, OK drückt). Gerechnet wird auf dem Server.
 */
@Composable
fun DiscoverScreen() {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mode by remember { mutableStateOf(DiscoverMode.Swipe) }
    var kind by remember { mutableStateOf(DiscoverKind.All) }
    var state by remember { mutableStateOf<TasteState?>(null) }
    val queue = remember { mutableStateOf(listOf<Card>()) }
    var duel by remember { mutableStateOf<Pair<Card, Card>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var sure by remember { mutableStateOf(false) }
    val shown = remember { Shown() }
    val focus = remember { FocusRequester() }
    val entry = com.haesslicherbob.exflix.LocalEntry.current

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()

    suspend fun fill() {
        message = null
        if (mode == DiscoverMode.Duel) {
            val r = app.api.tasteDuel(kind.id, shown.list())
            state = r.state
            duel = if (r.a != null && r.b != null) r.a to r.b else null
            if (duel == null) message = r.message
        } else if (queue.value.size <= 2) {
            val r = app.api.tasteSwipe(kind.id, queue.value.map { it.id } + shown.list())
            state = r.state
            queue.value = queue.value + r.items
            if (queue.value.isEmpty()) message = r.message
        }
    }
    fun restart() = scope.launch {
        loading = true; queue.value = emptyList(); duel = null
        try { fill() } catch (e: ApiError) { message = e.message }
        loading = false
    }
    LaunchedEffect(Unit) {
        try { state = app.api.taste() } catch (e: ApiError) { message = e.message }
        restart()
    }
    LaunchedEffect(mode, kind) { if (state != null) restart() }
    // Nach dem Abstimmen bleibt der Fokus auf dem gedrückten Knopf (sonst springt er ins Seitenmenü, sobald die Knöpfe kurz verschwinden).
    fun keepFocus(key: String) { entry.focusKey = key; entry.restoreFocus = true }
    fun answer(a: String, key: String) {
        if (busy) return
        busy = true
        keepFocus(key)
        scope.launch {
            try {
                if (mode == DiscoverMode.Duel) {
                    val (x, y) = duel ?: return@launch
                    shown.add(x.id, y.id)
                    state = app.api.tasteDuelAnswer(x.id, y.id, a)
                    duel = null
                } else {
                    val c = queue.value.firstOrNull() ?: return@launch
                    queue.value = queue.value.drop(1)
                    shown.add(c.id)
                    if (a != "skip") state = app.api.tasteAnswer(c.id, a, "swipe")
                }
                fill()
                // Nichts mehr zu zeigen: Fokus auf den Umschalter statt ins Seitenmenü
                if (duel == null && queue.value.isEmpty()) keepFocus("d-mode")
            } catch (e: ApiError) { toast(e.message ?: "Fehler") }
            busy = false
        }
    }
    fun rated(c: Card, a: String) = scope.launch {
        try { state = app.api.tasteAnswer(c.id, a, "bewertung"); toast("Gemerkt") } catch (e: ApiError) { toast(e.message ?: "Fehler") }
    }

    val current = if (mode == DiscoverMode.Swipe) queue.value.firstOrNull() else null
    InitialFocus("d-yes", current != null || duel != null)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(MenuX, 2.4.u, SafeX, 3.u), verticalArrangement = Arrangement.spacedBy(1.2.u)) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.6.u), verticalAlignment = Alignment.Bottom) {
            Heading("Entdecken", size = 2.8f)
            Label(tasteProgress(state), color = Muted, size = 1.3f)
        }
        // „Wie war …?“ für zu Ende gesehene Titel
        for (c in state?.toRate.orEmpty().take(2)) {
            Row(horizontalArrangement = Arrangement.spacedBy(.8.u), verticalAlignment = Alignment.CenterVertically) {
                Label("Wie war „${c.title}“?", weight = FontWeight.SemiBold, color = TextColor)
                TvButton("Super", Modifier.remembered("r-love-${c.id}"), R.drawable.ic_heart, small = true) { rated(c, "love") }
                TvButton("Gut", Modifier.remembered("r-like-${c.id}"), R.drawable.ic_check, small = true) { rated(c, "like") }
                TvButton("Nicht gut", Modifier.remembered("r-bad-${c.id}"), R.drawable.ic_close, small = true) { rated(c, "dislike") }
            }
        }
        val duelNow = duel
        when {
            loading -> Label("Wird geladen …", color = Muted)
            mode == DiscoverMode.Swipe && current != null -> SwipeCard(current)
            mode == DiscoverMode.Duel && duelNow != null -> Row(horizontalArrangement = Arrangement.spacedBy(2.u)) {
                DuelCard(duelNow.first, "d-pick-a", Modifier.weight(1f)) { answer("a","d-pick-a") }
                DuelCard(duelNow.second, "d-pick-b", Modifier.weight(1f)) { answer("b","d-pick-b") }
            }
            else -> Label(message ?: "Das war alles für den Moment.", color = Muted)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(.9.u), verticalAlignment = Alignment.CenterVertically) {
            if (mode == DiscoverMode.Swipe && current != null) {
                TvButton("Kein Interesse", Modifier.remembered("d-no"), R.drawable.ic_close) { answer("dislike","d-no") }
                TvButton("Später", Modifier.remembered("d-skip"), R.drawable.ic_next) { answer("skip","d-skip") }
                TvButton("Interessiert mich", Modifier.remembered("d-yes"), R.drawable.ic_heart, primary = true) { answer("like","d-yes") }
                TvButton("Liebe ich", Modifier.remembered("d-love"), R.drawable.ic_heart) { answer("love","d-love") }
                TvButton("Details", Modifier.remembered("d-open"), R.drawable.ic_info) { app.go(current.screen()) }
            } else if (mode == DiscoverMode.Duel && duelNow != null) {
                TvButton("Beide gern", Modifier.remembered("d-yes"), R.drawable.ic_heart, primary = true) { answer("both","d-yes") }
                TvButton("Keins von beiden", Modifier.remembered("d-none"), R.drawable.ic_close) { answer("none","d-none") }
                TvButton("Details links", Modifier.remembered("d-open-a"), R.drawable.ic_info) { app.go(duelNow.first.screen()) }
                TvButton("Details rechts", Modifier.remembered("d-open-b"), R.drawable.ic_info) { app.go(duelNow.second.screen()) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(.9.u)) {
            TvButton(if (mode == DiscoverMode.Swipe) "Jetzt: Wischen" else "Jetzt: Zwei zur Wahl", Modifier.remembered("d-mode"), R.drawable.ic_dice, small = true) {
                mode = if (mode == DiscoverMode.Swipe) DiscoverMode.Duel else DiscoverMode.Swipe
            }
            TvButton("Jetzt: ${kind.label}", Modifier.remembered("d-kind"), R.drawable.ic_filter, small = true) { kind = kind.next }
        }
        val learned = tasteLearned(state)
        if (learned.isNotEmpty() || (state?.known ?: 0) > 0) {
            Column(Modifier.padding(top = 1.u), verticalArrangement = Arrangement.spacedBy(.3.u)) {
                learned.forEach { Label(it, color = Muted, size = 1.3f) }
                if ((state?.known ?: 0) > 0) TvButton(if (sure) "Wirklich alles vergessen? Nochmal drücken" else "Gelernten Geschmack zurücksetzen", Modifier.remembered("d-reset"), R.drawable.ic_restart, small = true) {
                    if (!sure) sure = true else scope.launch {
                        sure = false
                        try { state = app.api.tasteForget(); shown.clear(); restart(); toast("Geschmack vergessen") } catch (e: ApiError) { toast(e.message ?: "Fehler") }
                    }
                }
            }
        }
    }
}

@Composable
private fun SwipeCard(c: Card) {
    Row(Modifier.fillMaxWidth().background(SurfaceColor, Corner), horizontalArrangement = Arrangement.spacedBy(1.6.u)) {
        Picture(c.images.card ?: c.images.poster, 600, c.title, Modifier.width(26.u).height(15.u))
        Column(Modifier.weight(1f).padding(end = 1.6.u, top = 1.2.u, bottom = 1.2.u), verticalArrangement = Arrangement.spacedBy(.4.u)) {
            Heading(c.title, size = 2.4f, lines = 2)
            Label(listOf(c.meta.joinToString(" · "), c.genres.joinToString(", ")).filter { it.isNotEmpty() }.joinToString("\n"), color = Muted, size = 1.3f, lines = 2)
            Label(c.overview ?: "Keine Beschreibung.", color = TextColor, size = 1.4f, lines = 6)
        }
    }
}

@Composable
private fun DuelCard(c: Card, key: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier.remembered(key), shape = ClickableSurfaceDefaults.shape(Corner),
        colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, SurfaceColor, TextColor),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(focusedBorder = androidx.tv.material3.Border(androidx.compose.foundation.BorderStroke(3.dp, Accent), shape = Corner))) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(.4.u)) {
            Picture(c.images.card ?: c.images.poster, 600, c.title, Modifier.fillMaxWidth().height(12.u))
            Column(Modifier.padding(1.2.u, .4.u, 1.2.u, 1.2.u), verticalArrangement = Arrangement.spacedBy(.4.u)) {
                Heading(c.title, size = 2f, lines = 2)
                Label(listOf(c.meta.take(2).joinToString(" · "), c.genres.joinToString(", ")).filter { it.isNotEmpty() }.joinToString(" · "), color = Muted, size = 1.2f, lines = 2)
                Label(c.overview ?: "Keine Beschreibung.", size = 1.3f, lines = 5)
            }
        }
    }
}
