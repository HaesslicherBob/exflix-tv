package com.haesslicherbob.exflix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.haesslicherbob.exflix.BuildConfig
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Updater
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.AppUpdate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Hinweis auf eine neue Version, Laden und Installation. */
@Composable
fun UpdateScreen(update: AppUpdate) {
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("") }
    var progress by remember { mutableStateOf<Float?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    var waitingForPermission by remember { mutableStateOf(false) }
    var file by remember { mutableStateOf<java.io.File?>(null) }

    fun startInstall(f: java.io.File) {
        if (Updater.canInstall(context)) {
            waitingForPermission = false
            message = "Der Installationsdialog von Android öffnet sich. Dort „Installieren“ wählen."
            Updater.install(context, f)
        } else {
            waitingForPermission = true
            message = "Android fragt jetzt, ob Exflix Apps installieren darf. Bitte erlauben, dann mit „Zurück“ hierher kommen."
            Updater.askPermission(context)
        }
    }

    fun load() {
        message = ""; progress = 0f
        job = scope.launch {
            try {
                val f = Updater.download(context, app.api, update) { progress = it }
                file = f; progress = null
                startInstall(f)
            } catch (e: CancellationException) { throw e
            } catch (e: ApiError) { message = e.message.orEmpty(); progress = null }
        }
    }

    // Nach der Berechtigung geht es von allein weiter.
    val resumed = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(resumed, waitingForPermission, file) {
        val watcher = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME && waitingForPermission && Updater.canInstall(context)) file?.let(::startInstall)
        }
        resumed.addObserver(watcher)
        onDispose { resumed.removeObserver(watcher) }
    }

    InitialFocus("install")
    Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Brand(androidx.compose.ui.res.stringResource(R.string.app_name), 4f)
        Spacer(Modifier.height(3.u))
        Heading("Neue Version ${update.versionName} verfügbar", size = 2.4f)
        Spacer(Modifier.height(.8.u))
        Label("Installiert: ${BuildConfig.VERSION_NAME} · Größe: ${"%.1f".format(update.size / 1_048_576.0)} MB", color = Muted)
        if (update.notes.isNotBlank()) {
            Spacer(Modifier.height(1.6.u))
            Label(update.notes, Modifier.width(60.u), 1.5f, TextColor, lines = 6, align = TextAlign.Center)
        }
        Spacer(Modifier.height(2.4.u))
        Row(horizontalArrangement = Arrangement.spacedBy(1.2.u)) {
            if (progress == null) {
                TvButton(if (file != null) "Erneut installieren" else "Jetzt installieren", Modifier.remembered("install"), R.drawable.ic_download, primary = true) {
                    file?.let(::startInstall) ?: load()
                }
                TvButton("Später", Modifier.remembered("later")) { app.back() }
            } else {
                TvButton("Abbrechen", Modifier.remembered("install")) { job?.cancel(); progress = null; message = "Abgebrochen." }
            }
        }
        Label(
            progress?.let { "Wird geladen … ${(it * 100).toInt()} %" } ?: message,
            Modifier.padding(top = 1.6.u).height(5.u).width(60.u), 1.4f, TextColor, lines = 3, align = TextAlign.Center)
    }
}
