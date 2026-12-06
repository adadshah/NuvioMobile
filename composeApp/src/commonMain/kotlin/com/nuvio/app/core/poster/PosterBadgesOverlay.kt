package com.nuvio.app.core.poster

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nuvio.app.features.addons.httpGetText
import kotlinx.coroutines.CompletableDeferred
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.badge_oswald_medium
import nuvio.composeapp.generated.resources.badge_oswald_regular
import nuvio.composeapp.generated.resources.badge_quattrocento_regular
import org.jetbrains.compose.resources.Font
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonObject
import kotlin.math.roundToInt

/**
 * Moseyo poster badges drawn by the app over the untouched poster ("overlay mode"): a status
 * ribbon at the top ("New movie", "In cinema", ...) and a "genre · ★rating" caption at the
 * bottom. The filter addons used to swap each poster for a PNG the poster-badges worker rendered
 * per title - the slow part. Now the poster loads from TMDB as usual and only the small badges
 * JSON (`moseyoBadges` on the catalog item) comes from the worker, fetched once per title and
 * kept in memory. Official Nuvio ignores the field.
 *
 * Sizes follow the card width the way the 500px render did (status 34px, caption 32px), plus
 * 1dp for the status and 0.5dp for the caption; the ribbon background is half as opaque.
 * Dec 6: the status sits flush with the poster's top edge in Oswald Medium, all caps; the caption
 * uses Quattrocento; both 0.5dp bigger again. Arabic badges keep the system font (neither
 * typeface has Arabic letters).
 *
 * Sizes, outline weight, ribbon opacity, gaps and paddings come from the worker's
 * /badges/style.json (PosterBadgeStyleStore), with the same values built in as the fallback,
 * so they change without an app update and a down server changes nothing.
 */
