package com.haesslicherbob.exflix.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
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
import com.haesslicherbob.exflix.data.LiveStreams
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay

/** Sender, die zu Kategorie und Suchtext passen, in der Reihenfolge der Liste. */
internal fun filterChannels(all: LiveList, category: String?, text: String): List<LiveChannel> {
    val q = text.trim().lowercase()
    return all.channels.filter { (category == null || category in it.categories) && (q.isEmpty() || q in it.name.lowercase()) }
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
    InitialFocus("input", data.value != null)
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
        val shown = filterChannels(all, category, text)
        var selected by remember { mutableStateOf<String?>(null) }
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
        Column(Modifier.fillMaxSize().padding(MenuX, 2.4.u, SafeX, 3.u), Arrangement.spacedBy(1.2.u)) {
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                TextInput(text, { text = it }, "Sender suchen", Modifier.width(40.u).remembered("input"))
            }
            if (all.categories.isNotEmpty()) LazyRow(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
                items(listOf<String?>(null) + all.categories, { it ?: "" }) { c ->
                    TvButton(c ?: "Alle", Modifier.remembered("cat:${c ?: ""}"), small = true, selected = c == category) { category = c }
                }
            }
            if (shown.isEmpty()) Label(if (all.channels.isEmpty()) "Noch keine Sender eingerichtet." else "Kein Sender passt.", color = Muted)
            Row(Modifier.fillMaxWidth().weight(1f), Arrangement.spacedBy(1.4.u)) {
                LazyColumn(Modifier.weight(1.15f).fillMaxHeight().focusRestorer(), entry.keep("list") { LazyListState() }, verticalArrangement = Arrangement.spacedBy(.5.u)) {
                    items(shown, { it.id }) { c ->
                        Surface({ app.liveOrder = shown.map { it.id }; app.go(Screen.LivePlayer(c.id)) },
                            Modifier.fillMaxWidth().height(7.4.u).remembered("ch:${c.id}").onFocusChanged { if (it.hasFocus) selected = c.id },
                            shape = ClickableSurfaceDefaults.shape(Corner),
                            colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, Color.White, Color(0xFF111111)),
                            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                            Row(Modifier.fillMaxSize().padding(.8.u, .6.u), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                                Box(Modifier.width(5.6.u).fillMaxHeight(), Alignment.Center) {
                                    if (c.logo != null) AsyncImage(app.api.url(c.logo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                                    else Label(c.number?.toString().orEmpty(), size = 2f, color = Muted)
                                }
                                Column(Modifier.weight(1f), Arrangement.Center) {
                                    Label(c.name, Modifier.fillMaxWidth(), 1.5f, weight = FontWeight.SemiBold)
                                    Label(c.now?.title.orEmpty(), Modifier.fillMaxWidth(), 1.3f, color = LocalContentColor.current.copy(alpha = .75f))
                                    if (c.now != null) Box(Modifier.padding(top = .4.u).fillMaxWidth().height(.3.u).background(Color(0x66808088))) {
                                        Box(Modifier.fillMaxHeight().fillMaxWidth(showProgress(c.now, now)).background(Accent))
                                    }
                                }
                            }
                        }
                    }
                }
                LazyColumn(Modifier.weight(1.2f).fillMaxHeight().focusGroup().focusProperties { enter = { if (current != null) currentRequester else FocusRequester.Default } },
                    epgState0, verticalArrangement = Arrangement.spacedBy(.3.u)) {
                    if (epgState.isNotEmpty()) item("state") { Label(epgState, color = Muted) }
                    itemsIndexed(programmes, { _, s -> s.start }) { i, s ->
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
                    if (detail != null) {
                        Heading(detail.title, size = 2f, lines = 2)
                        Label("${rangeText(detail, now)} · ${minutesText(Math.round((detail.stop - detail.start) / 60))}", color = Muted)
                        Label(detail.description ?: "Keine Beschreibung.", Modifier.fillMaxWidth(), 1.4f, lines = 12)
                        if (detail.catchup && detail.stop <= now) Label("Im Archiv: OK spielt die Sendung von vorn (ohne Spulen).", color = Muted)
                    }
                }
            }
        }
    }
}

