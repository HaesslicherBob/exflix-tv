package com.haesslicherbob.exflix.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.MOVIES
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.SERIES
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Profile
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Design „Kompass“: Rahmen wie üblich (Seitenmenü), aber die Startseite fragt zuerst und zeigt dann Vorschläge. */
object KompassSkin : Skin {
    @Composable override fun Frame(screen: Screen, content: @Composable () -> Unit) {
        // „Nach Uhrzeit“ braucht die aktuelle Stunde.
        LaunchedEffect(Unit) { while (true) { Design.hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY); delay(60_000) } }
        MenuFrame(screen, content)
    }
    @Composable override fun Start(kind: String?) = if (kind == null) KompassScreen() else StartScreen(kind)
}

enum class Phase { Ask, Genres, Pin, Loading, Results, Notice, Vote }

/** Zustand des Fragebogens; bleibt im Stapel liegen, damit „Zurück“ aus der Detailseite die Vorschläge wieder zeigt. */
class KompassState {
    var choice by mutableStateOf(Choice())
    var who by mutableStateOf<Set<String>>(emptySet())
    var genreNames by mutableStateOf<List<String>>(emptyList())
    var phase by mutableStateOf(Phase.Ask)
    var picks by mutableStateOf<List<Pick>>(emptyList())
    var message by mutableStateOf("")
    var pinFor by mutableStateOf<Profile?>(null)
    var pinMessage by mutableStateOf("")
    var names by mutableStateOf<List<String>>(emptyList())
    var limited by mutableStateOf(false)
    var heading by mutableStateOf<String?>(null)
    var voteIdx by mutableStateOf(0)
    val votes = mutableListOf<String>()
    val unlocked = mutableSetOf<String>()               // per PIN freigeschaltet, werden beim Verlassen wieder gesperrt
    var ranked: List<Pick> = emptyList()
    val seen = mutableSetOf<String>()
    var others: List<String> = emptyList()
}

