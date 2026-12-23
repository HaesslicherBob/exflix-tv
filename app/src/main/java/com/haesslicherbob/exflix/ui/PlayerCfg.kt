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
) {
    companion object {
        val sizes = listOf(70, 85, 100, 120, 150, 200)
        val colors = listOf(0xFFFFFFFF.toInt() to "Weiß", 0xFFFFE14D.toInt() to "Gelb", 0xFF8FD8FF.toInt() to "Hellblau", 0xFF9DFF9D.toInt() to "Grün")
        val backgrounds = listOf(0, 30, 60, 90)
        val raises = listOf(0, 5, 10, 15, 20, 30)
        val speeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f)
        val steps = listOf(0, 5, 10, 15, 30, 60)
        const val MAX_DELAY_MS = 30_000

        private fun key(profile: String) = "player.$profile."
        fun load(context: Context, profile: String): PlayerCfg {
            val p = context.getSharedPreferences("exflix", Context.MODE_PRIVATE); val k = key(profile); val d = PlayerCfg()
            return PlayerCfg(p.getInt(k + "size", d.size), p.getInt(k + "color", d.color), p.getInt(k + "bg", d.bg), p.getInt(k + "raise", d.raise),
                p.getInt(k + "delay", d.delayMs), p.getFloat(k + "speed", d.speed), p.getInt(k + "step", d.stepS))
        }
        fun <T> next(list: List<T>, now: T): T = list[(list.indexOf(now).coerceAtLeast(0) + 1) % list.size]
    }

    fun save(context: Context, profile: String) {
        val k = key(profile)
        context.getSharedPreferences("exflix", Context.MODE_PRIVATE).edit {
            putInt(k + "size", size); putInt(k + "color", color); putInt(k + "bg", bg); putInt(k + "raise", raise)
            putInt(k + "delay", delayMs); putFloat(k + "speed", speed); putInt(k + "step", stepS)
        }
    }

    fun delayText() = "%+.1f s".format(java.util.Locale.GERMAN, delayMs / 1000.0)
    fun speedText() = (if (speed % 1f == 0f) speed.toInt().toString() else speed.toString().replace('.', ',')) + "×"
}
