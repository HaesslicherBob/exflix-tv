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
import okhttp3.Interceptor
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

/**
 * Dünner Zugriff auf /api/v1. Regeln und Texte bleiben auf dem Server.
 *
 * [token] ist der Schlüssel dieses Geräts (siehe [authStart]); er geht nur an den eigenen Server, nie an eine andere Adresse.
 * [onRejected] meldet, dass der Server das Gerät nicht (mehr) kennt, [onLocked], dass für das Profil die PIN fehlt.
 */
class Api(server: String, client: OkHttpClient = defaultClient, private val token: () -> String? = { null }) {
    private val base: HttpUrl = serverUrl(server) ?: throw ApiError(addressError(server) ?: "Ungültige Adresse", 0)
    private val background = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile var onRejected: (() -> Unit)? = null
    @Volatile var onLocked: (() -> Unit)? = null

    private val client: OkHttpClient = client.newBuilder().addInterceptor(Interceptor { chain ->
        var request = chain.request()
        val key = token()
        if (key != null && sameServer(request.url)) request = request.newBuilder().header("Authorization", "Bearer $key").build()
        val response = chain.proceed(request)
        if (sameServer(request.url)) {
            if (response.code == 401 && response.header("X-Exflix-Fehler") == "geraet") onRejected?.invoke()
            if (response.code == 423) onLocked?.invoke()
        }
        response
    }).build()

    private fun sameServer(url: HttpUrl) = url.scheme == base.scheme && url.host == base.host && url.port == base.port

    /** Kopfzeilen für den Videoplayer (er lädt nicht über OkHttp): nur für Anfragen an den eigenen Server. */
    fun mediaHeaders(address: String): Map<String, String> {
        val key = token()
        val u = address.toHttpUrlOrNull()
        return if (key != null && u != null && sameServer(u)) mapOf("Authorization" to "Bearer $key") else emptyMap()
    }

    @Volatile private var stopping: Job? = null
    @Volatile var profileId: String = ""

    /** Bild- und Videopfade kommen relativ zum Server. Eine Adresse auf einen anderen Rechner wird nicht geladen. */
    fun url(path: String): String = base.resolve(path)?.takeIf(::sameServer)?.toString() ?: BLOCKED
    fun image(path: String?, width: Int): String? = path?.let { url("$it&w=$width") }

    /** Gerät anmelden: zeigt `code`, den ein Administrator im Medienlotsen freigibt; danach liefert [authPoll] den Schlüssel. */
    suspend fun authStart(name: String): AuthStarted = send("POST", "auth/start", AuthStart(name))
    suspend fun authPoll(poll: String): AuthResult = send("POST", "auth/poll", AuthPoll(poll))
    suspend fun lockProfile(profileId: String): Ok = send("POST", "profiles/$profileId/lock", Empty())

