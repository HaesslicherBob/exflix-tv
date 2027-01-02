package com.haesslicherbob.exflix.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ClickableSurfaceBorder
import androidx.tv.material3.ClickableSurfaceColors
import androidx.tv.material3.ClickableSurfaceScale
import androidx.tv.material3.ClickableSurfaceShape
import androidx.tv.material3.LocalContentColor
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.ui.input.pointer.pointerInput
import coil3.compose.AsyncImage
import com.haesslicherbob.exflix.Entry
import com.haesslicherbob.exflix.LocalApp
import com.haesslicherbob.exflix.LocalEntry
import com.haesslicherbob.exflix.R
import com.haesslicherbob.exflix.data.Card
import com.haesslicherbob.exflix.data.ApiError
import com.haesslicherbob.exflix.data.Title
import kotlinx.coroutines.delay

// Maße aus SCREENS.md: 1 Einheit = 1/96 der Breite = 10 dp.
val Number.u: Dp get() = (toFloat() * 10).dp

/** Wählbares Aussehen (gilt je Gerät). „Klassisch“ ist das bisherige Design, „Abendlicht“ Nachtblau mit Bernstein, „Kompass“ fragt zuerst, was man schauen will (gedämpftes Braun, optional hell). */
enum class Look(val id: String, val label: String) { Klassisch("klassisch", "Klassisch"), Abendlicht("abendlicht", "Abendlicht"), Kompass("kompass", "Kompass") }

object Design {
    var look by mutableStateOf(Look.Klassisch)
    /** Helligkeit des Designs „Kompass“; die anderen Designs ignorieren sie. */
    var brightness by mutableStateOf(Brightness.Dark)
    /** Der Player ist immer dunkel: dort gilt auch im hellen Kompass die dunkle Schrift-/Flächenfarbe (sonst dunkel auf schwarz). */
    var inPlayer by mutableStateOf(false)
    var hour by mutableStateOf(java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY))
    fun parse(id: String?) = Look.entries.firstOrNull { it.id == id } ?: Look.Klassisch
    fun parseBrightness(id: String?) = Brightness.entries.firstOrNull { it.id == id } ?: Brightness.Dark
    val next: Look get() = Look.entries[(look.ordinal + 1) % Look.entries.size]
    val nextBrightness: Brightness get() = Brightness.entries[(brightness.ordinal + 1) % Brightness.entries.size]
    private val skins = mutableMapOf<Look, Skin>()
    /** Meldet die eigene Bedienung eines Designs an; ohne Anmeldung gilt der klassische Aufbau. */
    fun register(look: Look, skin: Skin) { skins[look] = skin }
    val skin: Skin get() = skins[look] ?: ClassicSkin
    init { register(Look.Abendlicht, EveningSkin) }
}
val evening: Boolean get() = Design.look == Look.Abendlicht
val compass: Boolean get() = Design.look == Look.Kompass
/** Abgerundete Formen (Abendlicht und Kompass). */
val soft: Boolean get() = Design.look != Look.Klassisch
private val compassLight: Boolean get() = compass && !Design.inPlayer && isLight(Design.brightness, Design.hour)

val Background: Color get() = when { compassLight -> Color(0xFFF3ECDF); compass -> Color(0xFF1C1611); evening -> Color(0xFF0A0C14); else -> Color(0xFF101012) }
val SurfaceColor: Color get() = when { compassLight -> Color(0xFFFAF6EE); compass -> Color(0xFF2A211A); evening -> Color(0xFF131726); else -> Color(0xFF1D1D21) }
val ButtonColor: Color get() = when { compassLight -> Color(0xFFFAF6EE); compass -> Color(0xD93A2E24); evening -> Color(0xD91C2236); else -> Color(0xD93C3C44) }
val TextColor: Color get() = when { compassLight -> Color(0xFF2A2118); compass -> Color(0xFFEFE4D0); evening -> Color(0xFFF3F1EC); else -> Color(0xFFF4F4F5) }
val Muted: Color get() = when { compassLight -> Color(0xFF6B5A42); compass -> Color(0xFFB3A38B); evening -> Color(0xFFA3A9BD); else -> Color(0xFFB3B3BA) }
val Accent: Color get() = when { compassLight -> Color(0xFFD9622B); compass -> Color(0xFFE0773C); evening -> Color(0xFFFFB454); else -> Color(0xFFE5383B) }
/** Schrift auf [Accent]-Flächen (Bernstein braucht dunkle Schrift). */
val OnAccent: Color get() = when { compassLight -> Color.White; compass -> Color(0xFF1C1611); evening -> Color(0xFF2A1500); else -> TextColor }
/** Flächen für Dialoge und Menüs. */
val Panel: Color get() = when { compassLight -> Color(0xFFFAF6EE); compass -> Color(0xFF241B14); evening -> Color(0xFF10131F); else -> Color(0xFF1D1D21) }
val Pill: RoundedCornerShape get() = RoundedCornerShape(if (soft) 40.dp else 5.dp)
val Corner: RoundedCornerShape get() = RoundedCornerShape(if (soft) 16.dp else 5.dp)
val SafeX = 4.8.u
/** Linker Rand auf Bildschirmen mit Seitenmenü. */
val MenuX: Dp get() = if (evening) SafeX else 8.4.u
val CardWidth = 13.6.u

