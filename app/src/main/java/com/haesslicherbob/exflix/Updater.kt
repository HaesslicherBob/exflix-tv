package com.haesslicherbob.exflix

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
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
import java.io.ByteArrayInputStream
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import kotlin.coroutines.coroutineContext

/** Eingebaute Aktualisierung: APK vom Server laden, prüfen und die Installation des Systems starten. */
object Updater {
    /** Das Angebot, falls es neuer ist als die installierte Version. */
    fun newer(offer: AppUpdate?, installed: Int): AppUpdate? = offer?.takeIf { it.versionCode > installed }

    /** Abstand der Nachfragen im laufenden Betrieb: 6 Stunden. */
    const val CHECK_INTERVAL_MS = 6L * 60 * 60 * 1000

    /** Nur wenn noch nichts geöffnet wurde (nur Start, Profilwahl oder Gerät im Stapel), darf der Update-Bildschirm von selbst aufgehen. */
    fun canInterrupt(stack: List<Screen>): Boolean = stack.size == 1 && stack[0].let { it == Screen.Home || it == Screen.Profiles || it == Screen.Device }

    fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /**
     * Der Server kann sich die Prüfsumme selbst ausdenken. Deshalb unterschreibt der Herausgeber (`scripts/publish-update.sh`) App-Kennung,
     * Version, Größe und SHA-256 mit dem Signaturschlüssel der App, und die App prüft das mit dem Zertifikat, mit dem sie selbst installiert ist.
     */
    fun signedMessage(appId: String, update: AppUpdate): String =
        "exflix-update-v1\n$appId\n${update.versionCode}\n${update.size}\n${update.sha256.lowercase()}\n"

    @OptIn(ExperimentalEncodingApi::class)
    fun verifySignature(key: PublicKey, message: String, signature: String?): Boolean {
        if (signature.isNullOrBlank()) return false
        return runCatching {
            Signature.getInstance("SHA256withRSA").run {
                initVerify(key); update(message.toByteArray()); verify(Base64.decode(signature.trim()))
            }
        }.getOrDefault(false)
    }

    private fun publicKeyOf(cert: ByteArray): PublicKey =
        CertificateFactory.getInstance("X.509").generateCertificate(ByteArrayInputStream(cert)).publicKey

    @Suppress("DEPRECATION")
    private fun signers(info: android.content.pm.PackageInfo?): List<ByteArray> {
        info ?: return emptyList()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val s = info.signingInfo ?: return emptyList()
            return (if (s.hasMultipleSigners()) s.apkContentsSigners else s.signingCertificateHistory).map { it.toByteArray() }
        }
        return info.signatures?.map { it.toByteArray() }.orEmpty()
    }

    @Suppress("DEPRECATION")
    private fun flags() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    /** Zertifikat(e), mit denen diese App installiert ist. */
    fun installedSigners(context: Context): List<ByteArray> =
        runCatching { signers(context.packageManager.getPackageInfo(context.packageName, flags())) }.getOrDefault(emptyList())

    /** Zertifikat(e) der geladenen APK. */
    fun archiveSigners(context: Context, file: File): List<ByteArray> =
        runCatching { signers(context.packageManager.getPackageArchiveInfo(file.path, flags())) }.getOrDefault(emptyList())

    /**
     * Prüft die geladene Datei vor der Installation: Unterschrift des Herausgebers stimmt, und die APK ist mit demselben Zertifikat
     * signiert wie die installierte App (sonst würde Android die Installation ohnehin ablehnen; so kommt die Meldung früher).
     */
    fun checkOrigin(context: Context, update: AppUpdate, file: File) {
        val installed = installedSigners(context)
        val ok = installed.isNotEmpty() && installed.any { verifySignature(publicKeyOf(it), signedMessage(context.packageName, update), update.signature) }
        if (!ok) throw ApiError("Die Aktualisierung ist nicht vom Herausgeber der App unterschrieben und wird nicht installiert.", 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val archive = archiveSigners(context, file)
            if (archive.isEmpty() || archive.none { a -> installed.any { it.contentEquals(a) } })
                throw ApiError("Die geladene Datei ist mit einem anderen Schlüssel signiert als die App und wird nicht installiert.", 0)
        }
    }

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
                checkOrigin(context, update, file)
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
