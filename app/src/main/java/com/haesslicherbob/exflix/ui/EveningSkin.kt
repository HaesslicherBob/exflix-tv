package com.haesslicherbob.exflix.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.MOVIES
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.SERIES
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.Profile

/**
 * Bedienung des Designs „Abendlicht“: kein festes Seitenmenü, volle Breite, dafür ein Schnellmenü (Menü-Taste,
 * „Zurück“ auf Start, „Hoch“ ganz oben). Start und Player haben eigene Tastenwege (siehe [Remote.kt]).
 */
object EveningSkin : Skin {
    @Composable override fun Frame(screen: Screen, content: @Composable () -> Unit) = EveningFrame(screen, content)
}

private val Screen.isHome get() = this == Screen.Home

@Composable
private fun EveningFrame(screen: Screen, content: @Composable () -> Unit) {
    val app = LocalApp.current
    val activity = LocalActivity.current
    var open by remember { mutableStateOf(false) }
    val chip = remember { FocusRequester() }
    BackHandler(true) {
        when (BackRules.action(screen.isHome, open)) {
            BackAction.CloseMenu -> open = false
            BackAction.OpenMenu -> open = true
            BackAction.Exit -> activity?.moveTaskToBack(true)
            BackAction.Pop -> app.back()
        }
    }
    Box(Modifier.fillMaxSize().onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && (e.key == Key.Menu) && !open) { open = true; true } else false
    }) {
        content()
        Row(Modifier.align(Alignment.TopEnd).padding(SafeX, 2.u), Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
            if (screen.isHome) Label("OK Details · langes OK abspielen", color = Muted, size = 1.2f)
            TvButton("Schnellmenü", Modifier.focusRequester(chip), R.drawable.ic_menu, small = true) { open = true }
        }
        if (open) QuickMenu(screen) { open = false }
    }
}

@Composable
internal fun QuickMenu(screen: Screen, close: () -> Unit) {
    val app = LocalApp.current
    val inLive = screen == Screen.Live
    val profiles = loadedProfiles()
    val list = profiles.value.orEmpty()
    val tiles = remember(inLive) { Quick.tiles(inLive) }
    val first = remember { FocusRequester() }
    Box(Modifier.fillMaxSize().background(Color(0xA0050610))) {
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Panel, RoundedCornerShape(topStart = 5.u, topEnd = 5.u))
            .padding(SafeX, 2.4.u).focusGroup(), Arrangement.spacedBy(1.6.u)) {
            Heading("Schnellmenü", size = 2.8f)
            Row(Modifier.focusGroup(), Arrangement.spacedBy(1.2.u)) {
                tiles.forEachIndexed { n, t ->
                    QuickTile(t, subtitle(t), if (n == 0) Modifier.focusRequester(first) else Modifier) {
                        close()
                        when (t) {
                            Tile.Weiter -> app.root(Screen.Home)
                            Tile.Live -> app.root(Screen.Live)
                            Tile.Suche -> app.root(Screen.Search)
                            Tile.Filme -> app.root(Screen.Browse(MOVIES))
                            Tile.Serien -> app.root(Screen.Browse(SERIES))
                            Tile.Liste -> app.root(Screen.Favorites)
                        }
                    }
                }
            }
            if (list.isNotEmpty()) Row(Modifier.focusGroup(), Arrangement.spacedBy(2.u), Alignment.CenterVertically) {
                Label("Wer schaut?", Modifier.width(14.u), 1.6f, Muted)
                list.forEach { p -> QuickProfile(p, p.id == app.profile?.id) { close(); if (p.pin && p.id != app.profile?.id) app.go(Screen.Pin(p)) else app.choose(p) } }
            }
        }
    }
    LaunchedEffect(Unit) { focusSoon(first) }
}

private fun subtitle(t: Tile) = when (t) {
    Tile.Weiter -> "zur Startseite"; Tile.Live -> "Fernsehen"; Tile.Suche -> "Mediathek"; Tile.Filme -> "Mediathek"; Tile.Serien -> "Mediathek"; Tile.Liste -> "Gemerktes"
}

