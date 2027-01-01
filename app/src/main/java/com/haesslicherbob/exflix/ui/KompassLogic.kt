package com.haesslicherbob.exflix.ui

import com.haesslicherbob.exflix.data.Card

/**
 * Regeln des Designs „Kompass“ (ohne Bildschirm, mit Unit-Tests): Auswahl, Punkte, Begründungen.
 * Bei mehreren Zuschauern gilt immer die strengste Regel: Ein Titel kommt nur in Frage, wenn ihn jedes gewählte Profil sehen darf
 * (der Server prüft Freigaben und Kinderfilter je Profil), und die kleinste Restzeit begrenzt die Laufzeit.
 */
enum class Time(val id: String, val label: String) { Short("kurz", "unter 30 Min."), Medium("mittel", "ca. 90 Min."), Long("lang", "Abendfüllend"), Any("egal", "egal") }
enum class Kind(val id: String, val label: String) { Movie("film", "Film"), Series("serie", "Serie"), Resume("weiter", "Serienabend"), Any("egal", "egal") }
/** [genres]: Namensteile (Groß/Klein egal); [before]: nur Titel vor diesem Jahr. */
enum class Mood(val id: String, val label: String, val genres: List<String> = emptyList(), val before: Int? = null) {
    Easy("locker", "Locker", listOf("komödie", "familie", "animation", "romant", "abenteuer")),
    Tense("spannend", "Spannend", listOf("thriller", "krimi", "action", "mystery", "crime")),
    Laugh("lachen", "Zum Lachen", listOf("komödie", "comedy")),
    Classic("frueher", "Wie früher", before = 2000),
    Any("egal", "Überrasch uns"),
}
/** [must]: der Titel muss ALLE diese Genres haben; [never]: er darf KEINES davon haben (Groß/Klein egal). */
data class Choice(val time: Time = Time.Medium, val kind: Kind = Kind.Movie, val mood: Mood = Mood.Any, val must: Set<String> = emptySet(), val never: Set<String> = emptySet())

fun matchesGenres(card: Card, choice: Choice): Boolean {
    val have = card.genres.map { it.lowercase() }.toSet()
    return choice.must.all { it.lowercase() in have } && choice.never.none { it.lowercase() in have }
}
/** Ein Genre reihum schalten: egal -> muss enthalten sein -> auf keinen Fall -> egal. Nie zugleich in beiden Listen. */
fun cycleGenre(c: Choice, genre: String): Choice = when (genre) {
    in c.must -> c.copy(must = c.must - genre, never = c.never + genre)
    in c.never -> c.copy(never = c.never - genre)
    else -> c.copy(must = c.must + genre)
}
fun genreRuleText(c: Choice): String? = listOfNotNull(
    c.must.takeIf { it.isNotEmpty() }?.let { "mit ${it.joinToString(" + ")}" },
    c.never.takeIf { it.isNotEmpty() }?.let { "ohne ${it.joinToString(", ")}" }).joinToString(" · ").ifEmpty { null }

/** Passt die Laufzeit? [restS] = kleinste Restzeit der gewählten Profile (null = keine Grenze). Serien: Folgenlänge unbekannt, gelten als passend. */
fun fitsTime(card: Card, time: Time, restS: Long?): Boolean {
    if (card.type == "series" || card.type == "episode") return true
    val min = card.runtimeMs?.let { it / 60_000.0 } ?: return true
    if (restS != null && min * 60 > restS) return false
    return when (time) { Time.Short -> min <= 35; Time.Medium -> min in 60.0..115.0; Time.Long -> min >= 110; Time.Any -> true }
}

fun matchesMood(card: Card, mood: Mood): Boolean {
    if (mood.before != null && !(card.year != null && card.year < mood.before)) return false
    if (mood.genres.isEmpty()) return true
    val have = card.genres.map { it.lowercase() }
    return mood.genres.any { w -> have.any { it.contains(w) } }
}

/** Liste der gewählten Profile zählt am meisten, Ungesehenes vor Gesehenem, etwas Zufall ([noise] 0 bis 1). */
fun score(card: Card, listNames: List<String>, noise: Double): Double =
    listNames.size * 3 + (if (card.played) -4 else 2) + (if ((card.progress ?: 0f) > 0f) 1 else 0) + noise * 2

/** Geschmack der gewählten Profile (je Profil mit genug Antworten ein Wert von -1 bis +1): das Mittel zählt, wem es klar nicht gefällt, drückt stark. Leer = keine Angabe. */
fun tasteBonus(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    return values.average() * 6 - if (values.min() < -0.25) 3 else 0
}