/** Ohne eigene Vorgabe ist die Inhaltsfarbe reines Schwarz (Standard der TV-Bibliothek) – auf unseren dunklen Flächen unlesbar; dann gilt die Schriftfarbe des Designs. */
fun readable(c: Color): Color = if (c == Color.Unspecified || c == Color.Black) TextColor else c

@Composable
fun Label(text: String, modifier: Modifier = Modifier, size: Float = 1.4f, color: Color? = null, weight: FontWeight = FontWeight.Normal,
          lines: Int = 1, align: TextAlign = TextAlign.Start) {
    BasicText(text, modifier, TextStyle(color = color ?: readable(LocalContentColor.current), fontSize = (size * 10).sp, fontWeight = weight,
        lineHeight = (size * 13.5f).sp, textAlign = align), maxLines = lines, overflow = TextOverflow.Ellipsis)
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, size: Float = 1.6f, lines: Int = 1) =
    Label(text, modifier, size, TextColor, FontWeight.Bold, lines)

/** Schriftzug: „ex“ im Namen ist rot. */
@Composable
fun Brand(name: String, size: Float = 2f) {
    val at = name.indexOf("ex", ignoreCase = true)
    BasicText(buildAnnotatedString {
        append(name)
        if (at >= 0) addStyle(SpanStyle(color = Accent), at, at + 2)
    }, style = TextStyle(color = TextColor, fontSize = (size * 10).sp, fontWeight = FontWeight.ExtraBold), maxLines = 1)
}

@Composable
fun Symbol(@DrawableRes icon: Int, size: Dp = 1.7.u) =
    Image(painterResource(icon), null, Modifier.size(size), colorFilter = ColorFilter.tint(readable(LocalContentColor.current)))

// ---- Fokus -------------------------------------------------------------------

/** Merkt sich den Fokus unter [key] und holt ihn zurück, wenn der Bildschirm wieder erscheint. */
fun Modifier.remembered(key: String): Modifier = composed {
    val entry = LocalEntry.current
    val requester = remember { FocusRequester() }
    if (entry.restoreFocus && entry.focusKey == key) LaunchedEffect(Unit) {
        repeat(10) { // Das Element kann noch außerhalb der Zeichenfläche liegen.
            if (runCatching { requester.requestFocus() }.getOrDefault(false) != false) { entry.restoreFocus = false; return@LaunchedEffect }
            delay(50)
        }
    }
    focusRequester(requester).onFocusChanged { 
        // Solange das gemerkte Element noch fehlt, vergibt das System den Fokus irgendwohin: nicht merken.
        if (it.hasFocus && (!entry.restoreFocus || entry.focusKey == key)) { entry.focusKey = key; entry.restoreFocus = false }
    }
}

/** Erster Fokus, auch wenn das gemerkte Element nicht mehr da ist. */
@Composable
fun InitialFocus(key: String, ready: Boolean = true) {
    val entry = LocalEntry.current
    LaunchedEffect(ready, entry.restoreFocus) {
        if (!ready || !entry.restoreFocus) return@LaunchedEffect
        if (entry.focusKey == null) entry.focusKey = key
        delay(900)
        if (entry.restoreFocus) entry.focusKey = key
        delay(900)
        entry.restoreFocus = false
    }
}

/** Das fokussierte Element steht immer [before] hinter dem Anfang der Liste. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusAtStart(before: Dp, content: @Composable () -> Unit) {
    val px = with(LocalDensity.current) { before.toPx() }
    val spec = remember(px) {
        object : BringIntoViewSpec {
            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = offset - px
        }
    }
    CompositionLocalProvider(LocalBringIntoViewSpec provides spec, content)
}

/**
 * Wie die Fläche der TV-Bibliothek, reagiert aber auch auf Fingertipp (die TV-Fläche kennt nur Fernbedienung):
 * Tippen löst [onClick] aus, langes Drücken [onLongClick]. Die Fernbedienung bleibt unverändert.
 */
