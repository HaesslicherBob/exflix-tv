package com.haesslicherbob.exflix.ui

import android.widget.Toast
import androidx.compose.foundation.ExperimentalFoundationApi
import com.haesslicherbob.exflix.data.Version
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import com.haesslicherbob.exflix.data.Download
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay
import androidx.compose.runtime.remember
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.background
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Detail
import com.haesslicherbob.exflix.data.Person
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DetailScreen(id: String, episode: String? = null) {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val state = loaded("item") { app.api.item(id, episode) }
    Content(state) { d ->
        InitialFocus(if (d.playItemId != null) "play" else "favorite")
        // Extras (Staffel 0) stehen als eigene Zeile unter den Folgen, nicht im Umschalter (nur wenn es auch echte Staffeln gibt).
        val extras = if (d.seasons.size > 1) d.seasons.firstOrNull { it.number == 0 } else null
        val seasons = if (extras != null) d.seasons.filter { it != extras } else d.seasons
        var season by entry.keep("season") { mutableStateOf(d.selectedSeasonId?.takeIf { id -> seasons.any { it.id == id } } ?: seasons.firstOrNull()?.id.orEmpty()) } as MutableState<String>
        val similar = loaded("similar") { app.api.similar(id) }
        Box(Modifier.fillMaxSize()) {
            Backdrop(d.images.backdrop)
            val list = entry.keep("list") { LazyListState() }
            var top by remember { mutableStateOf(true) }
            // Fokus auf den Knöpfen: Titel und Angaben bleiben ganz sichtbar.
            val spec = remember { object : BringIntoViewSpec {
                override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) =
                    if (top) -(if (list.firstVisibleItemIndex == 0) list.firstVisibleItemScrollOffset.toFloat() else 1e5f) else offset - containerSize * .3f
            } }
            CompositionLocalProvider(LocalBringIntoViewSpec provides spec) { LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(bottom = 4.u)) {
                item("top") { Box(Modifier.onFocusChanged { top = it.hasFocus }) { Top(d) { state.value = it } } }
                if (seasons.isNotEmpty()) {
                    item("seasons") {
                        CardRow("seasons", null, SafeX, .9.u) {
                            items(seasons, { it.id }) { s ->
                                TvButton(s.title, Modifier.remembered("season:${s.id}"), if (s.played) R.drawable.ic_check else null, selected = s.id == season, small = true) { season = s.id }
                            }
                        }
                    }
                    if (season.isNotEmpty()) item("episodes") { EpisodeRow(d.id, season, episode) }
                    item("missing") { MissingRows(d.id, seasons.firstOrNull { it.id == season }?.number) }
                    if (extras != null) item("extras") { ExtrasRow(d.id, extras.id) }
                }
                if (d.type == "movie") item("collection") { CollectionRow(d.id) }
                if (d.cast.isNotEmpty()) item("cast") {
                    CardRow("cast", "Besetzung", SafeX, 1.4.u) { items(d.cast, { it.id }) { PersonView(it) { app.go(Screen.Person(it.id)) } } }
                }
                similar.value?.items?.takeIf { it.isNotEmpty() }?.let { list ->
                    item("similar") { TitleRow("similar", "Ähnliche Titel", list, SafeX) { app.go(it.screen()) } }
                }
            } }
        }
    }
}