fun reasons(card: Card, listNames: List<String>, unplayedForAll: Boolean, names: List<String>, taste: Double = 0.0): List<String> = buildList {
    if (listNames.isNotEmpty()) add(if (listNames.size == names.size && names.size > 1) "Steht auf der Liste von euch allen" else "Steht auf der Liste von ${listNames.joinToString(" und ")}")
    if (unplayedForAll) add(if (names.size > 1) "Noch keiner von euch hat es gesehen" else "Noch nicht gesehen")
    if (card.type == "movie" && card.runtimeMs != null) add("Läuft ca. ${Math.round(card.runtimeMs / 60_000.0)} Min.")
    if (card.type == "series") add("Serie: eine Folge zum Probieren")
    if (taste > 0.12) add(if (names.size > 1) "Passt zum Geschmack von euch" else "Passt zu deinem Geschmack")
    if (card.genres.isNotEmpty()) add(card.genres.take(2).joinToString(", "))
}

class TimeState(val restS: Long?, val over: List<String>)
/** Kleinste Restzeit; [over] = Namen, deren Zeit aufgebraucht ist. */
fun timeState(list: List<Pair<String, Long?>>): TimeState {
    val known = list.mapNotNull { it.second }
    return TimeState(known.minOrNull(), list.filter { (it.second ?: 1) <= 0 }.map { it.first })
}

data class Pick(val card: Card, val listNames: List<String>, val unplayedForAll: Boolean, val taste: List<Double> = emptyList())

/**
 * Prüft die nach Punkten geordneten Kandidaten bei allen anderen Profilen ([check]: null = darf es nicht sehen, sonst `gesehen`) und liefert bis zu [n] Treffer.
 * Schon geprüfte Titel stehen in [seen] und kommen nicht noch einmal.
 */
suspend fun verify(ranked: List<Pick>, others: List<String>, seen: MutableSet<String>, n: Int = 3, check: suspend (profile: String, id: String) -> Boolean?): List<Pick> {
    val found = mutableListOf<Pick>()
    while (found.size < n) {
        val batch = ranked.filter { it.card.id !in seen }.take(6)
        if (batch.isEmpty()) break
        for (x in batch) {
            seen += x.card.id
            val res = others.map { check(it, x.card.seriesId ?: x.card.id) }
            if (res.none { it == null }) found += x.copy(unplayedForAll = x.unplayedForAll && res.none { it == true })
        }
    }
    return found.take(n)
}

/** Helligkeit: "dunkel", "hell" oder "auto" (hell zwischen 8 und 17 Uhr). */
enum class Brightness(val id: String, val label: String) { Dark("dunkel", "Gedämpft"), Light("hell", "Hell"), Auto("auto", "Nach Uhrzeit") }
fun isLight(b: Brightness, hour: Int) = b == Brightness.Light || (b == Brightness.Auto && hour in 8..16)

// ---- Serienabend: wie viele Folgen passen in die gewählte Zeit? ----
fun episodesFit(card: Card, time: Time): Int? {
    val budget = when (time) { Time.Short -> 30; Time.Medium -> 90; Time.Long -> 150; Time.Any -> return null }
    val min = card.runtimeMs?.let { it / 60_000.0 } ?: return null
    return maxOf(1, Math.floor(budget / min).toInt())
}
fun episodeReasons(card: Card, time: Time): List<String> = buildList {
    listOfNotNull(card.subtitle, card.progressText).joinToString(" · ").takeIf { it.isNotEmpty() }?.let(::add)
    episodesFit(card, time)?.let { add("Zeit für $it ${if (it == 1) "Folge" else "Folgen"}") }
}

// ---- Abend-Assistent: letzte Wahl je Profil und Wochentag ----
fun dayKey(profileId: String, weekday: Int) = "kompass_day:$profileId:$weekday"
fun encodeChoice(c: Choice) = "${c.kind.id}|${c.time.id}|${c.mood.id}" + if (c.must.isEmpty() && c.never.isEmpty()) "" else "|${c.must.joinToString(";")}|${c.never.joinToString(";")}"
fun decodeChoice(text: String?): Choice? {
    val p = text?.split("|")?.takeIf { it.size == 3 || it.size == 5 } ?: return null
    fun set(i: Int) = p.getOrNull(i).orEmpty().split(";").filter { it.isNotBlank() }.toSet()
    return Choice(Time.entries.firstOrNull { it.id == p[1] } ?: return null, Kind.entries.firstOrNull { it.id == p[0] } ?: return null, Mood.entries.firstOrNull { it.id == p[2] } ?: return null, set(3), set(4))
}
fun choiceText(c: Choice) = "${c.kind.label} · ${c.time.label} · ${c.mood.label}" + (genreRuleText(c)?.let { " · $it" } ?: "")

// ---- Abstimmung reihum: bei Gleichstand gewinnt der besser bewertete Vorschlag ([order] = Rangfolge) ----
fun tally(votes: List<String>, order: List<String>): String? =
    order.sortedWith(compareBy({ -votes.count { v -> v == it } }, { order.indexOf(it) })).firstOrNull()