@Composable
fun Surface(onClick: () -> Unit, modifier: Modifier = Modifier, onLongClick: (() -> Unit)? = null, enabled: Boolean = true,
            shape: ClickableSurfaceShape = androidx.tv.material3.ClickableSurfaceDefaults.shape(),
            colors: ClickableSurfaceColors = androidx.tv.material3.ClickableSurfaceDefaults.colors(),
            scale: ClickableSurfaceScale = androidx.tv.material3.ClickableSurfaceDefaults.scale(),
            border: ClickableSurfaceBorder = androidx.tv.material3.ClickableSurfaceDefaults.border(),
            content: @Composable BoxScope.() -> Unit) {
    val view = androidx.compose.ui.platform.LocalView.current
    // Rückmeldung: Klickton + kurzes Eindrücken, damit man sieht und hört, dass OK angekommen ist.
    val fire = remember(view) { { view.playSoundEffect(android.view.SoundEffectConstants.CLICK) } }
    val click by rememberUpdatedState { fire(); onClick() }
    val long by rememberUpdatedState(onLongClick?.let { l -> { fire(); l() } })
    val source = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(source) {
        source.interactions.collect {
            when (it) {
                is androidx.compose.foundation.interaction.PressInteraction.Press -> pressed = true
                // OK-Tasten sind sehr kurz: die Eindrückung bleibt mindestens 130 ms sichtbar.
                is androidx.compose.foundation.interaction.PressInteraction.Release,
                is androidx.compose.foundation.interaction.PressInteraction.Cancel -> { kotlinx.coroutines.delay(130); pressed = false }
            }
        }
    }
    val press by androidx.compose.animation.core.animateFloatAsState(if (pressed) 1f else 0f, androidx.compose.animation.core.tween(70), label = "Druck")
    androidx.tv.material3.Surface({ click() }, modifier.graphicsLayer { scaleX = 1f - .06f * press; scaleY = 1f - .06f * press }
        .pointerInput(enabled) {
        if (enabled) detectTapGestures(onLongPress = { long?.invoke() }, onTap = { click() })
    }, onLongClick?.let { { long?.invoke() } }, enabled, shape = shape, colors = colors, scale = scale, border = border, interactionSource = source, content = content)
}

// ---- Bausteine ---------------------------------------------------------------

@Composable
fun TvButton(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, primary: Boolean = false, selected: Boolean = false,
             small: Boolean = false, iconOnly: Boolean = false, onClick: () -> Unit) {
    Surface(onClick, modifier.then(if (iconOnly) Modifier.semantics { contentDescription = text } else Modifier),
        shape = ClickableSurfaceDefaults.shape(if (iconOnly) CircleShape else Corner),
        colors = ClickableSurfaceDefaults.colors(if (primary) Accent else ButtonColor, if (primary) OnAccent else TextColor, Color.White, Color(0xFF111111), Color.White, Color(0xFF111111)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        border = if (selected) Border(BorderStroke(2.dp, Accent), shape = Corner).let { ClickableSurfaceDefaults.border(it, it, it) }
                 else ClickableSurfaceDefaults.border()) {
        if (iconOnly) Box(Modifier.size(if (small) 3.2.u else 4.4.u), Alignment.Center) { icon?.let { Symbol(it, 2.2.u) } }
        else Row(Modifier.height(if (small) 3.u else 3.4.u).padding(horizontal = if (small) 1.3.u else 1.7.u),
            Arrangement.spacedBy(.7.u), Alignment.CenterVertically) {
            icon?.let { Symbol(it) }
            Label(text, weight = FontWeight.SemiBold)
        }
    }
}

/** Zeile eines Menüs: Haken, Text, gewählter Wert. */
@Composable
fun MenuItem(text: String, modifier: Modifier = Modifier, checked: Boolean? = null, value: String? = null, onClick: () -> Unit) {
    Surface(onClick, modifier.fillMaxWidth(), shape = ClickableSurfaceDefaults.shape(Corner),
        colors = ClickableSurfaceDefaults.colors(Color.Transparent, TextColor, Color.White, Color(0xFF111111), Color.White, Color(0xFF111111)),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f)) {
        Row(Modifier.fillMaxWidth().padding(1.2.u, .8.u), Arrangement.spacedBy(1.1.u), Alignment.CenterVertically) {
            if (checked != null) Box(Modifier.size(1.7.u).clip(RoundedCornerShape(3.dp)).background(if (checked) Accent else Color(0x66808088)))
            Label(text, Modifier.weight(1f), weight = FontWeight.SemiBold, lines = 2)
            if (value != null) Label(value, Modifier.weight(1f), align = TextAlign.End)
        }
    }
}

