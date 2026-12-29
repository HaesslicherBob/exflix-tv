package com.haesslicherbob.exflix.ui

import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Filter
import com.haesslicherbob.exflix.data.LibraryOptions
import com.haesslicherbob.exflix.data.Option
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val COLUMNS = 7
private const val PAGE = 63

/** Auswahl und geladene Seiten. Welche Filter es gibt, weiß nur der Server. */
class LibraryState(private val api: Api, private val kind: String, genre: String?, first: LibraryOptions) {
    var options by mutableStateOf(first)
    var sort by mutableStateOf(first.sorts.first())
    var order by mutableStateOf(sort.defaultOrder)
    var letter by mutableStateOf<String?>(null)
    val filters = mutableStateMapOf<String, List<Option>>().apply { if (genre != null) put("genre", listOf(Option(genre, genre))) }
    var query by mutableStateOf(0) // steigt bei jeder Änderung, lädt von vorn

    val cards = mutableStateListOf<Card>()
    var totalText by mutableStateOf("")
    var message by mutableStateOf<String?>(null)
    private var next: Int? = 0
    private var busy = false
    var loaded = -1
        private set

    /** Die gewählten Filter als Abfrage (`f=filter:wert`). */
    fun filterQuery(): List<Pair<String, String?>> = filters.flatMap { (id, values) -> values.map { "f" to "$id:${it.id}" } }

    val library: String? get() = filters["library"]?.firstOrNull()?.id
    val count: Int get() = filters.values.sumOf { it.size }

    suspend fun load(restart: Boolean) {
        val start = if (restart) 0 else next ?: return
        if (busy && !restart) return
        busy = true
        val mine = query
        try {
            val page = api.library(kind, listOf("sort" to sort.id, "order" to order, "letter" to letter, "start" to "$start", "limit" to "$PAGE") +
                filterQuery())
            if (mine != query) return
            if (restart) cards.clear()
            val known = cards.mapTo(HashSet()) { it.id }
            cards += page.items.filter { known.add(it.id) }
            next = page.nextStart
            totalText = page.totalText
            message = page.message
            loaded = mine
        } catch (e: ApiError) {
            if (mine == query && restart) { cards.clear(); message = e.message; loaded = mine }
        } finally {
            if (mine == query) busy = false
        }
    }

    suspend fun toggle(filter: Filter, option: Option) {
        val now = filters[filter.id].orEmpty()
        val had = now.any { it.id == option.id }
        val after = if (had) now.filter { it.id != option.id } else if (filter.multi) now + option else listOf(option)
        if (after.isEmpty()) filters.remove(filter.id) else filters[filter.id] = after
        if (filter.id == "library") switchLibrary()
        query++
    }

    suspend fun reset() {
        val other = library != null
        filters.clear()
        letter = null
        if (other) switchLibrary()
        query++
    }

