package com.haesslicherbob.exflix.data

import com.haesslicherbob.exflix.Screen
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Vertrag: API.md im Backend. Texte kommen fertig vom Server und werden unverändert angezeigt.

/** Wartungshinweis des Administrators; [inS] Sekunden bis zur Wartung (0 = läuft schon). */
@Serializable data class Notice(val text: String, @SerialName("in_s") val inS: Long = 0)
@Serializable data class Status(val name: String = "Exflix", val version: String, val ready: Boolean, val trailers: String = "off", val notice: Notice? = null)
@Serializable data class Trailer(
    val key: String, val name: String, @SerialName("watch_url") val watchUrl: String, @SerialName("stream_url") val streamUrl: String? = null)

@Serializable data class Profile(
    val id: String, val name: String, val initial: String, val color: String, val avatar: String? = null, val pin: Boolean = false)

@Serializable data class PinRequest(val pin: String)
@Serializable data class PinResult(val ok: Boolean, @SerialName("wait_s") val waitS: Int = 0, val message: String? = null)

@Serializable data class Images(
    val card: String? = null, val poster: String? = null, val backdrop: String? = null, val logo: String? = null)

/** Was eine Karte und der große Titel brauchen. [Detail] hat dieselben Felder. */
interface Title {
    val id: String
    val title: String
    val subtitle: String?
    val overview: String?
    val meta: List<String>
    val images: Images
    val progressText: String?
}

@Serializable data class Card(
    override val id: String, val type: String, override val title: String, override val subtitle: String? = null,
    override val overview: String? = null, override val meta: List<String> = emptyList(),
    override val images: Images = Images(),
    @SerialName("position_ms") val positionMs: Long = 0, val progress: Float? = null,
    @SerialName("progress_text") override val progressText: String? = null,
    val played: Boolean = false, val favorite: Boolean = false, val watchlist: Boolean = false, val badge: String? = null,
    @SerialName("play_label") val playLabel: String = "Abspielen",
    @SerialName("series_id") val seriesId: String? = null,
    val genres: List<String> = emptyList(), @SerialName("runtime_ms") val runtimeMs: Long? = null, val year: Int? = null) : Title {
    /** Folgen öffnen ihre Serie mit dieser Folge vorgewählt, alles andere den Titel selbst. */
    fun screen(): Screen.Title = if (type == "episode" && seriesId != null) Screen.Title(seriesId, id) else Screen.Title(id)
}

@Serializable data class Row(val id: String, val title: String, val items: List<Card>)

/** Startseite; bei Themenseiten (Filme, Serien) sind auch die hinteren Felder gefüllt. */
@Serializable data class Home(
    val hero: Card? = null, val rows: List<Row>, @SerialName("all_label") val allLabel: String? = null,
    val genre: String? = null, val genres: List<String> = emptyList(), val message: String? = null)

/** Geschmack: was das System bisher gelernt hat (Server rechnet, die App zeigt). */
@Serializable data class TasteState(
    val known: Int = 0, val ready: Boolean = false, val left: Int = 0, val likes: List<String> = emptyList(), val dislikes: List<String> = emptyList(),
    val decades: List<String> = emptyList(), val text: String = "", @SerialName("to_rate") val toRate: List<Card> = emptyList())
@Serializable data class TasteCards(val items: List<Card> = emptyList(), val state: TasteState = TasteState(), val message: String? = null)
@Serializable data class TasteDuel(val a: Card? = null, val b: Card? = null, val state: TasteState = TasteState(), val message: String? = null)
@Serializable data class TasteAnswerRequest(@SerialName("profile_id") val profileId: String, val id: String, val answer: String, val source: String)
@Serializable data class TasteDuelRequest(@SerialName("profile_id") val profileId: String, val a: String, val b: String, val pick: String)
@Serializable data class TasteScoresRequest(@SerialName("profile_id") val profileId: String, val ids: List<String>)
@Serializable data class TasteScores(val ready: Boolean = false, val scores: Map<String, Double> = emptyMap())

@Serializable data class Wish(
    val id: Int, val kind: String, @SerialName("tmdb_id") val tmdbId: Int, val title: String, val year: Int? = null, val image: String? = null,
    val status: String, @SerialName("status_text") val statusText: String, val note: String = "", @SerialName("item_id") val itemId: String? = null)
@Serializable data class WishList(val items: List<Wish>, val message: String? = null)
@Serializable data class WishHit(
    val kind: String, @SerialName("tmdb_id") val tmdbId: Int, val title: String, val year: Int? = null, val image: String? = null, val overview: String? = null,
    @SerialName("item_id") val itemId: String? = null, val wished: Boolean = false, @SerialName("image_path") val imagePath: String? = null)
