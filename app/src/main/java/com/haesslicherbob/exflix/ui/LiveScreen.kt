package com.haesslicherbob.exflix.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.LocalContentColor
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.viewinterop.AndroidView
import android.view.ViewGroup
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ClickableSurfaceDefaults
import coil3.compose.AsyncImage
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.LiveChannel
import com.haesslicherbob.exflix.data.LiveEpg
import com.haesslicherbob.exflix.data.LiveImage
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.haesslicherbob.exflix.data.LiveList
import com.haesslicherbob.exflix.data.LiveShow
import com.haesslicherbob.exflix.data.LiveStatus
import com.haesslicherbob.exflix.data.LiveStreams
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Kennung des Favoriten-Reiters (kein echter Kategoriename). */
internal const val FAVORITES = "★ Favoriten"

/** Sender, die zu Kategorie (oder Favoriten) und Suchtext passen, in der Reihenfolge der Liste. */
internal fun filterChannels(all: LiveList, category: String?, text: String): List<LiveChannel> {
    val q = text.trim().lowercase()
    return all.channels.filter {
        (category == null || (if (category == FAVORITES) it.favorite else category in it.categories)) && (q.isEmpty() || q in it.name.lowercase())
    }
}

/** Sender mit dieser Nummer (Zifferneingabe), sonst null. */
internal fun channelByNumber(all: List<LiveChannel>, number: Int): LiveChannel? = all.firstOrNull { it.number == number }

/** Hinweis im Player, wenn das Bild fehlt: erklärt, was der Medienlotse gerade tut; [sec] Sekunden Wartezeit. */
internal fun waitText(base: String, status: LiveStatus?, sec: Int): String {
    val secs = if (sec >= 3) " … $sec s" else ""
    return when {
        sec >= 2 && status?.state == "wechselt" -> "Sender hakt${status.reason?.let { " ($it)" }.orEmpty()} – es geht gleich weiter, die Quelle wird gewechselt$secs"
        sec >= 2 && status?.state == "wartet" -> "Gerade liefert keine Quelle – es wird weiter versucht$secs"
        sec >= 12 && status?.alternatives?.isNotEmpty() == true -> "$base$secs\nTipp: OK drücken und eine andere Quelle wählen (${status.alternatives.first()})"
        else -> base + secs
    }
}

/** Nächster (+1) oder vorheriger (−1) Sender der Reihenfolge, am Ende rund herum. Null, wenn es keinen anderen gibt. */
internal fun zapTarget(order: List<String>, current: String, step: Int): String? {
    val i = order.indexOf(current)
    if (i < 0 || order.size < 2) return null
    return order[Math.floorMod(i + step, order.size)]
}

// ---- Zeitangaben (rein, damit sie sich einzeln prüfen lassen) ---------------------

internal fun showProgress(s: LiveShow?, now: Double): Float =
    if (s == null || s.stop <= s.start) 0f else ((now - s.start) / (s.stop - s.start)).toFloat().coerceIn(0f, 1f)

internal fun isRunning(s: LiveShow, now: Double) = s.start <= now && now < s.stop

internal fun minutesText(m: Long): String = if (m < 60) "$m Min." else "${m / 60} Std.${if (m % 60 != 0L) " ${m % 60} Min." else ""}"

/** „läuft“, „vor 30 Min.“ oder „in 1 Std. 5 Min.“. */
internal fun relativeText(s: LiveShow, now: Double): String = when {
    isRunning(s, now) -> "läuft"
    s.stop <= now -> "vor ${minutesText(Math.max(1L, Math.round((now - s.stop) / 60)))}"
    else -> "in ${minutesText(Math.max(1L, Math.round((s.start - now) / 60)))}"
}

/** „18:30–19:00“; an einem anderen Tag als [now] mit Wochentag davor. */
internal fun rangeText(s: LiveShow, now: Double, zone: ZoneId = ZoneId.systemDefault()): String {
    val clock = DateTimeFormatter.ofPattern("HH:mm", Locale.GERMANY).withZone(zone)
    val start = Instant.ofEpochSecond(s.start.toLong()).atZone(zone)
    val today = Instant.ofEpochSecond(now.toLong()).atZone(zone).toLocalDate()
    val day = if (start.toLocalDate() == today) "" else DateTimeFormatter.ofPattern("EE dd.MM. ", Locale.GERMANY).format(start)
    return "$day${clock.format(Instant.ofEpochSecond(s.start.toLong()))}–${clock.format(Instant.ofEpochSecond(s.stop.toLong()))}"
}

// ---- Liste -------------------------------------------------------------------

