package com.haesslicherbob.exflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.Screen

/** Person aus einer Besetzung: Bild, Fakten, Lebenslauf und ihre Titel aus der Bibliothek. Alle Texte kommen vom Server. */
@Composable
fun PersonScreen(id: String) {
    val app = LocalApp.current
    val state = loaded("person") { app.api.person(id) }
    Content(state) { d ->
        InitialFocus(d.items.firstOrNull()?.let { "person:${it.id}" } ?: "none", d.items.isNotEmpty())
        LazyVerticalGrid(GridCells.Fixed(7), Modifier.fillMaxWidth(), LocalEntry.current.keep("grid") { LazyGridState() },
            PaddingValues(SafeX, 3.u, SafeX, 6.u), verticalArrangement = Arrangement.spacedBy(1.4.u), horizontalArrangement = Arrangement.spacedBy(1.u)) {
            item("head", { GridItemSpan(maxLineSpan) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(2.u)) {
                    Picture(d.image, 400, d.name.take(1), Modifier.size(11.u).clip(CircleShape))
                    Column(Modifier.width(80.u)) {
                        Heading(d.name, size = 2.8f)
                        for (f in d.facts) Label(f, Modifier.padding(top = .3.u), 1.3f, Muted)
                        d.biography?.let { Label(it, Modifier.padding(top = .8.u), 1.3f, TextColor, lines = 6) }
                    }
                }
            }
            item("title", { GridItemSpan(maxLineSpan) }) { Heading(d.message ?: "Titel in deiner Bibliothek (${d.items.size})", size = 1.7f) }
            items(d.items, { it.id }) { c ->
                CardView(c, Modifier.remembered("person:${c.id}"), width = 10.8.u, poster = true) { app.go(Screen.Title(c.id)) }
            }
        }
    }
}