/** Vorschau: Standbild (nur aus einem Strom, der ohnehin läuft, oder das zuletzt gesicherte), sonst Sendungsbild, sonst Senderlogo. */
@Composable
private fun LiveShot(channel: LiveChannel, show: LiveShow?) {
    val app = LocalApp.current
    val cache = remember { mutableMapOf<String, Pair<Long, LiveImage?>>() }
    var image by remember { mutableStateOf<ImageBitmap?>(null) }
    var note by remember { mutableStateOf("") }
    LaunchedEffect(channel.id, show?.start) {
        image = null; note = ""
        delay(300)   // beim Durchblättern nicht jeden Sender abfragen
        val hit = cache[channel.id]?.takeIf { System.currentTimeMillis() - it.first < 20_000 }
        val preview = if (hit != null) hit.second else app.api.livePreview(channel.id).also { cache[channel.id] = System.currentTimeMillis() to it }
        val got = preview ?: show?.takeIf { it.hasImage }?.let { app.api.liveProgrammeImage(channel.id, it.start) }
        image = got?.let { withContext(Dispatchers.Default) { decodeImage(it.bytes) } }
        note = if (preview != null) imageAgeText(preview.age) else ""
    }
    Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black), Alignment.Center) {
        val img = image
        if (img != null) Image(img, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (channel.logo != null) AsyncImage(app.api.url(channel.logo), null, Modifier.fillMaxSize().padding(2.u), contentScale = ContentScale.Fit)
        if (note.isNotEmpty()) Label(note, Modifier.align(Alignment.BottomStart).background(Color(0xB3000000)).padding(.8.u, .2.u), 1.2f)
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

// ---- Wiedergabe --------------------------------------------------------------

/** Vollbild-Sender: Hoch/Runter (und Kanal +/−) wechseln den Sender, Zurück geht in die Liste. */
@OptIn(UnstableApi::class)
@Composable
fun LivePlayerScreen(id: String, catchupStart: Double? = null) {
    val app = LocalApp.current
    val context = LocalContext.current
    val root = remember { FocusRequester() }
    var status by remember { mutableStateOf<String?>("Sender wird geöffnet …") }
    var label by remember { mutableStateOf(true) }
    var retry by remember { mutableStateOf(0) }
    var streams by remember { mutableStateOf<LiveStreams?>(null) }
    var picker by remember { mutableStateOf(false) }
    var pick by remember { mutableStateOf(0) }
    var reload by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    val channel = app.live?.channels?.find { it.id == id }
    val player = remember {
        ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
            .setMediaSourceFactory(DefaultMediaSourceFactory(DefaultHttpDataSource.Factory().setConnectTimeoutMs(15_000).setReadTimeoutMs(30_000)))
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(2_000, 10_000, 1_000, 2_000).build())
            .build()
    }
    DisposableEffect(Unit) { onDispose { player.release() } }   // schließt die Verbindung, der Anbieterplatz wird frei
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) { if (state == Player.STATE_READY) status = null else if (state == Player.STATE_BUFFERING && status == null) status = "" }
            override fun onPlayerError(e: PlaybackException) {
                if (catchupStart != null) { status = "Die Sendung ist im Archiv gerade nicht abrufbar."; return }   // kein Dauerversuch gegen den Anbieter
                status = "Der Sender liefert gerade kein Bild."; retry++
            }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(retry) {
        if (retry > 0) { delay(4_000); status = "Sender wird neu geöffnet …" }
        player.setMediaItem(MediaItem.Builder().setUri(if (catchupStart != null) app.api.liveCatchup(id, catchupStart) else app.api.liveStream(id)).setMimeType(MimeTypes.VIDEO_MP2T).build())
        player.playWhenReady = true
        player.prepare()
    }
    LaunchedEffect(id, reload) { if (catchupStart == null) streams = runCatching { app.api.liveStreams(id) }.getOrNull() }
    var archiveTitle by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(id, catchupStart) {
        if (catchupStart != null) archiveTitle = runCatching { app.api.liveEpg(id) }.getOrNull()?.programmes?.find { it.start == catchupStart }
            ?.let { "Archiv: ${it.title} · ${rangeText(it, it.stop)}" } ?: "Archiv"
    }
    LaunchedEffect(Unit) { root.requestFocus() }
    LaunchedEffect(label) { if (label) { delay(4_000); label = false } }
    BackHandler { app.back() }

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
        if (it.key == Key.Back) { if (it.type == KeyEventType.KeyUp) { if (picker) picker = false else app.back() }; return@onPreviewKeyEvent true }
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
        when (it.key) {
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                label = true
                if (choices.size > 1) { pick = Math.max(0, choices.indexOfFirst { c -> c.id == streams?.current }); picker = true }
                true
            }
            Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { if (catchupStart == null) zap(-1); true }
            Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { if (catchupStart == null) zap(1); true }
            Key.DirectionLeft, Key.DirectionRight -> { label = true; true }
            Key.MediaStop -> { app.back(); true }
            else -> false
        }
    }.focusRequester(root).focusable()) {
        AndroidView({ PlayerView(it).apply {
            this.player = player
            useController = false
            keepScreenOn = true
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        } }, Modifier.fillMaxSize(), onRelease = { it.player = null })
        status?.let { Heading(it.ifEmpty { "Lädt …" }, Modifier.align(Alignment.Center), 1.8f) }
        if (picker) Column(Modifier.align(Alignment.CenterEnd).padding(end = SafeX).width(40.u).background(Color(0xE61D1D21)).padding(1.2.u), Arrangement.spacedBy(.4.u)) {
            Heading("Stream wählen", size = 1.8f)
            choices.forEachIndexed { i, c ->
                val on = i == pick
                Label(if (c.disturbed) "${c.label} – zuletzt gestört" else c.label,
                    Modifier.fillMaxWidth().background(if (on) Color.White else Color.Transparent).padding(.8.u, .6.u), 1.5f,
                    if (on) Color(0xFF111111) else TextColor, if (c.id == streams?.current) FontWeight.Bold else FontWeight.Normal)
            }
            Label("Gilt für alle, die diesen Sender gerade sehen.", size = 1.2f, color = Muted)
        }
        if (label) Column(Modifier.align(Alignment.TopStart).padding(SafeX, 3.u)) {
            Heading("${channel?.number?.let { "$it  " }.orEmpty()}${channel?.name.orEmpty()}", size = 2.2f)
            if (catchupStart != null) Label(archiveTitle ?: "Archiv", color = Muted)
            else channel?.categories?.takeIf { it.isNotEmpty() }?.let { Label(it.joinToString(" · "), color = Muted) }
        }
    }
}