/** Live-TV im Stil einer Fernseh-App: links Sender mit laufender Sendung, in der Mitte das Programm des markierten Senders, rechts die Beschreibung. */
@kotlin.OptIn(ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun LiveScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    var text by entry.keep("text") { mutableStateOf("") } as MutableState<String>
    var category by entry.keep("category") { mutableStateOf<String?>(null) } as MutableState<String?>
    val data = loaded("live") { app.api.live().also { app.live = it } }
    var fresh by remember { mutableStateOf<LiveList?>(null) }
    Content(data) { first ->
        val all = fresh ?: first
        val skew = remember(first) { first.time?.let { it * 1000 - System.currentTimeMillis() } ?: 0.0 }
        var tick by remember { mutableStateOf(System.currentTimeMillis()) }
        val now = (tick + skew) / 1000
        LaunchedEffect(Unit) { while (true) { delay(20_000); tick = System.currentTimeMillis() } }
        // Ist eine Sendung vorbei, kommt die Liste neu vom Server.
        LaunchedEffect(tick) {
            if (all.channels.any { it.now != null && it.now.stop <= now }) runCatching { app.api.live() }.onSuccess { fresh = it; app.live = it }
        }
        val shown = remember(all, category, text) { filterChannels(all, category, text) }
        // Beim Öffnen steht die Auswahl auf dem ersten Sender, nicht im Suchfeld (sonst geht gleich die Tastatur auf).
        InitialFocus(shown.firstOrNull()?.let { "ch:${it.id}" } ?: "cat:", true)
        val categoryRow = remember { FocusRequester() }
        // Kanal +/- (Bild hoch/runter): seitenweise springen.
        val pageRequester = remember { FocusRequester() }
        var pageTarget by remember { mutableStateOf<String?>(null) }
        val pageList = entry.keep("list") { LazyListState() }
        LaunchedEffect(pageTarget) {
            val id = pageTarget ?: return@LaunchedEffect
            val idx = shown.indexOfFirst { it.id == id }
            if (idx >= 0) pageList.scrollToItem(idx)
            repeat(10) { if (runCatching { pageRequester.requestFocus() }.getOrDefault(false)) { pageTarget = null; return@LaunchedEffect }; delay(50) }
            pageTarget = null
        }
        val selectedState = remember { mutableStateOf<String?>(null) }
        var selected by selectedState   // nur in Tastenlambdas gelesen, damit ein Fokuswechsel die Liste nicht neu zeichnet
        val scope = rememberCoroutineScope()
        val toggleFavorite = { c: LiveChannel ->
            scope.launch {
                runCatching { app.api.liveFavorite(c.id, !c.favorite) }.onSuccess {
                    val updated = all.copy(channels = all.channels.map { x -> if (x.id == c.id) x.copy(favorite = !c.favorite) else x })
                    fresh = updated; app.live = updated
                }
            }
            Unit
        }
        var catPicker by remember { mutableStateOf(false) }
        var listFocused by remember { mutableStateOf(false) }
        val hasCategories = all.categories.isNotEmpty() || all.channels.any { it.favorite }
        // Kategorie aus der Listenmitte wechseln: Menü- oder Blau-Taste öffnet die Auswahl; Zurück springt erst zu den Kategorien, dann hinaus.
        BackHandler(enabled = catPicker) { catPicker = false }
        BackHandler(enabled = !catPicker && listFocused && hasCategories) {
            if (selected != null && shown.indexOfFirst { it.id == selected } > 0) runCatching { categoryRow.requestFocus() } else app.back()
        }
        Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().onPreviewKeyEvent { ev ->
            if (hasCategories && !catPicker && ev.type == KeyEventType.KeyDown && (ev.key == Key.ProgramBlue || ev.key == Key.Menu)) { catPicker = true; true } else false
        }.padding(MenuX, 2.4.u, SafeX, 3.u), Arrangement.spacedBy(1.2.u)) {
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                TextInput(text, { text = it }, "Sender suchen", Modifier.width(40.u).remembered("input"))
                if (hasCategories) Label("Menü/Blau: Kategorie wählen", Modifier.padding(start = .6.u), 1.2f, color = Muted)
                all.slots?.let { sl -> Label("Anbieter: ${sl.text}", Modifier.padding(start = .6.u), 1.2f, color = if (sl.free > 0) Muted else Color(0xFFF5B942)) }
            }
            if (all.categories.isNotEmpty() || all.channels.any { it.favorite }) LazyRow(Modifier.focusRequester(categoryRow).focusRestorer().focusGroup(), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
                items(listOf<String?>(null, FAVORITES) + all.categories, { it ?: "" }) { c ->
                    TvButton(c ?: "Alle", Modifier.remembered("cat:${c ?: ""}"), small = true, selected = c == category) { category = c }
                }
            }
            if (shown.isEmpty()) Label(if (all.channels.isEmpty()) "Noch keine Sender eingerichtet." else if (category == FAVORITES) "Noch keine Favoriten: OK lange drücken auf einem Sender." else "Kein Sender passt.", color = Muted)
            Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(1.4.u)) {
                val listState = entry.keep("list") { LazyListState() }
                LazyColumn(Modifier.weight(1.15f).fillMaxHeight().onFocusChanged { listFocused = it.hasFocus }.focusRestorer().onPreviewKeyEvent { ev ->
                    val dir = when (ev.key) { Key.ChannelUp, Key.PageUp -> -1; Key.ChannelDown, Key.PageDown -> 1; else -> 0 }
                    if (dir == 0) return@onPreviewKeyEvent false
                    if (ev.type == KeyEventType.KeyDown && shown.isNotEmpty()) {
                        val at = Math.max(0, shown.indexOfFirst { it.id == selected })
                        val page = Math.max(1, listState.layoutInfo.visibleItemsInfo.size - 1)
                        pageTarget = shown[(at + dir * page).coerceIn(0, shown.size - 1)].id
                    }
                    true
                }, listState, verticalArrangement = Arrangement.spacedBy(.5.u)) {
                    itemsIndexed(shown, { _, c -> c.id }) { i, c ->
                        Surface({ app.liveOrder = shown.map { it.id }; app.go(Screen.LivePlayer(c.id)) },
                            // Hoch vom ersten Sender führt zu den Kategorien (nicht zur Suche).
                            Modifier.fillMaxWidth().height(5.2.u).then(if (c.id == pageTarget) Modifier.focusRequester(pageRequester) else Modifier).then(if (i == 0 && (all.categories.isNotEmpty() || all.channels.any { it.favorite })) Modifier.focusProperties { up = categoryRow } else Modifier).remembered("ch:${c.id}").onFocusChanged { if (it.hasFocus) selected = c.id },
                            onLongClick = { toggleFavorite(c) },
                            shape = ClickableSurfaceDefaults.shape(Corner),
                            colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, Color.White, Color(0xFF111111)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                            Row(Modifier.fillMaxSize().padding(.8.u, .3.u), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                                Box(Modifier.width(5.6.u).fillMaxHeight(), Alignment.Center) {
                                    if (c.logo != null) AsyncImage(app.api.url(c.logo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    else Label(c.number?.toString().orEmpty(), size = 2f, color = Muted)
                                }
                                Column(Modifier.weight(1f), Arrangement.Center) {
                                    Label((if (c.favorite) "★ " else "") + c.name, Modifier.fillMaxWidth(), 1.4f, weight = FontWeight.SemiBold)
                                    Label(c.now?.title.orEmpty(), Modifier.fillMaxWidth(), 1.2f, color = LocalContentColor.current.copy(alpha = .75f))
                                    if (c.now != null) Box(Modifier.padding(top = .3.u).fillMaxWidth().height(.3.u).background(Color(0x66808088))) {
                                        Box(Modifier.fillMaxHeight().fillMaxWidth(showProgress(c.now, now)).background(Accent))
                                    }
                                }
                            }
                        }
                    }
                }
                LiveDetails(shown, selectedState, now)
            }
        }
        if (catPicker) CategoryPicker(listOf<String?>(null, FAVORITES) + all.categories, category) { c ->
            catPicker = false
            category = c
            pageTarget = filterChannels(all, c, text).firstOrNull()?.id
        }
        }
    }
}


