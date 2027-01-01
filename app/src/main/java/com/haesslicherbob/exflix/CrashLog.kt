package com.haesslicherbob.exflix

import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Hält einen Absturz der App fest, damit man ihn ohne Computer lesen kann: Beim nächsten Start zeigt die App den Text an.
 * Die Datei liegt zusätzlich im öffentlich lesbaren App-Ordner (Android/data/<Paket>/files/absturz.txt, per adb oder Dateimanager abrufbar).
 */
object CrashLog {
    private const val NAME = "absturz.txt"

    fun install(context: Context) {
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, thread, error) }
            previous?.uncaughtException(thread, error)
        }
    }

    private fun write(context: Context, thread: Thread, error: Throwable) {
        val rt = Runtime.getRuntime()
        val version = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).let { "${it.versionName} (${it.longVersionCode})" } }.getOrDefault("?")
        val trace = StringWriter().also { error.printStackTrace(PrintWriter(it)) }.toString()
        val text = buildString {
            append("Absturz ").append(java.text.SimpleDateFormat("dd.MM.yyyy HH:mm:ss", java.util.Locale.GERMANY).format(java.util.Date())).append('\n')
            append("App ").append(version).append(" · Thread ").append(thread.name).append('\n')
            append("Speicher: belegt ").append((rt.totalMemory() - rt.freeMemory()) / 1_048_576).append(" MB von ").append(rt.maxMemory() / 1_048_576).append(" MB\n\n")
            append(trace.take(6000))
        }
        File(context.filesDir, NAME).writeText(text)
        context.getExternalFilesDir(null)?.let { File(it, NAME).writeText(text) }
    }

    /** Text des letzten Absturzes, solange er noch nicht angezeigt wurde. */
    fun pending(context: Context): String? = File(context.filesDir, NAME).takeIf { it.isFile }?.readText()

    fun dismiss(context: Context) { File(context.filesDir, NAME).delete() }
}
