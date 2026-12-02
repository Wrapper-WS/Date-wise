package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.prefs.SecureKeyMasker
import com.example.data.prefs.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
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
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Single central setting for event flyer and message reading over the Gemini API.
 * Calls the Gemini REST API directly over HTTPS with the key in the x-goog-api-key header.
 * Never uses Firebase.
 */
object DatewiseAiConfig {
    const val MODEL_NAME = "gemini-3.8-flash"
    const val MODELS_LIST_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    const val TIMEZONE_ID = "Africa/Lagos"
    const val READ_TIMEOUT_MS = 30_000L
    const val KEY_CHECK_TIMEOUT_MS = 15_000L
    const val MAX_IMAGE_LONG_SIDE_PX = 1600
    const val MAX_OUTPUT_TOKENS = 8192
    const val LOG_TAG = "DatewiseReading"

    fun generateContentUrl(modelName: String = MODEL_NAME): String =
        "https://generativelanguage.googleapis.com/v1beta/models/${modelName.removePrefix("models/")}:generateContent"

    /**
     * Resolves the active key in strict priority order:
     * 1. Encrypted key saved on this phone
     * 2. Build variable GEMINI_API_KEY (if present and not placeholder)
     * 3. Empty string (none)
     */
    fun resolvedApiKey(savedPhoneKey: String = ""): String =
        SecureKeyMasker.resolveEffectiveKey(savedPhoneKey, BuildConfig.GEMINI_API_KEY)
}

enum class ReadingStep(val label: String) {
    CHECKING_KEY("checking key"),
    READING_MESSAGE("reading a message"),
    READING_FLYER("reading a flyer"),
}

enum class ReadingFailureReason {
    KEY_REJECTED,
    MODEL_PROBLEM,
    TOO_MANY_REQUESTS,
    GOOGLE_BUSY,
    NO_INTERNET,
    UNREADABLE_REPLY,
    NOTHING_FOUND,
}

/**
 * Safe diagnostic summary for "Copy details" and Logcat ("DatewiseReading").
 * Never holds the API key, pasted message, or flyer content.
 */
data class ReadingDiagnostics(
    val step: String,
    val responseCode: String,
    val googleErrorWord: String = "",
    val modelName: String = "",
    val timestamp: String = currentTimestamp(),
) {
    fun toPlainText(): String = buildString {
        append("Step: ").append(step)
        append("\nCode: ").append(responseCode)
        if (googleErrorWord.isNotBlank()) {
            append("\nError: ").append(googleErrorWord)
        }
        if (modelName.isNotBlank()) {
            append("\nModel: ").append(modelName)
        }
        append("\nTime: ").append(timestamp)
    }

    fun toLogLine(): String = buildString {
        append("step=").append(step)
        append(" code=").append(responseCode)
        if (googleErrorWord.isNotBlank()) {
            append(" error=").append(googleErrorWord)
        }
        if (modelName.isNotBlank()) {
            append(" model=").append(modelName)
        }
        append(" time=").append(timestamp)
    }

    companion object {
        private val TIMESTAMP_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

        fun currentTimestamp(): String = runCatching {
            ZonedDateTime.now(ZoneId.of(DatewiseAiConfig.TIMEZONE_ID)).format(TIMESTAMP_FMT)
        }.getOrElse {
            ZonedDateTime.now().format(TIMESTAMP_FMT)
        }
    }
}

internal data class GoogleErrorInfo(
    val shortErrorWord: String = "",
    val rawMessage: String = "",
)

/**
 * Pure-Kotlin helper for parsing Google's error JSON, classifying failures,
 * and choosing the newest stable Flash model from GET /v1beta/models.
 */
object GeminiModelSelector {
    private val NON_TEXT_KEYWORDS = listOf(
        "image",
        "tts",
        "live",
        "audio",
        "embedding",
        "robotics",
        "omni",
    )

    private val VERSION_REGEX = Regex("""gemini-(\d+)(?:\.(\d+))?(?:\.(\d+))?""", RegexOption.IGNORE_CASE)
    private val ERROR_TOKEN_REGEX = Regex("""^[A-Z0-9_]{2,48}$""")