/** Programm und Vorschau des markierten Senders. Eigene Funktion, damit ein Fokuswechsel in der Liste nur diesen Teil neu zeichnet und nicht die ganze Senderliste. */
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun RowScope.LiveDetails(shown: List<LiveChannel>, selectedId: State<String?>, now: Double) {
    val app = LocalApp.current
    val selected = selectedId.value
    val channel = shown.find { it.id == selected } ?: shown.firstOrNull()
        val cache = remember { mutableMapOf<String, Pair<Long, LiveEpg>>() }
        var epg by remember { mutableStateOf<LiveEpg?>(null) }
        var epgState by remember { mutableStateOf("") }
        LaunchedEffect(channel?.id) {
            val id = channel?.id ?: return@LaunchedEffect
            val hit = cache[id]?.takeIf { System.currentTimeMillis() - it.first < 60_000 }
            if (hit != null) { epg = hit.second; epgState = ""; return@LaunchedEffect }
            epg = null; epgState = "Programm wird geladen …"
            delay(250)   // beim Durchblättern nicht jeden Sender abfragen
            runCatching { app.api.liveEpg(id) }
                .onSuccess { cache[id] = System.currentTimeMillis() to it; epg = it; epgState = if (it.programmes.isEmpty()) "Für diesen Sender gibt es kein Programm." else "" }
                .onFailure { epgState = "Programm nicht erreichbar." }
        }
        val programmes = epg?.programmes.orEmpty()
        val current = programmes.indexOfFirst { isRunning(it, now) }.takeIf { it >= 0 }
        var focusedShow by remember { mutableStateOf<LiveShow?>(null) }
        val detail = focusedShow?.takeIf { it in programmes } ?: programmes.getOrNull(current ?: 0)
        val epgState0 = rememberLazyListState()
        LaunchedEffect(epg) { epgState0.scrollToItem(Math.max(0, (current ?: 0) - 1)) }
        val currentRequester = remember { FocusRequester() }
                LazyColumn(Modifier.weight(1.2f).fillMaxHeight().focusGroup().focusProperties { enter = { if (current != null) currentRequester else FocusRequester.Default } },
                    epgState0, verticalArrangement = Arrangement.spacedBy(.3.u)) {
                    if (epgState.isNotEmpty()) item("state") { Label(epgState, color = Muted) }
                    itemsIndexed(programmes, { i, s -> "${s.start}#$i" }) { i, s ->
                        val past = s.stop <= now
                        Surface({
                            if (channel == null) return@Surface
                            if (isRunning(s, now)) { app.liveOrder = shown.map { it.id }; app.go(Screen.LivePlayer(channel.id)) }
                            else if (s.catchup && s.stop <= now) app.go(Screen.LivePlayer(channel.id, s.start))
                        },
                            Modifier.fillMaxWidth().then(if (i == current) Modifier.focusRequester(currentRequester) else Modifier).onFocusChanged { if (it.hasFocus) focusedShow = s },
                            shape = ClickableSurfaceDefaults.shape(Corner),
                            colors = ClickableSurfaceDefaults.colors(Color.Transparent, if (i == current) Color(0xFF7BD88F) else TextColor, Color.White, Color(0xFF111111)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                            Column(Modifier.fillMaxWidth().padding(.8.u, .5.u).alpha(if (past) .6f else 1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(1.u)) {
                                    Label(rangeText(s, now), size = 1.2f, color = LocalContentColor.current.copy(alpha = .75f))
                                    Label(relativeText(s, now) + if (s.catchup && s.stop <= now) " · Archiv" else "", size = 1.2f, color = LocalContentColor.current.copy(alpha = .75f))
                                }
                                Label(s.title, Modifier.fillMaxWidth(), 1.5f)
                            }
                        }
                    }
                }
                Column(Modifier.weight(1f).fillMaxHeight(), Arrangement.spacedBy(.6.u)) {
                    if (channel != null) LiveShot(channel, detail)
                    if (channel != null) Label("${channel.number?.let { "$it  " }.orEmpty()}${channel.name}", color = Muted)
                    if (channel != null) Label(if (channel.favorite) "★ Favorit · OK lange drücken zum Entfernen" else "OK lange drücken: zu Favoriten", size = 1.2f, color = Muted)
                    if (detail != null) {
                        Heading(detail.title, size = 2f, lines = 2)
                        Label("${rangeText(detail, now)} · ${minutesText(Math.round((detail.stop - detail.start) / 60))}", color = Muted)
                        Label(detail.description ?: "Keine Beschreibung.", Modifier.fillMaxWidth(), 1.4f, lines = 12)
                        if (detail.catchup && detail.stop <= now) Label("Im Archiv: OK spielt die Sendung von vorn (ohne Spulen).", color = Muted)
                    }
                }
}

/** Vorschau: Standbild (nur aus einem Strom, der ohnehin läuft, oder das zuletzt gesicherte), sonst Sendungsbild, sonst Senderlogo. */
@Composable
@OptIn(UnstableApi::class)
private fun LiveShot(channel: LiveChannel, show: LiveShow?, modifier: Modifier = Modifier.fillMaxWidth()) {
    val app = LocalApp.current
    val cache = remember { mutableMapOf<String, Pair<Long, LiveImage?>>() }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var note by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }   // Standbild stammt aus einem Strom, der ohnehin läuft
    var video by remember { mutableStateOf(false) }
    var blocked by remember { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { video = false }
    // Live-Bild: erst wenn der Sender 1,5 s markiert bleibt, und nur, wenn er ohnehin läuft oder ein Anbieterplatz frei ist.
    LaunchedEffect(channel.id) {
        video = false; blocked = ""
        delay(1_500)
        if (running) { video = true; return@LaunchedEffect }
        val slots = try { runCatching { app.api.live() }.getOrNull()?.also { app.live = it }?.slots } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        if (slots != null && slots.free >= 1) video = true
        else blocked = if (slots == null) "" else "Live-Bild braucht einen freien Anbieterplatz"
    }
    LaunchedEffect(channel.id, show?.start) {
        image = null; note = ""; running = false
        delay(300)   // beim Durchblättern nicht jeden Sender abfragen
        // Netzfehler oder zu wenig Speicher dürfen die App nie beenden: dann bleibt das Senderlogo.
        try {
            val hit = cache[channel.id]?.takeIf { System.currentTimeMillis() - it.first < 20_000 }
            val preview = if (hit != null) hit.second else app.api.livePreview(channel.id).also { cache[channel.id] = System.currentTimeMillis() to it }
            val got = preview ?: show?.takeIf { it.hasImage }?.let { app.api.liveProgrammeImage(channel.id, it.start) }
            image = got?.let { withContext(Dispatchers.Default) { decodeImage(it.bytes) } }
            note = if (preview != null) imageAgeText(preview.age) else ""
            running = preview != null && preview.age < 90
        } catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Throwable) { image = null; note = "" }
    }
    var playing by remember(channel.id) { mutableStateOf(false) }
    Box(modifier.aspectRatio(16f / 9f).background(Color.Black), Alignment.Center) {
        val img = image
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (channel.logo != null) AsyncImage(app.api.url(channel.logo), null, Modifier.fillMaxSize().padding(2.u), contentScale = ContentScale.Fit)
        if (video) key(channel.id) { LiveVideo(channel.id, { playing = it }, { video = false; blocked = "Live-Bild nicht verfügbar" }) }
        if (blocked.isNotEmpty() && !playing) Label(blocked, Modifier.align(Alignment.TopStart).background(Color(0xB3000000)).padding(.8.u, .2.u), 1.1f, Muted)
        if (playing) Label("● Live", Modifier.align(Alignment.BottomStart).background(Color(0xB3000000)).padding(.8.u, .2.u), 1.2f)
        else if (note.isNotEmpty()) Label(note, Modifier.align(Alignment.BottomStart).background(Color(0xB3000000)).padding(.8.u, .2.u), 1.2f)
    }
}