@Composable
fun KompassScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    val scope = rememberCoroutineScope()
    val me = app.profile ?: return
    val st = entry.keep("kompass") { KompassState().also { it.who = setOf(me.id) } }
    val profiles = loaded("kompass-profiles") { app.api.profiles() }.value.orEmpty().ifEmpty { listOf(me) }
    val home = loaded("kompass-home") { app.api.home() }.value
    val api = app.api
    // Alle Genres des Katalogs (Filme + Serien) für die Genre-Regeln
    LaunchedEffect(Unit) {
        if (st.genreNames.isEmpty()) st.genreNames = listOf(MOVIES, SERIES).flatMap { k -> runCatching { api.options(k, null) }.getOrNull()?.filters?.firstOrNull { it.id == "genre" }?.options.orEmpty().map { it.label } }.distinct().sortedWith(String.CASE_INSENSITIVE_ORDER)
    }

    // Wechselt die Ansicht (Fragen, Vorschläge, PIN), liegt der Fokus sofort auf dem passenden Knopf. Sonst springt er ins Seitenmenü.
    var first by remember { mutableStateOf(true) }
    LaunchedEffect(st.phase, st.voteIdx) {
        if (first) { first = false; return@LaunchedEffect }
        val key = when (st.phase) { Phase.Results -> "k:play:${st.picks.firstOrNull()?.card?.id}"; Phase.Ask -> "k:go"; Phase.Genres -> "k:g:0"; Phase.Notice -> "k:again"; Phase.Pin -> "pin:5"; Phase.Vote -> "k:v:${st.voteIdx}:0"; Phase.Loading -> null }
        if (key != null) { entry.focusKey = key; entry.restoreFocus = true }
    }

    // Beim Verlassen: per PIN zugeschaltete Profile sperren; die Vorschläge gelten dann nicht mehr (sie würden sonst ohne deren Regeln weitergehen).
    DisposableEffect(Unit) {
        onDispose {
            if (st.unlocked.isNotEmpty()) {
                st.unlocked.forEach { id -> scope.launch { runCatching { api.lockProfile(id) } } }
                st.who = setOf(me.id); st.unlocked.clear(); st.phase = Phase.Ask; st.picks = emptyList()
            }
        }
    }

    fun suggest() {
        app.setKompassDay(dayKey(me.id, java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK)), encodeChoice(st.choice))
        st.heading = null
        st.phase = Phase.Loading
        scope.launch {
            try { suggestFor(api, me, profiles.filter { it.id in st.who }, st) } catch (e: ApiError) { st.message = e.message.orEmpty().ifEmpty { "Das hat nicht geklappt." }; st.phase = Phase.Notice }
        }
    }

    Box(Modifier.fillMaxSize().background(Background)) {
        when (st.phase) {
            Phase.Pin -> st.pinFor?.let { p ->
                PinPad(p.name, st.pinMessage, onCancel = { st.phase = Phase.Ask }) { pin ->
                    scope.launch {
                        try {
                            val r = api.checkPin(p.id, pin)
                            if (r.ok) { st.unlocked += p.id; st.who = st.who + p.id; st.phase = Phase.Ask } else st.pinMessage = r.message ?: "Falsche PIN."
                        } catch (e: ApiError) { st.pinMessage = e.message.orEmpty() }
                    }
                }
            }
            Phase.Loading -> Box(Modifier.fillMaxSize(), Alignment.Center) { Label("Ich suche passende Titel …", color = Muted, size = 1.8f) }
            Phase.Notice -> Column(Modifier.padding(MenuX, 6.u, SafeX, 0.dp)) {
                Serif("Gerade nichts zu schlagen.", 3.6f)
                Spacer(Modifier.height(1.u))
                Label(st.message, color = Muted, size = 1.6f, lines = 3, modifier = Modifier.width(70.u))
                Spacer(Modifier.height(2.u))
                TvButton("Anders wählen", Modifier.remembered("k:again"), R.drawable.ic_back, primary = true) { st.phase = Phase.Ask }
                InitialFocus("k:again")
            }
            Phase.Vote -> Vote(st)
            Phase.Genres -> GenreRules(st)
            Phase.Results -> Results(st, me, onMore = {
                st.heading = null
                st.phase = Phase.Loading
                scope.launch { try { st.picks = moreFor(api, st); st.phase = if (st.picks.isEmpty()) Phase.Notice else Phase.Results; if (st.picks.isEmpty()) st.message = NOTHING } catch (e: ApiError) { st.message = e.message.orEmpty(); st.phase = Phase.Notice } }
            })
            Phase.Ask -> Ask(st, me, profiles, home?.rows?.firstOrNull { it.id == "weiterschauen" }?.items?.firstOrNull(), onSuggest = ::suggest, onDay = { c -> st.choice = c; suggest() }, onLock = { id -> scope.launch { runCatching { api.lockProfile(id) } } })
        }
    }
}

private const val NOTHING = "Für diese Auswahl gibt es nichts, das für alle passt. Lockert Zeit, Stimmung oder Genre-Regeln, oder nehmt ein Profil heraus."

@Composable
private fun Serif(text: String, size: Float, modifier: Modifier = Modifier) =
    BasicText(text, modifier, TextStyle(color = TextColor, fontSize = (size * 10).sp, fontFamily = FontFamily.Serif, lineHeight = (size * 11).sp), maxLines = 2)

@Composable
private fun Section(title: String) = Label(title.uppercase(), Modifier.padding(top = 1.6.u, bottom = .6.u), 1.2f, Muted, FontWeight.SemiBold)

/** Auswahlknopf: gewählt = gefüllt, Fokus = heller Ring. */
@Composable
private fun Chip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier, shape = ClickableSurfaceDefaults.shape(Pill),
        colors = ClickableSurfaceDefaults.colors(if (selected) TextColor else ButtonColor, if (selected) Background else TextColor, Color.White, Color(0xFF111111), Color.White, Color(0xFF111111)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = ClickableSurfaceDefaults.border(Border(BorderStroke(2.dp, Muted.copy(alpha = .35f)), shape = Pill), Border(BorderStroke(3.dp, Accent), shape = Pill))) {
        Label(text, Modifier.padding(1.6.u, .7.u), 1.4f, weight = FontWeight.SemiBold)
    }
}

