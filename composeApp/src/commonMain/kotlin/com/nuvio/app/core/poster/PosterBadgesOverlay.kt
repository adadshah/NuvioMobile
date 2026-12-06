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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import nuvio.composeapp.generated.resources.badge_quattrocento_regular
import org.jetbrains.compose.resources.Font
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
 */
@Composable
fun BoxScope.PosterBadgesOverlay(badgesUrl: String?, cardWidth: Dp) {
    if (badgesUrl.isNullOrBlank()) return
    var badges by remember(badgesUrl) { mutableStateOf(PosterBadgesStore.peek(badgesUrl)) }
    LaunchedEffect(badgesUrl) {
        if (badges == null) badges = PosterBadgesStore.load(badgesUrl)
    }
    val data = badges ?: return
    if (data.isEmpty) return

    val statusFont = FontFamily(Font(Res.font.badge_oswald_medium, FontWeight.Medium))
    val captionFont = FontFamily(Font(Res.font.badge_quattrocento_regular, FontWeight.Normal))
    val density = LocalDensity.current
    val statusSize = with(density) { (cardWidth * (34f / 500f) + 1.5.dp).toSp() }
    val captionSize = with(density) { (cardWidth * (32f / 500f) + 1.dp).toSp() }
    val direction = if (data.rtl) TextDirection.Rtl else TextDirection.Ltr

    data.status?.let { status ->
        Box(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth(0.75f)
                .background(
                    Color(0x690A0A0C),
                    RoundedCornerShape(bottomStart = cardWidth * (8f / 500f), bottomEnd = cardWidth * (8f / 500f)),
                )
                .padding(horizontal = cardWidth * (12f / 500f), vertical = cardWidth * (16f / 500f)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = if (data.rtl) status else status.uppercase(),
                style = TextStyle(
                    color = Color(0xFFF5F5F0),
                    fontSize = statusSize,
                    fontFamily = if (data.rtl) null else statusFont,
                    fontWeight = if (data.rtl) FontWeight.Bold else FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    textDirection = direction,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    val caption = data.caption
    if (caption.isNotEmpty()) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f))))
                .padding(
                    start = cardWidth * (18f / 500f),
                    end = cardWidth * (18f / 500f),
                    top = cardWidth * (40f / 500f),
                    bottom = cardWidth * (18f / 500f),
                ),
        ) {
            Text(
                text = caption,
                modifier = Modifier.fillMaxWidth(),
                style = TextStyle(
                    color = Color.White,
                    fontSize = captionSize,
                    fontFamily = if (data.rtl) null else captionFont,
                    fontWeight = if (data.rtl) FontWeight.Bold else FontWeight.Normal,
                    textDirection = direction,
                ),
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
        )
    }
}
