package com.haesslicherbob.exflix.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

class ApiError(message: String, val status: Int) : IOException(message)

val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

/** Dünner Zugriff auf /api/v1. Regeln und Texte bleiben auf dem Server. */
class Api(server: String, private val client: OkHttpClient = defaultClient) {
    private val base: HttpUrl = serverUrl(server) ?: throw ApiError("Ungültige Adresse", 0)
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var stopping: Job? = null
    @Volatile var profileId: String = ""

    /** Bild- und Videopfade kommen relativ zum Server. */
    fun url(path: String): String = base.resolve(path)?.toString() ?: path
    fun image(path: String?, width: Int): String? = path?.let { url("$it&w=$width") }

    suspend fun status(): Status = get("status", profile = false)
    suspend fun profiles(): List<Profile> = get("profiles", profile = false)
    suspend fun checkPin(profileId: String, pin: String): PinResult = send("POST", "profiles/$profileId/pin", PinRequest(pin))
    suspend fun home(): Home = fresh { get("home") }
    suspend fun browse(kind: String, genre: String?): Home = fresh { get("browse/$kind", "genre" to genre) }
    suspend fun item(id: String): Detail = fresh { get("items/$id") }
    suspend fun person(id: String): PersonDetail = get("persons/$id")
    suspend fun similar(id: String): ItemList = get("items/$id/similar")
    suspend fun episodes(id: String, season: String): Episodes = fresh { get("series/$id/episodes", "season_id" to season) }
    suspend fun search(text: String): ItemList = get("search", "q" to text)
    suspend fun favorites(): RowList = get("favorites")
    suspend fun watchlist(): RowList = get("watchlist")
    suspend fun live(): LiveList = get("live")
    /** Gelaufene Sendung aus dem Archiv des Anbieters (MPEG-TS ab Sendungsbeginn, ohne Spulen). */
    fun liveCatchup(id: String, start: Double): String = base.newBuilder().addPathSegments("api/v1/live/$id/catchup")
        .addQueryParameter("start", start.toLong().toString()).addQueryParameter("profile_id", profileId).build().toString()
    suspend fun liveEpg(id: String): LiveEpg = get("live/$id/epg")
    /** Standbild aus einem Strom, der ohnehin läuft, sonst das zuletzt gesicherte; null ohne Bild. Belegt nie einen Anbieterplatz. */
    suspend fun livePreview(id: String): LiveImage? = fetchImage("live/$id/preview")
    suspend fun liveProgrammeImage(id: String, start: Double): LiveImage? = fetchImage("live/$id/programme-image", "start" to start.toString())
    private suspend fun fetchImage(path: String, vararg query: Pair<String, String>): LiveImage? = withContext(Dispatchers.IO) {
        val url = base.newBuilder().addPathSegments("api/v1/$path").addQueryParameter("profile_id", profileId)
        for ((k, v) in query) url.addQueryParameter(k, v)
        runCatching {
            client.newCall(Request.Builder().url(url.build()).build()).execute().use { r ->
                if (!r.isSuccessful) null else LiveImage(r.body!!.bytes(), r.header("X-Alter")?.toIntOrNull() ?: 0)
            }
        }.getOrNull()
    }
    suspend fun liveStreams(id: String): LiveStreams = get("live/$id/streams")
    /** Schaltet den Strom des Senders um (für alle, die ihn gerade sehen). */
    suspend fun liveSelect(id: String, stream: String): Empty = send("POST", "live/$id/streams", LiveStreamPick(profileId, stream))
    /** MPEG-TS-Strom eines Senders (läuft, bis der Player schließt). */
    fun liveStream(id: String): String = base.newBuilder().addPathSegments("api/v1/live/$id/stream").addQueryParameter("profile_id", profileId).build().toString()
    suspend fun wishes(): WishList = get("wishes")
    suspend fun wishSearch(text: String): WishSearch = get("wishes/search", "q" to text)
    suspend fun wishAdd(hit: WishHit): WishList = send("POST", "wishes", WishRequest(profileId, hit.kind, hit.tmdbId, hit.title, hit.year, hit.imagePath))
    suspend fun wishRemove(id: Int): WishList = send("DELETE", "wishes/$id?profile_id=$profileId", Empty())
    suspend fun options(kind: String, library: String?): LibraryOptions = get("library/$kind/options", "library_id" to library)
    suspend fun findOptions(kind: String, filter: String, text: String, library: String?): List<Option> =
        get("library/$kind/options/$filter", "q" to text, "library_id" to library)
    suspend fun library(kind: String, query: List<Pair<String, String?>>): LibraryPage =
        get("library/$kind", *query.toTypedArray())
    suspend fun flag(id: String, flag: String, on: Boolean): Flags = send("PUT", "items/$id/$flag", FlagRequest(profileId, on))
    /** Neueste hinterlegte App-Version; null, wenn der Server keine hat (404) oder das Update nicht kennt. */
    /** Nimmt den Titel aus „Weiterschauen“, ohne ihn als gesehen zu markieren. */
    suspend fun hideContinue(id: String): Ok = send("DELETE", "items/$id/continue?profile_id=$profileId", Empty())
    suspend fun appUpdate(appId: String): AppUpdate? =
        try { get("app/update", "app" to appId, profile = false) } catch (e: ApiError) { if (e.status == 404 || e.status == 405) null else throw e }
    fun apkRequest(update: AppUpdate): Request = Request.Builder().url(url(update.url)).build()
    suspend fun trailer(id: String): Trailer = get("items/$id/trailer")
    suspend fun downloads(): DownloadList = get("downloads", profile = false)
    suspend fun download(itemId: String): DownloadStarted = send("POST", "items/$itemId/download", Empty())
    suspend fun downloadControl(id: Int, action: String): Ok = send("POST", "downloads/$id/$action", Empty())
    suspend fun playback(request: PlaybackRequest): Playback = send("POST", "playback", request)

