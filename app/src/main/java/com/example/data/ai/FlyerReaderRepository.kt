package com.example.data.ai

import android.util.Base64
import android.util.Log
import com.example.BuildConfig
import com.example.data.prefs.SecureKeyMasker
import com.example.data.prefs.SecureKeyStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
import kotlin.math.ceil

/**
 * Single central setting for event flyer and message reading over the Gemini API.
 * Calls the Gemini REST API directly over HTTPS with the key in the x-goog-api-key header.
 * Never uses Firebase.
 */
object DatewiseAiConfig {
    const val MODEL_NAME = "gemini-4-hydrogen"
    const val FALLBACK_MODEL_NAME = "gemini-3.5-flash-lite"
    const val MODELS_LIST_URL = "https://generativelanguage.googleapis.com/v1beta/models"
    const val TIMEZONE_ID = "Africa/Lagos"
    const val READ_TIMEOUT_MS = 30_000L
    const val KEY_CHECK_TIMEOUT_MS = 15_000L
    const val MAX_IMAGE_LONG_SIDE_PX = 1600
    const val MAX_OUTPUT_TOKENS = 8192
    const val DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS = 60
    const val WAITING_ITEM_GAP_MS = 6_000L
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

/**
 * App-wide single queue and shared 429 cooldown coordinator.
 * Ensures only one Gemini request runs at a time across ViewModel and background workers,
 * and prevents any request from being sent while a rate-limit cooldown is active.
 */
object GeminiRequestCoordinator {
    private val requestMutex = Mutex()
    private val _cooldownUntilEpochMs = MutableStateFlow(0L)
    val cooldownUntilEpochMs: StateFlow<Long> = _cooldownUntilEpochMs.asStateFlow()

    fun initFromStore(keyStore: SecureKeyStore) {
        val stored = keyStore.getCooldownUntilEpochMs()
        val now = System.currentTimeMillis()
        if (stored > now && stored > _cooldownUntilEpochMs.value) {
            _cooldownUntilEpochMs.value = stored
        } else if (stored in 1..now) {
            keyStore.clearCooldown()
        }
    }

    fun remainingCooldownSeconds(nowEpochMs: Long = System.currentTimeMillis()): Int {
        val until = _cooldownUntilEpochMs.value
        if (until <= nowEpochMs) return 0
        return ceil((until - nowEpochMs) / 1000.0).toInt().coerceAtLeast(1)
    }