@Serializable data class WishSearch(val items: List<WishHit>, val message: String? = null)
@Serializable data class WishRequest(
    @SerialName("profile_id") val profileId: String, val kind: String, @SerialName("tmdb_id") val tmdbId: Int, val title: String, val year: Int? = null,
    @SerialName("image_path") val imagePath: String? = null)

@Serializable data class RecommendRequest(
    @SerialName("profile_id") val profileId: String, @SerialName("to_profile_id") val toProfileId: String, val note: String = "")
@Serializable data class RecommendResult(val ok: Boolean = true, val message: String = "")

/** Verbleibende Fernsehzeit eines Profils in Sekunden; null = keine Grenze (oder ältere Server ohne `/time`). */
@Serializable data class TimeLeft(@SerialName("rest_s") val restS: Long? = null, val text: String? = null)

@Serializable data class RowList(val rows: List<Row>, val message: String? = null)
@Serializable data class ItemList(val items: List<Card>, val message: String? = null)

@Serializable data class Option(val id: String, val label: String)
@Serializable data class Sort(val id: String, val label: String, @SerialName("default_order") val defaultOrder: String)
@Serializable data class Filter(
    val id: String, val label: String, val multi: Boolean = false, val searchable: Boolean = false,
    val options: List<Option> = emptyList())
@Serializable data class LibraryOptions(
    val title: String, val sorts: List<Sort>, val filters: List<Filter>, val letters: List<String>)
@Serializable data class LibraryPage(
    val items: List<Card>, val total: Int, @SerialName("total_text") val totalText: String,
    @SerialName("next_start") val nextStart: Int? = null, val message: String? = null)

@Serializable data class FlagRequest(@SerialName("profile_id") val profileId: String, val on: Boolean)
@Serializable data class Flags(
    val favorite: Boolean, @SerialName("favorite_label") val favoriteLabel: String,
    val played: Boolean, @SerialName("played_label") val playedLabel: String,
    val watchlist: Boolean = false, @SerialName("watchlist_label") val watchlistLabel: String = "")

@Serializable class Empty
@Serializable data class Ok(val ok: Boolean = true)
@Serializable data class Download(
    val id: Int, @SerialName("item_id") val itemId: String? = null, val title: String, val status: String,
    val progress: Float? = null, val text: String,
    val provider: String? = null, @SerialName("provider_state") val providerState: String? = null,
    @SerialName("provider_text") val providerText: String? = null)
@Serializable data class DownloadProvider(
    val id: Int, val name: String, val version: String = "", val reachable: Boolean = true,
    val count: Int = 0, @SerialName("first_choice") val firstChoice: Boolean = false)
@Serializable data class DownloadProviders(val total: Int = 0, val providers: List<DownloadProvider> = emptyList())
@Serializable data class DownloadStart(val provider: Int? = null)
@Serializable data class DownloadList(val ready: Boolean = true, val items: List<Download> = emptyList())
@Serializable data class DownloadStarted(val count: Int = 0)

@Serializable data class Person(val id: String, val name: String, val role: String? = null, val image: String? = null)
@Serializable data class PersonDetail(
    val id: String, val name: String, val image: String? = null, val biography: String? = null,
    val facts: List<String> = emptyList(), val items: List<Card> = emptyList(), val message: String? = null)
@Serializable data class Season(val id: String, val title: String, val played: Boolean = false, val number: Int? = null)
@Serializable data class Detail(
    override val id: String, override val title: String, override val subtitle: String? = null,
    override val overview: String? = null, override val meta: List<String> = emptyList(),
    val genres: List<String> = emptyList(), override val images: Images = Images(),
    @SerialName("position_ms") val positionMs: Long = 0, val progress: Float? = null,
    @SerialName("progress_text") override val progressText: String? = null,
    val favorite: Boolean = false, val played: Boolean = false,
    @SerialName("play_label") val playLabel: String = "Abspielen",
    val facts: List<String> = emptyList(), val cast: List<Person> = emptyList(), val seasons: List<Season> = emptyList(),
    @SerialName("selected_season_id") val selectedSeasonId: String? = null,
    @SerialName("play_item_id") val playItemId: String? = null, @SerialName("play_hint") val playHint: String? = null,
    @SerialName("favorite_label") val favoriteLabel: String = "", @SerialName("played_label") val playedLabel: String = "",
    @SerialName("watchlist_label") val watchlistLabel: String = "", val watchlist: Boolean = false,
    @SerialName("continue_label") val continueLabel: String = "",
    @SerialName("recommendation_label") val recommendationLabel: String = "",
    val versions: List<Version> = emptyList(), val type: String = "") : Title
@Serializable data class Episodes(val items: List<Card>, @SerialName("focus_index") val focusIndex: Int = 0)

