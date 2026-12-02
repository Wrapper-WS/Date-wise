package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.prefs.SecureKeyMasker
import com.example.data.prefs.SecureKeyStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneId
import java.util.concurrent.TimeUnit

/**
 * Single central setting for event flyer and message reading over the Gemini API.
 * Uses only the key provided in the GEMINI_API_KEY build variable (never Firebase or hardcoded keys).
 */
object DatewiseAiConfig {
    const val MODEL_NAME = "gemini-3.8-flash"
    const val TIMEZONE_ID = "Africa/Lagos"
    const val READ_TIMEOUT_MS = 20_000L
    const val MAX_IMAGE_LONG_SIDE_PX = 1600
    private const val PLACEHOLDER_KEY = "MY_GEMINI_API_KEY"

    fun generateContentUrl(modelName: String = MODEL_NAME): String =
        "https://generativelanguage.googleapis.com/v1beta/models/$modelName:generateContent"

    /**
     * Resolves the active key in strict priority order:
     * 1. Encrypted key saved on this phone
     * 2. Build variable GEMINI_API_KEY (if present and not placeholder)
     * 3. Empty string (none)
     */
    fun resolvedApiKey(savedPhoneKey: String = ""): String =
        SecureKeyMasker.resolveEffectiveKey(savedPhoneKey, BuildConfig.GEMINI_API_KEY)
}

data class ExtractedEventDraft(
    val localId: String = java.util.UUID.randomUUID().toString(),
    val title: String = "",
    val organizer: String = "",
    val startDate: String = "", // YYYY-MM-DD
    val startTime: String = "", // HH:MM
    val endDate: String = "", // YYYY-MM-DD
    val endTime: String = "", // HH:MM
    val allDay: Boolean = false,
    val venue: String = "",
    val address: String = "",
    val dressCode: String = "",
    val cost: String = "",
    val contact: String = "",
    val link: String = "",
    val notes: String = "",
    val summary: String = "",
    val confidence: String = "medium",
    val needsCheck: List<String> = emptyList(),
    val selected: Boolean = true,
    val flyerPath: String? = null,
    val sourceMessage: String? = null,
) {
    fun toJsonObject(): JSONObject = JSONObject().apply {
        put("title", title)
        put("organizer", organizer)
        put("start_date", startDate)
        put("start_time", startTime)
        put("end_date", endDate)
        put("end_time", endTime)
        put("all_day", allDay)
        put("venue", venue)
        put("address", address)
        put("dress_code", dressCode)
        put("cost", cost)
        put("contact", contact)
        put("link", link)
        put("notes", notes)
        put("summary", summary)
        put("confidence", confidence)
        put("needs_check", JSONArray(needsCheck))
        put("flyer_path", flyerPath ?: "")
        put("source_message", sourceMessage ?: "")
    }

    companion object {
        fun serializeList(list: List<ExtractedEventDraft>): String {
            val arr = JSONArray()
            list.forEach { arr.put(it.toJsonObject()) }
            return JSONObject().put("events", arr).toString()
        }

        fun deserializeList(
            payload: String,
            fallbackFlyerPath: String? = null,
            fallbackSourceMessage: String? = null,
        ): List<ExtractedEventDraft> {
            return when (val parsed = parseStructuredPayload(payload, fallbackFlyerPath, fallbackSourceMessage)) {
                is ExtractionResult.Success -> parsed.events
                else -> emptyList()
            }
        }

        /**
         * Parses structured Gemini JSON output into [ExtractionResult].
         * Distinguishes a valid empty `"events": []` list ([ExtractionResult.NothingFound])
         * from malformed or unusable payloads ([ExtractionResult.Error]).
         */
        fun parseStructuredPayload(
            payload: String,
            fallbackFlyerPath: String? = null,
            fallbackSourceMessage: String? = null,
        ): ExtractionResult {
            val trimmed = payload.trim()
            if (trimmed.isEmpty()) {
                return ExtractionResult.Error("Empty response")
            }
            return runCatching {
                val root = JSONObject(trimmed)
                if (!root.has("events") || root.isNull("events")) {
                    return@runCatching ExtractionResult.Error("Missing events list")
                }
                val arr = root.optJSONArray("events")
                    ?: return@runCatching ExtractionResult.Error("Invalid events list")
                if (arr.length() == 0) {
                    return@runCatching ExtractionResult.NothingFound
                }
                val parsedEvents = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val checksArr = obj.optJSONArray("needs_check")
                        val checks = buildList {
                            if (checksArr != null) {
                                for (j in 0 until checksArr.length()) {
                                    val entry = checksArr.optString(j).trim()
                                    if (entry.isNotEmpty()) add(entry)
                                }
                            }
                        }
                        val rawConfidence = obj.optString("confidence", "medium").trim().lowercase()
                        val safeConfidence = if (rawConfidence in setOf("high", "medium", "low")) {
                            rawConfidence
                        } else {
                            "medium"
                        }
                        val title = obj.optString("title").trim()
                        val startDate = obj.optString("start_date").trim()
                        val venue = obj.optString("venue").trim()
                        val notes = obj.optString("notes").trim()
                        // Skip completely empty event shells
                        if (title.isEmpty() && startDate.isEmpty() && venue.isEmpty() && notes.isEmpty()) {
                            continue
                        }
                        add(
                            ExtractedEventDraft(
                                title = title,
                                organizer = obj.optString("organizer").trim(),
                                startDate = startDate,
                                startTime = obj.optString("start_time").trim(),
                                endDate = obj.optString("end_date").trim(),
                                endTime = obj.optString("end_time").trim(),
                                allDay = obj.optBoolean("all_day", false),
                                venue = venue,
                                address = obj.optString("address").trim(),
                                dressCode = obj.optString("dress_code").trim(),
                                cost = obj.optString("cost").trim(),
                                contact = obj.optString("contact").trim(),
                                link = obj.optString("link").trim(),
                                notes = notes,
                                summary = obj.optString("summary").trim(),
                                confidence = safeConfidence,
                                needsCheck = checks,
                                flyerPath = obj.optString("flyer_path").trim().ifBlank { fallbackFlyerPath },
                                sourceMessage = obj.optString("source_message").trim().ifBlank { fallbackSourceMessage },
                            ),
                        )
                    }
                }
                if (parsedEvents.isEmpty()) {
                    ExtractionResult.NothingFound
                } else {
                    ExtractionResult.Success(events = parsedEvents)
                }
            }.getOrElse {
                ExtractionResult.Error("Unusable response")
            }
        }
    }
}

