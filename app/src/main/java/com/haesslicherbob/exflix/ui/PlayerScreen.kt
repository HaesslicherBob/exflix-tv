package com.haesslicherbob.exflix.ui

import android.widget.Toast
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.ui.SubtitleView
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.util.EventLogger
import androidx.media3.ui.AspectRatioFrameLayout
import coil3.compose.AsyncImage
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import com.haesslicherbob.exflix.App
import com.haesslicherbob.exflix.BuildConfig
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.Screen
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Notice
import com.haesslicherbob.exflix.data.PlayHint
import com.haesslicherbob.exflix.data.Playback
import com.haesslicherbob.exflix.data.PlaybackRequest
import com.haesslicherbob.exflix.data.ProgressResult
import com.haesslicherbob.exflix.data.ProgressRequest
import com.haesslicherbob.exflix.data.Track
import com.haesslicherbob.exflix.deviceCaps
import com.haesslicherbob.exflix.safeCaps
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale

private const val SUBTITLE_ID = "exflix"
private const val OWN_TRACKS = 10_000
private const val HIDE_AFTER = 4_000L
private const val NEXT_BEFORE_END = 25_000L

/** Spielt einen Titel ab und meldet den Stand. Was gespielt wird, handelt der Server aus. */
@OptIn(UnstableApi::class)
class PlayerState(context: android.content.Context, private val app: App, private val id: String, private val scope: CoroutineScope,
                  private val leave: () -> Unit, private val playNext: (String) -> Unit) {
    private val appContext = context.applicationContext
    private val caps = deviceCaps(context)
    val player: ExoPlayer = ExoPlayer.Builder(context, DefaultRenderersFactory(context).setEnableDecoderFallback(true))
        // Der Server prüft eine Quelle beim ersten Mal, das kann dauern.
        .setMediaSourceFactory(DefaultMediaSourceFactory(app.api.mediaSource(15_000, 90_000)))
        .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(20_000, 60_000, 1_500, 4_000).build())
        .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(), true)
        .build()

    var info by mutableStateOf<Playback?>(null)
    var status by mutableStateOf<String?>("Wird geladen …")
    var error by mutableStateOf<String?>(null)
    var playing by mutableStateOf(false)
    /** Fortschrittsbalken zur Statuszeile (Versuche beim Neuaufbau, Warten auf den Server), 0 bis 1. */
    var statusShare by mutableStateOf<Float?>(null)
    /** Wartungshinweis des Medienlotsen; [noticeAt]: Uhr beim Eintreffen, damit der Zähler weiterläuft. */
    var notice by mutableStateOf<Notice?>(null)
    var noticeAt = 0L
    /** Halbsekunden, die das Bild schon stockt, und der Vorlauf dabei. */
    var stallTicks by mutableStateOf(0)
    var bufferAheadMs by mutableStateOf(0L)
    /** Grund für langsames Laden oder Stocken vom Medienlotsen (Tempo, Anbieterwechsel, Ausfall); nur beim Laden und Stocken erfragt. */
    var loadHint by mutableStateOf<PlayHint?>(null)
    var bufferParts by mutableStateOf<List<List<Double>>>(emptyList())   // Pufferstand für die Leiste
    private var versions: List<com.haesslicherbob.exflix.data.Version> = emptyList()
    private val tried = mutableSetOf<String>()
    private var patience = 0
    /** Andere Quelle, die nach längerem Stocken angeboten wird. */
    val stallAlt: com.haesslicherbob.exflix.data.Version? get() = if (stallTicks >= STALL_ALT_S * 2) alternative(versions, tried) else null
    var position by mutableStateOf(0L)
    var audio by mutableStateOf<Int?>(null)
    var subtitle by mutableStateOf<Int?>(null)
    /** Untertitel- und Tempo-Einstellungen des gewählten Profils. */
    var cfg by mutableStateOf(PlayerCfg.load(context, app.api.profileId))
        private set
    private var delaying: Job? = null
    private var target: Long? = null
    /** Solange gespult wird, zeigt die Leiste das Vorschaubild zur Zielposition. */
    var scrubbing by mutableStateOf(false)
    private var started = false
    private var use = caps
    private var loading: Job? = null
    private var seeking: Job? = null
    private var reporting: Job? = null

    val stepMs: Long get() = if (cfg.stepS > 0) cfg.stepS * 1000L else info?.seekStepMs ?: 10_000L

    /** Übernimmt eine Änderung sofort, speichert sie für das Profil und passt den laufenden Player an. */
    fun configure(new: PlayerCfg) {
        val delayChanged = new.delayMs != cfg.delayMs
        val nightChanged = new.night != cfg.night
        cfg = new
        if (nightChanged) applyNight()
        new.save(appContext, app.api.profileId)
        player.setPlaybackSpeed(new.speed)
        // Die Verschiebung steckt in der Adresse der Untertitel: erst nach kurzer Ruhe neu laden, nicht bei jedem Tastendruck.
        if (delayChanged) { delaying?.cancel(); delaying = scope.launch { delay(900); reloadSubtitle() } }
    }
    /** Gibt an, ob der Nachtmodus auf diesem Gerät wirkt: null = noch nicht versucht, sonst Ergebnis (Anzeige im Menü). */
    var nightWorks by mutableStateOf<Boolean?>(null)
        private set
    private var night: android.media.audiofx.DynamicsProcessing? = null
    /** Nachtmodus (Begrenzer mit Verstärkung) über die Audio-Sitzung des Players. Ungeprüft auf echten Boxen; ohne Gerätesupport bleibt alles wie vorher. */
    fun applyNight() {
        try {
            night?.release(); night = null
            if (!cfg.night) { nightWorks = null; return }
            val session = player.audioSessionId
            if (android.os.Build.VERSION.SDK_INT < 28 || session == C.AUDIO_SESSION_ID_UNSET || session == 0) { nightWorks = false; return }
            val config = android.media.audiofx.DynamicsProcessing.Config.Builder(android.media.audiofx.DynamicsProcessing.VARIANT_FAVOR_TIME_RESOLUTION, 2, false, 0, false, 0, false, 0, true).build()
            val fx = android.media.audiofx.DynamicsProcessing(0, session, config)
            val limiter = android.media.audiofx.DynamicsProcessing.Limiter(true, true, 0, 5f, 250f, 6f, -30f, 8f)
            for (ch in 0 until 2) fx.setLimiterByChannelIndex(ch, limiter)
            fx.enabled = true
            night = fx; nightWorks = true
        } catch (e: Exception) { night = null; nightWorks = false }
    }
    private fun reloadSubtitle() {
        val i = info ?: return
        val t = i.subtitleTracks.find { it.index == subtitle && it.url != null && it.own == null } ?: return
        if (!started) return
        val at = now()
        val keep = player.trackSelectionParameters.overrides.values.filter { it.type == C.TRACK_TYPE_AUDIO }
        open(i, at, t)
        if (keep.isNotEmpty()) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply { keep.forEach(::addOverride) }.build()
    }

    /** Länge des Players, aber nur wenn sie zur Angabe des Medienlotsen passt (±10 %): Bei laufender Pufferung ist sie nur der bisher gelesene Teil. */
    private fun plausibleReal(): Long? {
        val real = player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: return null
        val given = info?.durationMs?.takeIf { it > 0 } ?: return real
        return real.takeIf { kotlin.math.abs(it - given) <= given / 10 }
    }
    /** Länge stimmt: vom Medienlotsen gemessen oder vom Player gelesen und dazu passend (nicht nur die TMDB-Laufzeit in ganzen Minuten). */
    val durationExact: Boolean get() = (info?.durationMs != null && info?.durationEstimated == false) || (plausibleReal() != null && (info?.mode == "direct" || info?.durationEstimated == true))
    val duration: Long get() = plausibleReal() ?: info?.durationMs ?: player.duration.takeIf { it != C.TIME_UNSET && it > 0 } ?: 0

    init {
        if (BuildConfig.DEBUG) player.addAnalyticsListener(EventLogger())
        player.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                playing = isPlaying
                if (isPlaying && !started) {
                    started = true
                    report("start")
                    reporting = scope.launch {
                        while (isActive) { delay(info?.reportIntervalMs ?: 10_000); if (player.isPlaying) report("progress") }
                    }
                } else if (!isPlaying && started && !player.playWhenReady) report("progress")
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) { if (cfg.night) applyNight() }

            override fun onPlaybackStateChanged(state: Int) {
                when (state) {
                    Player.STATE_READY -> status = null
                    Player.STATE_BUFFERING -> if (status == null) status = ""
                    Player.STATE_ENDED -> {
                        val i = info
                        // Der Strom brach weit vor dem Ende ab (tote Sitzung): neu laden statt zur nächsten Folge zu springen.
                        if (i != null && endedEarly(player.currentPosition, i.durationMs, i.durationEstimated == false) && ++earlyEnds <= retryMax) return reload(player.currentPosition)
                        i?.next?.let { autoNext(it.id) } ?: if (i?.rate == true) rateFilm = true else leave()
                    }
                }
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (info?.mode == "direct" && !tracks.isEmpty) {
                    if (!playable(tracks)) {
                        // Ton oder Bild kann das Gerät nicht selbst: umgewandelt anfordern, statt stumm zu spielen.
                        use = caps.copy(containers = listOf("none"), readsTracks = false)
                        return load(now(), chosenVersion(), null, burned())
                    }
                    readTracks(tracks)
                }
                // Den gewählten Untertitel nehmen, nicht eine Spur aus der Datei.
                val own = tracks.groups.find { it.type == C.TRACK_TYPE_TEXT && it.getTrackFormat(0).id.orEmpty().endsWith(SUBTITLE_ID) } ?: return
                if (!own.isSelected) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                    .setOverrideForType(TrackSelectionOverride(own.mediaTrackGroup, 0)).build()
            }

            override fun onPlayerError(e: PlaybackException) {
                val at = now()
                val version = chosenVersion()
                val read = e.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED..3999
                when {
                    // Manche Quellen liefern je Abruf eine andere Datei, Springen geht dort schief: neu verpackt über den Server.
                    read && info?.mode == "direct" -> { use = caps.copy(containers = listOf("none"), readsTracks = false); load(at, version, serverAudio(), burned()) }
                    // Das Gerät kann die Datei doch nicht: umgewandelt anfordern.
                    !read && use != safeCaps -> { use = safeCaps; load(at, version, serverAudio(), burned()) }
                    // Sitzung abgelaufen oder abgebrochen (z. B. 404 beim HLS-Abruf): wie beim Start aus dem Menü neu anfragen,
                    // gleiche Position, gleicher Ton und Untertitel. Erst nach retryMax Fehlversuchen in Folge ein Fehler.
                    ++fails <= retryMax -> reload(at)
                    // Erst eine andere Quelle derselben Folge, dann der Fehler.
                    switchSource(at, serverAudio(), burned()) -> Unit
                    else -> fail("Die Wiedergabe ist fehlgeschlagen.", at)
                }
            }
        })
        // Beim Laden und Stocken alle 2,5 s fragen, was los ist; sonst nur alle 10 s für den Pufferstand in der Leiste.
        scope.launch { var tick = 0; while (isActive) {
            val i = info
            val busy = !started || stallTicks > 0
            if (i != null && error == null && (busy || tick++ % 4 == 0)) {
                val h = runCatching { app.api.playbackHint(i.itemId, i.versions.find { it.selected }?.id) }.getOrNull()
                if (h != null) bufferParts = h.buffered
                if (busy) loadHint = h?.takeIf { hintLine(it) != null }
            } else if (started && stallTicks == 0) loadHint = null
            delay(2_500)
        } }
        scope.launch { while (isActive) {
            if (target == null) position = now()
            if (fails > 0 && started && player.isPlaying && position > okFrom + 15_000) fails = 0   // läuft wieder: Zähler zurück
            val waiting = started && info != null && error == null && player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
            stallTicks = if (waiting) stallTicks + 1 else 0
            if (waiting) bufferAheadMs = (player.bufferedPosition - player.currentPosition).coerceAtLeast(0)
            delay(500)
        } }
    }

    private var fails = 0
    private var earlyEnds = 0
    private var okFrom = 0L
    private var retryMax = 3

    private fun reload(at: Long) {
        val i = info
        val version = i?.versions?.find { it.selected }?.id
        val burned = i?.subtitleTracks?.find { it.index == subtitle && it.url == null && it.own == null }?.index
        load(at, version, serverAudio(), burned)
    }

    private var picked = false // Fassung von Hand gewählt

    /** Läuft noch nichts, darf der Server auch eine andere Fassung nehmen. */
    private fun chosenVersion(): String? = if (started || picked) info?.versions?.find { it.selected }?.id else null
    private fun serverAudio(): Int? = audio?.takeIf { a -> info?.audioTracks?.any { it.index == a && it.own == null } == true }

    /** Ob das Gerät Bild und Ton selbst kann. Fehlt nur der deutsche Ton, zählt das als nein. */
    private fun playable(tracks: Tracks): Boolean = listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO).all { type ->
        val groups = tracks.groups.filter { it.type == type }
        val german = groups.filter { it.getTrackFormat(0).language.orEmpty().startsWith("de") }
        groups.isEmpty() || german.ifEmpty { groups }.any { it.isSupported }
    }

    /** Kennt der Server die Spuren noch nicht, kommen die Listen aus der Datei selbst. */
    private fun readTracks(tracks: Tracks) {
        val i = info ?: return
        if (i.audioTracks.any { it.own == null } || i.subtitleTracks.any { it.own == null }) return
        fun list(type: Int, fallback: String) = tracks.groups.filter { it.type == type }.mapIndexedNotNull { n, g ->
            if (g.isSupported) Track(OWN_TRACKS + n, trackLabel(g.getTrackFormat(0), "$fallback ${n + 1}"), g.isSelected, own = n) else null
        }
        val sound = list(C.TRACK_TYPE_AUDIO, "Tonspur")
        info = i.copy(audioTracks = sound, subtitleTracks = list(C.TRACK_TYPE_TEXT, "Untertitel"))
        audio = sound.find { it.selected }?.index
    }

    private fun select(type: Int, n: Int) {
        val group = player.currentTracks.groups.filter { it.type == type }.getOrNull(n) ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(type, false)
            .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
    }

    private var resumeAt: Long? = null
    private fun now(): Long = if (started) player.currentPosition else resumeAt ?: 0

    fun load(startMs: Long?, version: String? = null, audioIndex: Int? = null, subtitleIndex: Int? = null) {
        loading?.cancel()
        // Textuntertitel derselben Version bleiben an, auch wenn die Wiedergabe neu beginnt.
        val keepText = subtitle.takeIf { subtitleIndex == null && version == info?.versions?.find { v -> v.selected }?.id }
        finish()
        error = null
        status = "Wird geladen …"
        resumeAt = startMs
        statusShare = null
        if (patience > 0) { status = "Der Medienlotse startet gerade neu. Gleich geht's weiter …"; statusShare = patience / PATIENCE_MAX.toFloat() }
        else if (fails > 0) { status = "Verbindung wird neu aufgebaut … (Versuch $fails von $retryMax)"; statusShare = fails / retryMax.toFloat() }
        loading = scope.launch {
            val hint = launch { delay(4_000); if (patience == 0 && fails == 0) status = "Die Verbindung zur Quelle wird aufgebaut …" }
            try {
                val data = app.api.playback(PlaybackRequest(id, app.api.profileId, startMs, version, audioIndex, subtitleIndex, use))
                info = data
                patience = 0
                versions = data.versions
                data.versions.find { it.selected }?.let { tried.add(it.id) }
                resumeAt = data.startMs
                okFrom = data.startMs
                retryMax = data.retryMax
                position = data.startMs
                audio = data.audioTracks.find { it.selected }?.index
                val text = keepText?.let { k -> data.subtitleTracks.find { it.index == k && it.url != null } }
                    ?: data.subtitleTracks.find { it.selected && it.url != null }   // Voreinstellung des Profils
                subtitle = (text ?: data.subtitleTracks.find { it.selected })?.index
                status = "Wird geladen …"
                statusShare = null
                open(data, data.startMs, text)
            } catch (e: ApiError) {
                when {
                    // Der Server ist weg (Neustart, Wartung): bis zu 90 Sekunden geduldig weiter anfragen, mit Fortschrittsanzeige.
                    serverDown(e) && patience < PATIENCE_MAX -> { patience++; scope.launch { delay(2_000); load(startMs, version, audioIndex, subtitleIndex) } }
                    // Mitten in einer Wiederherstellung: nach kurzer Pause wieder anfragen, bis die Versuche aufgebraucht sind.
                    fails in 1 until retryMax -> { patience = 0; fails++; scope.launch { delay(1_000); load(startMs, version, audioIndex, subtitleIndex) } }
                    else -> { patience = 0; if (!switchSource(startMs, audioIndex, subtitleIndex)) fail(e.message.orEmpty(), startMs) }
                }
            } finally { hint.cancel() }
        }
    }

    /** Verzögerung der Untertitel: der Server verschiebt die Zeiten im Text (nur Textuntertitel vom Server). */
    private fun shifted(url: String) = if (cfg.delayMs == 0) url else url + (if ('?' in url) "&" else "?") + "offset_ms=${cfg.delayMs}"

    private fun open(data: Playback, at: Long, text: Track?) {
        val item = MediaItem.Builder().setUri(app.api.url(data.url))
        if (data.mode == "hls") item.setMimeType(MimeTypes.APPLICATION_M3U8)
        if (text?.url != null) item.setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(Uri.parse(app.api.url(shifted(text.url))))
            .setMimeType(MimeTypes.TEXT_VTT).setId(SUBTITLE_ID).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build()))
        // Untertitel aus der Datei bleiben aus, nur der gewählte wird gezeigt.
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().clearOverrides()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, text == null).build()
        player.setMediaItem(item.build(), at)
        player.setPlaybackSpeed(cfg.speed)
        player.prepare()
        player.playWhenReady = true
    }

    /** Quelle wechseln: die nächste verfügbare Fassung an der gleichen Stelle, solange es noch eine gibt, die nicht versucht wurde. */
    private fun switchSource(at: Long?, audio: Int?, subtitle: Int?): Boolean {
        val alt = alternative(versions, tried) ?: return false
        tried.add(alt.id)
        fails = 0; patience = 0
        Toast.makeText(appContext, "Quelle wechselt: ${alt.label}", Toast.LENGTH_LONG).show()
        load(at, alt.id, audio, subtitle)
        return true
    }

    /** Vom Knopf beim Stocken: die angebotene andere Quelle nehmen. */
    fun tryAlternative() { stallAlt?.let { switchSource(now(), serverAudio(), burned()) } }

    private fun fail(text: String, at: Long?) {
        val full = withReason(text, loadHint)    // der letzte Hinweis des Medienlotsen erklärt oft, warum
        loadHint = null
        fails = 0; patience = 0; statusShare = null
        finish()
        resumeAt = at
        status = null
        error = full
    }
    fun retry() = load(resumeAt)

    /** Film zu Ende: „Wie war der Film?“ Die Antwort lehrt das System den Geschmack (Server: `rate`). */
    var rateFilm by mutableStateOf(false)
        private set
    fun rate(answer: String?) {
        rateFilm = false
        val id = info?.itemId
        if (answer != null && id != null) scope.launch { runCatching { app.api.tasteAnswer(id, answer, "bewertung") } }
        leave()
    }

    private var nextPressed = false
    /** „Nächste Folge“ per Knopf oder Taste: Der Medienlotse merkt sich die Restlaufzeit und lernt, wann der Abspann beginnt. */
    fun pressNext() { val n = info?.next ?: return; nextPressed = true; Autoplay.input(); goNext(n.id) }

    /** „Schaust du noch?“: Grund, solange die Rückfrage zu sehen ist; `askNext` = danach zur nächsten Folge statt weiterspielen. */
    var ask by mutableStateOf<String?>(null)
        private set
    var askNext = false
        private set
    /** Wechsel ohne Eingabe (Folgenende, Abspann-Frist): nach mehreren Folgen in Folge oder nach dem Einschlaf-Timer erst nachfragen. */
    fun autoNext(next: String) {
        val why = Autoplay.auto(cfg.ask, System.currentTimeMillis()) ?: return goNext(next)
        player.pause(); askNext = true; ask = why
    }
    fun sleepCheck() {
        if (ask == null && player.isPlaying && Autoplay.sleepExpired(System.currentTimeMillis())) { player.pause(); askNext = false; ask = "Der Einschlaf-Timer ist abgelaufen." }
    }
    fun askContinue() {
        Autoplay.chain = 0; Autoplay.sleepEnd = 0
        ask = null
        val n = info?.next
        if (askNext && n != null) goNext(n.id) else player.play()
    }

    private var leaving = false
    /** Nur einmal weiter: schnelles Doppeldrücken, Frist-Ablauf und Folgenende dürfen nicht mehrfach umschalten. */
    fun goNext(next: String) { if (leaving) return; leaving = true; playNext(next) }

    private var away: Job? = null
    private var releasedAt: Long? = null
    /** App im Hintergrund (Home, Standby): pausiert; nach einer Weile wird die Sitzung freigegeben, damit nichts weiter beim Server abfragt. */
    fun background() {
        player.pause()
        away?.cancel()
        away = scope.launch {
            delay(BACKGROUND_RELEASE_MS)
            if (info != null && error == null) { val at = now(); releasedAt = at; resumeAt = at; finish(); status = "Pausiert" }
        }
    }
    fun foreground() {
        away?.cancel(); away = null
        releasedAt?.let { releasedAt = null; load(it) }
    }

    private fun report(event: String) {
        val i = info ?: return
        app.api.report(ProgressRequest(i.itemId, app.api.profileId, i.sessionId, event, if (started) player.currentPosition else null, duration.takeIf { it > 0 && (durationExact || player.playbackState == Player.STATE_ENDED) }, nextPressed && event == "stop"),
            { r -> if (event != "stop") scope.launch { showNotice(r.notice); watchTime(r) } })
    }

    private fun showNotice(n: Notice?) { notice = n; noticeAt = android.os.SystemClock.elapsedRealtime() }

    private var warned = 0
    /** Tageslimit und Schlafenszeit (Medienlotse): Hinweis bei 5 und 1 Minute, bei 0 endet die Wiedergabe. */
    private fun watchTime(r: ProgressResult) {
        val left = r.timeLeftS ?: return
        if (info == null) return
        when {
            left <= 0 -> { val text = r.timeMessage ?: "Die Fernsehzeit ist aufgebraucht."; finish(); status = null; error = text }
            left <= 60 && warned < 2 -> { warned = 2; Toast.makeText(appContext, "Noch eine Minute Fernsehzeit", Toast.LENGTH_LONG).show() }
            left <= 300 && warned < 1 -> { warned = 1; Toast.makeText(appContext, "Noch ${(left + 59) / 60} Minuten Fernsehzeit", Toast.LENGTH_LONG).show() }
        }
    }

    private fun finish() {
        reporting?.cancel()
        seeking?.cancel()
        target = null; scrubbing = false
        if (info != null) report("stop")
        started = false
        info = null
        player.stop()
    }
    fun close() { loading?.cancel(); finish(); night?.release(); night = null; player.release() }

    fun toggle() { if (player.playWhenReady) player.pause() else player.play() }

    /** Intro überspringen: sofort auf das Ende des erkannten Intros. */
    fun skipIntro() {
        val to = info?.intro?.endMs ?: return
        if (!started) return
        seeking?.cancel()
        target = null; scrubbing = false
        position = to
        player.seekTo(to)
    }

    /** Erst springen, wenn kurz Ruhe ist: Sonst lädt jeder Tastendruck neu. */
    fun jump(direction: Int, fast: Boolean = false) {
        val i = info ?: return
        if (!started) return
        val to = jumpTarget(target ?: now(), direction * stepMs * (if (fast) 3 else 1), duration)
        target = to
        position = to
        scrubbing = true
        seeking?.cancel()
        seeking = scope.launch { delay(450); player.seekTo(to); target = null; scrubbing = false }
    }

    /** Auf eine Stelle der Leiste tippen oder ziehen: springt (kurz nach dem letzten Zug) an [share] der Laufzeit. */
    fun scrubTo(share: Float) {
        if (!started || duration <= 0) return
        val to = (duration * share.coerceIn(0f, 1f)).toLong().coerceIn(0, maxOf(0, duration - 3_000))
        target = to
        position = to
        scrubbing = true
        seeking?.cancel()
        seeking = scope.launch { delay(450); player.seekTo(to); target = null; scrubbing = false }
    }

    /** In der Originaldatei schaltet der Player selbst um, sonst fragt er den Server neu. */
    fun chooseAudio(track: Track) {
        val i = info ?: return
        if (track.index == audio) return
        track.own?.let { select(C.TRACK_TYPE_AUDIO, it); audio = track.index; return }
        val groups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
        val group = groups.getOrNull(i.audioTracks.indexOfFirst { it.index == track.index })
        if (i.mode == "direct" && groups.size == i.audioTracks.size && group != null && group.isSupported) {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0)).build()
            audio = track.index
        } else load(now(), i.versions.find { it.selected }?.id, track.index, burned())
    }
    private fun burned(): Int? = info?.subtitleTracks?.find { it.index == subtitle && it.url == null && it.own == null }?.index

    fun chooseSubtitle(track: Track?) {
        val i = info ?: return
        if (track?.index == subtitle) return
        if (i.subtitleTracks.any { it.own != null }) {
            subtitle = track?.index
            if (track?.own != null) select(C.TRACK_TYPE_TEXT, track.own)
            else player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
            return
        }
        if (burned() != null || track != null && track.url == null) return load(now(), i.versions.find { it.selected }?.id, audio, track?.index ?: -1)
        val at = now()
        val keep = player.trackSelectionParameters.overrides.values.filter { it.type == C.TRACK_TYPE_AUDIO }
        subtitle = track?.index
        open(i, at, track)
        if (keep.isNotEmpty()) player.trackSelectionParameters = player.trackSelectionParameters.buildUpon().apply { keep.forEach(::addOverride) }.build()
    }

    /** Auf der Detailseite gewählte Fassung: gilt wie eine Wahl im Menü. */
    fun start(startMs: Long?, version: String?) { picked = version != null; load(startMs, version) }

    fun chooseVersion(version: String) { if (info?.versions?.find { it.selected }?.id != version) { picked = true; use = caps; tried.clear(); load(now(), version) } }
}

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(id: String, restart: Boolean, version: String? = null) {
    DarkWhilePlaying()
    val app = LocalApp.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = remember { PlayerState(context, app, id, scope, { app.back() }) { app.replace(Screen.Player(it, false)) } }
    DisposableEffect(Unit) { state.start(if (restart) 0 else null, version); onDispose { state.close() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { state.background() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { state.foreground() }

    var visible by remember { mutableStateOf(true) }
    var menu by remember { mutableStateOf<String?>(null) } // "tracks", "version"
    var touched by remember { mutableStateOf(0) }
    var onBar by remember { mutableStateOf(false) }
    val root = remember { FocusRequester() }
    val play = remember { FocusRequester() }
    val bar = remember { FocusRequester() }
    val opener = remember { mutableStateOf(play) }
    var focusNext by remember { mutableStateOf(play) }
    val info = state.info
    val lead = info?.outro?.leadMs ?: NEXT_BEFORE_END
    val offerNext = info?.next != null && state.duration > 0 && state.durationExact && state.duration - state.position < lead && state.status == null
    val inIntro = info?.intro?.let { state.position >= it.startMs - 500 && state.position < it.endMs - 1_500 } == true && state.status == null
    val offerSkip = inIntro && !offerNext
    val offerAlt = state.stallAlt != null && state.error == null
    val offer = offerNext || offerSkip || offerAlt

    fun back() { if (menu != null) { menu = null; focusNext = opener.value } else app.back() }
    BackHandler { back() }
    LaunchedEffect(touched, state.playing, visible, menu) {
        if (visible && state.playing && menu == null) { delay(HIDE_AFTER); visible = false }
    }
    // Abspann eingestellt: Ohne Eingabe nach der Frist zur nächsten Folge. Jede Taste (touched) hebt das auf; am Ende der Folge geht es ohnehin weiter.
    LaunchedEffect(offerNext) {
        val wait = info?.outro?.autoMs ?: 0
        if (!offerNext || wait <= 0) return@LaunchedEffect
        val seen = touched
        delay(wait)
        val next = info?.next
        if (next != null && touched == seen && state.playing && state.error == null && menu == null) state.autoNext(next.id)
    }
    LaunchedEffect(Unit) { while (true) { delay(5000); state.sleepCheck() } }   // Einschlaf-Timer
    LaunchedEffect(offerAlt) { if (offerAlt) { menu = null; visible = false } }   // Leiste weg, der Knopf bekommt den Fokus
    LaunchedEffect(visible, menu, state.error, offer) {
        if (state.error != null || menu != null) return@LaunchedEffect
        if (visible) focusSoon(focusNext) else if (!offer) focusSoon(root)
        focusNext = play
    }

    fun show(target: FocusRequester) { menu = null; focusNext = target; if (visible) scope.launch { focusSoon(target) } else visible = true; touched++ }
    fun onKey(event: KeyEvent): Boolean {
        if (event.type == KeyEventType.KeyDown) Autoplay.input()
        if (state.ask != null) { if (event.key == Key.Back) { if (event.type == KeyEventType.KeyUp) app.back(); return true }; return false }   // die Rückfrage bedient sich selbst
        // Selbst behandeln: Compose würde mit „Zurück“ sonst erst den Fokus aus dem Menü nehmen.
        if (event.key == Key.Back) { if (event.type == KeyEventType.KeyUp) back(); return true }
        if (event.type != KeyEventType.KeyDown || state.error != null) return false
        val held = event.nativeKeyEvent.repeatCount > 0
        when (event.key) {
            Key.MediaPlayPause, Key.Spacebar -> { state.toggle(); show(play) }
            Key.MediaPlay -> state.player.play()
            Key.MediaPause -> { state.player.pause(); show(play) }
            Key.MediaStop -> app.back()
            Key.MediaFastForward, Key.MediaSkipForward -> { state.jump(1, true); show(bar) }
            Key.MediaRewind, Key.MediaSkipBackward -> { state.jump(-1, true); show(bar) }
            Key.MediaNext -> state.pressNext()
            else -> {
                touched++
                if (menu != null) return false
                val side = when (event.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                // Der Knopf „Nächste Folge“ / „Intro überspringen“ hält den Fokus, sperrt die Bedienung aber nicht:
                // Links/Rechts spulen, Hoch/Runter öffnen die Leiste (dann ist der Knopf weg); nur Mitte/OK löst den Knopf aus.
                if (side != 0 && (!visible || onBar)) { state.jump(side, held); if (!onBar) show(bar); return true }
                if (visible) return false
                when (event.key) {
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { if (offer) return false; state.toggle(); show(play) }
                    Key.DirectionUp, Key.DirectionDown ->
                        if (evening && info != null && !offer) menu = if (event.key == Key.DirectionDown) "quick" else "next"   // Abendlicht: Auswahl direkt im Bild
                        else show(play)
                    else -> return false
                }
            }
        }
        return true
    }

    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent(::onKey).focusRequester(root).focusable()
        // Tablet: Tippen blendet die Bedienleiste ein und aus (oder schließt ein offenes Menü).
        .pointerInput(Unit) { detectTapGestures { Autoplay.input(); if (menu != null) { menu = null; focusNext = opener.value } else if (visible) { touched++; visible = false } else show(play) } }) {
        AndroidView({ PlayerView(it).apply {
            player = state.player
            useController = false
            keepScreenOn = true
            isFocusable = false
            descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
        } }, Modifier.fillMaxSize().focusProperties { canFocus = false }, onRelease = { it.player = null },
            // Untertitel weichen den Bedienelementen aus. Ihre Zeile steht fest in der Datei, daher rückt die ganze Ebene hoch.
            update = {
                val c = state.cfg
                it.subtitleView?.setStyle(CaptionStyleCompat(c.color, AndroidColor.argb(c.bg * 255 / 100, 0, 0, 0), AndroidColor.TRANSPARENT,
                    CaptionStyleCompat.EDGE_TYPE_OUTLINE, AndroidColor.BLACK, null))
                it.subtitleView?.setFractionalTextSize(SubtitleView.DEFAULT_TEXT_SIZE_FRACTION * c.size / 100f)
                it.subtitleView?.translationY = -it.height * ((if (visible) .22f else .03f) + c.raise / 100f)
            })

        if (visible && state.error == null) Controls(state, play, bar, { onBar = it }) { kind, from -> opener.value = from; menu = kind }
        if (state.stallTicks >= STALL_SHOW_S * 2 && state.error == null) StallHint(state, Modifier.align(Alignment.Center))
        else state.status?.let { text ->
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Heading(text.ifEmpty { "Lädt …" }, size = 1.8f)
                state.statusShare?.let { ProgressBar(it, Modifier.padding(top = 1.u)) }
                HintLine(state.loadHint, Modifier.padding(top = 1.u))
            }
        }
        NoticeBanner(state, Modifier.align(Alignment.TopCenter))
        state.ask?.let { why -> StillWatching(why, state.askNext, { state.askContinue() }) { app.back() } }
        if (state.rateFilm) RateFilm(state.info?.title.orEmpty()) { state.rate(it) }
        if (offerNext && !visible && state.ask == null) {
            val focus = remember { FocusRequester() }
            TvButton("Nächste Folge", Modifier.align(Alignment.BottomEnd).padding(SafeX, 4.u).focusRequester(focus), R.drawable.ic_next, primary = true) {
                state.pressNext()
            }
            LaunchedEffect(Unit) { focusSoon(focus) }
        }
        if (offerSkip && !visible) {
            val focus = remember { FocusRequester() }
            TvButton("Intro überspringen", Modifier.align(Alignment.BottomEnd).padding(SafeX, 4.u).focusRequester(focus), R.drawable.ic_next, primary = true) {
                state.skipIntro()
            }
            LaunchedEffect(Unit) { focusSoon(focus) }
        }
        menu?.let { PlayerMenu(state, it) { menu = null; focusNext = opener.value } }
        state.error?.let { text ->
            val focus = remember { FocusRequester() }
            Column(Modifier.fillMaxSize().background(Color.Black), Arrangement.Center, Alignment.CenterHorizontally) {
                Heading("Das hat nicht geklappt", size = 3f)
                Label(text, Modifier.padding(vertical = 1.6.u), color = Muted, lines = 3)
                Row(horizontalArrangement = Arrangement.spacedBy(1.u)) {
                    TvButton("Erneut versuchen", Modifier.focusRequester(focus), R.drawable.ic_restart) { state.retry() }
                    TvButton("Zurück", icon = R.drawable.ic_back) { app.back() }
                }
            }
            LaunchedEffect(Unit) { focusSoon(focus) }
        }
    }
}

/** Wartungshinweis oben im Bild; der Zähler läuft zwischen den Meldungen des Servers (alle 10 s) weiter. */
@Composable
private fun NoticeBanner(state: PlayerState, modifier: Modifier) {
    val n = state.notice ?: return
    var now by remember { mutableStateOf(android.os.SystemClock.elapsedRealtime()) }
    LaunchedEffect(n) { while (true) { now = android.os.SystemClock.elapsedRealtime(); delay(1_000) } }
    val left = n.inS - (now - state.noticeAt) / 1000
    Box(modifier.padding(top = 2.u).background(Color(0xCC000000), RoundedCornerShape(3.u)).padding(horizontal = 2.u, vertical = .8.u)) {
        Label(noticeText(n.text, left.coerceAtLeast(0)), size = 1.5f, color = TextColor, align = TextAlign.Center, lines = 2)
    }
}

/** Grund für langsames Laden oder Stocken (z. B. „Der Anbieter lädt gerade nur mit 0,8 MB/s“); Warnungen in Gelb. */
@Composable
private fun HintLine(hint: PlayHint?, modifier: Modifier = Modifier) {
    val text = hintLine(hint) ?: return
    Box(modifier.widthIn(max = 60.u)) {
        Label(text, size = 1.4f, color = if (hintIsWarning(hint)) Color(0xFFF5B942) else Muted, align = TextAlign.Center, lines = 3)
    }
}

/** „Das Bild stockt“: gleich geht's weiter, Puffer als Balken, nach einer Weile die andere Quelle zur Wahl. */
@Composable
private fun StallHint(state: PlayerState, modifier: Modifier) {
    val alt = state.stallAlt
    val focus = remember { FocusRequester() }
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Heading("Das Bild stockt. Gleich geht's weiter …", size = 1.8f)
        ProgressBar(bufferShare(state.bufferAheadMs), Modifier.padding(top = 1.u))
        Label("Puffer ${minOf(state.bufferAheadMs / 1000, BUFFER_GOAL_S.toLong())} von $BUFFER_GOAL_S s", Modifier.padding(top = .6.u), 1.3f, Muted)
        HintLine(state.loadHint, Modifier.padding(top = .8.u))
        if (alt != null) {
            TvButton("Andere Quelle versuchen: ${alt.label}", Modifier.padding(top = 1.6.u).focusRequester(focus), R.drawable.ic_versions, primary = true) { state.tryAlternative() }
            LaunchedEffect(alt.id) { focusSoon(focus) }
        }
    }
}

@Composable
internal fun ProgressBar(share: Float, modifier: Modifier = Modifier) {
    Box(modifier.width(24.u).height(.5.u).background(Color(0x40FFFFFF), RoundedCornerShape(.25.u))) {
        Box(Modifier.fillMaxWidth(share.coerceIn(0f, 1f)).height(.5.u).background(Accent, RoundedCornerShape(.25.u)))
    }
}

@Composable
private fun BoxScope.Controls(state: PlayerState, play: FocusRequester, bar: FocusRequester, onBar: (Boolean) -> Unit, open: (String, FocusRequester) -> Unit) {
    val app = LocalApp.current
    val info = state.info
    val tracks = remember { FocusRequester() }
    val version = remember { FocusRequester() }
    val settings = remember { FocusRequester() }
    var name by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { onBar(false) } }

    val playText = if (state.playing) "Pause" else "Weiter"

    @Composable
    fun Button(text: String, icon: Int, modifier: Modifier = Modifier, onClick: () -> Unit) =
        TvButton(text, modifier.onFocusChanged { if (it.isFocused) name = text }, icon, iconOnly = true, onClick = onClick)

    Column(Modifier.align(Alignment.TopStart).fillMaxWidth().background(Brush.verticalGradient(listOf(Color(0xCC000000), Color.Transparent))).padding(SafeX, 2.4.u, SafeX, 5.u)) {
        Heading(info?.title.orEmpty(), size = 2.6f)
        info?.subtitle?.let { Label(it, color = Muted) }
    }
    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000)))).padding(SafeX, 6.u, SafeX, 2.4.u)) {
        val share = if (state.duration > 0) (state.position.toFloat() / state.duration).coerceIn(0f, 1f) else 0f
        info?.trickplay?.takeIf { state.scrubbing }?.let { t ->
            val n = (state.position / t.intervalMs).toInt().coerceIn(0, t.count - 1)
            Row(Modifier.fillMaxWidth().padding(bottom = .6.u)) {
                Spacer(Modifier.weight(share.coerceAtLeast(.001f)))
                AsyncImage(app.api.url(t.urlTemplate.replace("{n}", n.toString())), null, Modifier.width(t.width.dp).height(t.height.dp).background(Color.Black))
                Spacer(Modifier.weight((1f - share).coerceAtLeast(.001f)))
            }
        }
        var barWidth by remember { mutableStateOf(1) }
        Box(Modifier.fillMaxWidth().height(2.4.u).onSizeChanged { barWidth = it.width.coerceAtLeast(1) }
            // Tablet: auf die Leiste tippen oder den Finger ziehen springt dorthin.
            .pointerInput(Unit) { detectTapGestures { state.scrubTo(it.x / barWidth) } }
            .pointerInput(Unit) { detectHorizontalDragGestures { change, _ -> change.consume(); state.scrubTo(change.position.x / barWidth) } }
            .focusRequester(bar).onFocusChanged { focused = it.isFocused; onBar(it.isFocused); if (it.isFocused) name = "" }
            .focusable().semantics { contentDescription = "Position" }, Alignment.Center) {
            Progress(share, Modifier.height(if (focused) 8.dp else 5.dp), state.bufferParts)
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label(clock(state.position), color = TextColor)
            Label(if (name == "Pause" || name == "Weiter") playText else name, color = TextColor)
            Label(if (state.duration > 0) clock(state.duration) else "", color = TextColor)
        }
        Row(Modifier.padding(top = .6.u).focusRestorer(play).focusGroup(), Arrangement.spacedBy(1.u)) {
            Button(playText, if (state.playing) R.drawable.ic_pause else R.drawable.ic_play, Modifier.focusRequester(play)) { state.toggle() }
            Button("${state.stepMs / 1000} Sekunden zurück", R.drawable.ic_rewind) { state.jump(-1) }
            Button("${state.stepMs / 1000} Sekunden vor", R.drawable.ic_forward) { state.jump(1) }
            info?.intro?.takeIf { state.position >= it.startMs - 500 && state.position < it.endMs - 1_500 }?.let { Button("Intro überspringen", R.drawable.ic_next) { state.skipIntro() } }
            info?.next?.let { Button("Nächste Folge", R.drawable.ic_next) { state.pressNext() } }
            Spacer(Modifier.weight(1f))
            if (info != null && (info.audioTracks.size > 1 || info.subtitleTracks.isNotEmpty()))
                Button("Ton und Untertitel", R.drawable.ic_tracks, Modifier.focusRequester(tracks)) { open("tracks", tracks) }
            if (info != null) Button("Untertitel und Tempo", R.drawable.ic_filter, Modifier.focusRequester(settings)) { open("settings", settings) }
            if (info != null && info.versions.size > 1) Button("Version", R.drawable.ic_versions, Modifier.focusRequester(version)) { open("version", version) }
        }
    }
}