    /**
     * Picks the newest stable Flash model that supports generateContent.
     * Skips names containing image, tts, live, audio, embedding, robotics, omni, or preview
     * unless nothing else exists.
     */
    fun selectBestFlashModel(
        modelsResponseJson: String,
        excludeModel: String? = null,
    ): String? {
        val excluded = excludeModel?.trim()?.removePrefix("models/")?.lowercase().orEmpty()
        val candidates = runCatching {
            val root = JSONObject(modelsResponseJson)
            val arr = root.optJSONArray("models") ?: return null
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val shortName = obj.optString("name", "")
                        .trim()
                        .removePrefix("models/")
                    if (shortName.isEmpty()) continue
                    val lower = shortName.lowercase()
                    if (!lower.startsWith("gemini-") || !lower.contains("flash")) continue
                    if (excluded.isNotEmpty() && lower == excluded) continue
                    val methods = obj.optJSONArray("supportedGenerationMethods") ?: continue
                    var supportsGenerate = false
                    for (j in 0 until methods.length()) {
                        if (methods.optString(j) == "generateContent") {
                            supportsGenerate = true
                            break
                        }
                    }
                    if (supportsGenerate) {
                        add(shortName)
                    }
                }
            }
        }.getOrDefault(emptyList())

        if (candidates.isEmpty()) return null

        val tier1Stable = candidates.filter { name ->
            val lower = name.lowercase()
            NON_TEXT_KEYWORDS.none { lower.contains(it) } && !lower.contains("preview")
        }
        if (tier1Stable.isNotEmpty()) {
            return tier1Stable.sortedWith(modelPriorityComparator).first()
        }

        val tier2Preview = candidates.filter { name ->
            val lower = name.lowercase()
            NON_TEXT_KEYWORDS.none { lower.contains(it) }
        }
        if (tier2Preview.isNotEmpty()) {
            return tier2Preview.sortedWith(modelPriorityComparator).first()
        }

        return candidates.sortedWith(modelPriorityComparator).first()
    }

    private val modelPriorityComparator = Comparator<String> { a, b ->
        val va = parseVersionTuple(a)
        val vb = parseVersionTuple(b)
        if (va.major != vb.major) return@Comparator vb.major.compareTo(va.major)
        if (va.minor != vb.minor) return@Comparator vb.minor.compareTo(va.minor)
        if (va.patch != vb.patch) return@Comparator vb.patch.compareTo(va.patch)

        val aLower = a.lowercase()
        val bLower = b.lowercase()
        val aIsLite = aLower.contains("lite")
        val bIsLite = bLower.contains("lite")
        if (aIsLite != bIsLite) return@Comparator if (aIsLite) 1 else -1

        val aIsExp = aLower.contains("exp") || aLower.contains("preview")
        val bIsExp = bLower.contains("exp") || bLower.contains("preview")
        if (aIsExp != bIsExp) return@Comparator if (aIsExp) 1 else -1

        // Prefer shorter canonical alias (e.g. gemini-3.8-flash over gemini-3.8-flash-001)
        if (a.length != b.length) return@Comparator a.length.compareTo(b.length)
        b.compareTo(a)
    }

    private data class VersionTuple(val major: Int, val minor: Int, val patch: Int)

    private fun parseVersionTuple(name: String): VersionTuple {
        val match = VERSION_REGEX.find(name) ?: return VersionTuple(0, 0, 0)
        val major = match.groupValues.getOrNull(1)?.toIntOrNull() ?: 0
        val minor = match.groupValues.getOrNull(2)?.toIntOrNull() ?: 0
        val patch = match.groupValues.getOrNull(3)?.toIntOrNull() ?: 0
        return VersionTuple(major, minor, patch)
    }

    internal fun parseGoogleError(rawBody: String): GoogleErrorInfo {
        if (rawBody.isBlank()) return GoogleErrorInfo()
        return runCatching {
            val root = JSONObject(rawBody)
            val err = root.optJSONObject("error") ?: return@runCatching GoogleErrorInfo()
            val status = err.optString("status", "").trim()
            val message = err.optString("message", "").trim()

            var detailReason = ""
            val details = err.optJSONArray("details")
            if (details != null) {
                for (i in 0 until details.length()) {
                    val item = details.optJSONObject(i) ?: continue
                    val reason = item.optString("reason", "").trim()
                    if (reason.isNotEmpty() && ERROR_TOKEN_REGEX.matches(reason)) {
                        detailReason = reason
                        break
                    }
                }
            }

            val token = when {
                detailReason.isNotEmpty() -> detailReason
                status.isNotEmpty() && ERROR_TOKEN_REGEX.matches(status) -> status
                else -> ""
            }
            GoogleErrorInfo(shortErrorWord = token, rawMessage = message)
        }.getOrDefault(GoogleErrorInfo())
    }

    internal fun isKeyRejectedError(httpCode: Int, info: GoogleErrorInfo): Boolean {
        if (httpCode == 401 || httpCode == 403) return true
        val tokenUpper = info.shortErrorWord.uppercase()
        if (tokenUpper.contains("API_KEY") || tokenUpper == "UNAUTHENTICATED" || tokenUpper == "PERMISSION_DENIED") {
            return true
        }
        val msgLower = info.rawMessage.lowercase()
        return httpCode == 400 && (
            msgLower.contains("api key") ||
                msgLower.contains("api_key") ||
                msgLower.contains("key not valid") ||
                msgLower.contains("invalid key")
            )
    }

    internal fun isModelUnavailableError(httpCode: Int, info: GoogleErrorInfo): Boolean {
        if (httpCode == 404) return true
        if (info.shortErrorWord.equals("NOT_FOUND", ignoreCase = true)) return true
        val msgLower = info.rawMessage.lowercase()
        val mentionsModel = msgLower.contains("model") || msgLower.contains("models/")
        val isUnavailable = msgLower.contains("not found") ||
            msgLower.contains("not supported") ||
            msgLower.contains("not allowed") ||
            msgLower.contains("no longer available") ||
            msgLower.contains("does not exist") ||
            msgLower.contains("is not enabled")
        return mentionsModel && isUnavailable
    }

    internal fun shouldRetryWithSimplerRequest(httpCode: Int, info: GoogleErrorInfo): Boolean {
        if (httpCode != 400) return false
        if (isKeyRejectedError(httpCode, info)) return false
        if (isModelUnavailableError(httpCode, info)) return false
        return true
    }

    internal fun classifyHttpFailure(httpCode: Int, info: GoogleErrorInfo): ReadingFailureReason = when {
        isKeyRejectedError(httpCode, info) -> ReadingFailureReason.KEY_REJECTED
        isModelUnavailableError(httpCode, info) -> ReadingFailureReason.MODEL_PROBLEM
        httpCode == 429 || info.shortErrorWord.equals("RESOURCE_EXHAUSTED", ignoreCase = true) ->
            ReadingFailureReason.TOO_MANY_REQUESTS
        httpCode in listOf(500, 502, 503, 504) ||
            info.shortErrorWord.equals("UNAVAILABLE", ignoreCase = true) ||
            info.shortErrorWord.equals("INTERNAL", ignoreCase = true) ->
            ReadingFailureReason.GOOGLE_BUSY
        else -> ReadingFailureReason.UNREADABLE_REPLY
    }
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
        private val CODE_FENCE_REGEX = Regex("""```(?:json|JSON)?\s*([\s\S]*?)```""")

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
         * Leniently extracts JSON from raw Gemini text by stripping code fences
         * and locating the embedded JSON object or array.
         */
        fun extractJsonFromText(raw: String): String {
            val trimmed = raw.trim()
            if (trimmed.isEmpty()) return ""

            val unfenced = CODE_FENCE_REGEX.find(trimmed)
                ?.groupValues
                ?.getOrNull(1)
                ?.trim()
                ?: trimmed
                    .removePrefix("```json")
                    .removePrefix("```JSON")
                    .removePrefix("```")
                    .removeSuffix("```")
                    .trim()

            if ((unfenced.startsWith("{") && unfenced.endsWith("}")) ||
                (unfenced.startsWith("[") && unfenced.endsWith("]"))
            ) {
                return unfenced
            }

            val firstBrace = unfenced.indexOf('{')
            val lastBrace = unfenced.lastIndexOf('}')
            val hasObj = firstBrace >= 0 && lastBrace > firstBrace

            val firstBracket = unfenced.indexOf('[')
            val lastBracket = unfenced.lastIndexOf(']')
            val hasArr = firstBracket >= 0 && lastBracket > firstBracket

            return when {
                hasArr && (!hasObj || firstBracket < firstBrace) ->
                    unfenced.substring(firstBracket, lastBracket + 1)
                hasObj ->
                    unfenced.substring(firstBrace, lastBrace + 1)
                else -> unfenced
            }
        }

        private fun JSONObject.optCleanString(key: String, default: String = ""): String {
            if (!has(key) || isNull(key)) return default
            val value = optString(key, default).trim()
            return if (value.equals("null", ignoreCase = true)) default else value
        }

        /**
         * Parses Gemini JSON output leniently into [ExtractionResult].
         * Distinguishes a valid empty `"events": []` list ([ExtractionResult.NothingFound])
         * from malformed or unusable payloads ([ExtractionResult.Failure] with UNREADABLE_REPLY).
         */
        fun parseStructuredPayload(
            payload: String,
            fallbackFlyerPath: String? = null,
            fallbackSourceMessage: String? = null,
            step: String = ReadingStep.READING_MESSAGE.label,
            modelName: String = "",
        ): ExtractionResult {
            val extracted = extractJsonFromText(payload)
            if (extracted.isEmpty()) {
                return ExtractionResult.Failure(
                    reason = ReadingFailureReason.UNREADABLE_REPLY,
                    diagnostics = ReadingDiagnostics(
                        step = step,
                        responseCode = "empty",
                        modelName = modelName,
                    ),
                )
            }
            return runCatching {
                val arr: JSONArray = if (extracted.startsWith("[")) {
                    JSONArray(extracted)
                } else {
                    val root = JSONObject(extracted)
                    when {
                        root.has("events") && !root.isNull("events") -> {
                            root.optJSONArray("events")
                                ?: return@runCatching ExtractionResult.Failure(
                                    reason = ReadingFailureReason.UNREADABLE_REPLY,
                                    diagnostics = ReadingDiagnostics(
                                        step = step,
                                        responseCode = "parse_error",
                                        modelName = modelName,
                                    ),
                                )
                        }
                        root.has("title") || root.has("start_date") -> {
                            // Lenient fallback if the model returned a single event object directly
                            JSONArray().put(root)
                        }
                        else -> {
                            return@runCatching ExtractionResult.Failure(
                                reason = ReadingFailureReason.UNREADABLE_REPLY,
                                diagnostics = ReadingDiagnostics(
                                    step = step,
                                    responseCode = "parse_error",
                                    modelName = modelName,
                                ),
                            )
                        }
                    }
                }

                if (arr.length() == 0) {
                    return@runCatching ExtractionResult.NothingFound(
                        diagnostics = ReadingDiagnostics(
                            step = step,
                            responseCode = "200",
                            modelName = modelName,
                        ),
                    )
                }

                val parsedEvents = buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val checksArr = obj.optJSONArray("needs_check")
                        val checks = buildList {
                            if (checksArr != null) {
                                for (j in 0 until checksArr.length()) {
                                    if (checksArr.isNull(j)) continue
                                    val entry = checksArr.optString(j).trim()
                                    if (entry.isNotEmpty() && !entry.equals("null", ignoreCase = true)) {
                                        add(entry)
                                    }
                                }
                            }
                        }
                        val rawConfidence = obj.optCleanString("confidence", "medium").lowercase()
                        val safeConfidence = if (rawConfidence in setOf("high", "medium", "low")) {
                            rawConfidence
                        } else {
                            "medium"
                        }
                        val title = obj.optCleanString("title")
                        val startDate = obj.optCleanString("start_date")
                        val venue = obj.optCleanString("venue")
                        val notes = obj.optCleanString("notes")
                        if (title.isEmpty() && startDate.isEmpty() && venue.isEmpty() && notes.isEmpty()) {
                            continue
                        }
                        add(
                            ExtractedEventDraft(
                                title = title,
                                organizer = obj.optCleanString("organizer"),
                                startDate = startDate,
                                startTime = obj.optCleanString("start_time"),
                                endDate = obj.optCleanString("end_date"),
                                endTime = obj.optCleanString("end_time"),
                                allDay = obj.optBoolean("all_day", false),
                                venue = venue,
                                address = obj.optCleanString("address"),
                                dressCode = obj.optCleanString("dress_code"),
                                cost = obj.optCleanString("cost"),
                                contact = obj.optCleanString("contact"),
                                link = obj.optCleanString("link"),
                                notes = notes,
                                summary = obj.optCleanString("summary"),
                                confidence = safeConfidence,
                                needsCheck = checks,
                                flyerPath = obj.optCleanString("flyer_path").ifBlank { fallbackFlyerPath },
                                sourceMessage = obj.optCleanString("source_message").ifBlank { fallbackSourceMessage },
                            ),
                        )
                    }
                }
                if (parsedEvents.isEmpty()) {
                    ExtractionResult.NothingFound(
                        diagnostics = ReadingDiagnostics(
                            step = step,
                            responseCode = "200",
                            modelName = modelName,
                        ),
                    )
                } else {
                    ExtractionResult.Success(events = parsedEvents)
                }
            }.getOrElse {
                ExtractionResult.Failure(
                    reason = ReadingFailureReason.UNREADABLE_REPLY,
                    diagnostics = ReadingDiagnostics(
                        step = step,
                        responseCode = "parse_error",
                        modelName = modelName,
                    ),
                )
            }
        }
    }
}