internal fun imageAgeText(age: Int): String = when {
    age < 90 -> ""
    age < 3600 -> "Standbild von vor ${Math.round(age / 60f)} Min."
    else -> "Standbild von vor ${minutesText(Math.round(age / 60f).toLong())}"
}

private fun decodeImage(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    val opts = BitmapFactory.Options().apply { inSampleSize = if (bounds.outWidth > 1400) 2 else 1 }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
}

/** Ziffer 0–9 einer Fernbedienungstaste (Ziffernblock oder Zeile), sonst null. */
internal fun digitOf(key: Key): Int? = when (key) {
    Key.Zero, Key.NumPad0 -> 0; Key.One, Key.NumPad1 -> 1; Key.Two, Key.NumPad2 -> 2; Key.Three, Key.NumPad3 -> 3; Key.Four, Key.NumPad4 -> 4
    Key.Five, Key.NumPad5 -> 5; Key.Six, Key.NumPad6 -> 6; Key.Seven, Key.NumPad7 -> 7; Key.Eight, Key.NumPad8 -> 8; Key.Nine, Key.NumPad9 -> 9
    else -> null
}

// ---- Wiedergabe --------------------------------------------------------------

/** Vollbild-Sender: Hoch/Runter (und Kanal +/−) wechseln den Sender, Zurück geht in die Liste. */
@OptIn(UnstableApi::class)
@Composable
fun LivePlayerScreen(id: String, catchupStart: Double? = null) {
    DarkWhilePlaying()
    val app = LocalApp.current
    val context = LocalContext.current
    val root = remember { FocusRequester() }
    var status by remember { mutableStateOf<String?>("Sender wird geöffnet …") }
    var label by remember { mutableStateOf(true) }
    var retry by remember { mutableStateOf(0) }
    var errors by remember { mutableStateOf(0) }
    var gaveUp by remember { mutableStateOf(false) }
    var quick by remember { mutableStateOf(false) }
    var parked by remember { mutableStateOf(false) }
    var streams by remember { mutableStateOf<LiveStreams?>(null) }
    var picker by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(0) }
    var reload by remember { mutableStateOf(0) }
    var waitSec by remember { mutableStateOf(0) }
    var digits by remember { mutableStateOf("") }
    // Senderleiste (OK) und Sendungsinfo (Info-Taste) liegen über dem weiterlaufenden Bild; es wird kein zweiter Strom geöffnet.
    var bar by remember { mutableStateOf(false) }
    var barIndex by remember { mutableStateOf(0) }
    var liveList by remember { mutableStateOf(app.live) }
    var info by remember { mutableStateOf(false) }
    var infoIndex by remember { mutableStateOf(0) }
    var infoShows by remember { mutableStateOf<List<LiveShow>>(emptyList()) }
    var skew by remember { mutableStateOf(0.0) }
    var tick by remember { mutableStateOf(System.currentTimeMillis()) }
    val nowSec = (tick + skew) / 1000
    val scope = rememberCoroutineScope()
    val channel = app.live?.channels?.find { it.id == id }
    val player = remember {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(app.api.mediaSource(15_000, 30_000)))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(2_000, 10_000, 1_000, 2_000).build())
            .build()
    }
    DisposableEffect(Unit) { onDispose { player.release() } }   // schließt die Verbindung, der Anbieterplatz wird frei
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) { status = null; errors = 0 } else if (state == Player.STATE_BUFFERING && status == null) status = "" }
            override fun onPlayerError(e: PlaybackException) {
                if (catchupStart != null) { status = "Die Sendung ist im Archiv gerade nicht abrufbar."; return }   // kein Dauerversuch gegen den Anbieter
                if (++errors > LIVE_RETRY_MAX) { gaveUp = true; status = "Der Sender liefert kein Bild. OK: erneut versuchen, Zurück: beenden."; return }   // nicht endlos beim Anbieter anfragen
                status = "Der Sender liefert gerade kein Bild."; retry++
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(retry) {
        // Beim ersten Öffnen kurz warten: Wer schnell durchzappt, öffnet so nicht jeden Sender beim Anbieter.
        if (retry == 0 || quick) delay(350) else { delay(liveRetryDelayMs(errors)); status = "Sender wird neu geöffnet …" }
        quick = false
        player.setMediaItem(MediaItem.Builder().setUri(if (catchupStart != null) app.api.liveCatchup(id, catchupStart) else app.api.liveStream(id)).setMimeType(MimeTypes.VIDEO_MP2T).build())
        player.playWhenReady = true
        player.prepare()
    }
    // Im Hintergrund (Home, Standby) läuft kein Strom weiter: Verbindung zum Anbieter zu, bei der Rückkehr neu öffnen.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { player.stop(); parked = true }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { if (parked) { parked = false; errors = 0; gaveUp = false; status = "Sender wird geöffnet …"; quick = true; retry++ } }
    LaunchedEffect(id, reload) { if (catchupStart == null) streams = runCatching { app.api.liveStreams(id) }.getOrNull() }
    var archiveTitle by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id, catchupStart) {
        if (catchupStart != null) archiveTitle = runCatching { app.api.liveEpg(id) }.getOrNull()?.programmes?.find { it.start == catchupStart }
            ?.let { "Archiv: ${it.title} · ${rangeText(it, it.stop)}" } ?: "Archiv"
    }
    // Fehlt das Bild, zählt die Wartezeit mit, und alle 3 Sekunden wird beim Medienlotsen nachgefragt, was gerade passiert.
    val stalled = status != null
    LaunchedEffect(stalled, id) {
        waitSec = 0
        if (!stalled) return@LaunchedEffect
        while (true) {
            delay(1_000); waitSec++
            if (waitSec % 3 == 0 && catchupStart == null) runCatching { app.api.liveStreams(id) }.onSuccess { streams = it }
        }
    }
    // Zifferneingabe: nach kurzer Pause (oder OK) wird zum Sender mit dieser Nummer geschaltet.
    LaunchedEffect(digits) {
        if (digits.isEmpty() || catchupStart != null) return@LaunchedEffect
        delay(1_600)
        val n = digits.toIntOrNull()
        digits = ""
        val target = n?.let { channelByNumber(app.live?.channels.orEmpty(), it) }
        if (target != null && target.id != id) { label = true; app.replace(Screen.LivePlayer(target.id)) }
    }
    LaunchedEffect(Unit) { root.requestFocus() }
    LaunchedEffect(bar, info) { while (bar || info) { tick = System.currentTimeMillis(); delay(15_000) } }
    // Beim Öffnen der Leiste kommt die aktuelle Senderliste (laufende Sendung, Fortschritt) frisch vom Server.
    LaunchedEffect(bar) {
        if (!bar) return@LaunchedEffect
        runCatching { app.api.live() }.onSuccess { app.live = it; liveList = it; it.time?.let { t -> skew = t * 1000 - System.currentTimeMillis() } }
    }
    LaunchedEffect(bar, barIndex) { if (bar) { delay(8_000); bar = false } }
    LaunchedEffect(info, infoIndex) { if (info) { delay(20_000); info = false } }
    LaunchedEffect(info) {
        if (!info) return@LaunchedEffect
        runCatching { app.api.liveEpg(id) }.onSuccess { e ->
            e.time?.let { t -> skew = t * 1000 - System.currentTimeMillis() }
            infoShows = e.programmes
            val n = (System.currentTimeMillis() + skew) / 1000
            infoIndex = Math.max(0, e.programmes.indexOfFirst { isRunning(it, n) })
        }
    }
    LaunchedEffect(label) { if (label) { delay(4_000); label = false } }
    BackHandler { if (info) info = false else if (bar) bar = false else app.back() }

    fun openBar() {
        val order = app.liveOrder
        barIndex = Math.max(0, order.indexOf(id)); bar = true; info = false; label = false
    }
    fun zap(step: Int) {
        label = true
        zapTarget(app.liveOrder, id, step)?.let { app.replace(Screen.LivePlayer(it)) }
    }
    val choices = streams?.streams.orEmpty()
    fun choose(i: Int) {
        val s = choices.getOrNull(i) ?: return
        picker = false
        if (s.id == streams?.current) return
        status = "Stream wird gewechselt …"
        scope.launch {
            runCatching { app.api.liveSelect(id, s.id) }.onFailure { status = null }
            delay(3_000); reload++
            delay(3_000); if (status == "Stream wird gewechselt …") status = null
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
        if (it.key == Key.Back) { if (it.type == KeyEventType.KeyUp) { if (picker) picker = false else if (info) info = false else if (bar) bar = false else app.back() }; return@onPreviewKeyEvent true }
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (picker) {
            when (it.key) {
                Key.DirectionUp -> pick = Math.max(0, pick - 1)
                Key.DirectionDown -> pick = Math.min(choices.size - 1, pick + 1)
                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> choose(pick)
                else -> {}
            }
            return@onPreviewKeyEvent true
        }
        val barItems = app.liveOrder.size + if (choices.size > 1) 1 else 0
        if (bar && catchupStart == null) when (it.key) {
            Key.DirectionLeft -> { barIndex = Math.max(0, barIndex - 1); return@onPreviewKeyEvent true }
            Key.DirectionRight -> { barIndex = Math.min(barItems - 1, barIndex + 1); return@onPreviewKeyEvent true }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                bar = false
                val target = app.liveOrder.getOrNull(barIndex)
                if (target == null) { pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true }
                else if (target != id) { label = true; app.replace(Screen.LivePlayer(target)) }
                return@onPreviewKeyEvent true
            }
            Key.DirectionUp -> if (choices.size > 1) { bar = false; pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true; return@onPreviewKeyEvent true }
            else -> {}
        }
        if (info) when (it.key) {
            Key.DirectionUp -> if (choices.size > 1) { info = false; pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true; return@onPreviewKeyEvent true }
            Key.DirectionLeft -> { infoIndex = Math.max(0, infoIndex - 1); return@onPreviewKeyEvent true }
            Key.DirectionRight -> { infoIndex = Math.min(infoShows.size - 1, infoIndex + 1); return@onPreviewKeyEvent true }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { info = false; return@onPreviewKeyEvent true }
            else -> {}
        }
        if (it.key == Key.Info) { info = !info; if (info) bar = false; label = false; return@onPreviewKeyEvent true }
        if (it.key == Key.Menu && choices.size > 1) { bar = false; info = false; pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true; return@onPreviewKeyEvent true }
        val digit = digitOf(it.key)
        if (digit != null && catchupStart == null) { digits = (digits + digit).takeLast(4); return@onPreviewKeyEvent true }
        when (it.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                if (gaveUp) { gaveUp = false; errors = 0; status = "Sender wird geöffnet …"; quick = true; retry++; return@onPreviewKeyEvent true }
                if (digits.isNotEmpty()) { val n = digits.toInt(); digits = ""; channelByNumber(app.live?.channels.orEmpty(), n)?.takeIf { c -> c.id != id }?.let { c -> app.replace(Screen.LivePlayer(c.id)) }; return@onPreviewKeyEvent true }
                if (info) { info = false; return@onPreviewKeyEvent true }
                // Fehlt das Bild, geht OK wie bisher zur Quellenwahl; sonst öffnet es die Senderleiste.
                if (status != null && choices.size > 1) { label = true; pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true }
                else if (catchupStart == null) openBar()
                else label = true
                true
            }
            Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { if (catchupStart == null) zap(-1); true }
            Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { if (catchupStart == null) zap(1); true }
            Key.DirectionLeft, Key.DirectionRight -> { if (catchupStart == null) openBar() else label = true; true }
            Key.MediaStop -> { app.back(); true }
            else -> false
        }
    }.focusRequester(root).focusable()
        // Tablet: Tippen zeigt den Sendernamen und öffnet die Streamwahl, nach oben/unten wischen schaltet um.
        .pointerInput(choices, streams?.current, picker) { detectTapGestures { if (picker) picker = false else if (bar || info) { bar = false; info = false } else if (catchupStart == null) openBar() else label = true } }
        .pointerInput(picker) {
            var drag = 0f
            detectVerticalDragGestures(onDragStart = { drag = 0f }, onDragEnd = { if (catchupStart == null && !picker) { if (drag < -120f) zap(1) else if (drag > 120f) zap(-1) } }) { change, dy -> change.consume(); drag += dy }
        }) {
        AndroidView({ PlayerView(it).apply {
            this.player = player
            useController = false
            keepScreenOn = true
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        } }, Modifier.fillMaxSize(), onRelease = { it.player = null })
        status?.let {
            Column(Modifier.align(Alignment.Center), Arrangement.spacedBy(.8.u), Alignment.CenterHorizontally) {
                Heading(waitText(it.ifEmpty { "Lädt …" }, streams?.status, waitSec), size = 1.8f, lines = 3)
                if (waitSec >= 3) Box(Modifier.width(30.u).height(.4.u).background(Color(0x66FFFFFF))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth((waitSec / 15f).coerceIn(0f, 1f)).background(Color.White))
                }
            }
        }
        if (digits.isNotEmpty()) Heading(digits, Modifier.align(Alignment.TopEnd).padding(SafeX, 3.u), 3.2f)
        if (picker) Column(Modifier.align(Alignment.CenterEnd).padding(end = SafeX).width(40.u).background(Color(0xE61D1D21)).padding(1.2.u), Arrangement.spacedBy(.4.u)) {
            Heading("Stream wählen", size = 1.8f)
            choices.forEachIndexed { i, c ->
                val on = i == pick
                Label(if (c.disturbed) "${c.label} – zuletzt gestört" else c.label,
                    Modifier.fillMaxWidth().pointerInput(i, choices) { detectTapGestures { choose(i) } }.background(if (on) Color.White else Color.Transparent).padding(.8.u, .6.u), 1.5f,
                    if (on) Color(0xFF111111) else TextColor, if (c.id == streams?.current) FontWeight.Bold else FontWeight.Normal)
            }
            Label("Gilt für alle, die diesen Sender gerade sehen.", size = 1.2f, color = Muted)
        }
        if (bar && catchupStart == null) {
            val list = (liveList ?: app.live)?.channels.orEmpty()
            val sel = app.liveOrder.getOrNull(barIndex)?.takeIf { it != id }?.let { cid -> list.find { it.id == cid } }
            // Live-Bild des markierten Senders über der Leiste (zweiter Strom: nur bei freiem Anbieterplatz).
            if (sel != null) LiveShot(sel, sel.now, Modifier.align(Alignment.BottomEnd).padding(end = SafeX, bottom = 19.u).width(34.u))
        }
        if (bar && catchupStart == null) ChannelBar(app.liveOrder, (liveList ?: app.live)?.channels.orEmpty(), id, barIndex, nowSec, choices.size > 1, Modifier.align(Alignment.BottomCenter))
        if (info) InfoPanel(channel, infoShows, infoIndex, nowSec, Modifier.align(Alignment.BottomCenter))
        if (label && !bar && !info) Column(Modifier.align(Alignment.TopStart).padding(SafeX, 3.u)) {
            Heading("${channel?.number?.let { "$it  " }.orEmpty()}${channel?.name.orEmpty()}", size = 2.2f)
            if (catchupStart != null) Label(archiveTitle ?: "Archiv", color = Muted)
            else channel?.categories?.takeIf { it.isNotEmpty() }?.let { Label(it.joinToString(" · "), color = Muted) }
        }
    }
}