@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BoxScope.PlayerMenu(state: PlayerState, kind: String, close: () -> Unit) {
    val info = state.info ?: return
    val context = LocalContext.current
    val focus = remember { FocusRequester() }
    if (kind == "settings") return SettingsMenu(state, focus)
    if (kind == "quick" || kind == "next") return EveningShelf(state, kind, close)
    val entries: List<Triple<String, Boolean, (() -> Unit)?>> = if (kind == "version") {
        listOf<Triple<String, Boolean, (() -> Unit)?>>(Triple("Version", false, null)) + info.versions.map { v -> Triple(v.note?.let { "${v.label} – $it" } ?: v.label, v.selected) { if (v.available) state.chooseVersion(v.id) else Toast.makeText(context, v.note, Toast.LENGTH_LONG).show() } }
    } else listOf<Triple<String, Boolean, (() -> Unit)?>>(Triple("Ton", false, null)) +
        info.audioTracks.map { t -> Triple(t.label, t.index == state.audio) { state.chooseAudio(t) } } +
        listOf(Triple("Untertitel", false, null), Triple("Aus", state.subtitle == null) { state.chooseSubtitle(null) }) +
        info.subtitleTracks.map { t -> Triple(t.label, t.index == state.subtitle) { state.chooseSubtitle(t) } }
    val first = entries.indexOfFirst { it.second }.takeIf { it >= 0 } ?: 1
    LazyColumn(Modifier.align(Alignment.BottomEnd).padding(end = SafeX, bottom = 11.u).width(42.u).heightIn(max = 34.u).background(Panel, Corner)
        .focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Exit) cancelFocusChange() } }.focusGroup().padding(1.2.u)) {
        items(entries.size) { n ->
            val (text, selected, pick) = entries[n]
            if (pick == null) Heading(text, Modifier.padding(1.2.u, .8.u))
            else MenuItem(text, if (n == first) Modifier.focusRequester(focus) else Modifier, selected) { close(); pick() }
        }
    }
    LaunchedEffect(Unit) { focusSoon(focus) }
}