/** Was bei TMDB steht, aber nicht in der Bibliothek liegt (nur Anzeige und Wunsch). Wunschnummern sind negativ. */
@Serializable data class MissingWish(val id: Int, val status: String, @SerialName("status_text") val statusText: String)
@Serializable data class MissingEpisode(
    val season: Int, val episode: Int, val title: String, val subtitle: String? = null, val overview: String? = null,
    val upcoming: Boolean = false, val wish: MissingWish? = null)
@Serializable data class MissingSeason(
    val season: Int, val title: String, val count: Int = 0, val subtitle: String? = null,
    val upcoming: Boolean = false, val extras: Boolean = false, val wish: MissingWish? = null)
@Serializable data class Missing(val seasons: List<MissingSeason> = emptyList(), val episodes: List<MissingEpisode> = emptyList())
/** Fehlende Teile der Filmreihe eines Films (TMDB-Sammlung); Wunsch wie bei fehlenden Folgen. */
@Serializable data class CollectionPart(
    @SerialName("tmdb_id") val tmdbId: Int, val title: String, val year: Int? = null, val subtitle: String = "",
    @SerialName("image_path") val imagePath: String? = null, val upcoming: Boolean = false, val wish: MissingWish? = null)
@Serializable data class Collection(val name: String = "", val available: Int = 0, val parts: List<CollectionPart> = emptyList())
@Serializable data class MissingWishRequest(@SerialName("profile_id") val profileId: String, val season: Int, val episode: Int? = null)

@Serializable data class ClientCaps(
    val containers: List<String>, @SerialName("video_codecs") val videoCodecs: List<String>,
    @SerialName("audio_codecs") val audioCodecs: List<String>, @SerialName("max_bitrate") val maxBitrate: Int,
    // ExoPlayer lehnt MP4-Stücke mit negativer Zeitmarke ab; sie entstehen am Filmanfang von Umwandlungen.
    @SerialName("hls_container") val hlsContainer: String = "ts",
    // Spuren liest der Player selbst aus der Datei: Dann startet auch ein noch nie geprüfter Titel sofort.
    @SerialName("reads_tracks") val readsTracks: Boolean = true)
@Serializable data class PlaybackRequest(
    @SerialName("item_id") val itemId: String, @SerialName("profile_id") val profileId: String,
    @SerialName("start_ms") val startMs: Long? = null, @SerialName("version_id") val versionId: String? = null,
    @SerialName("audio_index") val audioIndex: Int? = null, @SerialName("subtitle_index") val subtitleIndex: Int? = null,
    val client: ClientCaps)
@Serializable data class Track(val index: Int, val label: String, val selected: Boolean = false, val url: String? = null,
    /** Platz in der Datei, wenn der Player die Spur selbst gelesen hat. */ @kotlinx.serialization.Transient val own: Int? = null)
@Serializable data class Version(val id: String, val label: String, val selected: Boolean = false, val source: String = "",
    val details: List<String> = emptyList(), val available: Boolean = true, val note: String? = null)
@Serializable data class AppUpdate(
    @SerialName("version_code") val versionCode: Int, @SerialName("version_name") val versionName: String,
    val notes: String = "", val size: Long, val sha256: String, val url: String, val signature: String? = null)
@Serializable data class AuthStart(val name: String)
@Serializable data class AuthStarted(val code: String, val poll: String, @SerialName("expires_in") val expiresIn: Int, val interval: Int = 3)
@Serializable data class AuthPoll(val poll: String)
@Serializable data class AuthResult(val status: String, val token: String? = null)
@Serializable data class Intro(@SerialName("start_ms") val startMs: Long, @SerialName("end_ms") val endMs: Long)
@Serializable data class Outro(@SerialName("lead_ms") val leadMs: Long, @SerialName("auto_ms") val autoMs: Long = 0)
/** Vorschaubilder beim Spulen: Bild n gehört zu Position n * intervalMs. */
@Serializable data class Trickplay(@SerialName("interval_ms") val intervalMs: Long, val width: Int, val height: Int, val count: Int,
    @SerialName("url_template") val urlTemplate: String)