@Composable
private fun Top(d: Detail, changed: (Detail) -> Unit) {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun flag(name: String, on: Boolean) = scope.launch {
        try {
            val f = app.api.flag(d.id, name, on)
            changed(d.copy(favorite = f.favorite, favoriteLabel = f.favoriteLabel, played = f.played, playedLabel = f.playedLabel,
                watchlist = f.watchlist, watchlistLabel = f.watchlistLabel.ifEmpty { d.watchlistLabel }))
        } catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
    }
    fun hideContinue() = scope.launch {
        try {
            app.api.hideContinue(d.id)
            changed(d.copy(continueLabel = ""))
            Toast.makeText(context, "Aus Weiterschauen entfernt", Toast.LENGTH_SHORT).show()
        } catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
    }
    fun hideRecommendation() = scope.launch {
        try {
            app.api.hideRecommendation(d.id)
            changed(d.copy(recommendationLabel = ""))
            Toast.makeText(context, "Empfehlung ausgeblendet", Toast.LENGTH_SHORT).show()
        } catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
    }
    var recommend by remember { mutableStateOf(false) }
    if (recommend) RecommendDialog(d.id, d.title) { recommend = false }
    Column(Modifier.padding(start = SafeX, end = SafeX, top = 5.u, bottom = .6.u)) {
        TitleText(d, Modifier.width(56.u), 6.5.u, 28.u, 3.4f, 4) {
            if (d.genres.isNotEmpty()) Label(d.genres.joinToString(" · "), Modifier.padding(top = .4.u), color = Muted)
        }
        Spacer(Modifier.height(.6.u))
        for (fact in d.facts) Label(fact, Modifier.width(60.u), 1.3f, Muted)
        d.progress?.takeIf { it > 0 }?.let { Progress(it, Modifier.padding(top = 1.u).width(32.u)) }
        d.playHint?.let { Label(it, Modifier.padding(top = .6.u), color = Muted) }
        // Gewählte Fassung; leer = die vorgewählte, dann darf der Server bei einem Ausfall auf die nächste ausweichen.
        var chosen by entry.keep("version") { mutableStateOf<String?>(null) } as MutableState<String?>
        val preset = d.versions.find { it.selected }?.id
        val pick = chosen?.takeIf { it != preset }
        var downloadHint by remember { mutableStateOf<String?>(null) }
        // Scrollbar: mit vielen Knöpfen (Fortsetzen, Herunterladen, Trailer, Liste, …) wurden die hinteren sonst abgeschnitten und waren nicht erreichbar.
        Row(Modifier.padding(top = 1.4.u).fillMaxWidth().horizontalScroll(rememberScrollState()).focusRestorer().focusGroup(), Arrangement.spacedBy(1.u)) {
            d.playItemId?.let { play ->
                TvButton(d.playLabel, Modifier.remembered("play"), R.drawable.ic_play, primary = true) { app.go(Screen.Player(play, false, pick)) }
                if (d.positionMs > 0) TvButton("Von vorn", Modifier.remembered("restart"), R.drawable.ic_restart) { app.go(Screen.Player(play, true, pick)) }
            }
            d.playItemId?.let { DownloadButton(it) { text -> downloadHint = text } }
            TrailerButton(d.id)
            TvButton(d.favoriteLabel, Modifier.remembered("favorite"), if (d.favorite) R.drawable.ic_heart_full else R.drawable.ic_heart) { flag("favorite", !d.favorite) }
            if (d.watchlistLabel.isNotEmpty())
                TvButton(d.watchlistLabel, Modifier.remembered("watchlist"), if (d.watchlist) R.drawable.ic_bookmark_full else R.drawable.ic_bookmark) { flag("watchlist", !d.watchlist) }
            TvButton(d.playedLabel, Modifier.remembered("played"), if (d.played) R.drawable.ic_check_full else R.drawable.ic_check) { flag("played", !d.played) }
            if (d.continueLabel.isNotEmpty()) TvButton(d.continueLabel, Modifier.remembered("continue"), R.drawable.ic_close) { hideContinue() }
            if (d.recommendationLabel.isNotEmpty()) TvButton(d.recommendationLabel, Modifier.remembered("hide-recommendation"), R.drawable.ic_close) { hideRecommendation() }
            if (d.type != "episode") TvButton("Empfehlen", Modifier.remembered("recommend"), R.drawable.ic_send) { recommend = true }
        }
        downloadHint?.let { Label(it, Modifier.padding(top = .6.u), color = Muted) }
        if (d.versions.size > 1 || d.versions.any { !it.available }) Versions(d.versions, chosen ?: preset) { chosen = it }
    }
}

