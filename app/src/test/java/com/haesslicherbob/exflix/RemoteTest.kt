package com.haesslicherbob.exflix

import com.haesslicherbob.exflix.ui.*
import org.junit.Assert.assertEquals
import org.junit.Test

/** Tastenwege des Designs „Abendlicht“: Jede Handlung mit ihrer Zahl an Tastendrücken. */
class RemoteTest {
    private fun quick(inLive: Boolean, vararg keys: Dir, profiles: Int = 3, current: Int = 0) =
        keys.fold(Quick.open(inLive, profiles, current)) { s, k -> Quick.move(s, k) }

    @Test fun aus_dem_live_tv_fuehrt_menue_ok_zur_mediathek() {
        // Menü OK = 2 Tasten
        assertEquals(Quick.Pick.Go(Tile.Filme), Quick.ok(quick(true)))
    }

    @Test fun aus_der_mediathek_fuehrt_menue_rechts_ok_zu_live_tv() {
        // Menü ▶ OK = 3 Tasten
        assertEquals(Quick.Pick.Go(Tile.Live), Quick.ok(quick(false, Dir.Right)))
    }

    @Test fun weiter_ist_die_erste_kachel() = assertEquals(Quick.Pick.Go(Tile.Weiter), Quick.ok(quick(false)))

    @Test fun profilwechsel_ist_menue_runter_rechts_ok() {
        // Menü ▼ ▶ OK = 4 Tasten; das aktuelle Profil ist vorgewählt
        assertEquals(Quick.Pick.Profile(1), Quick.ok(quick(false, Dir.Down, Dir.Right, current = 0)))
        assertEquals(Quick.Pick.Profile(2), Quick.ok(quick(false, Dir.Down, current = 2)))
    }

    @Test fun ohne_profile_bleibt_der_fokus_auf_den_kacheln() {
        assertEquals(Quick.Pick.Go(Tile.Weiter), Quick.ok(quick(false, Dir.Down, profiles = 0)))
    }

    @Test fun rand_wird_nicht_ueberschritten() {
        assertEquals(Quick.Pick.Go(Tile.Weiter), Quick.ok(quick(false, Dir.Left, Dir.Left)))
        assertEquals(Quick.Pick.Go(Tile.Liste), Quick.ok(quick(false, *Array(20) { Dir.Right })))
        assertEquals(Quick.Pick.Profile(2), Quick.ok(quick(false, Dir.Down, *Array(9) { Dir.Right })))
    }

    @Test fun hoch_aus_den_profilen_geht_zurueck_zu_den_kacheln() {
        assertEquals(Quick.Pick.Go(Tile.Weiter), Quick.ok(quick(false, Dir.Down, Dir.Up)))
    }

    @Test fun zurueck_auf_start_oeffnet_das_menue_und_beim_zweiten_mal_endet_die_app() {
        assertEquals(BackAction.OpenMenu, BackRules.action(isHome = true, menuOpen = false))
        assertEquals(BackAction.Exit, BackRules.action(isHome = true, menuOpen = true))
    }

    @Test fun zurueck_auf_anderen_bildschirmen() {
        assertEquals(BackAction.Pop, BackRules.action(isHome = false, menuOpen = false))
        assertEquals(BackAction.CloseMenu, BackRules.action(isHome = false, menuOpen = true))
    }

    private fun shelf(hasNext: Boolean, fromUp: Boolean, audioSel: Int = 0, vararg keys: Dir) =
        keys.fold(Shelf.open(hasNext, audioCount = 3, subtitleCount = 4, audioSelected = audioSel, fromUp = fromUp)) { s, k -> Shelf.move(s, k) }

    @Test fun ton_wechseln_ist_runter_rechts_ok() {
        // ▼ ▶ OK = 3 Tasten: Runter öffnet auf dem gewählten Ton, Rechts wählt die nächste Spur
        val s = shelf(hasNext = true, fromUp = false, audioSel = 0, Dir.Right)
        assertEquals(ShelfRow.Audio, s.rows[s.row]); assertEquals(1, s.col)
    }

    @Test fun untertitel_ist_runter_runter_rechts_ok() {
        // ▼ ▼ ▶ OK = 4 Tasten
        val s = shelf(hasNext = true, fromUp = false, audioSel = 0, Dir.Down, Dir.Right)
        assertEquals(ShelfRow.Subtitle, s.rows[s.row]); assertEquals(1, s.col)
    }

    @Test fun naechste_folge_ist_hoch_ok() {
        // ▲ OK = 2 Tasten: Hoch öffnet auf „Nächste Folge“
        val s = shelf(hasNext = true, fromUp = true)
        assertEquals(ShelfRow.Next, s.rows[s.row])
    }

    @Test fun ohne_naechste_folge_oeffnet_hoch_auf_dem_ton() {
        val s = shelf(hasNext = false, fromUp = true, audioSel = 1)
        assertEquals(ShelfRow.Audio, s.rows[s.row]); assertEquals(1, s.col)
    }

    @Test fun spaltenwunsch_wird_an_kuerzere_zeilen_angepasst() {
        // Ton hat 3 Spuren, die Zeile „Nächste Folge“ nur einen Knopf
        val s = shelf(hasNext = true, fromUp = false, audioSel = 2, Dir.Up)
        assertEquals(ShelfRow.Next, s.rows[s.row]); assertEquals(0, s.col)
    }

    @Test fun im_laufenden_bild_ohne_leiste() {
        assertEquals(PlayerKey.Toggle, PlayerKeys.idle(null, ok = true))
        assertEquals(PlayerKey.Seek, PlayerKeys.idle(Dir.Right, ok = false))
        assertEquals(PlayerKey.ShelfFromDown, PlayerKeys.idle(Dir.Down, ok = false))
        assertEquals(PlayerKey.ShelfFromUp, PlayerKeys.idle(Dir.Up, ok = false))
    }
}

class LiveSearchTest {
    private fun ch(id: String, name: String, number: Int?, now: String?) = com.haesslicherbob.exflix.data.LiveChannel(id, number, name, now = now?.let { com.haesslicherbob.exflix.data.LiveShow(title = it, start = 0.0, stop = 1.0) })

    @Test fun findet_sender_nach_name_nummer_und_sendung_namenstreffer_zuerst() {
        val list = listOf(ch("1", "Das Erste", 1, "Tagesschau"), ch("2", "ZDF", 2, "Das große Fest"), ch("3", "Sport 1", 3, "Das Duell"))
        assertEquals(listOf("1", "2", "3"), LiveSearch.match(list, "das").map { it.id })
        assertEquals(listOf("2"), LiveSearch.match(list, "2").map { it.id })
        assertEquals(listOf("1"), LiveSearch.match(list, "tages").map { it.id })
        assertEquals(emptyList<String>(), LiveSearch.match(list, "  ").map { it.id })
    }
}