@Serializable data class Playback(
    @SerialName("item_id") val itemId: String, @SerialName("session_id") val sessionId: String,
    val title: String, val subtitle: String? = null, val mode: String, val url: String,
    @SerialName("start_ms") val startMs: Long, @SerialName("duration_ms") val durationMs: Long? = null, @SerialName("duration_estimated") val durationEstimated: Boolean = false,
    val versions: List<Version> = emptyList(), @SerialName("audio_tracks") val audioTracks: List<Track> = emptyList(),
    @SerialName("subtitle_tracks") val subtitleTracks: List<Track> = emptyList(), val next: Card? = null, val intro: Intro? = null, val outro: Outro? = null,
    val trickplay: Trickplay? = null,
    /** Film: nach dem Ende „Wie war der Film?“ fragen (Geschmack lernen). */
    val rate: Boolean = false,
    @SerialName("report_interval_ms") val reportIntervalMs: Long = 10_000,
    @SerialName("seek_step_ms") val seekStepMs: Long = 10_000,
    /** Fehlversuche in Folge, nach denen der Player einen Fehler zeigt (vorher fragt er selbst eine neue Sitzung an). */
    @SerialName("retry_max") val retryMax: Int = 3)
/** Warum es gerade langsam lädt oder stockt (vom Medienlotsen, fertig formuliert; leer = alles in Ordnung). */
@Serializable data class PlayHint(
    val code: String? = null, val severity: String = "info", val text: String? = null,
    @SerialName("rate_mbs") val rateMbs: Double? = null, @SerialName("loaded_percent") val loadedPercent: Int? = null,
    /** Geladene Teile des Puffers im Medienlotsen als [von, bis], Anteil 0..1 der Datei (Position ≈ Zeit). */
    val buffered: List<List<Double>> = emptyList())
@Serializable data class ProgressResult(
    val saved: Boolean = false, val played: Boolean = false,
    @SerialName("time_left_s") val timeLeftS: Int? = null, @SerialName("time_message") val timeMessage: String? = null,
    val notice: Notice? = null)
@Serializable data class ProgressRequest(
    @SerialName("item_id") val itemId: String, @SerialName("profile_id") val profileId: String,
    @SerialName("session_id") val sessionId: String, val event: String,
    @SerialName("position_ms") val positionMs: Long?, @SerialName("duration_ms") val durationMs: Long?,
    /** Nur bei `stop`: „Nächste Folge“ wurde gewählt (nicht die Automatik); der Medienlotse lernt daraus den Abspann. */
    @SerialName("next_pressed") val nextPressed: Boolean = false)

/** Eine Sendung; Zeiten in Unix-Sekunden. */
@Serializable data class LiveShow(val title: String, val start: Double, val stop: Double, val description: String? = null, @SerialName("has_image") val hasImage: Boolean = false, val catchup: Boolean = false)
/** Bild eines Senders oder einer Sendung; [age]: Alter in Sekunden (bei Standbildern). */
class LiveImage(val bytes: ByteArray, val age: Int)
@Serializable data class LiveChannel(
    val id: String, val number: Int? = null, val name: String, val logo: String? = null, val group: String? = null, val categories: List<String> = emptyList(),
    val now: LiveShow? = null, val next: LiveShow? = null, @SerialName("archive_days") val archiveDays: Int = 0, val favorite: Boolean = false)
/** [time]: Uhr des Servers in Unix-Sekunden; die Box-Uhr geht oft falsch. */
@Serializable data class LiveSlots(val used: Int = 0, val total: Int = 0, val background: Int = 0, val free: Int = 0, val text: String = "")
@Serializable data class LiveList(val categories: List<String> = emptyList(), val channels: List<LiveChannel> = emptyList(), val time: Double? = null, val slots: LiveSlots? = null)
@Serializable data class LiveStream(val id: String, val label: String, val disturbed: Boolean = false)
/** Zustand des laufenden Senders: [state] start, laeuft, wechselt oder wartet; [reason] z. B. „8 s kein Signal“. */
@Serializable data class LiveStatus(val state: String? = null, val reason: String? = null, val switches: Int = 0, val source: String? = null, val alternatives: List<String> = emptyList())
@Serializable data class LiveStreams(val current: String? = null, val streams: List<LiveStream> = emptyList(), val status: LiveStatus? = null)
@Serializable data class LiveFavoritePick(@SerialName("profile_id") val profileId: String, val favorite: Boolean)
@Serializable data class LiveStreamPick(@SerialName("profile_id") val profileId: String, val stream: String)
@Serializable data class LiveEpg(val time: Double? = null, val programmes: List<LiveShow> = emptyList())

/** Zeilen der Startseite dieses Profils (auch ausgeblendete) und gespeicherte Filter als eigene Zeilen. */
@Serializable data class HomeLayoutRow(val id: String, val title: String, val hidden: Boolean = false, val custom: Boolean = false, val kind: String? = null)
@Serializable data class HomeLayout(val rows: List<HomeLayoutRow> = emptyList())
@Serializable data class HomeLayoutRequest(@SerialName("profile_id") val profileId: String, val hidden: List<String>)
@Serializable data class SavedFilterRequest(@SerialName("profile_id") val profileId: String, val name: String, val kind: String, val filters: List<String>, val sort: String)