sealed interface ExtractionResult {
    data class Success(
        val events: List<ExtractedEventDraft>,
    ) : ExtractionResult

    data object NothingFound : ExtractionResult
    data object NotConfigured : ExtractionResult
    data class Error(val message: String) : ExtractionResult
}

sealed interface KeyCheckResult {
    data object Valid : KeyCheckResult
    data object Invalid : KeyCheckResult
    data object Offline : KeyCheckResult
}

interface FlyerReaderRepository {
    fun hasEffectiveKey(): Boolean
    suspend fun readFlyer(flyerPath: String): ExtractionResult
    suspend fun readMessage(messageText: String): ExtractionResult
    suspend fun testApiKey(apiKey: String): KeyCheckResult
}

/**
 * Direct HTTPS Gemini API reader sending the active key in the x-goog-api-key header.
 * Priority: saved key on this phone -> BuildConfig.GEMINI_API_KEY -> none.
 * Requests structured JSON output (temperature 0.1, strict responseSchema) with Africa/Lagos
 * timezone and Nigerian day-first date rules. No Firebase dependencies.
 */
class GeminiApiFlyerReaderRepository(
    private val imageStore: FlyerImageStore,
    private val keyStore: SecureKeyStore,
) : FlyerReaderRepository {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    override fun hasEffectiveKey(): Boolean =
        DatewiseAiConfig.resolvedApiKey(keyStore.getSavedKey()).isNotEmpty()

    override suspend fun readFlyer(flyerPath: String): ExtractionResult {
        val apiKey = DatewiseAiConfig.resolvedApiKey(keyStore.getSavedKey())
        if (apiKey.isEmpty()) return ExtractionResult.NotConfigured

        val jpegBytes = imageStore.prepareResizedJpeg(
            flyerPath = flyerPath,
            maxSidePx = DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX,
        ) ?: return ExtractionResult.Error("Could not load flyer image.")

        val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
        val parts = JSONArray().apply {
            put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", base64Image),
                ),
            )
            put(
                JSONObject().put(
                    "text",
                    "Read this event flyer carefully and return all events in it as structured data following every rule.",
                ),
            )
        }

        return executeGeminiRequest(
            apiKey = apiKey,
            userParts = parts,
            flyerPath = flyerPath,
            sourceMessage = null,
        )
    }

    override suspend fun readMessage(messageText: String): ExtractionResult {
        val cleaned = messageText.trim()
        if (cleaned.isEmpty()) return ExtractionResult.NothingFound

        val apiKey = DatewiseAiConfig.resolvedApiKey(keyStore.getSavedKey())
        if (apiKey.isEmpty()) return ExtractionResult.NotConfigured

        val parts = JSONArray().apply {
            put(
                JSONObject().put(
                    "text",
                    "Read the pasted message below and return every real event as structured data, ignoring greetings, jokes, and unrelated chatter:\n\n$cleaned",
                ),
            )
        }

        return executeGeminiRequest(
            apiKey = apiKey,
            userParts = parts,
            flyerPath = null,
            sourceMessage = cleaned,
        )
    }

    override suspend fun testApiKey(apiKey: String): KeyCheckResult {
        val cleaned = apiKey.trim()
        if (cleaned.isEmpty()) return KeyCheckResult.Invalid

        return withContext(Dispatchers.IO) {
            try {
                withTimeout(15_000L) {
                    val bodyJson = JSONObject().apply {
                        put(
                            "contents",
                            JSONArray().put(
                                JSONObject()
                                    .put("role", "user")
                                    .put(
                                        "parts",
                                        JSONArray().put(JSONObject().put("text", "Reply with OK")),
                                    ),
                            ),
                        )
                        put(
                            "generationConfig",
                            JSONObject()
                                .put("temperature", 0.0)
                                .put("maxOutputTokens", 4),
                        )
                    }

                    val request = Request.Builder()
                        .url(DatewiseAiConfig.generateContentUrl())
                        .header("x-goog-api-key", cleaned)
                        .header("Content-Type", "application/json")
                        .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                        .build()

                    client.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            KeyCheckResult.Valid
                        } else {
                            KeyCheckResult.Invalid
                        }
                    }
                }
            } catch (_: UnknownHostException) {
                KeyCheckResult.Offline
            } catch (_: ConnectException) {
                KeyCheckResult.Offline
            } catch (_: NoRouteToHostException) {
                KeyCheckResult.Offline
            } catch (_: IOException) {
                KeyCheckResult.Offline
            } catch (_: Exception) {
                KeyCheckResult.Invalid
            }
        }
    }

    private suspend fun executeGeminiRequest(
        apiKey: String,
        userParts: JSONArray,
        flyerPath: String?,
        sourceMessage: String?,
    ): ExtractionResult = withTimeout(DatewiseAiConfig.READ_TIMEOUT_MS) {
        withContext(Dispatchers.IO) {
            val today = LocalDate.now(ZoneId.of(DatewiseAiConfig.TIMEZONE_ID)).toString()
            val bodyJson = JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", buildSystemInstruction(today))),
                    ),
                )
                put(
                    "contents",
                    JSONArray().put(
                        JSONObject()
                            .put("role", "user")
                            .put("parts", userParts),
                    ),
                )
                put(
                    "generationConfig",
                    JSONObject()
                        .put("temperature", 0.1)
                        .put("responseMimeType", "application/json")
                        .put("responseSchema", buildResponseSchema()),
                )
            }

            val request = Request.Builder()
                .url(DatewiseAiConfig.generateContentUrl())
                .header("x-goog-api-key", apiKey)
                .header("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    Log.w(TAG, "Gemini request unsuccessful (status=${response.code})")
                    return@withContext ExtractionResult.Error("Request failed")
                }

                val jsonText = runCatching {
                    val root = JSONObject(rawBody)
                    val candidates = root.optJSONArray("candidates")
                    val firstCandidate = candidates?.optJSONObject(0)
                    val contentParts = firstCandidate?.optJSONObject("content")?.optJSONArray("parts")
                    contentParts?.optJSONObject(0)?.optString("text").orEmpty()
                }.getOrDefault("")

                if (jsonText.isBlank()) {
                    return@withContext ExtractionResult.Error("Empty candidate response")
                }

                ExtractedEventDraft.parseStructuredPayload(
                    payload = jsonText,
                    fallbackFlyerPath = flyerPath,
                    fallbackSourceMessage = sourceMessage,
                )
            }
        }
    }

    companion object {
        private const val TAG = "GeminiFlyerReader"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun buildSystemInstruction(todayIso: String): String = """
            You read event flyers and pasted chat messages and return the events in them as structured data.
            Today's date is $todayIso and the user's time zone is ${DatewiseAiConfig.TIMEZONE_ID}.
            Rules:
            (1) Return only what is actually written. Never invent a value. If something is not stated, leave it empty.
            (2) Dates written as numbers are day first (05/12/2026 is 5 December 2026 -> 2026-12-05), as is normal in Nigeria.
            (3) If the year is missing, use the next time that date occurs on or after today ($todayIso). For phrases like "this Friday" or "next Saturday", work out the real date from today's date.
            (4) Times: give 24-hour HH:MM time. Understand 4pm, 4 p.m., 16:00, "by 10 in the morning" (10:00), and "6 for 7" (arrive 6, starts 7: use start_time "19:00" and put the arrival note in notes). If only a start time is given, leave end_time empty.
            (5) A message may contain several events, or chatter around one event. Return one item per real event and ignore greetings, jokes, and unrelated talk.
            (6) Multi-day events: give start_date and end_date (YYYY-MM-DD).
            (7) For each event also return: title, organizer, venue (venue name), address (full address or area), dress_code, cost (cost or fee), contact (contact phone or link), link (RSVP or registration link), notes (short notes on anything the attendee must know or bring), and summary (a short plain-words summary).
            (8) For every date and time you found, say how sure you are in confidence: "high", "medium", or "low". Use "low" when the text is blurry, cut off, or ambiguous.
            (9) List in needs_check any field the user should double check and why, in a few plain words (for example: "Date — text is blurry" or "Start time — says 6 for 7").
            (10) If there is no event in the content at all, return an empty events list.
        """.trimIndent()

        fun buildResponseSchema(): JSONObject {
            val stringField = { JSONObject().put("type", "STRING") }
            val eventProps = JSONObject().apply {
                put("title", stringField())
                put("organizer", stringField())
                put("start_date", stringField())
                put("start_time", stringField())
                put("end_date", stringField())
                put("end_time", stringField())
                put("all_day", JSONObject().put("type", "BOOLEAN"))
                put("venue", stringField())
                put("address", stringField())
                put("dress_code", stringField())
                put("cost", stringField())
                put("contact", stringField())
                put("link", stringField())
                put("notes", stringField())
                put("summary", stringField())
                put(
                    "confidence",
                    JSONObject()
                        .put("type", "STRING")
                        .put("enum", JSONArray(listOf("high", "medium", "low"))),
                )
                put(
                    "needs_check",
                    JSONObject()
                        .put("type", "ARRAY")
                        .put("items", stringField()),
                )
            }

            val eventItem = JSONObject()
                .put("type", "OBJECT")
                .put("properties", eventProps)
                .put(
                    "required",
                    JSONArray(
                        listOf(
                            "title",
                            "organizer",
                            "start_date",
                            "start_time",
                            "end_date",
                            "end_time",
                            "all_day",
                            "venue",
                            "address",
                            "dress_code",
                            "cost",
                            "contact",
                            "link",
                            "notes",
                            "summary",
                            "confidence",
                            "needs_check",
                        ),
                    ),
                )

            return JSONObject()
                .put("type", "OBJECT")
                .put(
                    "properties",
                    JSONObject().put(
                        "events",
                        JSONObject()
                            .put("type", "ARRAY")
                            .put("items", eventItem),
                    ),
                )
                .put("required", JSONArray(listOf("events")))
        }
    }
}