/** Senderleiste unten über dem laufenden Bild: links/rechts markieren, OK schaltet um (Tipp: der Strom des markierten Senders wird erst dann geöffnet). */
@Composable
private fun ChannelBar(order: List<String>, channels: List<LiveChannel>, current: String, index: Int, now: Double, withSource: Boolean, modifier: Modifier) {
    val app = LocalApp.current
    val state = rememberLazyListState()
    LaunchedEffect(index) { state.animateScrollToItem(Math.max(0, index - 2)) }
    val byId = remember(channels) { channels.associateBy { it.id } }
    Column(modifier.fillMaxWidth().background(Color(0xE6101015)).padding(top = 1.6.u, bottom = 2.u), Arrangement.spacedBy(1.u)) {
        val sel = order.getOrNull(index)?.let { byId[it] }
        Row(Modifier.padding(horizontal = SafeX), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
            Heading(if (sel != null) "${sel.number?.let { "$it  " }.orEmpty()}${sel.name}" else "Quelle wählen", size = 1.8f)
            if (sel?.next != null) Label("Danach: ${sel.next.title}", color = Muted, size = 1.3f)
            if (withSource) Label("▲ Quelle wählen", Modifier.weight(1f), 1.3f, Muted, align = TextAlign.End)
        }
        LazyRow(Modifier.fillMaxWidth(), state, PaddingValues(horizontal = SafeX), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
            itemsIndexed(order, { _, c -> c }) { i, cid ->
                val c = byId[cid]
                val on = i == index
                Column(Modifier.width(24.u).height(8.u).background(if (on) Color.White else Color(0xFF2A2A30), Corner).padding(1.u, .8.u), Arrangement.spacedBy(.4.u)) {
                    val fg = if (on) Color(0xFF111111) else TextColor
                    Row(horizontalArrangement = Arrangement.spacedBy(.8.u), verticalAlignment = Alignment.CenterVertically) {
                        if (c?.logo != null) AsyncImage(app.api.url(c.logo), null, Modifier.width(4.u).height(3.u), contentScale = ContentScale.Fit)
                        Label((if (cid == current) "● " else "") + (c?.number?.let { "$it  " }.orEmpty()) + (c?.name ?: cid), Modifier.weight(1f), 1.4f, fg, FontWeight.SemiBold)
                    }
                    Label(c?.now?.title.orEmpty(), Modifier.fillMaxWidth(), 1.2f, fg.copy(alpha = .8f))
                    if (c?.now != null) Box(Modifier.fillMaxWidth().height(.3.u).background(Color(0x66808088))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(showProgress(c.now, now)).background(if (on) Color(0xFF111111) else Accent))
                    }
                }
            }
            if (withSource) item("quelle") {
                val on = index == order.size
                Box(Modifier.width(14.u).height(8.u).background(if (on) Color.White else Color(0xFF2A2A30), Corner), Alignment.Center) {
                    Label("Quelle wählen", color = if (on) Color(0xFF111111) else TextColor, weight = FontWeight.SemiBold)
                }
            }
        }
    }
}