@Composable
private fun Ask(st: KompassState, me: Profile, profiles: List<Profile>, resume: Card?, onSuggest: () -> Unit, onDay: (Choice) -> Unit, onLock: (String) -> Unit) {
    val app = LocalApp.current
    val now = java.util.Calendar.getInstance()
    val day = listOf("Sonntag", "Montag", "Dienstag", "Mittwoch", "Donnerstag", "Freitag", "Samstag")[now.get(java.util.Calendar.DAY_OF_WEEK) - 1]
    InitialFocus("k:go")
    Column(Modifier.fillMaxSize().padding(MenuX, 2.8.u, SafeX, 0.dp)) {
        Label("$day, ${"%02d:%02d".format(now.get(java.util.Calendar.HOUR_OF_DAY), now.get(java.util.Calendar.MINUTE))} Uhr".uppercase(), size = 1.2f, color = Muted, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(.4.u))
        Serif("Was schauen wir heute Abend?", 3.6f)
        Section("Wer schaut?")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(.9.u)) {
            for (p in profiles) {
                val on = p.id in st.who
                Chip(if (p.pin && !on) "${p.name} (PIN)" else p.name, on, Modifier.remembered("k:who:${p.id}")) {
                    when {
                        p.id == me.id -> {}                                           // wer angemeldet ist, schaut immer mit
                        on -> { st.who = st.who - p.id; if (st.unlocked.remove(p.id)) onLock(p.id) }
                        p.pin -> { st.pinFor = p; st.pinMessage = ""; st.phase = Phase.Pin }  // ohne PIN kein Verlauf und keine Liste dieses Profils
                        else -> st.who = st.who + p.id
                    }
                }
            }
        }
        Section("Was darf es sein?")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(.9.u)) { for (k in Kind.entries) Chip(k.label, st.choice.kind == k, Modifier.remembered("k:kind:${k.id}")) { st.choice = st.choice.copy(kind = k) } }
        Section("Wie viel Zeit?")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(.9.u)) { for (t in Time.entries) Chip(t.label, st.choice.time == t, Modifier.remembered("k:time:${t.id}")) { st.choice = st.choice.copy(time = t) } }
        Section("Stimmung")
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(.9.u)) { for (m in Mood.entries) Chip(m.label, st.choice.mood == m, Modifier.remembered("k:mood:${m.id}")) { st.choice = st.choice.copy(mood = m) }
            if (st.genreNames.isNotEmpty()) TvButton(genreRuleText(st.choice)?.let { "Genre: $it" } ?: "Genre-Regeln", Modifier.remembered("k:genres"), R.drawable.ic_filter, small = true, selected = genreRuleText(st.choice) != null) { st.phase = Phase.Genres }
        }
        Spacer(Modifier.height(1.8.u))
        Row(Modifier, Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
            TvButton("Vorschläge zeigen", Modifier.remembered("k:go"), R.drawable.ic_play, primary = true, onClick = onSuggest)
            decodeChoice(app.kompassDay(dayKey(me.id, now.get(java.util.Calendar.DAY_OF_WEEK))))?.let { c ->
                TvButton("Wie letzten $day: ${choiceText(c)}", Modifier.remembered("k:day"), R.drawable.ic_clock, small = true) { onDay(c) }
            }
            if (resume != null) TvButton("Weiter: ${resume.title}${resume.subtitle?.let { " · $it" } ?: ""}", Modifier.remembered("k:resume"), R.drawable.ic_play, small = true) { app.go(resume.screen()) }
        }
    }
}

/** Genre-Regeln: jedes Genre reihum schalten (egal, muss enthalten sein, auf keinen Fall). */
@Composable
private fun GenreRules(st: KompassState) {
    InitialFocus("k:g:0")
    Column(Modifier.fillMaxSize().padding(MenuX, 2.8.u, SafeX, 0.dp)) {
        Serif("Genre-Regeln", 3.6f)
        Label("OK schaltet reihum: egal, „+“ muss enthalten sein (alle gewählten), „−“ auf keinen Fall.", color = Muted, size = 1.4f, lines = 2)
        Spacer(Modifier.height(1.u))
        TvButton("Fertig", Modifier.remembered("k:g:done"), R.drawable.ic_back, primary = true) { st.phase = Phase.Ask }
        Spacer(Modifier.height(1.u))
        androidx.compose.foundation.lazy.grid.LazyVerticalGrid(androidx.compose.foundation.lazy.grid.GridCells.Fixed(4), Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(.9.u), verticalArrangement = Arrangement.spacedBy(.9.u)) {
            itemsIndexed(st.genreNames) { i, g ->
                val mark = if (g in st.choice.must) "+ " else if (g in st.choice.never) "− " else ""
                Chip(mark + g, g in st.choice.must || g in st.choice.never, Modifier.remembered("k:g:$i")) { st.choice = cycleGenre(st.choice, g) }
            }
        }
    }
}