/** Trailer (nur wenn der Server sie anbietet): eigener Stream, sonst die YouTube-Seite in der YouTube-App. */
@Composable
fun TrailerButton(itemId: String, key: String = "trailer", small: Boolean = false, iconOnly: Boolean = false) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var on by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { on = runCatching { app.api.status().trailers != "off" }.getOrDefault(false) }
    if (!on) return
    TvButton("Trailer", Modifier.remembered(key), R.drawable.ic_trailer, small = small, iconOnly = iconOnly) {
        scope.launch {
            try {
                val t = app.api.trailer(itemId)
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(t.streamUrl ?: t.watchUrl)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try { context.startActivity(intent) }
                catch (e: ActivityNotFoundException) { Toast.makeText(context, "Keine App zum Abspielen des Trailers gefunden", Toast.LENGTH_LONG).show() }
            } catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
        }
    }
}

/** Lädt die Datei auf den Server (Medienlotse). Den Text liefert der Server; ohne Download-Funktion fehlt der Knopf. */
@Composable
private fun DownloadButton(itemId: String, showProvider: (String?) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var supported by remember { mutableStateOf(true) }
    var current by remember { mutableStateOf<Download?>(null) }
    var tick by remember { mutableStateOf(0) }
    var choosing by remember { mutableStateOf(false) }
    LaunchedEffect(itemId, tick) {
        try {
            current = app.api.downloads().items.find { it.itemId == itemId }
            showProvider(current?.providerText)
        } catch (e: ApiError) { if (e.status == 501) supported = false }
        if (current?.status == "wartet" || current?.status == "lädt") { delay(3_000); tick++ }
    }
    if (!supported) return
    if (choosing) ProviderDialog(itemId) { started -> choosing = false; if (started) tick++ }
    TvButton(current?.text ?: "Herunterladen", Modifier.remembered("download"), R.drawable.ic_download) {
        val now = current
        scope.launch {
            try {
                when {
                    now == null -> { choosing = true; return@launch }
                    now.status == "fertig" -> Unit
                    now.status == "wartet" || now.status == "lädt" -> app.api.downloadControl(now.id, "pause")
                    else -> app.api.downloadControl(now.id, "weiter")
                }
                tick++
            } catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
        }
    }
}