    suspend fun status(): Status = get("status", profile = false)
    suspend fun profiles(): List<Profile> = get("profiles", profile = false)
    suspend fun checkPin(profileId: String, pin: String): PinResult = send("POST", "profiles/$profileId/pin", PinRequest(pin))
    suspend fun home(): Home = fresh { get("home") }
    suspend fun browse(kind: String, genre: String?): Home = fresh { get("browse/$kind", "genre" to genre) }
    suspend fun item(id: String, episode: String? = null): Detail = fresh { get("items/$id", "episode_id" to episode) }
    suspend fun person(id: String): PersonDetail = get("persons/$id")
    suspend fun similar(id: String): ItemList = get("items/$id/similar")
    suspend fun episodes(id: String, season: String, episode: String? = null): Episodes = fresh { get("series/$id/episodes", "season_id" to season, "episode_id" to episode) }
    suspend fun search(text: String): ItemList = get("search", "q" to text)
    suspend fun favorites(): RowList = get("favorites")
    suspend fun watchlist(): RowList = get("watchlist")
    /** Zuletzt gesehen: Filme und Serien (mit zuletzt angespielter Folge), jüngste zuerst; `badge` sagt wann. */
    suspend fun history(): ItemList = get("history")
    /** Empfiehlt einen Film oder eine Serie einem anderen Profil. */
    suspend fun recommend(id: String, to: String, note: String = ""): RecommendResult = send("POST", "items/$id/recommend", RecommendRequest(profileId, to, note))
    suspend fun hideRecommendation(id: String): Ok = send("DELETE", "items/$id/recommendation?profile_id=$profileId", Empty())
    /** Überrasch mich: ein zufälliger Titel nach den Filtern (404 mit Hinweis, wenn nichts passt). */
    suspend fun surprise(kind: String, query: List<Pair<String, String?>>): Card = get("library/$kind/surprise", *query.toTypedArray())
    // ---- Geschmack: Wischen, Zweiervergleich, Bewertung nach dem Film ----
    suspend fun taste(): TasteState = get("taste")
    suspend fun tasteSwipe(kind: String, exclude: List<String>): TasteCards = fresh { get("taste/swipe", "kind" to kind, "count" to "6", "exclude" to exclude.joinToString(",")) }
    suspend fun tasteDuel(kind: String, exclude: List<String>): TasteDuel = fresh { get("taste/duel", "kind" to kind, "exclude" to exclude.joinToString(",")) }
    /** [answer]: love, like, dislike oder never; [source]: swipe, bewertung oder detail. */
    suspend fun tasteAnswer(id: String, answer: String, source: String): TasteState = send("POST", "taste/answer", TasteAnswerRequest(profileId, id, answer, source))
    /** [pick]: a, b, both oder none. */
    suspend fun tasteDuelAnswer(a: String, b: String, pick: String): TasteState = send("POST", "taste/duel", TasteDuelRequest(profileId, a, b, pick))
    /** Wie gut passen die Titel zum Geschmack eines Profils (-1 bis +1; leer, solange es zu wenig Antworten gibt). */
    suspend fun tasteScores(who: String, ids: List<String>): TasteScores = send("POST", "taste/scores", TasteScoresRequest(who, ids))
    suspend fun tasteForget(): TasteState = send("DELETE", "taste?profile_id=$profileId", Empty())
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
    suspend fun liveFavorite(id: String, favorite: Boolean): Empty = send("PUT", "live/$id/favorite", LiveFavoritePick(profileId, favorite))
    /** MPEG-TS-Strom eines Senders (läuft, bis der Player schließt). */
    fun liveStream(id: String): String = base.newBuilder().addPathSegments("api/v1/live/$id/stream").addQueryParameter("profile_id", profileId).build().toString()
    /** Fehlende Staffeln und Folgen einer Serie gegenüber TMDB (nur mit Medienlotse; sonst leer). */
    suspend fun missing(id: String): Missing = get("series/$id/missing")
    /** Fehlende Teile der Filmreihe dieses Films (leer ohne Reihe oder ohne Medienlotse). */
    suspend fun collection(id: String): Collection = get("movies/$id/collection")
    /** Wünscht ein Teil der Reihe über die normale Wunschliste. */
    suspend fun wishPart(p: CollectionPart): WishList = send("POST", "wishes", WishRequest(profileId, "movie", p.tmdbId, p.title, p.year, p.imagePath))
    /** Wünscht eine fehlende Folge ([episode]) oder ganze Staffel (null); der Administrator entscheidet. */
    suspend fun missingWish(id: String, season: Int, episode: Int?): Missing = send("POST", "series/$id/missing/wish", MissingWishRequest(profileId, season, episode))
    suspend fun homeLayout(): HomeLayout = get("home/layout")
    suspend fun homeLayoutSet(hidden: List<String>): HomeLayout = send("PUT", "home/layout", HomeLayoutRequest(profileId, hidden))
    /** Speichert die gewählten Filter einer Bibliothek als eigene Zeile der Startseite. */
    suspend fun homeFilterAdd(name: String, kind: String, filters: List<String>, sort: String): HomeLayout = send("POST", "home/filters", SavedFilterRequest(profileId, name, kind, filters, sort))
    suspend fun homeFilterDelete(id: String): HomeLayout = send("DELETE", "home/filters/$id?profile_id=$profileId", Empty())
    suspend fun wishes(): WishList = get("wishes")
    suspend fun wishSearch(text: String): WishSearch = get("wishes/search", "q" to text)
    suspend fun wishAdd(hit: WishHit): WishList = send("POST", "wishes", WishRequest(profileId, hit.kind, hit.tmdbId, hit.title, hit.year, hit.imagePath))
    suspend fun wishRemove(id: Int): WishList = send("DELETE", "wishes/$id?profile_id=$profileId", Empty())
    suspend fun options(kind: String, library: String?): LibraryOptions = get("library/$kind/options", "library_id" to library)
    suspend fun findOptions(kind: String, filter: String, text: String, library: String?): List<Option> =
        get("library/$kind/options/$filter", "q" to text, "library_id" to library)
    suspend fun library(kind: String, query: List<Pair<String, String?>>): LibraryPage =
        get("library/$kind", *query.toTypedArray())
    // Lesezugriffe für ein weiteres, freigeschaltetes Profil („Kompass“ mit mehreren Zuschauern); PIN-Profile antworten 423, solange sie gesperrt sind.
    /** Verbleibende Fernsehzeit von [who] (Standard: gewähltes Profil); ältere Server ohne `/time` melden keine Grenze. */
    suspend fun time(who: String? = null): TimeLeft =
        try { get("time", who = who) } catch (e: ApiError) { if (e.status == 404 || e.status == 405) TimeLeft() else throw e }
    /** Der Titel, wie [who] ihn sieht; null, wenn [who] ihn nicht sehen darf (404) oder das Profil gesperrt ist (423). */
    suspend fun itemFor(who: String, id: String): Card? =
        try { get<Card>("items/$id", who = who) } catch (e: ApiError) { if (e.status == 404 || e.status == 423) null else throw e }
    suspend fun watchlistFor(who: String): RowList = get("watchlist", who = who)
    suspend fun flag(id: String, flag: String, on: Boolean): Flags = send("PUT", "items/$id/$flag", FlagRequest(profileId, on))
    /** Neueste hinterlegte App-Version; null, wenn der Server keine hat (404) oder das Update nicht kennt. */
    /** Nimmt den Titel aus „Weiterschauen“, ohne ihn als gesehen zu markieren. */
    suspend fun hideContinue(id: String): Ok = send("DELETE", "items/$id/continue?profile_id=$profileId", Empty())
    suspend fun appUpdate(appId: String): AppUpdate? =
        try { get("app/update", "app" to appId, profile = false) } catch (e: ApiError) { if (e.status == 404 || e.status == 405) null else throw e }
    fun apkRequest(update: AppUpdate): Request = Request.Builder().url(url(update.url)).build()
    suspend fun trailer(id: String): Trailer = get("items/$id/trailer")
    suspend fun downloads(): DownloadList = get("downloads", profile = false)
    suspend fun downloadProviders(itemId: String): DownloadProviders = get("items/$itemId/download/providers", profile = false)
    /** [provider] = Anbieter aus [downloadProviders]; null = erste Wahl des Servers. */
    suspend fun download(itemId: String, provider: Int? = null): DownloadStarted = send("POST", "items/$itemId/download", DownloadStart(provider))
    suspend fun downloadControl(id: Int, action: String): Ok = send("POST", "downloads/$id/$action", Empty())
    suspend fun playback(request: PlaybackRequest): Playback = send("POST", "playback", request)
    suspend fun playbackHint(itemId: String, versionId: String?): PlayHint =
        get("playback/hint", "item_id" to itemId, "version_id" to versionId)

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