@Composable
private fun Results(st: KompassState, me: Profile, onMore: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    InitialFocus("k:play:${st.picks.firstOrNull()?.card?.id}")
    Column(Modifier.fillMaxSize().padding(MenuX, 2.8.u, SafeX, 0.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.Bottom) {
            Column {
                Label(st.names.joinToString(" & ").uppercase(), size = 1.2f, color = Muted, weight = FontWeight.SemiBold)
                Spacer(Modifier.height(.4.u))
                Serif(st.heading ?: if (st.picks.size == 1) "Ein Vorschlag." else "${st.picks.size} Vorschläge.", 3.6f)
            }
            Row(Modifier, Arrangement.spacedBy(.9.u)) {
                TvButton("Noch drei", Modifier.remembered("k:more"), R.drawable.ic_restart, small = true, onClick = onMore)
                if (st.names.size > 1 && st.picks.size > 1) TvButton("Abstimmen", Modifier.remembered("k:vote"), R.drawable.ic_check, small = true) { st.votes.clear(); st.voteIdx = 0; st.phase = Phase.Vote }
                TvButton("Anders wählen", Modifier.remembered("k:again"), R.drawable.ic_back, small = true) { st.phase = Phase.Ask }
            }
        }
        Spacer(Modifier.height(1.6.u))
        Row(Modifier, Arrangement.spacedBy(1.5.u), Alignment.Top) {
            st.picks.forEachIndexed { i, x ->
                val c = x.card
                val big = i == 0
                val w: Dp = if (big) 29.u else 25.u
                Column(Modifier.width(w).clip(RoundedCornerShape(2.u)).background(SurfaceColor).padding(1.u)) {
                    Picture(c.images.card, 640, c.title, Modifier.fillMaxWidth().height(if (big) 19.u else 11.5.u).clip(Corner))
                    Spacer(Modifier.height(.7.u))
                    Serif(c.title, if (big) 2.6f else 2f)
                    Label((if (c.meta.isNotEmpty()) c.meta.take(3) else listOfNotNull(c.year?.toString())).joinToString(" · "), size = 1.2f, color = Muted)
                    Spacer(Modifier.height(.5.u))
                    for (r in (if (c.type == "episode") episodeReasons(c, st.choice.time) else reasons(c, x.listNames, x.unplayedForAll, st.names, x.taste.takeIf { it.isNotEmpty() }?.average() ?: 0.0))) Label("• $r", size = 1.25f, color = Muted)
                    Spacer(Modifier.height(.9.u))
                    Row(Modifier, Arrangement.spacedBy(.4.u)) {
                        val movie = c.type == "movie" || c.type == "episode"
                        TvButton(if (c.type == "episode") "Weiterschauen" else if (movie) "Starten" else "Ansehen", Modifier.remembered("k:play:${c.id}"), R.drawable.ic_play, primary = true, small = true) { app.go(if (movie) Screen.Player(c.id, false) else c.screen()) }
                        TvButton("Details", Modifier.remembered("k:info:${c.id}"), R.drawable.ic_info, small = true, iconOnly = true) { app.go(c.screen()) }
                        TrailerButton(c.seriesId ?: c.id, "k:trailer:${c.id}", small = true, iconOnly = true)
                        TvButton("Merken", Modifier.remembered("k:keep:${c.id}"), R.drawable.ic_heart, small = true, iconOnly = true) {
                            scope.launch { val ok = runCatching { app.api.flag(c.id, "watchlist", true) }.isSuccess; Toast.makeText(context, if (ok) "Auf Meine Liste gesetzt" else "Das hat nicht geklappt", Toast.LENGTH_SHORT).show() }
                        }
                    }
                }
            }
        }
        if (st.names.size > 1) {
            Spacer(Modifier.height(1.2.u))
            Label("Es laufen nur Titel, die alle ${st.names.size} sehen dürfen.${if (st.limited) " Die Länge richtet sich nach der kürzesten Restzeit." else ""} Gezählt wird die Fernsehzeit von ${me.name}.", size = 1.2f, color = Muted, lines = 2, modifier = Modifier.width(80.u))
        }
    }
}