/** Info-Einblendung: Sendung, Zeit, Fortschritt, Beschreibung; links/rechts blättert durch vorherige und kommende Sendungen. */
@Composable
private fun InfoPanel(channel: LiveChannel?, shows: List<LiveShow>, index: Int, now: Double, modifier: Modifier) {
    val show = shows.getOrNull(index)
    Column(modifier.fillMaxWidth().background(Color(0xEB101015)).padding(SafeX, 2.u), Arrangement.spacedBy(.8.u)) {
        Row(horizontalArrangement = Arrangement.spacedBy(1.6.u), verticalAlignment = Alignment.CenterVertically) {
            Heading("${channel?.number?.let { "$it  " }.orEmpty()}${channel?.name.orEmpty()}", size = 2f)
            if (show != null) Label(relativeText(show, now).replaceFirstChar { it.uppercase() }, color = if (isRunning(show, now)) Color(0xFF7BD88F) else Muted)
            Label("◀ ▶ blättern · ▲ Quelle wählen · Info schließt", Modifier.weight(1f), 1.2f, Muted, align = TextAlign.End)
        }
        if (show == null) Label(if (channel?.now != null) "Programm wird geladen …" else "Für diesen Sender gibt es kein Programm.", color = Muted)
        else {
            Heading(show.title, size = 2.2f, lines = 2)
            Row(horizontalArrangement = Arrangement.spacedBy(1.2.u), verticalAlignment = Alignment.CenterVertically) {
                Label("${rangeText(show, now)} · ${minutesText(Math.round((show.stop - show.start) / 60))}", color = Muted)
                if (isRunning(show, now)) Box(Modifier.width(30.u).height(.4.u).background(Color(0x66808088))) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(showProgress(show, now)).background(Accent))
                }
            }
            Label(show.description ?: "Keine Beschreibung.", Modifier.fillMaxWidth(), 1.5f, TextColor, lines = 4)
        }
    }
}