    private suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String?>, profile: Boolean = true, who: String? = null): T {
        val url = base.newBuilder().addPathSegments("api/v1/$path")
        if (profile) url.addQueryParameter("profile_id", who ?: profileId)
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
        const val BLOCKED = "about:blank"

        // Keine Weiterleitungen: Der Server leitet nie um; so kann auch niemand von https auf http oder zu einem fremden Rechner umlenken.
        val defaultClient: OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
            .followRedirects(false).followSslRedirects(false).build()

        /** Nimmt auch "192.168.1.110:8090" ohne http:// an. Ohne Verschlüsselung (http) nur im Heimnetz, sonst https. */
        fun serverUrl(text: String): HttpUrl? {
            val trimmed = text.trim().trimEnd('/')
            if (trimmed.isEmpty()) return null
            val url = (if ("://" in trimmed) trimmed else "${if (isLocalHost(hostOf(trimmed))) "http" else "https"}://$trimmed")
                .plus("/").toHttpUrlOrNull() ?: return null
            return url.takeIf { it.scheme == "https" || (it.scheme == "http" && isLocalHost(it.host)) }
        }

        private fun hostOf(text: String): String = text.substringBefore('/').let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }

        /** Warum eine Adresse nicht geht (oder null). */
        fun addressError(text: String): String? {
            val t = text.trim().trimEnd('/')
            if (t.isEmpty() || serverUrl(t) != null) return if (t.isEmpty()) "Das ist keine gültige Adresse" else null
            return if (t.startsWith("http://", ignoreCase = true)) "Ohne Verschlüsselung (http) nur im Heimnetz. Bitte https:// verwenden."
            else "Das ist keine gültige Adresse"
        }

        /** Heimnetz: Rechnername ohne Punkt, .local/.lan/.home.arpa, Loopback, private und Link-Local-Adressen. */
        fun isLocalHost(host: String): Boolean {
            val h = host.trim('[', ']').lowercase()
            if (h.isEmpty()) return false
            val v4 = h.split('.').takeIf { it.size == 4 }?.map { it.toIntOrNull() }
            if (v4 != null && v4.all { it != null && it in 0..255 }) {
                val (a, b) = v4[0]!! to v4[1]!!
                return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
            }
            if (':' in h) return h == "::1" || h.startsWith("fe80:") || h.startsWith("fc") || h.startsWith("fd")
            return '.' !in h || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home.arpa") || h.endsWith(".internal")
        }

        private fun detail(text: String): String? =
            runCatching { json.parseToJsonElement(text).jsonObject["detail"]?.jsonPrimitive?.content }.getOrNull()
    }
}