/** Vor dem Download: welche Anbieter den Titel liefern, erste Wahl zuerst; Auswahl startet den Download. */
@Composable
private fun ProviderDialog(itemId: String, close: (started: Boolean) -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf<List<com.haesslicherbob.exflix.data.DownloadProvider>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(itemId) {
        try { list = app.api.downloadProviders(itemId).providers } catch (e: ApiError) { error = e.message }
    }
    LaunchedEffect(list, error) { if (list != null || error != null) focusSoon(focus) }
    androidx.compose.ui.window.Dialog({ close(false) }) {
        Column(Modifier.width(52.u).background(Panel, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(2.4.u), Arrangement.spacedBy(.6.u)) {
            Heading("Herunterladen von …", size = 2f, lines = 2)
            val providers = list
            if (error != null) Label(error!!, color = TextColor, lines = 3)
            else if (providers == null) Label("Wird geladen …", color = Muted)
            else if (providers.isEmpty()) Label("Kein Anbieter liefert diesen Titel.", color = TextColor)
            else for ((n, p) in providers.withIndex()) MenuItem(
                "${p.name} · ${p.version}" + (if (p.firstChoice) " (erste Wahl)" else "") + (if (p.reachable) "" else " (nicht erreichbar)"),
                if (n == 0) Modifier.focusRequester(focus) else Modifier) {
                scope.launch {
                    try { app.api.download(itemId, if (p.firstChoice) null else p.id); close(true) }
                    catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
                }
            }
        }
    }
}

/** Fassung vor dem Abspielen wählen: Quelle, Bild und Ton auf einen Blick, nicht verfügbare mit Grund. */
@Composable
private fun Versions(list: List<Version>, current: String?, pick: (String) -> Unit) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf<Version?>(null) }
    val about = shown ?: list.find { it.id == current } ?: list.first()
    Label("Fassung", Modifier.padding(top = 1.6.u), 1.2f, Muted, FontWeight.SemiBold)
    LazyRow(Modifier.padding(top = .6.u).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(.9.u)) {
        items(list, { it.id }) { v ->
            Box(Modifier.alpha(if (v.available) 1f else .55f)) {
                TvButton(v.note?.let { "${v.label} · $it" } ?: v.label, Modifier.remembered("version:${v.id}").onFocusChanged { if (it.isFocused) shown = v },
                    selected = v.id == current, small = true) {
                    if (v.available) pick(v.id) else Toast.makeText(context, "${v.label}: ${v.note}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }
    Column(Modifier.padding(top = .6.u).height(6.u)) {
        about.note?.let { Label(it, color = Accent, weight = FontWeight.SemiBold) }
        for (line in about.details) Label(line, Modifier.width(70.u), 1.3f, Muted)
    }
}

@Composable
private fun EpisodeRow(series: String, season: String, episode: String?) {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val state = loaded("episodes:$season") { app.api.episodes(series, season, episode) }
    val list = state.value ?: return Label(state.error ?: "Folgen werden geladen …", Modifier.padding(SafeX, 1.u).height(17.u), color = Muted)
    entry.keep("row:episodes:$season") { LazyListState(list.focusIndex) }
    CardRow("episodes:$season", null, SafeX) {
        itemsIndexed(list.items, { _, e -> e.id }) { _, e ->
            CardView(e, Modifier.remembered("episode:${e.id}"), width = 18.u, text = true) { app.go(Screen.Player(e.id, false)) }
        }
    }
}

/** Extras (Staffel 0) als eigene Zeile unter den Folgen; leer, wenn es keine gibt. */
@Composable
private fun ExtrasRow(series: String, season: String) {
    val app = LocalApp.current
    val state = loaded("extras:$season") { app.api.episodes(series, season) }
    val list = state.value?.items?.takeIf { it.isNotEmpty() } ?: return
    CardRow("extras:$season", "Extras (${list.size})", SafeX) {
        itemsIndexed(list, { _, e -> e.id }) { _, e ->
            CardView(e, Modifier.remembered("extra:${e.id}"), width = 18.u, text = true) { app.go(Screen.Player(e.id, false)) }
        }
    }
}

@Composable
private fun PersonView(p: Person, onClick: () -> Unit) {
    Column(Modifier.width(9.u), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(onClick, Modifier.size(7.6.u).remembered("person:${p.id}"), shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, SurfaceColor, TextColor), scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.dp, Color.White), shape = CircleShape))) {
            Picture(p.image, 200, p.name.take(1), Modifier.fillMaxSize().clip(CircleShape))
        }
        Label(p.name, Modifier.padding(top = .7.u), 1.2f, TextColor, FontWeight.Normal, 1, TextAlign.Center)
        Label(p.role.orEmpty(), size = 1.1f, color = Muted, align = TextAlign.Center)
    }
}

/** Empfehlen: ein anderes Profil wählen; der Titel steht dort dann auf der Startseite. */
@Composable
private fun RecommendDialog(itemId: String, name: String, close: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var others by remember { mutableStateOf<List<com.haesslicherbob.exflix.data.Profile>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) {
        try { others = app.api.profiles().filter { it.id != app.profile?.id } } catch (e: ApiError) { error = e.message }
    }
    LaunchedEffect(others, error) { if (others != null || error != null) focusSoon(focus) }
    androidx.compose.ui.window.Dialog(close) {
        Column(Modifier.width(44.u).background(Panel, androidx.compose.foundation.shape.RoundedCornerShape(8.dp)).padding(2.4.u), Arrangement.spacedBy(.6.u)) {
            Heading("„$name“ empfehlen an …", size = 2f, lines = 2)
            val list = others
            if (error != null) Label(error!!, color = TextColor, lines = 3)
            else if (list == null) Label("Wird geladen …", color = Muted)
            else if (list.isEmpty()) Label("Es gibt kein anderes Profil.", color = TextColor)
            else for ((n, p) in list.withIndex()) MenuItem(p.name, if (n == 0) Modifier.focusRequester(focus) else Modifier) {
                scope.launch {
                    try { Toast.makeText(context, app.api.recommend(itemId, p.id).message, Toast.LENGTH_LONG).show(); close() }
                    catch (e: ApiError) { Toast.makeText(context, e.message, Toast.LENGTH_LONG).show() }
                }
            }
        }
    }
}
