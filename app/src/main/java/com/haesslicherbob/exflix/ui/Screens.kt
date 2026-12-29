package com.haesslicherbob.exflix.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import com.haesslicherbob.exflix.data.HomeLayout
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.core.graphics.toColorInt
import com.haesslicherbob.exflix.BuildConfig
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.ItemList
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Images
import com.haesslicherbob.exflix.data.Profile
import com.haesslicherbob.exflix.data.WishList
import com.haesslicherbob.exflix.data.WishSearch
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun TextInput(text: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, type: KeyboardType = KeyboardType.Text, onDone: () -> Unit = {}) {
    var focused by remember { mutableStateOf(false) }
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    BasicTextField(text, onChange, modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = hint }
        // Die Pfeiltasten verlassen das Feld; getippt und verbessert wird mit der Bildschirmtastatur.
        .onPreviewKeyEvent {
            val to = when (it.key) {
                Key.DirectionUp -> FocusDirection.Up; Key.DirectionDown -> FocusDirection.Down
                Key.DirectionLeft -> FocusDirection.Left; Key.DirectionRight -> FocusDirection.Right
                else -> null
            }
            if (to != null && it.type == KeyEventType.KeyDown) manager.moveFocus(to)
            to != null
        },
        textStyle = TextStyle(TextColor, 17.sp), singleLine = true, cursorBrush = SolidColor(Accent),
        keyboardOptions = KeyboardOptions(keyboardType = type, imeAction = ImeAction.Search, autoCorrectEnabled = false),
        keyboardActions = KeyboardActions(onAny = { keyboard?.hide(); onDone(); manager.moveFocus(FocusDirection.Down) })) { field ->
        Box(Modifier.height(4.4.u).background(SurfaceColor, Corner).border(2.5.dp, if (focused) Color.White else Color(0xFF2C2C32), Corner).padding(horizontal = 1.5.u), Alignment.CenterStart) {
            if (text.isEmpty()) Label(hint, size = 1.7f, color = Muted)
            field()
        }
    }
}

// ---- Server ------------------------------------------------------------------

@Composable
fun ServerScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(app.server) }
    var message by remember { mutableStateOf("") }
    val connect: () -> Unit = {
        message = "Verbindung wird geprüft …"
        scope.launch {
            message = try {
                val url = Api.serverUrl(address)?.toString() ?: throw ApiError(Api.addressError(address) ?: "Das ist keine gültige Adresse", 0)
                Api(url).status()
                app.connect(url.trimEnd('/'))
                ""
            } catch (e: ApiError) { e.message.orEmpty() }
        }
    }
    InitialFocus("connect")
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Brand(stringResource(R.string.app_name), 4f)
        Spacer(Modifier.height(3.u))
        Heading("Adresse des Servers", size = 1.8f)
        Spacer(Modifier.height(1.2.u))
        TextInput(address, { address = it }, "http://…", Modifier.width(44.u), KeyboardType.Uri, connect)
        Spacer(Modifier.height(1.6.u))
        TvButton("Verbinden", Modifier.remembered("connect"), R.drawable.ic_check, primary = true, onClick = connect)
        Label(message, Modifier.padding(top = 1.6.u).height(2.4.u), color = TextColor)
        Label("App-Version ${BuildConfig.VERSION_NAME}", size = 1.1f, color = Muted)
    }
}

// ---- Gerät freigeben ---------------------------------------------------------