/** Stummes Live-Bild eines Senders. Öffnet den (geteilten) Strom des Senders; beim Verlassen schließt die Verbindung. Kein erneuter Versuch bei Fehlern. */
@OptIn(UnstableApi::class)
@Composable
private fun LiveVideo(id: String, onPlaying: (Boolean) -> Unit, onFail: () -> Unit) {
    val app = LocalApp.current
    val context = LocalContext.current
    val player = remember {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(app.api.mediaSource(15_000, 30_000)))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(1_500, 6_000, 1_000, 1_500).build())
            .build().apply { volume = 0f }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { onPlaying(state == Player.STATE_READY) }
            override fun onPlayerError(e: PlaybackException) { onPlaying(false); onFail() }
        }
        player.addListener(l)
        player.setMediaItem(MediaItem.Builder().setUri(app.api.liveStream(id)).setMimeType(MimeTypes.VIDEO_MP2T).build())
        player.playWhenReady = true
        player.prepare()
        onDispose { onPlaying(false); player.removeListener(l); player.release() }   // schließt die Verbindung, der Anbieterplatz wird frei
    }
    AndroidView({ PlayerView(it).apply {
        this.player = player
        useController = false
        isFocusable = false
        descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_ZOOM
        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
    } }, Modifier.fillMaxSize(), onRelease = { it.player = null })
}