/** „Deutsch · Dolby Digital+ · 5.1“ */
@OptIn(UnstableApi::class)
fun trackLabel(f: Format, fallback: String): String {
    val language = f.language?.takeIf { it != "und" }?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.GERMAN).replaceFirstChar(Char::uppercase) }
    val codec = when (f.sampleMimeType) {
        MimeTypes.AUDIO_AC3 -> "Dolby Digital"; MimeTypes.AUDIO_E_AC3, MimeTypes.AUDIO_E_AC3_JOC -> "Dolby Digital+"; MimeTypes.AUDIO_TRUEHD -> "Dolby TrueHD"
        MimeTypes.AUDIO_DTS, MimeTypes.AUDIO_DTS_HD, MimeTypes.AUDIO_DTS_EXPRESS -> "DTS"; MimeTypes.AUDIO_AAC -> "AAC"; else -> null
    }
    val channels = when (f.channelCount) { 1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> null }
    val forced = if (f.selectionFlags and C.SELECTION_FLAG_FORCED != 0) "Erzwungen" else null
    return listOfNotNull(language ?: f.label ?: fallback, f.label?.takeIf { language != null && !it.equals(language, true) }, codec, channels, forced).joinToString(" · ")
}

fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

/** Bleibt beim Ändern offen, damit man das Ergebnis gleich im Bild sieht. */
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun BoxScope.SettingsMenu(state: PlayerState, focus: FocusRequester) {
    val c = state.cfg
    var tick by remember { mutableStateOf(0) }   // Einschlaf-Timer liegt außerhalb von Compose-Zustand
    val now = System.currentTimeMillis().also { tick }
    val ownText = state.info?.subtitleTracks?.any { it.index == state.subtitle && it.url == null } == true
    val rows: List<Triple<String, String, () -> Unit>> = listOf(
        Triple("Tempo", c.speedText()) { state.configure(c.copy(speed = PlayerCfg.next(PlayerCfg.speeds, c.speed))) },
        Triple("Sprungweite", if (c.stepS == 0) "Vorgabe (${(state.info?.seekStepMs ?: 10_000) / 1000} s)" else "${c.stepS} s") { state.configure(c.copy(stepS = PlayerCfg.next(PlayerCfg.steps, c.stepS))) },
        Triple("Untertitel später (+0,5 s)", "jetzt ${c.delayText()}") { state.configure(c.copy(delayMs = (c.delayMs + 500).coerceAtMost(PlayerCfg.MAX_DELAY_MS))) },
        Triple("Untertitel früher (−0,5 s)", "jetzt ${c.delayText()}") { state.configure(c.copy(delayMs = (c.delayMs - 500).coerceAtLeast(-PlayerCfg.MAX_DELAY_MS))) },
        Triple("Untertitelgröße", "${c.size} %") { state.configure(c.copy(size = PlayerCfg.next(PlayerCfg.sizes, c.size))) },
        Triple("Untertitelfarbe", PlayerCfg.colors.find { it.first == c.color }?.second ?: "") { state.configure(c.copy(color = PlayerCfg.next(PlayerCfg.colors.map { it.first }, c.color))) },
        Triple("Untertitelhintergrund", if (c.bg == 0) "Aus" else "${c.bg} %") { state.configure(c.copy(bg = PlayerCfg.next(PlayerCfg.backgrounds, c.bg))) },
        Triple("Untertitelhöhe", if (c.raise == 0) "Unten" else "${c.raise} % höher") { state.configure(c.copy(raise = PlayerCfg.next(PlayerCfg.raises, c.raise))) },
        Triple("„Schaust du noch?“", c.askText()) { state.configure(c.copy(ask = PlayerCfg.next(PlayerCfg.asks, c.ask))) },
        Triple("Nachtmodus", when { !c.night -> "Aus"; state.nightWorks == false -> "An, geht hier nicht"; else -> "An" }) { state.configure(c.copy(night = !c.night)) },
        Triple("Einschlaf-Timer", Autoplay.sleepText(now)) { Autoplay.cycleSleep(System.currentTimeMillis()); tick++ },
        Triple("Alles zurücksetzen", "") { Autoplay.sleepEnd = 0; state.configure(PlayerCfg()) },
    )
    LazyColumn(Modifier.align(Alignment.BottomEnd).padding(end = SafeX, bottom = 11.u).width(52.u).heightIn(max = 34.u).background(Panel, Corner)
        .focusProperties { onExit = { if (requestedFocusDirection != FocusDirection.Exit) cancelFocusChange() } }.focusGroup().padding(1.2.u)) {
        item { Heading("Untertitel und Tempo", Modifier.padding(1.2.u, .8.u)) }
        item { Label("Gilt für dieses Profil auf diesem Gerät." + if (ownText) " Verzögerung wirkt nur bei Untertiteln vom Server." else "", Modifier.padding(1.2.u, 0.dp, 1.2.u, .8.u), color = Muted, lines = 2) }
        items(rows.size) { n ->
            val (text, value, pick) = rows[n]
            MenuItem(text, if (n == 0) Modifier.focusRequester(focus) else Modifier, value = value.ifEmpty { null }) { pick() }
        }
    }
    LaunchedEffect(Unit) { focusSoon(focus) }
}