/** Abstimmung reihum: die Fernbedienung wandert, jeder wählt einen Vorschlag; Mehrheit gewinnt, bei Gleichstand der bessere. */
@Composable
private fun Vote(st: KompassState) {
    val voter = st.names.getOrNull(st.voteIdx) ?: return
    InitialFocus("k:v:${st.voteIdx}:0")
    Column(Modifier.fillMaxSize().padding(MenuX, 2.8.u, SafeX, 0.dp)) {
        Label("STIMME ${st.voteIdx + 1} VON ${st.names.size}", size = 1.2f, color = Muted, weight = FontWeight.SemiBold)
        Spacer(Modifier.height(.4.u))
        Serif("$voter, was möchtest du?", 3.6f)
        Spacer(Modifier.height(1.6.u))
        Row(Modifier, Arrangement.spacedBy(1.5.u), Alignment.Top) {
            st.picks.forEachIndexed { i, x ->
                Surface({
                    st.votes += x.card.id
                    if (st.voteIdx + 1 < st.names.size) st.voteIdx += 1
                    else {
                        val win = tally(st.votes, st.picks.map { it.card.id })?.let { id -> st.picks.first { it.card.id == id } }
                        if (win != null) { st.picks = listOf(win); st.heading = "Gewählt: ${win.card.title}" }
                        st.phase = Phase.Results
                    }
                }, Modifier.width(26.u).remembered("k:v:${st.voteIdx}:$i"), shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(2.u)),
                    colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, SurfaceColor, TextColor),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                    border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Accent), shape = RoundedCornerShape(2.u)))) {
                    Column(Modifier.padding(1.u)) {
                        Picture(x.card.images.card, 640, x.card.title, Modifier.fillMaxWidth().height(14.u).clip(Corner))
                        Spacer(Modifier.height(.7.u))
                        Serif(x.card.title, 2.2f)
                    }
                }
            }
        }
    }
}

/** Ziffernblock für die Fernbedienung, geprüft wird auf dem Server (wie beim Profilwechsel). */
@Composable
private fun PinPad(name: String, message: String, onCancel: () -> Unit, onSubmit: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    LaunchedEffect(message) { if (message.isNotEmpty()) pin = "" }
    InitialFocus("pin:5")
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Heading("PIN für $name", size = 2.8f)
        Spacer(Modifier.height(1.6.u))
        Label(if (pin.isEmpty()) "–" else "•".repeat(pin.length), size = 3.2f, color = TextColor, align = TextAlign.Center)
        Label(message, Modifier.padding(vertical = 1.u).height(2.4.u), color = TextColor)
        for (row in listOf("123", "456", "789")) Row(Modifier.padding(bottom = 1.u), Arrangement.spacedBy(1.u)) {
            for (d in row) TvButton(d.toString(), Modifier.width(7.u).remembered("pin:$d")) { if (pin.length < 12) pin += d }
        }
        Row(Modifier, Arrangement.spacedBy(1.u)) {
            TvButton("←", Modifier.width(7.u).remembered("pin:back")) { pin = pin.dropLast(1) }
            TvButton("0", Modifier.width(7.u).remembered("pin:0")) { if (pin.length < 12) pin += "0" }
            TvButton("OK", Modifier.width(7.u).remembered("pin:ok"), primary = true) { if (pin.isNotEmpty()) onSubmit(pin) }
        }
        Spacer(Modifier.height(1.u))
        TvButton("Abbrechen", Modifier.remembered("pin:cancel"), small = true, onClick = onCancel)
    }
}

// ---- Vorschläge ----------------------------------------------------------------