    /** Andere Bibliothek, andere Genres und Jahre: Unpassendes fällt weg. */
    private suspend fun switchLibrary() {
        val fresh = try { api.options(kind, library) } catch (e: ApiError) { return }
        options = fresh
        for ((id, values) in filters.toMap()) {
            val filter = fresh.filters.find { it.id == id }
            val fits = values.filter { v -> filter != null && (filter.searchable || filter.options.any { it.id == v.id }) }
            if (fits.isEmpty()) filters.remove(id) else filters[id] = fits
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun LibraryScreen(kind: String, genre: String?) {
    val app = LocalApp.current
    val entry = LocalEntry.current
    Content(loaded("options") { app.api.options(kind, null) }) { first ->
        val state = entry.keep("library") { LibraryState(app.api, kind, genre, first) }
        val grid = entry.keep("grid") { LazyGridState() }
        val scope = rememberCoroutineScope()
        var drawer by remember { mutableStateOf<String?>(null) } // "sort", "filter"
        var surprise by remember { mutableStateOf(false) }
        val context = LocalContext.current
        var toastText by remember { mutableStateOf("") }
        InitialFocus("sort")
        LaunchedEffect(state.query) { if (state.loaded != state.query) state.load(true) }
        LaunchedEffect(grid) {
            snapshotFlow { (grid.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) to state.cards.size }
                .collect { (last, size) -> if (size > 0 && last > size - 3 * COLUMNS) state.load(false) }
        }

        LazyVerticalGrid(GridCells.Fixed(COLUMNS), Modifier.fillMaxSize().focusProperties { canFocus = drawer == null }, grid,
            PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(1.u)) {
            item("head", { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.focusRestorer().focusGroup(), Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
                    Heading(state.options.title, size = 2.6f)
                    Label(state.totalText, Modifier.weight(1f).padding(start = .6.u), 1.4f, Muted)
                    TvButton("${state.sort.label} ${if (state.order == "asc") "↑" else "↓"}", Modifier.remembered("sort"), R.drawable.ic_sort) { drawer = "sort" }
                    TvButton(if (state.count > 0) "Filter (${state.count})" else "Filter", Modifier.remembered("filter"), R.drawable.ic_filter) { drawer = "filter" }
                    TvButton("Überrasch mich", Modifier.remembered("surprise"), R.drawable.ic_dice) { surprise = true }
                    if (state.count > 0) TvButton("Als Zeile speichern", Modifier.remembered("saverow"), R.drawable.ic_bookmark) {
                        scope.launch {
                            val name = "${state.options.title}: ${state.filters.values.flatten().joinToString(", ") { it.label }}".take(40)
                            val ok = try { app.api.homeFilterAdd(name, kind, state.filterQuery().map { it.second.orEmpty() }, state.sort.id); true } catch (e: ApiError) { toastText = e.message ?: "Das hat nicht geklappt"; false }
                            if (ok) toastText = "Gespeichert: „$name“ erscheint auf der Startseite"
                            Toast.makeText(context, toastText, Toast.LENGTH_LONG).show()
                        }
                    }
                    if (state.count > 0 || state.letter != null) TvButton("Zurücksetzen", Modifier.remembered("reset"), R.drawable.ic_close) {
                        entry.focusKey = "filter"; entry.restoreFocus = true
                        scope.launch { state.reset() }
                    }
                }
            }
            item("letters", { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.fillMaxWidth().focusRestorer().focusGroup(), Arrangement.SpaceBetween) {
                    for (l in state.options.letters) Surface({ state.letter = l.takeIf { it != state.letter }; state.query++ },
                        Modifier.size(2.7.u).remembered("letter:$l"), shape = ClickableSurfaceDefaults.shape(Corner),
                        colors = ClickableSurfaceDefaults.colors(if (l == state.letter) Accent else Color.Transparent, if (l == state.letter) TextColor else Muted, Color.White, Color(0xFF111111)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) { Label(l, Modifier.align(Alignment.Center), weight = FontWeight.SemiBold) }
                }
            }
            state.message?.let { item("message", { GridItemSpan(maxLineSpan) }) { Heading(it, Modifier.padding(vertical = 2.u)) } }
            itemsIndexed(state.cards, { _, c -> c.id }) { _, c ->
                CardView(c, Modifier.remembered("card:${c.id}"), width = 10.8.u, poster = true) { app.go(Screen.Title(c.id)) }
            }
        }
        if (surprise) SurpriseDialog(kind, state) { surprise = false; entry.focusKey = "surprise"; entry.restoreFocus = true }
        drawer?.let { which ->
            Drawer(state, kind, which) {
                entry.focusKey = which
                drawer = null
                entry.restoreFocus = true
            }
        }
    }
}

/** Überrasch mich: ein zufälliger Titel mit den gewählten Filtern (zuerst Ungesehenes); „Nochmal“ zieht neu. */
@Composable
private fun SurpriseDialog(kind: String, state: LibraryState, close: () -> Unit) {
    val app = LocalApp.current
    var card by remember { mutableStateOf<Card?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var round by remember { mutableIntStateOf(0) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(round) {
        try { card = app.api.surprise(kind, state.filterQuery()); error = null } catch (e: ApiError) { error = e.message }
    }
    LaunchedEffect(card, error) { if (card != null || error != null) focusSoon(focus) }
    Dialog(close) {
        Column(Modifier.width(60.u).background(Color(0xFF18181B), RoundedCornerShape(8.dp)).padding(2.4.u), Arrangement.spacedBy(1.u)) {
            Heading("Überrasch mich", size = 2.2f)
            val c = card
            if (c != null) {
                Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(1.6.u)) {
                    Picture(c.images.poster ?: c.images.card, 300, c.title, Modifier.width(13.u).height(19.5.u).clip(Corner))
                    Column(Modifier.weight(1f), Arrangement.spacedBy(.5.u)) {
                        Heading(c.title, size = 2f, lines = 2)
                        Label((listOfNotNull(c.subtitle) + c.meta).joinToString(" · "), color = Muted)
                        c.overview?.let { Label(it, Modifier.padding(top = .4.u), 1.3f, lines = 6) }
                    }
                }
                Row(Modifier.padding(top = .6.u).focusGroup(), Arrangement.spacedBy(1.u)) {
                    TvButton(c.playLabel, Modifier.focusRequester(focus), R.drawable.ic_play, primary = true) { close(); app.go(Screen.Player(c.id, false, null)) }
                    TvButton("Mehr Infos", icon = R.drawable.ic_info) { close(); app.go(Screen.Title(c.id)) }
                    TvButton("Nochmal", icon = R.drawable.ic_dice) { round++ }
                }
            } else if (error != null) {
                Label(error!!, color = TextColor, lines = 3)
                TvButton("Schließen", Modifier.focusRequester(focus), R.drawable.ic_close) { close() }
            } else Label("Wird gesucht …", color = Muted)
        }
    }
}

/** Menü am rechten Rand: Sortierung, Filterliste oder die Werte eines Filters. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Drawer(state: LibraryState, kind: String, which: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf<Filter?>(null) }
    var last by remember { mutableStateOf<String?>(null) }
    val filter = open?.let { o -> state.options.filters.find { it.id == o.id } ?: o }
    BackHandler { if (filter != null) { last = filter.id; open = null } else close() }
    Box(Modifier.fillMaxSize().background(Color(0x8C000000))) {
        Column(Modifier.align(Alignment.CenterEnd).width(36.u).fillMaxHeight().background(Color(0xFF18181B)).padding(2.u, 2.4.u)
            .focusProperties { onExit = { cancelFocusChange() } }.focusGroup(), Arrangement.spacedBy(1.u)) {
            if (which == "sort") {
                Heading("Sortieren", size = 2.2f)
                val focus = remember { FocusRequester() }
                LazyColumn(Modifier.weight(1f)) {
                    items(state.options.sorts, { it.id }) { s ->
                        MenuItem(s.label, if (s.id == state.sort.id) Modifier.focusRequester(focus) else Modifier, s.id == state.sort.id) {
                            state.sort = s; state.order = s.defaultOrder; state.query++; close()
                        }
                    }
                    item("order") { Heading("Reihenfolge", Modifier.padding(top = 1.u, bottom = .6.u)) }
                    items(listOf("asc" to "Aufsteigend", "desc" to "Absteigend"), { it.first }) { (id, text) ->
                        MenuItem(text, checked = id == state.order) { state.order = id; state.query++; close() }
                    }
                }
                LaunchedEffect(Unit) { focusSoon(focus) }
            } else if (filter == null) {
                Heading("Filter", size = 2.2f)
                val focus = remember { FocusRequester() }
                val first = last ?: state.options.filters.first().id
                LazyColumn(Modifier.weight(1f)) {
                    items(state.options.filters, { it.id }) { f ->
                        MenuItem(f.label, if (f.id == first) Modifier.focusRequester(focus) else Modifier,
                            value = state.filters[f.id]?.joinToString(", ") { it.label } ?: "Alle") { open = f }
                    }
                }
                LaunchedEffect(Unit) { focusSoon(focus) }
            } else {
                Heading(filter.label, size = 2.2f)
                val focus = remember(filter.id) { FocusRequester() }
                var found by remember(filter.id) { mutableStateOf(if (filter.searchable) emptyList() else filter.options) }
                if (filter.searchable) {
                    var text by remember { mutableStateOf("") }
                    val api = LocalApp.current.api
                    TextInput(text, { text = it }, "${filter.label} suchen", Modifier.fillMaxWidth().focusRequester(focus))
                    LaunchedEffect(text) {
                        delay(300)
                        try { found = api.findOptions(kind, filter.id, text.trim(), state.library) } catch (_: ApiError) { }
                    }
                } else if (filter.id == "library") found = filter.options
                val chosen = state.filters[filter.id].orEmpty()
                val shown = if (filter.searchable) chosen + found.filter { f -> chosen.none { it.id == f.id } } else found
                LazyColumn(Modifier.weight(1f)) {
                    items(shown.size, { shown[it].id }) { n ->
                        val o = shown[n]
                        MenuItem(o.label, if (n == 0 && !filter.searchable) Modifier.focusRequester(focus) else Modifier, chosen.any { it.id == o.id }) {
                            scope.launch { state.toggle(filter, o) }
                        }
                    }
                }
                LaunchedEffect(filter.id) { focusSoon(focus) }
            }
        }
    }
}

suspend fun focusSoon(focus: FocusRequester) {
    repeat(10) {
        if (runCatching { focus.requestFocus() }.isSuccess) return
        delay(40)
    }
}