/** Kategorie-Auswahl über der Senderliste (Menü- oder Blau-Taste). */
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun CategoryPicker(options: List<String?>, current: String?, onPick: (String?) -> Unit) {
    val state = rememberLazyListState()
    val start = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        state.scrollToItem(Math.max(0, options.indexOf(current) - 2))
        repeat(10) { if (runCatching { start.requestFocus() }.getOrDefault(false)) return@LaunchedEffect; delay(50) }
    }
    Box(Modifier.fillMaxSize().background(Color(0xB3000000)).onPreviewKeyEvent { ev ->
        ev.key == Key.DirectionLeft || ev.key == Key.DirectionRight
    }, Alignment.Center) {
        Column(Modifier.width(44.u).background(Color(0xF01D1D21), Corner).padding(1.6.u), Arrangement.spacedBy(.8.u)) {
            Heading("Kategorie wählen", size = 2f)
            LazyColumn(Modifier.height(42.u).focusGroup(), state, verticalArrangement = Arrangement.spacedBy(.4.u)) {
                itemsIndexed(options, { _, c -> c ?: "" }) { i, c ->
                    var mod = Modifier.fillMaxWidth()
                    if (c == current) mod = mod.focusRequester(start)
                    if (i == 0) mod = mod.focusProperties { up = FocusRequester.Cancel }
                    if (i == options.size - 1) mod = mod.focusProperties { down = FocusRequester.Cancel }
                    Surface({ onPick(c) }, mod,
                        shape = ClickableSurfaceDefaults.shape(Corner),
                        colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, Color.White, Color(0xFF111111)),
                        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                        Label((if (c == current) "● " else "") + (c ?: "Alle"), Modifier.fillMaxWidth().padding(1.u, .8.u), 1.6f)
                    }
                }
            }
        }
    }
}