    fun recordRateLimitCooldown(
        waitSeconds: Int,
        keyStore: SecureKeyStore? = null,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Long {
        val clampedSeconds = waitSeconds.coerceIn(1, 3600)
        val until = maxOf(_cooldownUntilEpochMs.value, nowEpochMs + clampedSeconds * 1000L)
        _cooldownUntilEpochMs.value = until
        keyStore?.saveCooldownUntilEpochMs(until)
        return until
    }

    fun clearCooldown(keyStore: SecureKeyStore? = null) {
        _cooldownUntilEpochMs.value = 0L
        keyStore?.clearCooldown()
    }

    suspend fun <T> runSerialized(block: suspend () -> T): T = requestMutex.withLock {
        block()
    }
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
    NO_FREE_ALLOWANCE,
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
    val googleErrorMessage: String = "",
    val modelName: String = "",
    val timestamp: String = currentTimestamp(),
) {
    fun toPlainText(): String = buildString {
        append("Step: ").append(step)
        append("\nCode: ").append(responseCode)
        if (googleErrorWord.isNotBlank()) {
            append("\nError: ").append(googleErrorWord)
        }
        if (googleErrorMessage.isNotBlank()) {
            append("\nReason: ").append(googleErrorMessage)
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
        if (googleErrorMessage.isNotBlank()) {
            append(" reason=").append(googleErrorMessage)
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

data class GoogleErrorInfo(
    val shortErrorWord: String = "",
    val rawMessage: String = "",
    val quotaDetails: String = "",
    val retryDelaySeconds: Int? = null,
    val safeReasonText: String = "",
)

/**
 * Pure-Kotlin helper for parsing Google's error JSON, extracting retry delays,
 * identifying zero-allowance/billing limits, and classifying HTTP failures.
 */
object GeminiErrorParser {
    private val ERROR_TOKEN_REGEX = Regex("""^[A-Z0-9_]{2,48}$""")
    private val API_KEY_PATTERN = Regex("""AIza[0-9A-Za-z_\-]{10,}""")
    private val DURATION_MIN_SEC_REGEX = Regex("""^(?:(\d+)m)?(?:(\d+(?:\.\d+)?)s)?$""", RegexOption.IGNORE_CASE)
    private val RETRY_IN_MESSAGE_REGEX = Regex(
        """retry\s+(?:in|after)\s+(\d+(?:\.\d+)?)\s*(?:s|sec|secs|second|seconds)\b""",
        RegexOption.IGNORE_CASE,
    )
    private val ZERO_LIMIT_REGEX = Regex(
        """\blimit\s*(?::|=|\bis\b)\s*0\b""",
        RegexOption.IGNORE_CASE,
    )

    fun parseGoogleError(rawBody: String, apiKeyToScrub: String = ""): GoogleErrorInfo {
        if (rawBody.isBlank()) return GoogleErrorInfo()
        return runCatching {
            val root = JSONObject(rawBody)
            val err = root.optJSONObject("error") ?: return@runCatching GoogleErrorInfo()
            val status = err.optString("status", "").trim()
            val message = err.optString("message", "").trim()

            var detailReason = ""
            var parsedRetryDelay: Int? = null
            val quotaBits = mutableListOf<String>()

            val details = err.optJSONArray("details")
            if (details != null) {
                for (i in 0 until details.length()) {
                    val item = details.optJSONObject(i) ?: continue
                    val reason = item.optString("reason", "").trim()
                    if (detailReason.isEmpty() && reason.isNotEmpty() && ERROR_TOKEN_REGEX.matches(reason)) {
                        detailReason = reason
                    }

                    if (parsedRetryDelay == null && item.has("retryDelay")) {
                        parsedRetryDelay = parseRetryDelayField(item)
                    }

                    val violations = item.optJSONArray("violations")
                    if (violations != null) {
                        for (v in 0 until violations.length()) {
                            val violation = violations.optJSONObject(v) ?: continue
                            val metric = violation.optString("quotaMetric", "").trim()
                            val quotaId = violation.optString("quotaId", "").trim()
                            val description = violation.optString("description", "").trim()
                            val quotaValue = violation.optString("quotaValue", "").trim()
                            if (quotaId.isNotEmpty()) quotaBits.add(quotaId)
                            if (metric.isNotEmpty()) quotaBits.add(metric)
                            if (quotaValue.isNotEmpty()) quotaBits.add("limit: $quotaValue")
                            if (description.isNotEmpty()) quotaBits.add(description)
                        }
                    }

                    val metadata = item.optJSONObject("metadata")
                    if (metadata != null) {
                        val quotaLimitValue = metadata.optString("quota_limit_value", "").trim()
                        val quotaLimit = metadata.optString("quota_limit", "").trim()
                        if (quotaLimit.isNotEmpty()) quotaBits.add(quotaLimit)
                        if (quotaLimitValue.isNotEmpty()) quotaBits.add("limit: $quotaLimitValue")
                    }
                }
            }

            val token = when {
                status.isNotEmpty() && ERROR_TOKEN_REGEX.matches(status) -> status
                detailReason.isNotEmpty() -> detailReason
                else -> ""
            }
            val quotaSummary = quotaBits.distinct().joinToString("; ")
            val combinedReason = buildSafeReasonText(
                rawMessage = message,
                quotaSummary = quotaSummary,
                apiKeyToScrub = apiKeyToScrub,
            )

            GoogleErrorInfo(
                shortErrorWord = token,
                rawMessage = message,
                quotaDetails = quotaSummary,
                retryDelaySeconds = parsedRetryDelay,
                safeReasonText = combinedReason,
            )
        }.getOrDefault(GoogleErrorInfo())
    }

    private fun parseRetryDelayField(detailObj: JSONObject): Int? {
        val raw = detailObj.opt("retryDelay") ?: return null
        return when (raw) {
            is String -> parseDurationSeconds(raw)
            is Number -> ceil(raw.toDouble()).toInt().takeIf { it > 0 }
            is JSONObject -> {
                val secs = raw.optDouble("seconds", 0.0)
                val nanos = raw.optDouble("nanos", 0.0)
                val total = secs + (nanos / 1_000_000_000.0)
                ceil(total).toInt().takeIf { it > 0 }
            }
            else -> null
        }
    }

    internal fun parseDurationSeconds(raw: String): Int? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        trimmed.toDoubleOrNull()?.let { numeric ->
            return ceil(numeric).toInt().takeIf { it > 0 }
        }
        val match = DURATION_MIN_SEC_REGEX.matchEntire(trimmed) ?: return null
        val mins = match.groupValues.getOrNull(1)?.toDoubleOrNull() ?: 0.0
        val secs = match.groupValues.getOrNull(2)?.toDoubleOrNull() ?: 0.0
        val total = mins * 60.0 + secs
        return ceil(total).toInt().takeIf { it > 0 }
    }

    /**
     * Reads Google's suggested wait time from Retry-After header, JSON retryDelay,
     * or the error message text. Falls back to 60 seconds.
     */
    fun parseRetryAfterSeconds(
        retryAfterHeader: String?,
        info: GoogleErrorInfo,
        nowEpochMs: Long = System.currentTimeMillis(),
    ): Int {
        val headerSeconds = parseRetryAfterHeader(retryAfterHeader, nowEpochMs)
        if (headerSeconds != null && headerSeconds > 0) {
            return headerSeconds.coerceIn(1, 3600)
        }
        val bodyDelay = info.retryDelaySeconds
        if (bodyDelay != null && bodyDelay > 0) {
            return bodyDelay.coerceIn(1, 3600)
        }
        val msgMatch = RETRY_IN_MESSAGE_REGEX.find(info.rawMessage)
        val msgSecs = msgMatch?.groupValues?.getOrNull(1)?.toDoubleOrNull()
        if (msgSecs != null && msgSecs > 0.0) {
            return ceil(msgSecs).toInt().coerceIn(1, 3600)
        }
        return DatewiseAiConfig.DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS
    }

    private fun parseRetryAfterHeader(headerValue: String?, nowEpochMs: Long): Int? {
        val trimmed = headerValue?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        trimmed.toDoubleOrNull()?.let { numeric ->
            return ceil(numeric).toInt().takeIf { it > 0 }
        }
        return runCatching {
            val targetMs = ZonedDateTime.parse(trimmed, DateTimeFormatter.RFC_1123_DATE_TIME)
                .toInstant()
                .toEpochMilli()
            val diffMs = targetMs - nowEpochMs
            if (diffMs > 0L) ceil(diffMs / 1000.0).toInt() else null
        }.getOrNull()
    }

    private fun buildSafeReasonText(
        rawMessage: String,
        quotaSummary: String,
        apiKeyToScrub: String,
    ): String {
        val base = buildString {
            if (rawMessage.isNotBlank()) {
                append(rawMessage.trim())
            }
            if (quotaSummary.isNotBlank() && !rawMessage.contains(quotaSummary, ignoreCase = true)) {
                if (isNotEmpty()) append(" | ")
                append(quotaSummary)
            }
        }
        if (base.isBlank()) return ""
        var scrubbed = base
            .replace("\r", " ")
            .replace("\n", " ")
            .replace(Regex("\\s+"), " ")
            .replace(API_KEY_PATTERN, "[redacted]")
        if (apiKeyToScrub.isNotBlank()) {
            scrubbed = scrubbed.replace(apiKeyToScrub, "[redacted]")
        }
        return scrubbed.trim().take(280)
    }

    fun isZeroAllowanceOrBillingError(info: GoogleErrorInfo): Boolean {
        val combined = "${info.rawMessage} ${info.quotaDetails}".lowercase()
        if (combined.isBlank()) return false
        if (ZERO_LIMIT_REGEX.containsMatchIn(combined)) return true
        return combined.contains("0 requests") ||
            combined.contains("enable billing") ||
            combined.contains("billing account") ||
            combined.contains("billing is required") ||
            combined.contains("billing not enabled") ||
            combined.contains("requires billing") ||
            combined.contains("paid tier") ||
            combined.contains("check your plan and billing") ||
            combined.contains("free tier is not available") ||
            combined.contains("not available in the free tier") ||
            combined.contains("no free tier")
    }

    fun isKeyRejectedError(httpCode: Int, info: GoogleErrorInfo): Boolean {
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

    fun isModelUnavailableError(httpCode: Int, info: GoogleErrorInfo): Boolean {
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

    fun shouldRetryWithoutThinkingOrSchema(httpCode: Int, info: GoogleErrorInfo): Boolean {
        if (httpCode != 400) return false
        if (isKeyRejectedError(httpCode, info)) return false
        if (isModelUnavailableError(httpCode, info)) return false
        return true
    }

    fun classifyHttpFailure(httpCode: Int, info: GoogleErrorInfo): ReadingFailureReason = when {
        isKeyRejectedError(httpCode, info) -> ReadingFailureReason.KEY_REJECTED
        isModelUnavailableError(httpCode, info) -> ReadingFailureReason.MODEL_PROBLEM
        httpCode == 429 || info.shortErrorWord.equals("RESOURCE_EXHAUSTED", ignoreCase = true) -> {
            if (isZeroAllowanceOrBillingError(info)) {
                ReadingFailureReason.NO_FREE_ALLOWANCE
            } else {
                ReadingFailureReason.TOO_MANY_REQUESTS
            }
        }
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
        val retryAfterSeconds: Int? = null,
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
 * Defaults to gemini-4-hydrogen with single allowed fallback gemini-3.5-flash-lite if unavailable.
 * Runs all requests through GeminiRequestCoordinator so only one request executes at a time,
 * never retries automatically on 429, and respects Google's Retry-After / retryDelay cooldown.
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

        val jpegBytes = imageStore.prepareResizedJpeg(
            flyerPath = flyerPath,
            maxSidePx = DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX,
        ) ?: run {
            val diag = ReadingDiagnostics(
                step = ReadingStep.READING_FLYER.label,
                responseCode = "image_error",
                modelName = DatewiseAiConfig.MODEL_NAME,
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

        return executeGeminiRequestSerialized(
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
                    modelName = DatewiseAiConfig.MODEL_NAME,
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

        return executeGeminiRequestSerialized(
            apiKey = apiKey,
            userParts = parts,
            step = ReadingStep.READING_MESSAGE,
            flyerPath = null,
            sourceMessage = cleaned,
        )
    }

    /**
     * Tests ONLY the API key by listing available models (GET /v1beta/models).
     * Serialized through GeminiRequestCoordinator so it never overlaps with a reading request.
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

        return GeminiRequestCoordinator.runSerialized {
            withContext(Dispatchers.IO) {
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
                                val errInfo = GeminiErrorParser.parseGoogleError(rawBody, cleaned)
                                val is429 = response.code == 429 ||
                                    errInfo.shortErrorWord.equals("RESOURCE_EXHAUSTED", ignoreCase = true)
                                val diag = ReadingDiagnostics(
                                    step = ReadingStep.CHECKING_KEY.label,
                                    responseCode = response.code.toString(),
                                    googleErrorWord = errInfo.shortErrorWord,
                                    googleErrorMessage = if (is429) errInfo.safeReasonText else "",
                                )
                                logDiagnostics(diag)
                                when {
                                    GeminiErrorParser.isKeyRejectedError(response.code, errInfo) ->
                                        KeyCheckResult.Rejected(diag)
                                    is429 -> {
                                        val waitSeconds = GeminiErrorParser.parseRetryAfterSeconds(
                                            retryAfterHeader = response.header("Retry-After"),
                                            info = errInfo,
                                        )
                                        GeminiRequestCoordinator.recordRateLimitCooldown(waitSeconds, keyStore)
                                        val reason = if (GeminiErrorParser.isZeroAllowanceOrBillingError(errInfo)) {
                                            ReadingFailureReason.NO_FREE_ALLOWANCE
                                        } else {
                                            ReadingFailureReason.TOO_MANY_REQUESTS
                                        }
                                        KeyCheckResult.TemporaryError(reason, diag)
                                    }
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
    }

    private suspend fun executeGeminiRequestSerialized(
        apiKey: String,
        userParts: JSONArray,
        step: ReadingStep,
        flyerPath: String?,
        sourceMessage: String?,
    ): ExtractionResult = GeminiRequestCoordinator.runSerialized {
        GeminiRequestCoordinator.initFromStore(keyStore)
        val remainingCooldown = GeminiRequestCoordinator.remainingCooldownSeconds()
        if (remainingCooldown > 0) {
            val diag = ReadingDiagnostics(
                step = step.label,
                responseCode = "429",
                googleErrorWord = "COOLDOWN_ACTIVE",
                modelName = DatewiseAiConfig.MODEL_NAME,
            )
            logDiagnostics(diag)
            return@runSerialized ExtractionResult.Failure(
                reason = ReadingFailureReason.TOO_MANY_REQUESTS,
                diagnostics = diag,
                retryAfterSeconds = remainingCooldown,
            )
        }

        // 1. Primary model: gemini-4-hydrogen
        var outcome = runModelWithSingle400Retry(
            apiKey = apiKey,
            modelName = DatewiseAiConfig.MODEL_NAME,
            userParts = userParts,
            step = step,
            flyerPath = flyerPath,
            sourceMessage = sourceMessage,
        )

        // 2. If primary model is not found or not allowed for this key, try gemini-3.5-flash-lite once.
        if (outcome is SingleAttemptOutcome.ModelUnavailable) {
            outcome = runModelWithSingle400Retry(
                apiKey = apiKey,
                modelName = DatewiseAiConfig.FALLBACK_MODEL_NAME,
                userParts = userParts,
                step = step,
                flyerPath = flyerPath,
                sourceMessage = sourceMessage,
            )
        }

        when (outcome) {
            is SingleAttemptOutcome.Done -> {
                if (outcome.result is ExtractionResult.Failure) {
                    logDiagnostics(outcome.result.diagnostics)
                } else if (outcome.result is ExtractionResult.NothingFound) {
                    outcome.result.diagnostics?.let { logDiagnostics(it) }
                }
                outcome.result
            }
            is SingleAttemptOutcome.ModelUnavailable -> {
                logDiagnostics(outcome.diagnostics)
                ExtractionResult.Failure(ReadingFailureReason.MODEL_PROBLEM, outcome.diagnostics)
            }
            is SingleAttemptOutcome.RetryWithoutThinkingOrSchema -> {
                logDiagnostics(outcome.diagnostics)
                ExtractionResult.Failure(ReadingFailureReason.UNREADABLE_REPLY, outcome.diagnostics)
            }
        }
    }

    /**
     * Runs a single request for [modelName] with thinkingLevel="low".
     * If Google rejects the thinking/schema setting with HTTP 400, retries ONCE without it.
     * Never retries on 429 or any other error.
     */
    private suspend fun runModelWithSingle400Retry(
        apiKey: String,
        modelName: String,
        userParts: JSONArray,
        step: ReadingStep,
        flyerPath: String?,
        sourceMessage: String?,
    ): SingleAttemptOutcome {
        val first = runSingleGenerateAttempt(
            apiKey = apiKey,
            modelName = modelName,
            userParts = userParts,
            step = step,
            flyerPath = flyerPath,
            sourceMessage = sourceMessage,
            includeThinkingAndSchema = true,
        )
        if (first is SingleAttemptOutcome.RetryWithoutThinkingOrSchema) {
            return runSingleGenerateAttempt(
                apiKey = apiKey,
                modelName = modelName,
                userParts = userParts,
                step = step,
                flyerPath = flyerPath,
                sourceMessage = sourceMessage,
                includeThinkingAndSchema = false,
            )
        }
        return first
    }

    private sealed interface SingleAttemptOutcome {
        data class Done(val result: ExtractionResult) : SingleAttemptOutcome
        data class ModelUnavailable(val diagnostics: ReadingDiagnostics) : SingleAttemptOutcome
        data class RetryWithoutThinkingOrSchema(val diagnostics: ReadingDiagnostics) : SingleAttemptOutcome
    }

    private suspend fun runSingleGenerateAttempt(
        apiKey: String,
        modelName: String,
        userParts: JSONArray,
        step: ReadingStep,
        flyerPath: String?,
        sourceMessage: String?,
        includeThinkingAndSchema: Boolean,
    ): SingleAttemptOutcome = withContext(Dispatchers.IO) {
        try {
            withTimeout(DatewiseAiConfig.READ_TIMEOUT_MS) {
                val today = LocalDate.now(ZoneId.of(DatewiseAiConfig.TIMEZONE_ID)).toString()
                val bodyJson = buildGenerateRequestBody(
                    todayIso = today,
                    userParts = userParts,
                    includeThinkingAndSchema = includeThinkingAndSchema,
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
                        val errInfo = GeminiErrorParser.parseGoogleError(rawBody, apiKey)
                        val isRateLimit = response.code == 429 ||
                            errInfo.shortErrorWord.equals("RESOURCE_EXHAUSTED", ignoreCase = true)
                        val diag = ReadingDiagnostics(
                            step = step.label,
                            responseCode = response.code.toString(),
                            googleErrorWord = errInfo.shortErrorWord,
                            googleErrorMessage = if (isRateLimit) errInfo.safeReasonText else "",
                            modelName = modelName,
                        )
                        return@withTimeout when {
                            GeminiErrorParser.isModelUnavailableError(response.code, errInfo) ->
                                SingleAttemptOutcome.ModelUnavailable(diag)
                            includeThinkingAndSchema &&
                                GeminiErrorParser.shouldRetryWithoutThinkingOrSchema(response.code, errInfo) ->
                                SingleAttemptOutcome.RetryWithoutThinkingOrSchema(diag)
                            isRateLimit -> {
                                val waitSeconds = GeminiErrorParser.parseRetryAfterSeconds(
                                    retryAfterHeader = response.header("Retry-After"),
                                    info = errInfo,
                                )
                                GeminiRequestCoordinator.recordRateLimitCooldown(waitSeconds, keyStore)
                                val reason = GeminiErrorParser.classifyHttpFailure(response.code, errInfo)
                                SingleAttemptOutcome.Done(
                                    ExtractionResult.Failure(
                                        reason = reason,
                                        diagnostics = diag,
                                        retryAfterSeconds = waitSeconds,
                                    ),
                                )
                            }
                            else -> {
                                val reason = GeminiErrorParser.classifyHttpFailure(response.code, errInfo)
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
            includeThinkingAndSchema: Boolean = true,
        ): JSONObject {
            val systemText = if (includeThinkingAndSchema) {
                buildSystemInstruction(todayIso)
            } else {
                buildSystemInstruction(todayIso) + "\n\n" + SIMPLE_JSON_FORMAT_INSTRUCTIONS
            }

            val generationConfig = JSONObject()
                .put("temperature", 0.1)
                .put("maxOutputTokens", DatewiseAiConfig.MAX_OUTPUT_TOKENS)
                .put("responseMimeType", "application/json")

            if (includeThinkingAndSchema) {
                generationConfig.put("responseSchema", buildResponseSchema())
                generationConfig.put(
                    "thinkingConfig",
                    JSONObject().put("thinkingLevel", "low"),
                )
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