@Composable
fun Picture(path: String?, width: Int, fallback: String, modifier: Modifier = Modifier) {
    var failed by remember(path) { mutableStateOf(path == null) }
    Box(modifier.background(SurfaceColor), Alignment.Center) {
        if (failed) Label(fallback, Modifier.padding(.8.u), 1.2f, Muted, FontWeight.SemiBold, 4, TextAlign.Center)
        else AsyncImage(LocalApp.current.api.image(path, width), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onError = { failed = true })
    }
}

/** Karte mit Bild, Balken und Marke. `poster`: Hochformat mit Angaben statt Untertitel. `text`: Beschreibung (Folgen). */
@Composable
fun CardView(card: Card, modifier: Modifier = Modifier, width: Dp = CardWidth, poster: Boolean = false, text: Boolean = false,
             onFocus: (() -> Unit)? = null, expand: Boolean = false, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    // Abendlicht: die fokussierte Karte weitet sich und zeigt die Beschreibung (Vorschau in der Reihe).
    val shown by androidx.compose.animation.core.animateDpAsState(if (expand && focused) width * 2 + 1.1.u else width, label = "Vorschau")
    Column(Modifier.width(shown)) {
        Surface(onClick, modifier.fillMaxWidth().height(if (poster) width * 1.5f else width * .5625f)
            .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus?.invoke() }.semantics { contentDescription = card.title },
            onLongClick = onLongClick,
            shape = ClickableSurfaceDefaults.shape(Corner),
            colors = ClickableSurfaceDefaults.colors(SurfaceColor, TextColor, SurfaceColor, TextColor),
            scale = ClickableSurfaceDefaults.scale(focusedScale = if (expand) 1f else 1.06f),
            border = ClickableSurfaceDefaults.border(focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = Corner))) {
            Picture(if (poster) card.images.poster ?: card.images.card else card.images.card, if (poster) 260 else 400, card.title, Modifier.fillMaxSize())
            val badge = card.badge ?: "Gesehen".takeIf { card.played && card.progress == null }
            if (badge != null) Label(badge, Modifier.align(Alignment.TopEnd).padding(.6.u).clip(if (soft) CircleShape else RoundedCornerShape(3.dp)).background(Color(0xBF000000)).padding(.6.u, .1.u), 1.2f, if (soft) Accent else null)
            if (expand && focused && card.overview != null) Label(card.overview, Modifier.align(Alignment.BottomStart).background(Color(0xB3000000)).padding(1.u, .6.u, 1.u, 1.4.u).fillMaxWidth(), 1.2f, lines = 2)
            if ((card.progress ?: 0f) > 0f) Progress(card.progress!!, Modifier.align(Alignment.BottomCenter).padding(.6.u))
        }
        Spacer(Modifier.height(.7.u))
        Label(card.title, size = 1.4f, color = if (focused) TextColor else Muted, weight = FontWeight.SemiBold)
        val below = if (text) card.overview else if (poster) card.meta.take(2).joinToString(" · ") else card.subtitle ?: card.progressText
        if (below != null) Label(below, size = if (poster) 1.1f else 1.25f, color = Muted, lines = if (text) 3 else 1)
    }
}

@Composable
fun Progress(share: Float, modifier: Modifier = Modifier, buffered: List<List<Double>> = emptyList()) {
    Box(modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x59FFFFFF))) {
        // Pufferstand: helle Streifen hinter dem Fortschritt.
        Canvas(Modifier.fillMaxSize()) {
            for (p in buffered) if (p.size >= 2 && p[1] > p[0])
                drawRect(Color(0x99FFFFFF), Offset((p[0].coerceIn(0.0, 1.0) * size.width).toFloat(), 0f), Size(((p[1].coerceIn(0.0, 1.0) - p[0].coerceIn(0.0, 1.0)) * size.width).toFloat(), size.height))
        }
        Box(Modifier.fillMaxHeight().fillMaxWidth(share.coerceIn(0f, 1f)).background(Accent))
    }
}

