package com.example.places

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLDecoder
import java.util.concurrent.TimeUnit

data class ResolvedSharedPlace(
    val name: String,
    val latitude: Double?,
    val longitude: Double?,
    val searchQueryFallback: String,
)

/**
 * Best-effort parser for Google Maps shared place links (Section 4.5).
 * Extracts place name and coordinates directly or by following a short link once.
 * Nothing is stored from the link except the place name and coordinates.
 */
object GoogleMapsLinkParser {

    private val urlRegex = Regex("""https?://\S+""")
    private val atCoordsRegex = Regex("""@(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val dataCoordsRegex = Regex("""!3d(-?\d+(?:\.\d+)?)!4d(-?\d+(?:\.\d+)?)""")
    private val queryCoordsRegex = Regex("""[?&](?:q|ll|center|query)=(-?\d+(?:\.\d+)?)(?:,|%2C)(-?\d+(?:\.\d+)?)""")
    private val geoCoordsRegex = Regex("""geo:(-?\d+(?:\.\d+)?),(-?\d+(?:\.\d+)?)""")
    private val placePathNameRegex = Regex("""/maps/place/([^/?@]+)""")
    private val queryTextRegex = Regex("""[?&](?:q|query)=([^&]+)""")

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build()
    }

    fun looksLikeGoogleMapsShare(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("maps.app.goo.gl") ||
            lower.contains("goo.gl/maps") ||
            lower.contains("google.com/maps") ||
            lower.contains("maps.google.com") ||
            lower.contains("geo:")
    }

    fun parseDirect(sharedText: String): ResolvedSharedPlace? {
        if (!looksLikeGoogleMapsShare(sharedText)) return null
        val url = extractUrl(sharedText)
        val textName = extractNameFromShareText(sharedText, url)
        val coords = (url?.let { extractCoordinatesFromUrl(it) }) ?: extractCoordinatesFromUrl(sharedText)
        val urlPlaceName = url?.let { extractPlaceNameFromUrl(it) }.orEmpty()
        val bestName = textName.ifBlank { urlPlaceName }
        return ResolvedSharedPlace(
            name = bestName,
            latitude = coords?.first,
            longitude = coords?.second,
            searchQueryFallback = bestName,
        )
    }

    suspend fun resolveSharedText(sharedText: String): ResolvedSharedPlace? {
        val direct = parseDirect(sharedText) ?: return null
        if (direct.latitude != null && direct.longitude != null) return direct

        val url = extractUrl(sharedText) ?: return direct
        val isShortLink = url.contains("goo.gl", ignoreCase = true) ||
            url.contains("maps.app.goo.gl", ignoreCase = true)
        if (!isShortLink) return direct

        val resolvedUrl = followRedirectOnce(url) ?: return direct
        val coords = extractCoordinatesFromUrl(resolvedUrl)
        val urlName = extractPlaceNameFromUrl(resolvedUrl)
        val finalName = direct.name.ifBlank { urlName }
        return ResolvedSharedPlace(
            name = finalName,
            latitude = coords?.first,
            longitude = coords?.second,
            searchQueryFallback = finalName,
        )
    }

    fun extractCoordinatesFromUrl(input: String): Pair<Double, Double>? {
        val patterns = listOf(dataCoordsRegex, atCoordsRegex, queryCoordsRegex, geoCoordsRegex)
        for (regex in patterns) {
            val match = regex.find(input) ?: continue
            val lat = match.groupValues[1].toDoubleOrNull() ?: continue
            val lng = match.groupValues[2].toDoubleOrNull() ?: continue
            if (lat in -90.0..90.0 && lng in -180.0..180.0) {
                return lat to lng
            }
        }
        return null
    }

    private fun extractUrl(text: String): String? = urlRegex.find(text)?.value

    private fun extractNameFromShareText(text: String, url: String?): String {
        val withoutUrl = if (url != null) text.replace(url, "") else text
        val lines = withoutUrl.lines()
            .map { it.trim().trimEnd('-', ':', ',') }
            .filter { it.isNotBlank() && !it.equals("Shared route", ignoreCase = true) }
        return lines.firstOrNull().orEmpty()
    }

    private fun extractPlaceNameFromUrl(url: String): String {
        placePathNameRegex.find(url)?.groupValues?.getOrNull(1)?.let { encoded ->
            val decoded = runCatching { URLDecoder.decode(encoded.replace("+", " "), "UTF-8") }.getOrDefault(encoded)
            if (decoded.isNotBlank() && !decoded.matches(Regex("""^-?\d+(\.\d+)?,\s*-?\d+(\.\d+)?$"""))) {
                return decoded.trim()
            }
        }
        queryTextRegex.find(url)?.groupValues?.getOrNull(1)?.let { encoded ->
            val decoded = runCatching { URLDecoder.decode(encoded.replace("+", " "), "UTF-8") }.getOrDefault(encoded)
            if (decoded.isNotBlank() && !decoded.matches(Regex("""^-?\d+(\.\d+)?,\s*-?\d+(\.\d+)?$"""))) {
                return decoded.trim()
            }
        }
        return ""
    }

    private suspend fun followRedirectOnce(shortUrl: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url(shortUrl)
                .header("User-Agent", "DatewiseAndroid/1.0")
                .get()
                .build()
            httpClient.newCall(request).execute().use { response ->
                response.request.url.toString()
            }
        }.getOrNull()
    }
}
