package com.example.places

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class PlaceSearchResult(
    val name: String,
    val area: String,
    val latitude: Double,
    val longitude: Double,
)

/**
 * Free OpenStreetMap Nominatim search & reverse-lookup service (Section 4.4).
 * Sends only the words typed by the user, identifies the app cleanly,
 * and biases results to the current map view and Nigeria.
 */
object NominatimSearchService {

    private const val USER_AGENT = "DatewiseAndroid/1.0 (Wrapper Web Studio)"

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .build()
    }

    suspend fun searchPlaces(
        query: String,
        biasCenterLat: Double? = null,
        biasCenterLng: Double? = null,
    ): List<PlaceSearchResult> = withContext(Dispatchers.IO) {
        val cleaned = query.trim()
        if (cleaned.length < 2) return@withContext emptyList()

        // First try biased to viewbox + Nigeria
        val nigeriaResults = executeSearch(
            query = cleaned,
            biasCenterLat = biasCenterLat,
            biasCenterLng = biasCenterLng,
            countryCode = "ng",
        )
        if (nigeriaResults.isNotEmpty()) return@withContext nigeriaResults

        // Fallback to global search if user searched outside Nigeria
        executeSearch(
            query = cleaned,
            biasCenterLat = biasCenterLat,
            biasCenterLng = biasCenterLng,
            countryCode = null,
        )
    }

    suspend fun reverseLookupName(latitude: Double, longitude: Double): String? = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&lat=$latitude&lon=$longitude&zoom=17&addressdetails=1"
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use null
                val obj = JSONObject(body)
                val directName = obj.optString("name").trim()
                if (directName.isNotBlank()) return@use directName
                val address = obj.optJSONObject("address")
                val road = address?.optString("road").orEmpty().trim()
                val suburb = address?.optString("suburb").orEmpty().trim()
                    .ifBlank { address?.optString("neighbourhood").orEmpty().trim() }
                    .ifBlank { address?.optString("city").orEmpty().trim() }
                listOf(road, suburb).filter { it.isNotBlank() }.joinToString(", ")
                    .ifBlank { obj.optString("display_name").split(",").firstOrNull()?.trim() }
            }
        }.getOrNull()
    }

    private fun executeSearch(
        query: String,
        biasCenterLat: Double?,
        biasCenterLng: Double?,
        countryCode: String?,
    ): List<PlaceSearchResult> {
        return runCatching {
            val encoded = URLEncoder.encode(query, "UTF-8")
            val urlBuilder = StringBuilder(
                "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1&limit=6&q=$encoded",
            )
            if (!countryCode.isNullOrBlank()) {
                urlBuilder.append("&countrycodes=").append(countryCode)
            }
            if (biasCenterLat != null && biasCenterLng != null) {
                val left = (biasCenterLng - 0.35).coerceIn(-180.0, 180.0)
                val right = (biasCenterLng + 0.35).coerceIn(-180.0, 180.0)
                val top = (biasCenterLat + 0.35).coerceIn(-90.0, 90.0)
                val bottom = (biasCenterLat - 0.35).coerceIn(-90.0, 90.0)
                urlBuilder.append("&viewbox=$left,$top,$right,$bottom")
            }

            val request = Request.Builder()
                .url(urlBuilder.toString())
                .header("User-Agent", USER_AGENT)
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return@use emptyList()
                val arr = JSONArray(body)
                buildList {
                    for (i in 0 until arr.length()) {
                        val item = arr.optJSONObject(i) ?: continue
                        val lat = item.optString("lat").toDoubleOrNull() ?: continue
                        val lon = item.optString("lon").toDoubleOrNull() ?: continue
                        val display = item.optString("display_name").trim()
                        val parts = display.split(",").map { it.trim() }.filter { it.isNotBlank() }
                        val title = item.optString("name").trim()
                            .ifBlank { parts.firstOrNull().orEmpty() }
                            .ifBlank { query }
                        val area = parts.drop(1).take(2).joinToString(", ")
                        add(PlaceSearchResult(name = title, area = area, latitude = lat, longitude = lon))
                    }
                }
            }
        }.getOrDefault(emptyList())
    }
}