/** Rückfrage nach mehreren Folgen ohne Eingabe oder nach dem Einschlaf-Timer; ohne Antwort endet die Wiedergabe. */
@Composable
private fun BoxScope.StillWatching(why: String, hasNext: Boolean, onContinue: () -> Unit, onEnd: () -> Unit) {
    val focus = remember { FocusRequester() }
    var left by remember { mutableStateOf(ASK_WAIT_S) }
    LaunchedEffect(Unit) { focusSoon(focus); while (left > 0) { delay(1000); left-- }; onEnd() }
    Column(Modifier.matchParentSize().background(Color(0xE0000000)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Heading("Schaust du noch?", size = 2.2f)
        Label("$why Die Wiedergabe endet in $left s, wenn nichts gedrückt wird.", Modifier.padding(top = 1.u, bottom = 2.u), color = Muted, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(1.u)) {
            TvButton(if (hasNext) "Weiter schauen" else "Weiterspielen", Modifier.focusRequester(focus), R.drawable.ic_play, primary = true) { onContinue() }
            TvButton("Beenden", Modifier, R.drawable.ic_close) { onEnd() }
        }
    }
}
private const val ASK_WAIT_S = 30
private const val RATE_WAIT_S = 25

/** Nach dem Film: Super, Gut, Nicht gut oder später. Ohne Antwort geht es nach [RATE_WAIT_S] Sekunden zurück. */
@Composable
private fun BoxScope.RateFilm(title: String, onAnswer: (String?) -> Unit) {
    val focus = remember { FocusRequester() }
    var left by remember { mutableStateOf(RATE_WAIT_S) }
    LaunchedEffect(Unit) { focusSoon(focus); while (left > 0) { delay(1000); left-- }; onAnswer(null) }
    Column(Modifier.matchParentSize().background(Color(0xE0000000)), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Heading("Wie war „$title“?", size = 2.2f, lines = 2)
        Label("Das hilft, bessere Vorschläge zu machen. Ohne Antwort geht es in $left s zurück.", Modifier.padding(top = 1.u, bottom = 2.u), color = Muted, lines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(1.u)) {
            TvButton("Super", Modifier.focusRequester(focus), R.drawable.ic_heart, primary = true) { onAnswer("love") }
            TvButton("Gut", Modifier, R.drawable.ic_check) { onAnswer("like") }
            TvButton("Nicht gut", Modifier, R.drawable.ic_close) { onAnswer("dislike") }
            TvButton("Später", Modifier, R.drawable.ic_next) { onAnswer(null) }
        }
    }
}
