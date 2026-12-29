package com.haesslicherbob.exflix.ui

import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.PlayHint
import com.haesslicherbob.exflix.data.Version

// Reine Regeln für Unterbrechungen im Player (ohne Android, damit sie sich einzeln prüfen lassen).

/** So oft (alle 2 s) wartet der Player auf einen Server, der nicht antwortet, z. B. beim Neustart: 90 Sekunden. */
internal const val PATIENCE_MAX = 45
/** Ab so vielen Sekunden Stocken erscheint „Gleich geht's weiter“. */
internal const val STALL_SHOW_S = 3
/** Ab so vielen Sekunden Stocken wird eine andere Quelle angeboten. */
internal const val STALL_ALT_S = 12
/** So viele Sekunden Vorlauf gelten als „Puffer voll“. */
internal const val BUFFER_GOAL_S = 8

/** Der Server startet neu oder ist kurz weg (keine Verbindung oder 502 bis 504). */
internal fun serverDown(e: ApiError) = e.status == 0 || e.status in 502..504

/** Eine andere verfügbare Quelle, die in dieser Wiedergabe noch nicht versucht wurde. */
internal fun alternative(versions: List<Version>, tried: Set<String>): Version? = versions.firstOrNull { it.available && it.id !in tried }

/** Anteil des Puffers am Ziel (0 bis 1). */
internal fun bufferShare(aheadMs: Long): Float = (aheadMs / 1000f / BUFFER_GOAL_S).coerceIn(0f, 1f)

/** Zeile für den Wartungshinweis; [leftS] zählt herunter. */
internal fun noticeText(text: String, leftS: Long): String = when {
    leftS <= 0 -> "Wartung läuft: Die Wiedergabe stockt kurz und geht gleich weiter."
    leftS < 60 -> "Wartung in $leftS s: $text"
    else -> "Wartung in ${(leftS + 59) / 60} Min.: $text"
}

/** Die Hinweiszeile unter „Wird geladen“ und „Das Bild stockt“; leer, wenn alles in Ordnung ist. */
internal fun hintLine(hint: PlayHint?): String? = hint?.text?.takeIf { it.isNotBlank() }

/** Fehlertext mit dem letzten Hinweis des Medienlotsen dahinter, falls er den Grund kennt. */
internal fun withReason(text: String, hint: PlayHint?): String = hintLine(hint)?.let { "$text $it" } ?: text

/** Wie dringend der Hinweis ist: „info“ ist unauffällig, alles andere wird hervorgehoben. */
internal fun hintIsWarning(hint: PlayHint?): Boolean = hint?.text != null && hint.severity != "info"

/** So viele Fehlschläge in Folge (Live-TV), dann gibt die App auf und wartet auf OK, statt den Anbieter endlos anzufragen. */
internal const val LIVE_RETRY_MAX = 8
/** Pause vor dem nächsten Versuch im Live-TV: 4, 8, 16, dann 30 s. */
internal fun liveRetryDelayMs(errors: Int): Long = (4_000L shl (errors - 1).coerceIn(0, 3)).coerceAtMost(30_000)
/** Nach so langer Zeit im Hintergrund gibt der Player die Sitzung frei (Anbieterplatz, Serverabfragen) und lädt bei der Rückkehr neu. */
internal const val BACKGROUND_RELEASE_MS = 120_000L

/** Sprungziel beim Spulen; ist die Laufzeit unbekannt (0), gibt es keine obere Grenze (sonst würde es an den Anfang springen). */
internal fun jumpTarget(fromMs: Long, deltaMs: Long, durationMs: Long): Long {
    val max = if (durationMs > 0) maxOf(0L, durationMs - 3_000) else Long.MAX_VALUE
    return (fromMs + deltaMs).coerceIn(0L, max)
}

/** Der Strom endete weit vor der gemessenen Laufzeit (abgebrochene Sitzung): kein Sprung zur nächsten Folge, sondern neu laden. Nur bei gemessener Laufzeit. */
internal fun endedEarly(positionMs: Long, durationMs: Long?, measured: Boolean): Boolean =
    measured && durationMs != null && durationMs > 60_000 && positionMs < durationMs * 85 / 100
