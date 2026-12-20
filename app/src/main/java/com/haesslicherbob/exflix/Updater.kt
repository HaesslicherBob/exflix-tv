package com.haesslicherbob.exflix

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.haesslicherbob.exflix.data.Api
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.coroutines.coroutineContext

/** Eingebaute Aktualisierung: APK vom Server laden, prüfen und die Installation des Systems starten. */
object Updater {
    /** Das Angebot, falls es neuer ist als die installierte Version. */
    fun newer(offer: AppUpdate?, installed: Int): AppUpdate? = offer?.takeIf { it.versionCode > installed }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    private fun target(context: Context) = File(context.cacheDir, "updates").apply { mkdirs() }.resolve("update.apk")

    /** Lädt die APK und prüft Größe und Prüfsumme; eine beschädigte Datei wird gelöscht. */
    suspend fun download(context: Context, api: Api, update: AppUpdate, progress: (Float) -> Unit): File =
        withContext(Dispatchers.IO) {
            val file = target(context)
            file.delete()
            try {
                api.http.newCall(api.apkRequest(update)).execute().use { response ->
                    if (!response.isSuccessful) throw ApiError("Der Server hat die Datei nicht geliefert (${response.code})", response.code)
                    val body = response.body ?: throw ApiError("Der Server hat die Datei nicht geliefert", 0)
                    val digest = MessageDigest.getInstance("SHA-256")
                    var done = 0L
                    body.byteStream().use { input ->
                        file.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutineContext.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n); digest.update(buffer, 0, n)
                                done += n
                                progress(if (update.size > 0) (done.toFloat() / update.size).coerceAtMost(1f) else 0f)
                            }
                        }
                    }
                    if (done != update.size || !hex(digest.digest()).equals(update.sha256, ignoreCase = true))
                        throw ApiError("Die geladene Datei ist beschädigt. Bitte noch einmal versuchen.", 0)
                }
                file
            } catch (e: IOException) {
                file.delete()
                throw if (e is ApiError) e else ApiError("Keine Verbindung zum Server", 0)
            } catch (e: Throwable) {
                file.delete(); throw e
            }
        }

    fun canInstall(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Öffnet die Systemeinstellung „Unbekannte Apps installieren“ für diese App. */
    fun askPermission(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Startet den Installationsdialog des Systems. Danach startet Android die App neu. */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