/** Neues Gerät: zeigt einen Code, den ein Administrator im Medienlotsen eingibt. Getippt wird am Fernseher nichts. */
@Composable
fun DeviceScreen() {
    val app = LocalApp.current
    var code by remember { mutableStateOf("…") }
    var message by remember { mutableStateOf("Code wird angefordert …") }
    var round by remember { mutableStateOf(0) }
    LaunchedEffect(round, app.api) {
        try {
            val start = app.api.authStart(android.os.Build.MODEL?.take(40) ?: "Fernseher")
            code = start.code
            message = "Gib diesen Code im Medienlotsen unter „Geräte“ ein. Danach geht es hier von selbst weiter."
            val until = android.os.SystemClock.elapsedRealtime() + start.expiresIn * 1000L
            while (true) {
                kotlinx.coroutines.delay(start.interval.coerceAtLeast(1) * 1000L)
                val r = try { app.api.authPoll(start.poll) } catch (e: ApiError) { if (e.status == 0) null else throw e }
                if (r?.status == "ok" && r.token != null) { app.pairWith(r.token); return@LaunchedEffect }
                if ((r != null && r.status != "wartet") || android.os.SystemClock.elapsedRealtime() > until) {
                    code = "—"; message = "Der Code ist abgelaufen."; return@LaunchedEffect
                }
            }
        } catch (e: ApiError) { code = "—"; message = e.message.orEmpty() }
    }
    InitialFocus("device-new")
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Brand(stringResource(R.string.app_name), 4f)
        Spacer(Modifier.height(3.u))
        Heading("Gerät freigeben", size = 2.4f)
        Spacer(Modifier.height(1.6.u))
        Heading(code, size = 6f)
        Label(message, Modifier.padding(vertical = 1.6.u), color = TextColor, align = TextAlign.Center, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(1.2.u)) {
            TvButton("Neuer Code", Modifier.remembered("device-new"), small = true) { round++ }
            TvButton("Server ändern", Modifier.remembered("device-server"), small = true) { app.go(Screen.Server) }
        }
        Label("App-Version ${BuildConfig.VERSION_NAME}", Modifier.padding(top = 1.6.u), size = 1.1f, color = Muted)
    }
}

// ---- Profile -----------------------------------------------------------------

@Composable
fun ProfileScreen() {
    val app = LocalApp.current
    val state = loaded("profiles") { app.api.profiles() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var note by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        if (state.value == null) Box(Modifier.height(30.u)) { Content(state) {} }
        state.value?.let { list ->
            InitialFocus("profile:" + (app.profile?.id?.takeIf { id -> list.any { it.id == id } } ?: list.firstOrNull()?.id))
            Heading("Wer schaut?", size = 3.6f)
            Spacer(Modifier.height(3.u))
            LazyRow(contentPadding = PaddingValues(SafeX, 1.u), horizontalArrangement = Arrangement.spacedBy(3.u)) {
                items(list, { it.id }) { p ->
                    var focused by remember { mutableStateOf(false) }
                    Column(Modifier.width(13.u), horizontalAlignment = Alignment.CenterHorizontally) {
                        Surface({ if (p.pin && p.id != app.profile?.id) app.go(Screen.Pin(p)) else app.choose(p) }, Modifier.size(13.u).onFocusChanged { focused = it.isFocused }.remembered("profile:${p.id}").semantics { contentDescription = p.name },
                            shape = ClickableSurfaceDefaults.shape(Corner),
                            colors = runCatching { Color(p.color.toColorInt()) }.getOrDefault(SurfaceColor).let { ClickableSurfaceDefaults.colors(it, TextColor, it, TextColor) },
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.06f),
                            border = ClickableSurfaceDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(3.5.dp, Color.White), shape = Corner))) {
                            if (p.avatar != null) Picture(p.avatar, 400, p.initial, Modifier.fillMaxSize())
                            else Heading(p.initial, Modifier.align(Alignment.Center), 5f)
                        }
                        Label(p.name, Modifier.padding(top = 1.2.u), 1.6f, if (focused) TextColor else Muted, align = TextAlign.Center)
                    }
                }
            }
        }
        Spacer(Modifier.height(4.u))
        Row(horizontalArrangement = Arrangement.spacedBy(1.2.u)) {
            TvButton("Server ändern", Modifier.remembered("server"), small = true) { app.go(Screen.Server) }
            TvButton("Design: ${Design.look.label}", Modifier.remembered("design"), small = true) { app.nextDesign() }
            if (compass) TvButton("Helligkeit: ${Design.brightness.label}", Modifier.remembered("brightness"), small = true) { app.nextBrightness() }
            TvButton("Nach Update suchen", Modifier.remembered("update"), small = true) {
                if (note == "Suche läuft …") return@TvButton
                note = "Suche läuft …"
                scope.launch {
                    note = try { app.findUpdate(context)?.let { app.go(Screen.Update(it)); "" } ?: "Die App ist aktuell (Version ${BuildConfig.VERSION_NAME})." }
                    catch (e: ApiError) { e.message.orEmpty() }
                }
            }
        }
        Label(note, Modifier.padding(top = 1.2.u).height(2.4.u), color = TextColor)
    }
}

// ---- PIN ---------------------------------------------------------------------

