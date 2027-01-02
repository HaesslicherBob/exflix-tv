package com.haesslicherbob.exflix.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.tv.material3.ClickableSurfaceDefaults
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.MOVIES
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.SERIES
import com.haesslicherbob.exflix.Screen

private class Entry(val text: String, val icon: Int, val screen: Screen)

/** Seitenmenü links: schmal nur Symbole, mit Fokus klappt es auf. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MenuFrame(screen: Screen, content: @Composable () -> Unit) {
    val app = LocalApp.current
    val activity = LocalActivity.current
    val entries = listOf(
        Entry("Suche", R.drawable.ic_search, Screen.Search), Entry(if (compass) "Kompass" else "Start", R.drawable.ic_home, Screen.Home),
        Entry("Filme", R.drawable.ic_film, Screen.Browse(MOVIES)), Entry("Serien", R.drawable.ic_tv, Screen.Browse(SERIES)),
        *(if (compass) arrayOf(Entry("Alle Reihen", R.drawable.ic_grid, Screen.Catalog)) else emptyArray()),
        Entry("Live-TV", R.drawable.ic_live, Screen.Live), Entry("Meine Liste", R.drawable.ic_heart, Screen.Favorites),
        Entry("Verlauf", R.drawable.ic_clock, Screen.History), Entry("Entdecken", R.drawable.ic_dice, Screen.Discover), Entry("Wünsche", R.drawable.ic_gift, Screen.Wishes))
    val here = if (screen is Screen.Library) Screen.Browse(screen.kind) else screen
    var open by remember { mutableStateOf(false) }
    val current = remember { FocusRequester() }
    val width by animateDpAsState(if (open) 22.u else 6.4.u, label = "Menü")

    // Auf „Start“ führt „Zurück“ erst ins Menü, dort noch einmal aus der App.
    BackHandler(screen == Screen.Home) { if (open) activity?.moveTaskToBack(true) else runCatching { current.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        // Das aufgeklappte Menü schiebt den Inhalt zur Seite, statt ihn zu verdecken.
        Box(Modifier.fillMaxSize().padding(start = width - 6.4.u)) { content() }
        Column(Modifier.width(width).fillMaxHeight().then(if (soft) Modifier.padding(.8.u, 1.6.u).background(if (open) Panel else SurfaceColor.copy(alpha = .7f), RoundedCornerShape(3.u)) else Modifier).background(if (open) SolidColor(Color.Transparent) else if (soft) SolidColor(Color.Transparent) else Brush.horizontalGradient(.75f to Background, 1f to Color.Transparent))
            .onFocusChanged { open = it.hasFocus }
            .focusProperties { onEnter = { runCatching { current.requestFocus() } } }.focusGroup()
            .padding(.9.u, 2.4.u), Arrangement.spacedBy(.5.u)) {
            Box(Modifier.height(4.u).padding(start = 1.1.u), Alignment.CenterStart) {
                val name = stringResource(R.string.app_name)
                if (open) Brand(name) else Brand(name.take(2), 1.8f)
            }
            // Die Einträge scrollen, wenn sie nicht alle auf den Bildschirm passen; das Profil bleibt unten stehen.
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), Arrangement.spacedBy(.4.u)) {
                for (e in entries) Item(e.text, e.icon, open, e.screen == here, if (e.screen == here) Modifier.focusRequester(current) else Modifier) {
                    if (e.screen == screen) app.stack.last().restoreFocus = true else app.root(e.screen)
                }
            }
            Item(app.profile?.name ?: "Profil", R.drawable.ic_user, open, false) { app.go(Screen.Profiles) }
        }
    }
}

@Composable
private fun Item(text: String, icon: Int, open: Boolean, here: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(onClick, modifier.fillMaxWidth().height(3.8.u).semantics { contentDescription = text },
        shape = ClickableSurfaceDefaults.shape(Pill),
        colors = ClickableSurfaceDefaults.colors(if (here) Color(0x26FFFFFF) else Color.Transparent, if (here) TextColor else Muted, Color.White, Color(0xFF111111)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
        Row(Modifier.fillMaxSize().padding(start = 1.4.u), Arrangement.spacedBy(1.5.u), Alignment.CenterVertically) {
            Symbol(icon, 1.9.u)
            if (open) Label(text, size = 1.5f, weight = FontWeight.SemiBold)
        }
        if (here && soft) Box(Modifier.align(Alignment.CenterStart).padding(start = .4.u).size(.6.u).background(Accent, CircleShape))
        else if (here) Box(Modifier.align(Alignment.CenterStart).width(.3.u).height(2.u).background(Accent))
    }
}
