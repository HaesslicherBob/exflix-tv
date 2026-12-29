package com.haesslicherbob.exflix.ui

/**
 * Bedienlogik des Designs „Abendlicht“ als reines Modell ohne Oberfläche, damit sich Tastenwege und
 * Zurück-Taste mit Unit-Tests prüfen lassen. Die Bildschirme stellen nur dar, was hier entschieden wird.
 */
enum class Dir { Left, Right, Up, Down }

/** Kacheln des Schnellmenüs. */
enum class Tile(val label: String) {
    Weiter("Weiter"), Live("Live-TV"), Suche("Suche"), Filme("Filme"), Serien("Serien"), Liste("Meine Liste")
}

/** Fokus im Schnellmenü: obere Reihe die Kacheln, untere Reihe die Profile. */
data class QuickState(val tiles: List<Tile>, val profiles: Int, val inProfiles: Boolean, val index: Int, val current: Int = 0)

object Quick {
    /** Aus dem Live-TV sind „Filme“ und „Serien“ vorn (ein Druck zurück zur Mediathek); sonst steht „Weiter“ vorn. */
    fun tiles(inLive: Boolean): List<Tile> =
        if (inLive) listOf(Tile.Filme, Tile.Serien, Tile.Weiter, Tile.Suche, Tile.Liste)
        else listOf(Tile.Weiter, Tile.Live, Tile.Suche, Tile.Filme, Tile.Serien, Tile.Liste)

    fun open(inLive: Boolean, profiles: Int, current: Int) = QuickState(tiles(inLive), profiles, false, 0, current)

    fun move(s: QuickState, dir: Dir): QuickState = when {
        !s.inProfiles -> when (dir) {
            Dir.Left -> s.copy(index = (s.index - 1).coerceAtLeast(0))
            Dir.Right -> s.copy(index = (s.index + 1).coerceAtMost(s.tiles.lastIndex))
            Dir.Down -> if (s.profiles > 0) s.copy(inProfiles = true, index = s.current.coerceIn(0, s.profiles - 1)) else s
            Dir.Up -> s
        }
        else -> when (dir) {
            Dir.Left -> s.copy(index = (s.index - 1).coerceAtLeast(0))
            Dir.Right -> s.copy(index = (s.index + 1).coerceAtMost(s.profiles - 1))
            Dir.Up -> s.copy(inProfiles = false, index = 0)
            Dir.Down -> s
        }
    }

    /** Ein Druck auf OK: Kachel oder Profil. */
    sealed interface Pick { data class Go(val tile: Tile) : Pick; data class Profile(val index: Int) : Pick }
    fun ok(s: QuickState): Pick = if (s.inProfiles) Pick.Profile(s.index) else Pick.Go(s.tiles[s.index])
}

/** Was die Zurück-Taste auf einem Hauptbildschirm tut. */
enum class BackAction { CloseMenu, OpenMenu, Exit, Pop }

object BackRules {
    fun action(isHome: Boolean, menuOpen: Boolean): BackAction = when {
        menuOpen && isHome -> BackAction.Exit        // zweites „Zurück“ auf Start verlässt die App
        menuOpen -> BackAction.CloseMenu
        isHome -> BackAction.OpenMenu                // erstes „Zurück“ auf Start öffnet das Schnellmenü
        else -> BackAction.Pop
    }
}

/** Zeilen der Auswahl im Player: Nächste Folge (falls es eine gibt), Ton, Untertitel. */
enum class ShelfRow { Next, Audio, Subtitle }
data class ShelfState(val rows: List<ShelfRow>, val sizes: Map<ShelfRow, Int>, val row: Int, val col: Int)

object Shelf {
    fun rows(hasNext: Boolean) = if (hasNext) listOf(ShelfRow.Next, ShelfRow.Audio, ShelfRow.Subtitle) else listOf(ShelfRow.Audio, ShelfRow.Subtitle)

    /** „Runter“ im laufenden Bild: auf den gewählten Ton. „Hoch“: auf „Nächste Folge“, sonst ebenfalls auf den Ton. */
    fun open(hasNext: Boolean, audioCount: Int, subtitleCount: Int, audioSelected: Int, fromUp: Boolean): ShelfState {
        val rows = rows(hasNext)
        val sizes = mapOf(ShelfRow.Next to 1, ShelfRow.Audio to audioCount.coerceAtLeast(1), ShelfRow.Subtitle to subtitleCount.coerceAtLeast(1))
        return if (fromUp && hasNext) ShelfState(rows, sizes, 0, 0) else ShelfState(rows, sizes, rows.indexOf(ShelfRow.Audio), audioSelected.coerceIn(0, sizes.getValue(ShelfRow.Audio) - 1))
    }

    fun move(s: ShelfState, dir: Dir): ShelfState {
        val size = s.sizes.getValue(s.rows[s.row])
        return when (dir) {
            Dir.Left -> s.copy(col = (s.col - 1).coerceAtLeast(0))
            Dir.Right -> s.copy(col = (s.col + 1).coerceAtMost(size - 1))
            Dir.Up -> if (s.row > 0) s.copy(row = s.row - 1, col = s.col.coerceAtMost(s.sizes.getValue(s.rows[s.row - 1]) - 1)) else s
            Dir.Down -> if (s.row < s.rows.lastIndex) s.copy(row = s.row + 1, col = s.col.coerceAtMost(s.sizes.getValue(s.rows[s.row + 1]) - 1)) else s
        }
    }
}

/** Taste im laufenden Bild ohne sichtbare Leiste. */
enum class PlayerKey { Seek, Toggle, ShelfFromDown, ShelfFromUp, ShowBar }

object PlayerKeys {
    fun idle(dir: Dir?, ok: Boolean): PlayerKey? = when {
        ok -> PlayerKey.Toggle
        dir == Dir.Left || dir == Dir.Right -> PlayerKey.Seek
        dir == Dir.Down -> PlayerKey.ShelfFromDown
        dir == Dir.Up -> PlayerKey.ShelfFromUp
        else -> null
    }
}

/** Gemeinsame Suche: Treffer unter den Live-Sendern (Name, Nummer oder laufende Sendung). */
object LiveSearch {
    fun match(channels: List<com.haesslicherbob.exflix.data.LiveChannel>, query: String, limit: Int = 12): List<com.haesslicherbob.exflix.data.LiveChannel> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        return channels.filter { c ->
            c.name.lowercase().contains(q) || c.number?.toString() == q || c.now?.title?.lowercase()?.contains(q) == true
        }.sortedBy { if (it.name.lowercase().startsWith(q)) 0 else 1 }.take(limit)
    }
}
