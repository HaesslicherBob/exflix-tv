package com.haesslicherbob.exflix.ui

import android.content.Context
import androidx.core.content.edit

/** Einstellungen des Players je Profil; gespeichert auf diesem Gerät. */
data class PlayerCfg(
    /** Untertitelgröße in Prozent der Vorgabe. */ val size: Int = 100,
    /** Textfarbe als ARGB. */ val color: Int = 0xFFFFFFFF.toInt(),
    /** Deckkraft des Hintergrunds in Prozent. */ val bg: Int = 0,
    /** Wie weit die Untertitel nach oben rücken, in Prozent der Bildhöhe. */ val raise: Int = 0,
    /** Verschiebung der Untertitel in ms (positiv = später). */ val delayMs: Int = 0,
    val speed: Float = 1f,
    /** Sprungweite in Sekunden; 0 = Vorgabe des Servers. */ val stepS: Int = 0,
    /** „Schaust du noch?“ nach so vielen Folgen ohne Eingabe; 0 = nie. */ val ask: Int = 3,
    /** Nachtmodus: Begrenzer drückt laute Stellen, hebt den Pegel an. Braucht Android 9 und Dekodierung auf dem Gerät (kein Bitstream). */ val night: Boolean = false,
) {
    companion object {
        val sizes = listOf(70, 85, 100, 120, 150, 200)
        val colors = listOf(0xFFFFFFFF.toInt() to "Weiß", 0xFFFFE14D.toInt() to "Gelb", 0xFF8FD8FF.toInt() to "Hellblau", 0xFF9DFF9D.toInt() to "Grün")
        val backgrounds = listOf(0, 30, 60, 90)
        val raises = listOf(0, 5, 10, 15, 20, 30)
        val speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        val steps = listOf(0, 5, 10, 15, 30, 60)
        val asks = listOf(0, 2, 3, 4, 6)
        const val MAX_DELAY_MS = 30_000

        private fun key(profile: String) = "player.$profile."
        fun load(context: Context, profile: String): PlayerCfg {
            val p = context.getSharedPreferences("exflix", Context.MODE_PRIVATE); val k = key(profile); val d = PlayerCfg()
            return PlayerCfg(p.getInt(k + "size", d.size), p.getInt(k + "color", d.color), p.getInt(k + "bg", d.bg), p.getInt(k + "raise", d.raise),
                p.getInt(k + "delay", d.delayMs), p.getFloat(k + "speed", d.speed), p.getInt(k + "step", d.stepS), p.getInt(k + "ask", d.ask), p.getBoolean(k + "night", d.night))
        }
        fun <T> next(list: List<T>, now: T): T = list[(list.indexOf(now).coerceAtLeast(0) + 1) % list.size]
    }

    fun save(context: Context, profile: String) {
        val k = key(profile)
        context.getSharedPreferences("exflix", Context.MODE_PRIVATE).edit {
            putInt(k + "size", size); putInt(k + "color", color); putInt(k + "bg", bg); putInt(k + "raise", raise)
            putInt(k + "delay", delayMs); putFloat(k + "speed", speed); putInt(k + "step", stepS); putInt(k + "ask", ask); putBoolean(k + "night", night)
        }
    }

    fun askText() = if (ask == 0) "Nie" else "nach $ask Folgen ohne Eingabe"
    fun delayText() = "%+.1f s".format(java.util.Locale.GERMAN, delayMs / 1000.0)
    fun speedText() = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().replace('.', ',')) + "×"
}

/** Gilt über Folgen hinweg (jede Folge ist ein neuer Player): Folgen ohne Eingabe in Folge und das Ende des Einschlaf-Timers. */
object Autoplay {
    val sleepSteps = listOf(0, 15, 30, 45, 60, 90)
    var chain = 0
    var sleepEnd = 0L

    /** Eine Eingabe (Taste, Berührung): die Folgenkette beginnt neu. */
    fun input() { chain = 0 }
    fun reset() { chain = 0; sleepEnd = 0 }
    fun sleepExpired(now: Long) = sleepEnd in 1..now

    /** Zählt einen automatischen Wechsel zur nächsten Folge. Gibt den Grund zum Nachfragen zurück, sonst null. */
    fun auto(ask: Int, now: Long): String? {
        chain++
        return when {
            sleepExpired(now) -> "Der Einschlaf-Timer ist abgelaufen."
            ask > 0 && chain >= ask -> "Es liefen $chain Folgen ohne Eingabe."
            else -> null
        }
    }

    private fun leftMin(now: Long) = if (sleepEnd > now) Math.round((sleepEnd - now) / 60000.0).toInt() else 0
    /** Ende für den nächsten Schritt: aus → 15 → 30 → 45 → 60 → 90 → aus. */
    fun cycleSleep(now: Long): Long { val left = leftMin(now); val next = sleepSteps.firstOrNull { it > left } ?: 0; sleepEnd = if (next == 0) 0 else now + next * 60_000L; return sleepEnd }
    fun sleepText(now: Long) = if (sleepEnd > now) "noch ${(sleepEnd - now + 59_999) / 60_000} min" else "Aus"
}