private suspend fun suggestFor(api: Api, me: Profile, picked: List<Profile>, st: KompassState) {
    val choice = st.choice
    st.names = picked.map { it.name }
    st.others = picked.filter { it.id != me.id }.map { it.id }
    st.seen.clear()
    val kinds = when (choice.kind) { Kind.Movie -> listOf(MOVIES); Kind.Series -> listOf(SERIES); Kind.Any, Kind.Resume -> listOf(MOVIES, SERIES) }
    val (times, lists, pool) = coroutineScope {
        val t = picked.map { p -> async { p.name to (runCatching { api.time(p.id.takeIf { it != me.id }) }.getOrNull()?.restS) } }
        val l = picked.map { p -> async { p.name to ((runCatching { if (p.id == me.id) api.watchlist() else api.watchlistFor(p.id) }.getOrNull()?.rows.orEmpty()).flatMap { r -> r.items.map { it.id } }.toSet()) } }
        val c = async { if (choice.kind == Kind.Resume) resumeCards(api) else pool(api, kinds, choice) }
        Triple(t.awaitAll(), l.awaitAll(), c.await())
    }
    // Gelernter Geschmack je gewähltem Profil; wer noch zu wenig beantwortet hat, zählt nicht mit
    val keys = pool.map { it.seriesId ?: it.id }.distinct().take(300)
    val likes = coroutineScope { picked.map { p -> async { runCatching { api.tasteScores(p.id, keys) }.getOrNull()?.takeIf { it.ready } } }.awaitAll().filterNotNull() }
    val state = timeState(times)
    st.limited = state.restS != null
    if (state.over.isNotEmpty()) { st.message = "Für ${state.over.joinToString(" und ")} ist die Fernsehzeit für jetzt aufgebraucht. Wählt ohne ${if (state.over.size > 1) "sie" else state.over[0]}."; st.phase = Phase.Notice; return }
    val rnd = java.util.Random()
    st.ranked = pool.filter { fitsTime(it, choice.time, state.restS) && (choice.kind == Kind.Resume || (matchesGenres(it, choice) && matchesMood(it, choice.mood))) }.map { c ->
        Pick(c, lists.filter { c.id in it.second }.map { it.first }, !c.played, likes.mapNotNull { it.scores[c.seriesId ?: c.id] })
    }.sortedByDescending { score(it.card, it.listNames, rnd.nextDouble()) + tasteBonus(it.taste) }
    st.picks = moreFor(api, st)
    if (st.picks.isEmpty()) st.message = NOTHING
    st.phase = if (st.picks.isEmpty()) Phase.Notice else Phase.Results
}

/** Die nächsten (bis zu drei) Treffer, die jedes andere gewählte Profil auch sehen darf und noch nicht gesehen hat. */
private suspend fun moreFor(api: Api, st: KompassState): List<Pick> =
    verify(st.ranked, st.others, st.seen) { who, id -> api.itemFor(who, id)?.played }

/** Serienabend: die angefangenen Serien aus „Weiterschauen“. */
private suspend fun resumeCards(api: Api): List<Card> =
    runCatching { api.home() }.getOrNull()?.rows?.firstOrNull { it.id == "weiterschauen" }?.items.orEmpty()

private suspend fun pool(api: Api, kinds: List<String>, choice: Choice): List<Card> {
    val mood = choice.mood
    val out = LinkedHashMap<String, Card>()
    for (kind in kinds) {
        val genre = runCatching { api.options(kind, null) }.getOrNull()?.filters?.firstOrNull { it.id == "genre" }?.options.orEmpty()
        val wanted = genre.filter { g -> choice.must.any { it.equals(g.label, true) } }
        if (choice.must.isNotEmpty() && wanted.isEmpty()) continue          // dieses Genre gibt es in dieser Art nicht
        val ids = if (choice.must.isNotEmpty()) wanted.take(2) else genre.filter { g -> mood.genres.any { g.label.lowercase().contains(it) } }.take(4)
        val queries = if (ids.isNotEmpty()) ids.map { (if (choice.must.isNotEmpty()) 120 else 40) to "genre:${it.id}" } else listOf((if (mood.before != null) 200 else 80) to null)
        for ((limit, f) in queries) {
            val q = buildList<Pair<String, String?>> { add("sort" to "random"); add("limit" to limit.toString()); if (f != null) add("f" to f) }
            runCatching { api.library(kind, q) }.getOrNull()?.items?.forEach { out.putIfAbsent(it.id, it) }
        }
    }
    return out.values.toList()
}