@Composable
fun BoxScope.PosterBadgesOverlay(badgesUrl: String?, cardWidth: Dp) {
    if (badgesUrl.isNullOrBlank()) return
    var badges by remember(badgesUrl) { mutableStateOf(PosterBadgesStore.peek(badgesUrl)) }
    LaunchedEffect(badgesUrl) {
        if (badges == null) badges = PosterBadgesStore.load(badgesUrl)
        PosterBadgeStyleStore.ensureLoaded(badgesUrl)
    }
    val style by PosterBadgeStyleStore.style.collectAsState()
    val data = badges ?: return
    if (data.isEmpty) return

    val st = style.status
    val cp = style.caption
    val statusFont = FontFamily(Font(Res.font.badge_oswald_medium, FontWeight.Medium))
    val captionSerif = FontFamily(Font(Res.font.badge_quattrocento_regular, FontWeight.Normal))
    val captionSans = FontFamily(Font(Res.font.badge_oswald_regular, FontWeight.Normal))
    val captionFont: FontFamily? = when {
        cp.font.equals("quattrocento", ignoreCase = true) -> captionSerif
        cp.font.equals("system", ignoreCase = true) -> null
        else -> captionSans
    }
    val density = LocalDensity.current
    val statusSize = with(density) { (cardWidth * st.size + st.plus.dp).toSp() }
    val captionSize = with(density) { (cardWidth * cp.size + cp.plus.dp).toSp() }
    val direction = if (data.rtl) TextDirection.Rtl else TextDirection.Ltr

    data.status?.let { status ->
        val corner = cardWidth * st.radius
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = cardWidth * st.top)
                .fillMaxWidth(st.width.coerceIn(0.2f, 1f))
                .background(
                    ribbonBrush(badgeColor(st.bgColor, data.paletteBg, Color(0xFF0A0A0C)), st),
                    RoundedCornerShape(
                        topStart = if (st.top > 0f) corner else 0.dp,
                        topEnd = if (st.top > 0f) corner else 0.dp,
                        bottomStart = corner,
                        bottomEnd = corner,
                    ),
                )
                .padding(
                    start = cardWidth * st.padH,
                    end = cardWidth * st.padH,
                    top = cardWidth * (if (st.padTop >= 0f) st.padTop else st.padV),
                    bottom = cardWidth * (if (st.padBottom >= 0f) st.padBottom else st.padV),
                ),
            contentAlignment = Alignment.Center,
        ) {
            BadgeText(
                text = if (data.rtl || !st.uppercase) status else status.uppercase(),
                style = TextStyle(
                    color = badgeColor(st.color, data.paletteFg, Color(0xFFF5F5F0)),
                    fontSize = statusSize,
                    fontFamily = if (data.rtl) null else statusFont,
                    fontWeight = if (data.rtl) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    textDirection = direction,
                ),
                strokeDp = if (data.rtl) 0f else st.stroke,
                modifier = Modifier,
            )
        }
    }

    val caption = data.caption
    if (caption.isNotEmpty()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = cp.fade.coerceIn(0f, 1f)))))
                .padding(
                    start = cardWidth * cp.padSide,
                    end = cardWidth * cp.padSide,
                    top = cardWidth * cp.padTop,
                    bottom = cardWidth * cp.padBottom,
                ),
        ) {
            BadgeText(
                text = caption,
                style = TextStyle(
                    color = Color.White,
                    fontSize = captionSize,
                    fontFamily = if (data.rtl) null else captionFont,
                    fontWeight = when {
                        data.rtl -> FontWeight.Bold
                        cp.font.equals("system", ignoreCase = true) -> FontWeight.SemiBold
                        else -> FontWeight.Normal
                    },
                    textDirection = direction,
                ),
                strokeDp = when {
                    data.rtl -> 0f
                    cp.font.equals("quattrocento", ignoreCase = true) -> cp.stroke
                    else -> cp.sansStroke
                },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Ribbon fill: one flat opacity, or a fade from `background` at the top to `backgroundBottom`. */
private fun ribbonBrush(color: Color, st: PosterBadgeStyle.Status): Brush {
    val top = color.copy(alpha = st.background.coerceIn(0f, 1f))
    if (st.fill.equals("solid", ignoreCase = true)) return SolidColor(top)
    val bottom = color.copy(alpha = st.backgroundBottom.coerceIn(0f, 1f))
    val start = st.fadeStart.coerceIn(0f, 0.99f)
    return Brush.verticalGradient(0f to top, start to top, 1f to bottom)
}

/** "#RRGGBB" (or "#AARRGGBB") from the style; "auto" = the title's own palette colour if it has one. */
private fun badgeColor(spec: String, palette: String?, fallback: Color): Color {
    val chosen = if (spec.equals("auto", ignoreCase = true)) palette else spec
    return parseHexColor(chosen) ?: fallback
}

private fun parseHexColor(value: String?): Color? {
    val hex = value?.trim()?.removePrefix("#") ?: return null
    val argb = when (hex.length) {
        6 -> hex.toLongOrNull(16)?.let { it or 0xFF000000L }
        8 -> hex.toLongOrNull(16)
        else -> null
    } ?: return null
    return Color(argb.toInt())
}

/** Text with an optional thin outline drawn over it in the same colour - a hair more weight. */
@Composable
private fun BadgeText(text: String, style: TextStyle, strokeDp: Float, modifier: Modifier) {
    Box(modifier = modifier) {
        Text(text = text, modifier = modifier, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (strokeDp > 0f) {
            val px = with(LocalDensity.current) { strokeDp.dp.toPx() }
            Text(
                text = text,
                modifier = modifier,
                style = style.copy(drawStyle = Stroke(width = px, join = StrokeJoin.Round)),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

data class PosterBadges(
    val status: String?,
    val genre: String?,
    val rating: Double?,
    val rtl: Boolean,
    /** Colours from this title's poster ("palette" in the badges JSON), used when the style says "auto". */
    val paletteFg: String? = null,
    val paletteBg: String? = null,
) {
    val caption: String = listOfNotNull(
        genre?.takeIf { it.isNotBlank() },
        rating?.let { value ->
            val tenths = (value * 10).roundToInt()
            "★${tenths / 10}.${tenths % 10}"
        },
    ).joinToString(" · ")
    val isEmpty: Boolean get() = status.isNullOrBlank() && caption.isEmpty()
}

/** The badges JSON per title: fetched once, shared by every card showing it, kept in memory. */
object PosterBadgesStore {
    private const val MAX_ENTRIES = 1500
    private val mutex = Mutex()
    private val cache = LinkedHashMap<String, PosterBadges>()
    private val inFlight = HashMap<String, CompletableDeferred<PosterBadges?>>()
    private val json = Json { ignoreUnknownKeys = true }

    fun peek(url: String): PosterBadges? = cache[url]

    suspend fun load(url: String): PosterBadges? {
        cache[url]?.let { return it }
        var owner = false
        val deferred = mutex.withLock {
            inFlight[url] ?: CompletableDeferred<PosterBadges?>().also {
                inFlight[url] = it
                owner = true
            }
        }
        if (!owner) return deferred.await()
        val result = runCatching { parse(httpGetText(url)) }.getOrNull()
        mutex.withLock {
            inFlight.remove(url)
            if (result != null) {
                if (cache.size >= MAX_ENTRIES) cache.keys.firstOrNull()?.let { cache.remove(it) }
                cache[url] = result
            }
        }
        deferred.complete(result)
        return result
    }

    private fun parse(body: String): PosterBadges {
        val obj: JsonObject = json.parseToJsonElement(body).jsonObject
        fun text(key: String): String? =
            (obj[key] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() && it != "null" }
        return PosterBadges(
            status = text("status"),
            genre = text("genre"),
            rating = (obj["rating"] as? JsonPrimitive)?.doubleOrNull,
            rtl = (obj["rtl"] as? JsonPrimitive)?.booleanOrNull == true,
            paletteFg = ((obj["palette"] as? JsonObject)?.get("fg") as? JsonPrimitive)?.contentOrNull,
            paletteBg = ((obj["palette"] as? JsonObject)?.get("bg") as? JsonPrimitive)?.contentOrNull,
        )
    }
}

/** Badge look, as served by the worker's /badges/style.json. Defaults = the built-in look. */
data class PosterBadgeStyle(
    val status: Status = Status(),
    val caption: Caption = Caption(),
) {
    data class Status(
        val size: Float = 0.068f,
        val plus: Float = 1.5f,
        val stroke: Float = 0f,
        val color: String = "#F5F5F0",
        val bgColor: String = "#0A0A0C",
        val background: Float = 0.41f,
        val fill: String = "fade",
        val backgroundBottom: Float = 0f,
        val fadeStart: Float = 0f,
        val top: Float = 0f,
        val width: Float = 0.75f,
        val radius: Float = 0.016f,
        val padV: Float = 0.032f,
        /** Space above / below the word; -1 = use padV. */
        val padTop: Float = 0.026f,
        val padBottom: Float = 0.044f,
        val padH: Float = 0.024f,
        val uppercase: Boolean = true,
    )

    data class Caption(
        /** "oswald" (matches the status), "quattrocento" (serif) or "system". */
        val font: String = "oswald",
        val sansStroke: Float = 0f,
        val size: Float = 0.064f,
        val plus: Float = 1.25f,
        val stroke: Float = 0.3f,
        val fade: Float = 0.85f,
        val padTop: Float = 0.08f,
        val padSide: Float = 0.036f,
        val padBottom: Float = 0.036f,
    )
}

/** Fetches /badges/style.json once per launch (retrying after two minutes if it failed). */
object PosterBadgeStyleStore {
    private val _style = MutableStateFlow(PosterBadgeStyle())
    val style: StateFlow<PosterBadgeStyle> = _style
    private val mutex = Mutex()
    private var loaded = false
    private var lastTryMs = 0L
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun ensureLoaded(badgesUrl: String) {
        if (loaded) return
        val base = badgesUrl.substringBefore("/badges/", "")
        if (base.isEmpty()) return
        val go = mutex.withLock {
            val now = kotlin.time.Clock.System.now().toEpochMilliseconds()
            if (loaded || now - lastTryMs < 120_000L) false else { lastTryMs = now; true }
        }
        if (!go) return
        val parsed = runCatching { parse(httpGetText("$base/badges/style.json")) }.getOrNull() ?: return
        _style.value = parsed
        loaded = true
    }

    private fun parse(body: String): PosterBadgeStyle {
        val root = json.parseToJsonElement(body).jsonObject
        val s = root["status"] as? JsonObject
        val c = root["caption"] as? JsonObject
        fun JsonObject?.f(key: String, def: Float): Float =
            ((this?.get(key) as? JsonPrimitive)?.doubleOrNull)?.toFloat() ?: def
        val d = PosterBadgeStyle()
        return PosterBadgeStyle(
            status = PosterBadgeStyle.Status(
                size = s.f("size", d.status.size),
                plus = s.f("plus", d.status.plus),
                stroke = s.f("stroke", d.status.stroke),
                color = (s?.get("color") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: d.status.color,
                bgColor = (s?.get("bgColor") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: d.status.bgColor,
                background = s.f("background", d.status.background),
                fill = (s?.get("fill") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: d.status.fill,
                backgroundBottom = s.f("backgroundBottom", d.status.backgroundBottom),
                fadeStart = s.f("fadeStart", d.status.fadeStart),
                top = s.f("top", d.status.top),
                width = s.f("width", d.status.width),
                radius = s.f("radius", d.status.radius),
                padV = s.f("padV", d.status.padV),
                padTop = s.f("padTop", d.status.padTop),
                padBottom = s.f("padBottom", d.status.padBottom),
                padH = s.f("padH", d.status.padH),
                uppercase = (s?.get("uppercase") as? JsonPrimitive)?.booleanOrNull ?: d.status.uppercase,
            ),
            caption = PosterBadgeStyle.Caption(
                font = (c?.get("font") as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } ?: d.caption.font,
                sansStroke = c.f("sansStroke", d.caption.sansStroke),
                size = c.f("size", d.caption.size),
                plus = c.f("plus", d.caption.plus),
                stroke = c.f("stroke", d.caption.stroke),
                fade = c.f("fade", d.caption.fade),
                padTop = c.f("padTop", d.caption.padTop),
                padSide = c.f("padSide", d.caption.padSide),
                padBottom = c.f("padBottom", d.caption.padBottom),
            ),
        )
    }
}
