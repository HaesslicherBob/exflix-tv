package com.haesslicherbob.exflix.ui

import com.haesslicherbob.exflix.data.TasteState

/** Reine Regeln für „Entdecken“ (Geschmack lernen), ohne Oberfläche und damit prüfbar. */
enum class DiscoverMode(val label: String) { Swipe("Wischen"), Duel("Zwei zur Wahl") }

enum class DiscoverKind(val id: String, val label: String) {
    All("all", "Filme und Serien"), Movies("movies", "Filme"), Series("series", "Serien");
    val next: DiscoverKind get() = entries[(ordinal + 1) % entries.size]
}

fun tasteProgress(s: TasteState?): String = when {
    s == null -> ""
    !s.ready -> if (s.left == 1) "Noch eine Antwort, dann passt sich die Startseite an." else "Noch ${s.left} Antworten, dann passt sich die Startseite an."
    s.known >= 12 -> "Deine Startseite richtet sich nach deinem Geschmack. Jede Antwort macht sie besser."
    else -> "Die Vorschläge werden schon besser. Weiter so."
}

fun tasteLearned(s: TasteState?): List<String> = buildList {
    if (s == null) return@buildList
    if (s.likes.isNotEmpty()) add("Du magst: " + s.likes.joinToString(", "))
    if (s.decades.isNotEmpty()) add("Am liebsten aus den " + s.decades.joinToString(" und ") + " Jahren")
    if (s.dislikes.isNotEmpty()) add("Eher nicht: " + s.dislikes.joinToString(", "))
}

/** Titel einer Antwort-Schaltfläche beim Wischen, in der Reihenfolge der Knopfzeile. */
val swipeAnswers = listOf("dislike" to "Kein Interesse", "skip" to "Später", "like" to "Interessiert mich", "love" to "Liebe ich")

/** Merkt, welche Titel zuletzt gezeigt wurden, damit sie nicht gleich wiederkommen (der Server bekommt sie als „exclude“). */
class Shown(private val limit: Int = 40) {
    private val ids = ArrayDeque<String>()
    fun add(vararg id: String) { id.forEach { ids.addLast(it) }; while (ids.size > limit) ids.removeFirst() }
    fun list(): List<String> = ids.toList()
    fun clear() = ids.clear()
}