/** Wechsel in ein geschütztes Profil: Ziffernblock für die Fernbedienung, geprüft wird auf dem Server. */
@Composable
fun PinScreen(profile: Profile) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val submit: () -> Unit = {
        if (pin.isNotEmpty() && !busy) {
            busy = true
            scope.launch {
                try {
                    val r = app.api.checkPin(profile.id, pin)
                    if (r.ok) app.choose(profile) else { message = r.message ?: "Falsche PIN."; pin = "" }
                } catch (e: ApiError) { message = e.message.orEmpty(); pin = "" }
                busy = false
            }
        }
    }
    InitialFocus("pin:5")
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Heading("PIN für ${profile.name}", size = 2.8f)
        Spacer(Modifier.height(1.6.u))
        Label(if (pin.isEmpty()) "–" else "•".repeat(pin.length), size = 3.2f, color = TextColor, align = TextAlign.Center)
        Label(message, Modifier.padding(vertical = 1.u).height(2.4.u), color = TextColor)
        for (row in listOf("123", "456", "789")) {
            Row(horizontalArrangement = Arrangement.spacedBy(1.u), modifier = Modifier.padding(bottom = 1.u)) {
                for (d in row) TvButton(d.toString(), Modifier.width(7.u).remembered("pin:$d")) { if (pin.length < 12) pin += d }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(1.u)) {
            TvButton("←", Modifier.width(7.u).remembered("pin:back"), iconOnly = false) { pin = pin.dropLast(1) }
            TvButton("0", Modifier.width(7.u).remembered("pin:0")) { if (pin.length < 12) pin += "0" }
            TvButton("OK", Modifier.width(7.u).remembered("pin:ok"), primary = true, onClick = submit)
        }
    }
}

// ---- Favoriten ---------------------------------------------------------------

@Composable
fun FavoritesScreen(watchlist: Boolean = false) {
    val app = LocalApp.current
    val state = loaded(if (watchlist) "watchlist" else "favorites") { if (watchlist) app.api.watchlist() else app.api.favorites() }
    Content(state) { list ->
        InitialFocus(list.rows.firstOrNull()?.let { "${it.id}:${it.items.first().id}" } ?: "none", list.rows.isNotEmpty())
        LazyVerticalGrid(GridCells.Fixed(7), Modifier.fillMaxSize(), LocalEntry.current.keep("grid") { LazyGridState() },
            PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(1.u)) {
            item("head", { GridItemSpan(maxLineSpan) }) { Heading("Meine Liste", size = 2.8f) }
            list.message?.let { item("message", { GridItemSpan(maxLineSpan) }) { Label(it, color = TextColor, lines = 2) } }
            for (row in list.rows) {
                item("title:${row.id}", { GridItemSpan(maxLineSpan) }) { Heading(row.title, size = 1.7f) }
                items(row.items, { "${row.id}:${it.id}" }) { c ->
                    CardView(c, Modifier.remembered("${row.id}:${c.id}"), width = 10.8.u, poster = true) { app.go(c.screen()) }
                }
            }
        }
    }
}

/** „Zuletzt gesehen“: Filme und Serien, jüngste zuerst; die Marke auf dem Bild sagt, wann. */
@Composable
fun HistoryScreen() {
    val app = LocalApp.current
    val state = loaded("history") { app.api.history() }
    Content(state) { list ->
        InitialFocus(list.items.firstOrNull()?.id ?: "none", list.items.isNotEmpty())
        LazyVerticalGrid(GridCells.Fixed(7), Modifier.fillMaxSize(), LocalEntry.current.keep("grid") { LazyGridState() },
            PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(1.u)) {
            item("head", { GridItemSpan(maxLineSpan) }) { Heading("Zuletzt gesehen", size = 2.8f) }
            list.message?.let { item("message", { GridItemSpan(maxLineSpan) }) { Label(it, color = TextColor, lines = 2) } }
            items(list.items, { it.id }) { c ->
                CardView(c, Modifier.remembered("history:${c.id}"), width = 10.8.u, poster = true) { app.go(c.screen()) }
            }
        }
    }
}

// ---- Wünsche -----------------------------------------------------------------

