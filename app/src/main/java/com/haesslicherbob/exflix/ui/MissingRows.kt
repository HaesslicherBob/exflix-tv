package com.haesslicherbob.exflix.ui

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.Collection
import com.haesslicherbob.exflix.data.MissingWish
import kotlinx.coroutines.launch

/** Badge einer fehlenden Folge oder Staffel: noch nicht erschienen, schon gewünscht oder wünschbar. */
internal fun missingBadge(upcoming: Boolean, wish: MissingWish?): String = when {
    upcoming -> "Noch nicht erschienen"
    wish == null -> "Wünschen"
    wish.status == "verfuegbar" -> "Jetzt verfügbar"
    else -> "✓ " + wish.statusText
}

/**
 * „Fehlt noch“: Folgen der gewählten Staffel und ganze Staffeln, die bei TMDB stehen, aber nicht in der Bibliothek liegen.
 * Ausgegraut; ein Klick wünscht (nur ein Wunsch, kein Download), noch einmal klicken zieht ihn zurück.
 */
@Composable
fun MissingRows(series: String, season: Int?) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = loaded("missing") { app.api.missing(series) }
    val missing = state.value ?: return
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    fun tap(upcoming: Boolean, wish: MissingWish?, seasonNo: Int, episode: Int?) {
        if (upcoming) return toast("Das gibt es noch nicht")
        if (wish?.status == "verfuegbar") return toast("Jetzt verfügbar: Seite neu öffnen")
        scope.launch {
            try {
                if (wish != null) {
                    app.api.wishRemove(wish.id)
                    state.value = app.api.missing(series)
                    toast("Wunsch zurückgezogen")
                } else {
                    state.value = app.api.missingWish(series, seasonNo, episode)
                    toast("Gewünscht: der Administrator entscheidet")
                }
            } catch (e: ApiError) { toast(e.message ?: "Das hat nicht geklappt") }
        }
    }
    val episodes = missing.episodes.filter { it.season == season && it.season != 0 }
    if (episodes.isNotEmpty()) CardRow("missing:episodes:$season", "Fehlt noch in dieser Staffel", SafeX) {
        items(episodes, { "e${it.season}-${it.episode}" }) { e ->
            val card = Card("m-${e.season}-${e.episode}", "episode", "${e.episode}. ${e.title}",
                overview = listOfNotNull(e.subtitle, e.overview).joinToString(" · "), badge = missingBadge(e.upcoming, e.wish))
            Box(Modifier.alpha(.6f)) {
                CardView(card, Modifier.remembered("missing:${e.season}:${e.episode}"), width = 18.u, text = true) { tap(e.upcoming, e.wish, e.season, e.episode) }
            }
        }
    }
    val regular = missing.seasons.filter { !it.extras }
    if (regular.isNotEmpty()) CardRow("missing:seasons", "Staffeln, die fehlen", SafeX) {
        items(regular, { "s${it.season}" }) { s ->
            val card = Card("ms-${s.season}", "series", s.title, overview = s.subtitle, badge = missingBadge(s.upcoming, s.wish))
            Box(Modifier.alpha(.6f)) {
                CardView(card, Modifier.remembered("missing:season:${s.season}"), width = 18.u, text = true) { tap(s.upcoming, s.wish, s.season, null) }
            }
        }
    }
    // Extras (Staffel 0) stehen für sich: eine fehlende Extras-Staffel und einzelne fehlende Extras
    val extraSeasons = missing.seasons.filter { it.extras }
    val extraEpisodes = missing.episodes.filter { it.season == 0 }
    if (extraSeasons.isNotEmpty() || extraEpisodes.isNotEmpty()) CardRow("missing:extras", "Extras, die fehlen", SafeX) {
        items(extraSeasons, { "xs${it.season}" }) { s ->
            val card = Card("ms-${s.season}", "series", s.title, overview = s.subtitle, badge = missingBadge(s.upcoming, s.wish))
            Box(Modifier.alpha(.6f)) {
                CardView(card, Modifier.remembered("missing:xseason:${s.season}"), width = 18.u, text = true) { tap(s.upcoming, s.wish, s.season, null) }
            }
        }
        items(extraEpisodes, { "xe${it.episode}" }) { e ->
            val card = Card("m-0-${e.episode}", "episode", "${e.episode}. ${e.title}",
                overview = listOfNotNull(e.subtitle, e.overview).joinToString(" · "), badge = missingBadge(e.upcoming, e.wish))
            Box(Modifier.alpha(.6f)) {
                CardView(card, Modifier.remembered("missing:xepisode:${e.episode}"), width = 18.u, text = true) { tap(e.upcoming, e.wish, 0, e.episode) }
            }
        }
    }
}

/** „Fehlt in der Reihe“: Teile der Filmreihe, die nicht in der Bibliothek liegen. Ausgegraut; ein Klick wünscht, noch einmal zieht zurück. */
@Composable
fun CollectionRow(movie: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = loaded("collection") { try { app.api.collection(movie) } catch (e: ApiError) { Collection() } }
    val reihe = state.value ?: return
    if (reihe.parts.isEmpty()) return
    fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    CardRow("missing:collection", "Fehlt in der Reihe „${reihe.name}“", SafeX) {
        items(reihe.parts, { "c${it.tmdbId}" }) { p ->
            val card = Card("mc-${p.tmdbId}", "movie", p.title, overview = p.subtitle, badge = missingBadge(p.upcoming, p.wish))
            Box(Modifier.alpha(.6f)) {
                CardView(card, Modifier.remembered("missing:collection:${p.tmdbId}"), width = 18.u, text = true) {
                    when {
                        p.upcoming -> toast("Das gibt es noch nicht")
                        p.wish?.status == "verfuegbar" -> toast("Jetzt verfügbar: Seite neu öffnen")
                        else -> scope.launch {
                            try {
                                if (p.wish != null) { app.api.wishRemove(p.wish.id); toast("Wunsch zurückgezogen") }
                                else { app.api.wishPart(p); toast("Gewünscht: der Administrator entscheidet") }
                                state.value = app.api.collection(movie)
                            } catch (e: ApiError) { toast(e.message ?: "Das hat nicht geklappt") }
                        }
                    }
                }
            }
        }
    }
}