    /** Läuft auch weiter, wenn der Player schon geschlossen ist. */
    fun report(request: ProgressRequest, onResult: (ProgressResult) -> Unit = {}) {
        val job = background.launch {
            runCatching { call(request("POST", "progress", json.encodeToString(request))) }.getOrNull()
                ?.let { runCatching { json.decodeFromString<ProgressResult>(it) }.getOrNull() }?.let(onResult)
        }
        if (request.event == "stop") stopping = job
    }

    /** Nach einem Stopp erst das Speichern abwarten, sonst käme der alte Stand zurück. */
    private suspend fun <T> fresh(load: suspend () -> T): T {
        stopping?.let { withTimeoutOrNull(4_000) { it.join() } }
        return load()
    }

    internal val http get() = client

    private suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String?>, profile: Boolean = true): T {
        val url = base.newBuilder().addPathSegments("api/v1/$path")
        if (profile) url.addQueryParameter("profile_id", profileId)
        for ((key, value) in query) if (value != null) url.addQueryParameter(key, value)
        return decode(call(Request.Builder().url(url.build()).build()))
    }

    private suspend inline fun <reified B, reified T> send(method: String, path: String, body: B): T =
        decode(call(request(method, path, json.encodeToString(body))))

    private suspend inline fun <reified T> decode(text: String): T = withContext(Dispatchers.Default) {
        try {
            json.decodeFromString<T>(text)
        } catch (e: IllegalArgumentException) {
            throw ApiError("Unerwartete Antwort vom Server", 0)
        }
    }

    /** `path` darf eine fertige Abfrage tragen (`…?profile_id=…`); sie darf nicht als Pfadstück kodiert werden. */
    private fun request(method: String, path: String, body: String) = Request.Builder()
        .url(base.newBuilder().addPathSegments("api/v1/" + path.substringBefore('?'))
            .apply { path.substringAfter('?', "").takeIf { it.isNotEmpty() }?.let(::encodedQuery) }.build())
        .method(method, body.toRequestBody("application/json".toMediaType())).build()

    private suspend fun call(request: Request): String = suspendCancellableCoroutine { done ->
        val call = client.newCall(request)
        done.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                if (done.isActive) done.resumeWithException(ApiError("Keine Verbindung zum Server", 0))
            }

            override fun onResponse(call: Call, response: Response) {
                val result = runCatching {
                    response.use {
                        val text = it.body?.string().orEmpty()
                        if (!it.isSuccessful) throw ApiError(detail(text) ?: "Der Server meldet einen Fehler", it.code)
                        text
                    }
                }
                if (done.isActive) result.fold(done::resume) {
                    done.resumeWithException(it as? ApiError ?: ApiError("Keine Verbindung zum Server", 0))
                }
            }
        })
    }

    companion object {
        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS).build()

        /** Nimmt auch "192.168.1.110:8090" ohne http:// an. */
        fun serverUrl(text: String): HttpUrl? {
            val trimmed = text.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            return (if ("://" in trimmed) trimmed else "http://$trimmed").plus("/").toHttpUrlOrNull()
        }

        private fun detail(text: String): String? =
            runCatching { json.parseToJsonElement(text).jsonObject["detail"]?.jsonPrimitive?.content }.getOrNull()
    }
}