/** Überschrift und waagerechte Zeile. Das fokussierte Element rollt an den linken Rand. */
@Composable
fun CardRow(id: String, title: String?, left: Dp = MenuX, gap: Dp = 1.1.u, content: LazyListScope.() -> Unit) {
    val state = LocalEntry.current.keep("row:$id") { LazyListState() }
    Column(Modifier.fillMaxWidth()) {
        if (title != null) Heading(title, Modifier.padding(start = left, top = .4.u))
        FocusAtStart(left) {
            LazyRow(Modifier.fillMaxWidth().focusRestorer(), state, PaddingValues(left, .9.u, SafeX, .8.u),
                horizontalArrangement = Arrangement.spacedBy(gap), content = content)
        }
    }
}

@Composable
fun TitleRow(id: String, title: String, cards: List<Card>, left: Dp = MenuX, onFocus: ((Card) -> Unit)? = null, onLongClick: ((Card) -> Unit)? = null, onClick: (Card) -> Unit) =
    CardRow(id, title, left) {
        itemsIndexed(cards, { n, c -> "$n:${c.id}" }) { _, c ->
            CardView(c, Modifier.remembered("$id:${c.id}"), width = if (evening && id == "weiterschauen") 19.u else CardWidth, onFocus = onFocus?.let { { it(c) } }, expand = evening, onLongClick = if (evening) onLongClick?.let { { it(c) } } else null) { onClick(c) }
        }
    }

/** Logo (sonst Text), Angaben und Beschreibung. */
@Composable
fun TitleText(title: Title, modifier: Modifier = Modifier, logoHeight: Dp, logoWidth: Dp, size: Float, lines: Int, between: @Composable () -> Unit = {}) {
    var noLogo by remember(title.id) { mutableStateOf(title.images.logo == null) }
    Column(modifier) {
        if (noLogo) Heading(title.title, size = size, lines = if (lines > 2) 2 else 1)
        else AsyncImage(LocalApp.current.api.image(title.images.logo, 520), title.title, Modifier.height(logoHeight).width(logoWidth),
            alignment = Alignment.BottomStart, contentScale = ContentScale.Fit, onError = { noLogo = true })
        Spacer(Modifier.height(.6.u))
        Label((listOfNotNull(title.subtitle) + title.meta + listOfNotNull(title.progressText)).joinToString("    "), color = Muted, weight = FontWeight.SemiBold)
        between()
        Spacer(Modifier.height(.4.u))
        Label(title.overview ?: if (lines > 2) "Keine Beschreibung vorhanden." else "", color = TextColor, lines = lines)
    }
}

// ---- Laden -------------------------------------------------------------------

class Loaded<T : Any> {
    var value by mutableStateOf<T?>(null)
    var error by mutableStateOf<String?>(null)
    var attempt by mutableStateOf(0)
}

/** Lädt Daten und behält sie im Stapel. Beim Zurückkehren steht der alte Stand sofort da und wird im Hintergrund erneuert. */
@Composable
fun <T : Any> loaded(key: String, entry: Entry = LocalEntry.current, load: suspend () -> T): Loaded<T> {
    val state = entry.keep("data:$key") { Loaded<T>() }
    LaunchedEffect(key, state.attempt) {
        while (true) {
            try {
                state.value = load()
                state.error = null
            } catch (e: ApiError) {
                if (state.value == null) state.error = e.message
                if (e.status == 503) { delay(4_000); continue } // Server bereitet die Startseite vor
            }
            break
        }
    }
    return state
}

@Composable
fun <T : Any> Content(state: Loaded<T>, content: @Composable (T) -> Unit) {
    val value = state.value
    if (value != null) content(value)
    else Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
        Heading(state.error ?: "Wird geladen …", size = if (state.error != null) 2f else 1.6f)
        if (state.error != null) {
            val requester = remember { FocusRequester() }
            Spacer(Modifier.height(2.u))
            TvButton("Erneut versuchen", Modifier.focusRequester(requester), R.drawable.ic_restart) { state.error = null; state.attempt++ }
            LaunchedEffect(Unit) { requester.requestFocus() }
        }
    }
}

/** Merkt für die Dauer des Aufrufs, dass ein Vollbild-Player läuft (immer dunkel). */
@Composable
fun DarkWhilePlaying() {
    androidx.compose.runtime.DisposableEffect(Unit) { Design.inPlayer = true; onDispose { Design.inPlayer = false } }
}