/** Wunschliste: Titel suchen und wünschen; entschieden wird im Medienlotsen. */
@Composable
fun WishesScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var text by entry.keep("text") { mutableStateOf("") } as MutableState<String>
    var hits by entry.keep("hits") { mutableStateOf<WishSearch?>(null) } as MutableState<WishSearch?>
    var searched by entry.keep("searched") { mutableStateOf("") } as MutableState<String>
    var mine by entry.keep("mine") { mutableStateOf<WishList?>(null) } as MutableState<WishList?>
    InitialFocus("input")
    LaunchedEffect(Unit) { if (mine == null) mine = try { app.api.wishes() } catch (e: ApiError) { WishList(emptyList(), e.message) } }
    LaunchedEffect(text) {
        val query = text.trim()
        if (query == searched) return@LaunchedEffect
        if (query.isEmpty()) { hits = null; searched = ""; return@LaunchedEffect }
        delay(500)
        hits = try { app.api.wishSearch(query) } catch (e: ApiError) { WishSearch(emptyList(), e.message) }
        searched = query
    }
    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
    val channels by androidx.compose.runtime.produceState(emptyList<com.haesslicherbob.exflix.data.LiveChannel>()) { if (evening) value = runCatching { app.api.live().channels }.getOrDefault(emptyList()) }
    LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxSize(), entry.keep("grid") { LazyGridState() },
        PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
        item("head", { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                TextInput(text, { text = it }, "Titel suchen, den du gern hättest", Modifier.width(52.u).remembered("input"))
            }
        }
        hits?.message?.let { item("message", { GridItemSpan(maxLineSpan) }) { Heading(it, Modifier.padding(vertical = 1.u)) } }
        items(hits?.items.orEmpty(), { "hit:${it.kind}:${it.tmdbId}" }) { h ->
            val label = when { h.itemId != null -> "In der Bibliothek"; h.wished -> "Schon gewünscht"; else -> "Wünschen" }
            val c = Card(id = "w${h.tmdbId}", type = if (h.kind == "series") "series" else "movie", title = h.title,
                subtitle = listOfNotNull(h.year?.toString(), label).joinToString(" · "), images = Images(card = h.image, poster = h.image))
            CardView(c, Modifier.remembered("hit:${h.kind}:${h.tmdbId}"), width = 12.8.u, poster = true, text = true) {
                when {
                    h.itemId != null -> app.go(Screen.Title(h.itemId))
                    h.wished -> toast("Das hast du dir schon gewünscht")
                    else -> scope.launch {
                        try {
                            mine = app.api.wishAdd(h)
                            hits = hits?.copy(items = hits!!.items.map { if (it.tmdbId == h.tmdbId && it.kind == h.kind) it.copy(wished = true) else it })
                            toast("„${h.title}“ gewünscht")
                        } catch (e: ApiError) { toast(e.message.orEmpty()) }
                    }
                }
            }
        }
        item("mine-title", { GridItemSpan(maxLineSpan) }) { Heading("Deine Wünsche", Modifier.padding(top = 2.u), size = 1.7f) }
        mine?.takeIf { it.items.isEmpty() }?.message?.let { item("mine-empty", { GridItemSpan(maxLineSpan) }) { Label(it, color = Muted) } }
        for (w in mine?.items.orEmpty()) item("wish:${w.id}", { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.focusGroup(), Arrangement.spacedBy(2.u), Alignment.CenterVertically) {
                Label("${w.title}${w.year?.let { " ($it)" } ?: ""}", Modifier.width(34.u), 1.6f, TextColor)
                val ready = w.status == "verfuegbar"
                Label(listOf(if (ready) "✓ ${w.statusText}" else w.statusText, w.note).filter { it.isNotEmpty() }.joinToString(" · "), Modifier.width(30.u), 1.4f, if (ready) TextColor else Muted)
                if (w.itemId != null) TvButton(if (ready) "Jetzt ansehen" else "Öffnen", Modifier.remembered("wish:${w.id}"), small = true) { app.go(Screen.Title(w.itemId)) }
                else TvButton("Zurückziehen", Modifier.remembered("wish:${w.id}"), small = true) {
                    scope.launch { try { mine = app.api.wishRemove(w.id) } catch (e: ApiError) { toast(e.message.orEmpty()) } }
                }
            }
        }
    }
}

// ---- Suche -------------------------------------------------------------------