sealed interface ExtractionResult {
    data class Success(
        val events: List<ExtractedEventDraft>,
    ) : ExtractionResult

    data class NothingFound(
        val diagnostics: ReadingDiagnostics? = null,
    ) : ExtractionResult

    data object NotConfigured : ExtractionResult

    data class Failure(
        val reason: ReadingFailureReason,
        val diagnostics: ReadingDiagnostics,
    ) : ExtractionResult
}

sealed interface KeyCheckResult {
    data object Valid : KeyCheckResult
    data class Rejected(val diagnostics: ReadingDiagnostics) : KeyCheckResult
    data class Offline(val diagnostics: ReadingDiagnostics) : KeyCheckResult
    data class TemporaryError(
        val reason: ReadingFailureReason,
        val diagnostics: ReadingDiagnostics,
    ) : KeyCheckResult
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
 * Supports key verification via GET /v1beta/models, automatic Flash model discovery on 404/unsupported,
 * thinking-level minimization, automatic simpler-JSON fallback on 400, and safe diagnostics logging.
 */
class GeminiApiFlyerReaderRepository(
    private val imageStore: FlyerImageStore,
    private val keyStore: SecureKeyStore,
) : FlyerReaderRepository {

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    override fun hasEffectiveKey(): Boolean =
        DatewiseAiConfig.resolvedApiKey(keyStore.getSavedKey()).isNotEmpty()

    override suspend fun readFlyer(flyerPath: String): ExtractionResult {
        val apiKey = DatewiseAiConfig.resolvedApiKey(keyStore.getSavedKey())
        if (apiKey.isEmpty()) return ExtractionResult.NotConfigured

        val activeModel = keyStore.getSavedModelName(DatewiseAiConfig.MODEL_NAME)
        val jpegBytes = imageStore.prepareResizedJpeg(
            flyerPath = flyerPath,
            maxSidePx = DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX,
        ) ?: run {
            val diag = ReadingDiagnostics(
                step = ReadingStep.READING_FLYER.label,
                responseCode = "image_error",
                modelName = activeModel,
            )
            logDiagnostics(diag)
            return ExtractionResult.Failure(ReadingFailureReason.UNREADABLE_REPLY, diag)
        }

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

        return executeGeminiRequestWithRecovery(
            apiKey = apiKey,
            userParts = parts,
            step = ReadingStep.READING_FLYER,
            flyerPath = flyerPath,
            sourceMessage = null,
        )
    }

    override suspend fun readMessage(messageText: String): ExtractionResult {
        val cleaned = messageText.trim()
        if (cleaned.isEmpty()) {
            return ExtractionResult.NothingFound(
                ReadingDiagnostics(
                    step = ReadingStep.READING_MESSAGE.label,
                    responseCode = "empty",
                    modelName = keyStore.getSavedModelName(DatewiseAiConfig.MODEL_NAME),
                ),
            )
        }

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

        return executeGeminiRequestWithRecovery(
            apiKey = apiKey,
            userParts = parts,
            step = ReadingStep.READING_MESSAGE,
            flyerPath = null,
            sourceMessage = cleaned,
        )
    }

    /**
     * Tests ONLY the API key by listing available models (GET /v1beta/models).
     * Does not depend on any specific model name.
     */
    override suspend fun testApiKey(apiKey: String): KeyCheckResult {
        val cleaned = SecureKeyMasker.cleanKey(apiKey)
        if (cleaned.isEmpty()) {
            val diag = ReadingDiagnostics(
                step = ReadingStep.CHECKING_KEY.label,
                responseCode = "empty_key",
            )
            logDiagnostics(diag)
            return KeyCheckResult.Rejected(diag)
        }

        return withContext(Dispatchers.IO) {
            try {
                withTimeout(DatewiseAiConfig.KEY_CHECK_TIMEOUT_MS) {
                    val request = Request.Builder()
                        .url(DatewiseAiConfig.MODELS_LIST_URL)
                        .header("x-goog-api-key", cleaned)
                        .get()
                        .build()

                    client.newCall(request).execute().use { response ->
                        val rawBody = response.body?.string().orEmpty()
                        if (response.isSuccessful) {
                            KeyCheckResult.Valid
                        } else {
                            val errInfo = GeminiModelSelector.parseGoogleError(rawBody)
                            val diag = ReadingDiagnostics(
                                step = ReadingStep.CHECKING_KEY.label,
                                responseCode = response.code.toString(),
                                googleErrorWord = errInfo.shortErrorWord,
                            )
                            logDiagnostics(diag)
                            when {
                                GeminiModelSelector.isKeyRejectedError(response.code, errInfo) ->
                                    KeyCheckResult.Rejected(diag)
                                response.code == 429 || errInfo.shortErrorWord.equals("RESOURCE_EXHAUSTED", ignoreCase = true) ->
                                    KeyCheckResult.TemporaryError(ReadingFailureReason.TOO_MANY_REQUESTS, diag)
                                response.code in listOf(500, 502, 503, 504) ||
                                    errInfo.shortErrorWord.equals("UNAVAILABLE", ignoreCase = true) ->
                                    KeyCheckResult.TemporaryError(ReadingFailureReason.GOOGLE_BUSY, diag)
                                else ->
                                    KeyCheckResult.Rejected(diag)
                            }
                        }
                    }
                }
            } catch (e: CancellationException) {
                if (e !is TimeoutCancellationException) throw e
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "timeout",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: SocketTimeoutException) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "timeout",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: UnknownHostException) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "offline",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: ConnectException) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "offline",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: NoRouteToHostException) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "offline",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: IOException) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "network_error",
                )
                logDiagnostics(diag)
                KeyCheckResult.Offline(diag)
            } catch (_: Exception) {
                val diag = ReadingDiagnostics(
                    step = ReadingStep.CHECKING_KEY.label,
                    responseCode = "error",
                )
                logDiagnostics(diag)
                KeyCheckResult.Rejected(diag)
            }
        }
    }

    private suspend fun executeGeminiRequestWithRecovery(
        apiKey: String,
        userParts: JSONArray,
        step: ReadingStep,
        flyerPath: String?,
        sourceMessage: String?,
    ): ExtractionResult {
        val currentModel = keyStore.getSavedModelName(DatewiseAiConfig.MODEL_NAME)

        var attempt = runSingleGenerateAttempt(
            apiKey = apiKey,
            modelName = currentModel,
            userParts = userParts,
            step = step,
            flyerPath = flyerPath,
            sourceMessage = sourceMessage,
            simpleMode = false,
        )

        // 1. If the model is not found or not allowed, discover the newest stable Flash model and retry once
        if (attempt is SingleAttemptOutcome.ModelUnavailable) {
            val discoveredModel = discoverAndSaveNewestFlashModel(
                apiKey = apiKey,
                failedModel = currentModel,
            )
            if (discoveredModel != null && discoveredModel != currentModel) {
                attempt = runSingleGenerateAttempt(
                    apiKey = apiKey,
                    modelName = discoveredModel,
                    userParts = userParts,
                    step = step,
                    flyerPath = flyerPath,
                    sourceMessage = sourceMessage,
                    simpleMode = false,
                )
            }
        }

        // 2. If rejected with HTTP 400 due to schema or thinking settings, retry once with a simpler JSON request
        if (attempt is SingleAttemptOutcome.RetrySimpler) {
            attempt = runSingleGenerateAttempt(
                apiKey = apiKey,
                modelName = attempt.modelName,
                userParts = userParts,
                step = step,
                flyerPath = flyerPath,
                sourceMessage = sourceMessage,
                simpleMode = true,
            )
        }

        return when (attempt) {
            is SingleAttemptOutcome.Done -> {
                if (attempt.result is ExtractionResult.Failure) {
                    logDiagnostics(attempt.result.diagnostics)
                } else if (attempt.result is ExtractionResult.NothingFound) {
                    attempt.result.diagnostics?.let { logDiagnostics(it) }
                }
                attempt.result
            }
            is SingleAttemptOutcome.ModelUnavailable -> {
                logDiagnostics(attempt.diagnostics)
                ExtractionResult.Failure(ReadingFailureReason.MODEL_PROBLEM, attempt.diagnostics)
            }
            is SingleAttemptOutcome.RetrySimpler -> {
                logDiagnostics(attempt.diagnostics)
                ExtractionResult.Failure(ReadingFailureReason.UNREADABLE_REPLY, attempt.diagnostics)
            }
        }
    }

    private sealed interface SingleAttemptOutcome {
        data class Done(val result: ExtractionResult) : SingleAttemptOutcome
        data class ModelUnavailable(val diagnostics: ReadingDiagnostics) : SingleAttemptOutcome
        data class RetrySimpler(
            val modelName: String,
            val diagnostics: ReadingDiagnostics,
        ) : SingleAttemptOutcome
    }

    private suspend fun discoverAndSaveNewestFlashModel(
        apiKey: String,
        failedModel: String,
    ): String? = withContext(Dispatchers.IO) {
        runCatching {
            withTimeout(DatewiseAiConfig.KEY_CHECK_TIMEOUT_MS) {
                val request = Request.Builder()
                    .url(DatewiseAiConfig.MODELS_LIST_URL)
                    .header("x-goog-api-key", apiKey)
                    .get()
                    .build()

                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) return@withTimeout null
                    val body = response.body?.string().orEmpty()
                    val selected = GeminiModelSelector.selectBestFlashModel(
                        modelsResponseJson = body,
                        excludeModel = failedModel,
                    )
                    if (selected != null) {
                        keyStore.saveModelName(selected)
                    }
                    selected
                }
            }
        }.getOrNull()
    }

    private suspend fun runSingleGenerateAttempt(
        apiKey: String,
        modelName: String,
        userParts: JSONArray,
        step: ReadingStep,
        flyerPath: String?,
        sourceMessage: String?,
        simpleMode: Boolean,
    ): SingleAttemptOutcome = withContext(Dispatchers.IO) {
        try {
            withTimeout(DatewiseAiConfig.READ_TIMEOUT_MS) {
                val today = LocalDate.now(ZoneId.of(DatewiseAiConfig.TIMEZONE_ID)).toString()
                val bodyJson = buildGenerateRequestBody(
                    todayIso = today,
                    userParts = userParts,
                    modelName = modelName,
                    simpleMode = simpleMode,
                )

                val request = Request.Builder()
                    .url(DatewiseAiConfig.generateContentUrl(modelName))
                    .header("x-goog-api-key", apiKey)
                    .header("Content-Type", "application/json")
                    .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                client.newCall(request).execute().use { response ->
                    val rawBody = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val errInfo = GeminiModelSelector.parseGoogleError(rawBody)
                        val diag = ReadingDiagnostics(
                            step = step.label,
                            responseCode = response.code.toString(),
                            googleErrorWord = errInfo.shortErrorWord,
                            modelName = modelName,
                        )
                        return@withTimeout when {
                            GeminiModelSelector.isModelUnavailableError(response.code, errInfo) ->
                                SingleAttemptOutcome.ModelUnavailable(diag)
                            !simpleMode && GeminiModelSelector.shouldRetryWithSimplerRequest(response.code, errInfo) ->
                                SingleAttemptOutcome.RetrySimpler(modelName, diag)
                            else -> {
                                val reason = GeminiModelSelector.classifyHttpFailure(response.code, errInfo)
                                SingleAttemptOutcome.Done(ExtractionResult.Failure(reason, diag))
                            }
                        }
                    }

                    val jsonText = extractCandidateText(rawBody)
                    if (jsonText.isBlank()) {
                        val diag = ReadingDiagnostics(
                            step = step.label,
                            responseCode = "empty",
                            modelName = modelName,
                        )
                        return@withTimeout SingleAttemptOutcome.Done(
                            ExtractionResult.Failure(ReadingFailureReason.UNREADABLE_REPLY, diag),
                        )
                    }

                    val parsed = ExtractedEventDraft.parseStructuredPayload(
                        payload = jsonText,
                        fallbackFlyerPath = flyerPath,
                        fallbackSourceMessage = sourceMessage,
                        step = step.label,
                        modelName = modelName,
                    )
                    SingleAttemptOutcome.Done(parsed)
                }
            }
        } catch (e: CancellationException) {
            if (e !is TimeoutCancellationException) throw e
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "timeout",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: SocketTimeoutException) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "timeout",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: UnknownHostException) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "offline",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: ConnectException) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "offline",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: NoRouteToHostException) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "offline",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: IOException) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "network_error",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.NO_INTERNET, diag))
        } catch (_: Exception) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "error",
                modelName = modelName,
            )
            SingleAttemptOutcome.Done(ExtractionResult.Failure(ReadingFailureReason.UNREADABLE_REPLY, diag))
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun logDiagnostics(diagnostics: ReadingDiagnostics) {
            runCatching {
                Log.w(DatewiseAiConfig.LOG_TAG, diagnostics.toLogLine())
            }
        }

        /**
         * Extracts the non-thought text payload from candidates[0].content.parts.
         */
        fun extractCandidateText(rawResponseBody: String): String = runCatching {
            val root = JSONObject(rawResponseBody)
            val candidates = root.optJSONArray("candidates") ?: return@runCatching ""
            val firstCandidate = candidates.optJSONObject(0) ?: return@runCatching ""
            val contentParts = firstCandidate.optJSONObject("content")?.optJSONArray("parts")
                ?: return@runCatching ""

            val nonThoughtParts = buildList {
                for (i in 0 until contentParts.length()) {
                    val part = contentParts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val text = part.optString("text", "")
                    if (text.isNotBlank()) add(text)
                }
            }
            nonThoughtParts.joinToString("\n").trim()
        }.getOrDefault("")

        fun buildGenerateRequestBody(
            todayIso: String,
            userParts: JSONArray,
            modelName: String,
            simpleMode: Boolean,
        ): JSONObject {
            val systemText = if (simpleMode) {
                buildSystemInstruction(todayIso) + "\n\n" + SIMPLE_JSON_FORMAT_INSTRUCTIONS
            } else {
                buildSystemInstruction(todayIso)
            }

            val generationConfig = JSONObject()
                .put("temperature", 0.1)
                .put("maxOutputTokens", DatewiseAiConfig.MAX_OUTPUT_TOKENS)
                .put("responseMimeType", "application/json")

            if (!simpleMode) {
                generationConfig.put("responseSchema", buildResponseSchema())
                buildLowestThinkingConfig(modelName)?.let { thinking ->
                    generationConfig.put("thinkingConfig", thinking)
                }
            }

            return JSONObject().apply {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemText)),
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
                put("generationConfig", generationConfig)
            }
        }

        /**
         * Sets thinking to the lowest level for speed on thinking-capable Flash models.
         */
        fun buildLowestThinkingConfig(modelName: String): JSONObject? {
            val lower = modelName.lowercase()
            if (!lower.contains("flash")) return null
            return if (lower.startsWith("gemini-3") || lower.startsWith("gemini-4")) {
                JSONObject().put("thinkingLevel", "MINIMAL")
            } else {
                JSONObject().put("thinkingBudget", 0)
            }
        }

        private val SIMPLE_JSON_FORMAT_INSTRUCTIONS = """
            Return ONLY valid JSON with this exact shape:
            {"events":[{"title":"","organizer":"","start_date":"YYYY-MM-DD","start_time":"HH:MM","end_date":"","end_time":"","all_day":false,"venue":"","address":"","dress_code":"","cost":"","contact":"","link":"","notes":"","summary":"","confidence":"high|medium|low","needs_check":[]}]}
            If there is no event, return {"events":[]}.
        """.trimIndent()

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