@Composable
private fun loadedProfiles(): androidx.compose.runtime.State<List<Profile>?> {
    val app = LocalApp.current
    return androidx.compose.runtime.produceState<List<Profile>?>(null) { value = runCatching { app.api.profiles() }.getOrNull() }
}

@Composable
private fun QuickTile(t: Tile, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier.size(13.u, 9.u).semantics { contentDescription = t.label }, shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(3.u)),
        colors = ClickableSurfaceDefaults.colors(ButtonColor, TextColor, TextColor.copy(alpha = .95f), Color(0xFF111111)),
        border = ClickableSurfaceDefaults.border(focusedBorder = Border(androidx.compose.foundation.BorderStroke(4.dp, Accent), shape = RoundedCornerShape(3.u))),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f)) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Label(t.label, size = 2f, weight = FontWeight.Bold, align = TextAlign.Center)
            Label(sub, size = 1.2f, align = TextAlign.Center)
        }
    }
}

@Composable
private fun QuickProfile(p: Profile, current: Boolean, onClick: () -> Unit) {
    val color = runCatching { Color(android.graphics.Color.parseColor(p.color)) }.getOrDefault(SurfaceColor)
    Surface(onClick, Modifier.size(7.u).semantics { contentDescription = p.name }, shape = ClickableSurfaceDefaults.shape(CircleShape),
        colors = ClickableSurfaceDefaults.colors(color, TextColor, color, TextColor),
        border = ClickableSurfaceDefaults.border(Border(androidx.compose.foundation.BorderStroke(if (current) 3.dp else 0.dp, Accent), shape = CircleShape),
            Border(androidx.compose.foundation.BorderStroke(4.dp, Color.White), shape = CircleShape)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f)) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Heading(p.initial, size = 2.6f) }
    }
}

/** Player im Abendlicht: „Runter“ zeigt Ton und Untertitel, „Hoch“ die nächste Folge, jeweils direkt im Bild (Wege: [Shelf]). */
@Composable
internal fun androidx.compose.foundation.layout.BoxScope.EveningShelf(state: PlayerState, kind: String, close: () -> Unit) {
    val info = state.info ?: return
    val next = info.next
    val audioSel = info.audioTracks.indexOfFirst { it.index == state.audio }.coerceAtLeast(0)
    val start = remember { Shelf.open(next != null, info.audioTracks.size, info.subtitleTracks.size + 1, audioSel, fromUp = kind == "next") }
    val focus = remember { FocusRequester() }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xF2080A12))))
        .padding(SafeX, 8.u, SafeX, 3.u).focusGroup(), Arrangement.spacedBy(1.6.u)) {
        Heading(info.title, size = 2.2f)
        if (next != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Label("Weiter", Modifier.width(14.u), 1.6f, Muted)
            TvButton("Nächste Folge: ${next.subtitle ?: next.title}", if (start.rows[start.row] == ShelfRow.Next) Modifier.focusRequester(focus) else Modifier, R.drawable.ic_next, primary = true) { close(); state.pressNext() }
        }
        if (info.audioTracks.isNotEmpty()) Row(Modifier.focusGroup(), Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
            Label("Ton", Modifier.width(14.u), 1.6f, Muted)
            info.audioTracks.forEachIndexed { n, t ->
                TvButton(t.label, if (start.rows[start.row] == ShelfRow.Audio && n == start.col) Modifier.focusRequester(focus) else Modifier, selected = t.index == state.audio, small = true) { close(); state.chooseAudio(t) }
            }
        }
        Row(Modifier.focusGroup(), Arrangement.spacedBy(1.u), Alignment.CenterVertically) {
            Label("Untertitel", Modifier.width(14.u), 1.6f, Muted)
            TvButton("Aus", Modifier, selected = state.subtitle == null, small = true) { close(); state.chooseSubtitle(null) }
            info.subtitleTracks.forEach { t -> TvButton(t.label, Modifier, selected = t.index == state.subtitle, small = true) { close(); state.chooseSubtitle(t) } }
        }
        Label("Zurück schließt", color = Muted, size = 1.2f)
    }
    LaunchedEffect(Unit) { focusSoon(focus) }
}