@Composable
fun SearchScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    var text by entry.keep("text") { mutableStateOf("") } as MutableState<String>
    var result by entry.keep("result") { mutableStateOf<ItemList?>(null) } as MutableState<ItemList?>
    var searched by entry.keep("searched") { mutableStateOf("") } as MutableState<String>
    InitialFocus("input")
    LaunchedEffect(text) {
        val query = text.trim()
        if (query == searched) return@LaunchedEffect
        if (query.isEmpty()) { result = null; searched = ""; return@LaunchedEffect }
        delay(400)
        result = try { app.api.search(query) } catch (e: ApiError) { ItemList(emptyList(), e.message) }
        searched = query
    }
    val channels by androidx.compose.runtime.produceState(emptyList<com.haesslicherbob.exflix.data.LiveChannel>()) { if (evening) value = runCatching { app.api.live().channels }.getOrDefault(emptyList()) }
    LazyVerticalGrid(GridCells.Fixed(6), Modifier.fillMaxSize(), entry.keep("grid") { LazyGridState() },
        PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
        item("head", { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                TextInput(text, { text = it }, "Film oder Serie suchen", Modifier.width(52.u).remembered("input"))
            }
        }
        // Abendlicht: eine Suche für Mediathek und Live-TV; Sender stehen vor den Titeln.
        if (evening) {
            val hits = LiveSearch.match(channels, text)
            if (hits.isNotEmpty()) item("live", { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(.8.u)) {
                    Heading("Live-TV", size = 1.6f)
                    androidx.compose.foundation.lazy.LazyRow(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(1.u)) {
                        items(hits, { it.id }) { c ->
                            Surface({ app.liveOrder = hits.map { it.id }; app.go(Screen.LivePlayer(c.id)) }, Modifier.width(24.u).height(6.u).remembered("live:${c.id}"),
                                shape = ClickableSurfaceDefaults.shape(Corner), colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, Color.White, Color(0xFF111111)),
                                scale = ClickableSurfaceDefaults.scale(focusedScale = 1.04f)) {
                                Column(Modifier.fillMaxSize().padding(1.2.u, .6.u), Arrangement.Center) {
                                    Label(c.name, weight = FontWeight.Bold)
                                    c.now?.let { Label(it.title, size = 1.2f, color = Muted) }
                                }
                            }
                        }
                    }
                }
            }
        }
        result?.message?.let { item("message", { GridItemSpan(maxLineSpan) }) { Heading(it, Modifier.padding(vertical = 1.u)) } }
        items(result?.items.orEmpty(), { it.id }) { c ->
            CardView(c, Modifier.remembered("card:${c.id}"), width = 12.8.u) { app.go(c.screen()) }
        }
    }
}


/** „Startseite anpassen“: Zeilen ein- und ausblenden, gespeicherte Filter-Zeilen löschen. Gilt je Profil. */
@Composable
fun HomeLayoutScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val scope = rememberCoroutineScope()
    var layout by entry.keep("layout") { mutableStateOf<HomeLayout?>(null) } as MutableState<HomeLayout?>
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) { if (layout == null) try { layout = app.api.homeLayout() } catch (e: ApiError) { error = e.message } }
    InitialFocus("row:first")
    LazyColumn(Modifier.fillMaxSize(), entry.keep("list") { androidx.compose.foundation.lazy.LazyListState() }, PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(.6.u)) {
        item("head") { Heading("Startseite anpassen", size = 2.6f) }
        item("hint") { Label("Gilt für dieses Profil. Eigene Zeilen entstehen in Filme oder Serien mit „Als Zeile speichern“.", Modifier.padding(bottom = 1.u), 1.3f, Muted, lines = 2) }
        error?.let { item("error") { Heading(it) } }
        val rows = layout?.rows.orEmpty()
        itemsIndexed(rows, { _, r -> r.id }) { i, r ->
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
                TvButton(r.title + if (r.hidden) "  ·  ausgeblendet" else "", Modifier.width(60.u).remembered(if (i == 0) "row:first" else "row:${r.id}"), if (r.hidden) null else R.drawable.ic_check, selected = !r.hidden) {
                    scope.launch {
                        try { layout = app.api.homeLayoutSet(rows.filter { if (it.id == r.id) !it.hidden else it.hidden }.map { it.id }) } catch (e: ApiError) { error = e.message }
                    }
                }
                if (r.custom) TvButton("Löschen", Modifier.remembered("del:${r.id}"), R.drawable.ic_close, small = true) {
                    scope.launch { try { layout = app.api.homeFilterDelete(r.id.removePrefix("f-")) } catch (e: ApiError) { error = e.message } }
                }
            }
        }
        if (layout != null && rows.isEmpty()) item("none") { Label("Noch keine Zeilen.", color = Muted) }
    }
}
