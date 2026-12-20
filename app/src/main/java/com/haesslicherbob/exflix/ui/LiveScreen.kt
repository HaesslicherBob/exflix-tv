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
import androidx.compose.foundation.lazy.LazyRow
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
import com.haesslicherbob.exflix.data.LiveList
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

// ---- Liste -------------------------------------------------------------------

/** Live-TV: Sender nach Kategorie und Suche; Auswählen öffnet den Sender, Hoch/Runter dort wechselt ihn. */
@Composable
fun LiveScreen() {
    val app = LocalApp.current
    val entry = LocalEntry.current
    var text by entry.keep("text") { mutableStateOf("") } as MutableState<String>
    var category by entry.keep("category") { mutableStateOf<String?>(null) } as MutableState<String?>
    val data = loaded("live") { app.api.live().also { app.live = it } }
    InitialFocus("input", data.value != null)
    Content(data) { all ->
        val shown = filterChannels(all, category, text)
        LazyVerticalGrid(GridCells.Fixed(5), Modifier.fillMaxSize(), entry.keep("grid") { LazyGridState() },
            PaddingValues(MenuX, 2.4.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(.8.u), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
            item("head", { GridItemSpan(maxLineSpan) }) {
                Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u), Alignment.CenterVertically) {
                    TextInput(text, { text = it }, "Sender suchen", Modifier.width(40.u).remembered("input"))
                }
            }
            if (all.categories.isNotEmpty()) item("cats", { GridItemSpan(maxLineSpan) }) {
                LazyRow(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(.8.u)) {
                    items(listOf<String?>(null) + all.categories, { it ?: "" }) { c ->
                        TvButton(c ?: "Alle", Modifier.remembered("cat:${c ?: ""}"), small = true, selected = c == category) { category = c }
                    }
                }
            }
            if (shown.isEmpty()) item("none", { GridItemSpan(maxLineSpan) }) {
                Label(if (all.channels.isEmpty()) "Noch keine Sender eingerichtet." else "Kein Sender passt.", color = Muted)
            }
            items(shown, { it.id }) { c ->
                Surface({ app.liveOrder = shown.map { it.id }; app.go(Screen.LivePlayer(c.id)) }, Modifier.fillMaxWidth().height(10.u).remembered("ch:${c.id}"),
                    shape = ClickableSurfaceDefaults.shape(Corner),
                    colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, Color.White, Color(0xFF111111)),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
                    Column(Modifier.fillMaxSize().padding(.8.u), Arrangement.Center, Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().weight(1f), Alignment.Center) {
                            if (c.logo != null) AsyncImage(app.api.url(c.logo), null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                            else Label(c.number?.toString().orEmpty(), size = 2.4f, color = Muted)
                        }
                        Label(c.name, Modifier.fillMaxWidth(), 1.3f, weight = androidx.compose.ui.text.font.FontWeight.SemiBold, align = TextAlign.Center)
                    }
                }
            }
        }
    }
}

// ---- Wiedergabe --------------------------------------------------------------

/** Vollbild-Sender: Hoch/Runter (und Kanal +/−) wechseln den Sender, Zurück geht in die Liste. */
@OptIn(UnstableApi::class)
@Composable
fun LivePlayerScreen(id: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val root = remember { FocusRequester() }
    var status by remember { mutableStateOf<String?>("Sender wird geöffnet …") }
    var label by remember { mutableStateOf(true) }
    var retry by remember { mutableStateOf(0) }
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
            override fun onPlayerError(e: PlaybackException) { status = "Der Sender liefert gerade kein Bild."; retry++ }
        }
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    LaunchedEffect(retry) {
        if (retry > 0) { delay(4_000); status = "Sender wird neu geöffnet …" }
        player.setMediaItem(MediaItem.Builder().setUri(app.api.liveStream(id)).setMimeType(MimeTypes.VIDEO_MP2T).build())
        player.playWhenReady = true
        player.prepare()
    }
    LaunchedEffect(Unit) { root.requestFocus() }
    LaunchedEffect(label) { if (label) { delay(4_000); label = false } }
    BackHandler { app.back() }

    fun zap(step: Int) {
        label = true
        zapTarget(app.liveOrder, id, step)?.let { app.replace(Screen.LivePlayer(it)) }
    }
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent {
        if (it.key == Key.Back) { if (it.type == KeyEventType.KeyUp) app.back(); return@onPreviewKeyEvent true }
        if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (it.key) {
            Key.DirectionUp, Key.ChannelUp, Key.PageUp -> { zap(-1); true }
            Key.DirectionDown, Key.ChannelDown, Key.PageDown -> { zap(1); true }
            Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.DirectionLeft, Key.DirectionRight -> { label = true; true }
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
        if (label) Column(Modifier.align(Alignment.TopStart).padding(SafeX, 3.u)) {
            Heading("${channel?.number?.let { "$it  " }.orEmpty()}${channel?.name.orEmpty()}", size = 2.2f)
            channel?.categories?.takeIf { it.isNotEmpty() }?.let { Label(it.joinToString(" · "), color = Muted) }
        }
    }
}
