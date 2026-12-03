package com.example

import com.example.data.ai.DatewiseAiConfig
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.ai.GeminiErrorParser
import com.example.data.ai.GeminiRequestCoordinator
import com.example.data.ai.GoogleErrorInfo
import com.example.data.ai.ReadingDiagnostics
import com.example.data.ai.ReadingFailureReason
import com.example.data.ai.ReadingStep
import com.example.data.prefs.SecureKeyMasker
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.atomic.AtomicInteger

class FlyerReaderParserTest {

    @Test
    fun parseStructuredPayload_blankInputReturnsUnreadableFailure() {
        val result = ExtractedEventDraft.parseStructuredPayload("   ")
        assertTrue(result is ExtractionResult.Failure)
        val failure = result as ExtractionResult.Failure
        assertEquals(ReadingFailureReason.UNREADABLE_REPLY, failure.reason)
        assertEquals("empty", failure.diagnostics.responseCode)
    }

    @Test
    fun extractJsonFromText_stripsCodeFencesAndSurroundingText() {
        val fenced = "Here is the result:\n```json\n{\"events\":[]}\n```\nDone."
        assertEquals("{\"events\":[]}", ExtractedEventDraft.extractJsonFromText(fenced))

        val prose = "Sure, I found this: {\"events\":[{\"title\":\"Summit\"}]} hope it helps"
        assertEquals("{\"events\":[{\"title\":\"Summit\"}]}", ExtractedEventDraft.extractJsonFromText(prose))

        val bareArray = "Output: [{\"title\":\"Dinner\"}]"
        assertEquals("[{\"title\":\"Dinner\"}]", ExtractedEventDraft.extractJsonFromText(bareArray))

        assertEquals("", ExtractedEventDraft.extractJsonFromText("   \n  "))
    }

    @Test
    fun systemInstruction_containsAllRequiredRulesAndTimezone() {
        val instruction = GeminiApiFlyerReaderRepository.buildSystemInstruction("2026-12-02")
        assertTrue(instruction.contains("2026-12-02"))
        assertTrue(instruction.contains("Africa/Lagos"))
        assertTrue(instruction.contains("05/12/2026"))
        assertTrue(instruction.contains("6 for 7"))
        assertTrue(instruction.contains("by 10 in the morning"))
        assertTrue(instruction.contains("this Friday"))
        assertTrue(instruction.contains("next Saturday"))
        assertTrue(instruction.contains("needs_check"))
        assertTrue(instruction.contains("high"))
        assertTrue(instruction.contains("medium"))
        assertTrue(instruction.contains("low"))
    }

    @Test
    fun aiConfig_usesHydrogenDefaultAndFlashLiteFallback() {
        assertEquals("gemini-4-hydrogen", DatewiseAiConfig.MODEL_NAME)
        assertEquals("gemini-3.5-flash-lite", DatewiseAiConfig.FALLBACK_MODEL_NAME)
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models",
            DatewiseAiConfig.MODELS_LIST_URL,
        )
        assertEquals(30_000L, DatewiseAiConfig.READ_TIMEOUT_MS)
        assertTrue(DatewiseAiConfig.MAX_OUTPUT_TOKENS >= 8192)
        assertEquals(60, DatewiseAiConfig.DEFAULT_RATE_LIMIT_COOLDOWN_SECONDS)
        assertTrue(DatewiseAiConfig.WAITING_ITEM_GAP_MS >= 6_000L)
        assertEquals(1600, DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX)
        assertEquals("DatewiseReading", DatewiseAiConfig.LOG_TAG)
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-4-hydrogen:generateContent",
            DatewiseAiConfig.generateContentUrl(),
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent",
            DatewiseAiConfig.generateContentUrl("models/${DatewiseAiConfig.FALLBACK_MODEL_NAME}"),
        )
    }

    @Test
    fun errorParser_parsesRetryAfterHeaderRetryDelayAndDefaultsToSixty() {
        val emptyInfo = GoogleErrorInfo()
        assertEquals(60, GeminiErrorParser.parseRetryAfterSeconds(null, emptyInfo))
        assertEquals(45, GeminiErrorParser.parseRetryAfterSeconds("45", emptyInfo))
        assertEquals(46, GeminiErrorParser.parseRetryAfterSeconds("45.2", emptyInfo))

        val now = ZonedDateTime.of(2026, 12, 2, 12, 0, 0, 0, ZoneOffset.UTC)
        val headerDate = now.plusSeconds(37).format(DateTimeFormatter.RFC_1123_DATE_TIME)
        assertEquals(
            37,
            GeminiErrorParser.parseRetryAfterSeconds(
                retryAfterHeader = headerDate,
                info = emptyInfo,
                nowEpochMs = now.toInstant().toEpochMilli(),
            ),
        )

        val withBodyDelay = GoogleErrorInfo(retryDelaySeconds = 28)
        assertEquals(28, GeminiErrorParser.parseRetryAfterSeconds(null, withBodyDelay))

        val withMsgDelay = GoogleErrorInfo(rawMessage = "Quota exceeded. Please retry in 38.4s.")
        assertEquals(39, GeminiErrorParser.parseRetryAfterSeconds(null, withMsgDelay))
    }

    @Test
    fun errorParser_detectsZeroAllowanceAndBillingMessages() {
        val zeroLimit = GoogleErrorInfo(
            shortErrorWord = "RESOURCE_EXHAUSTED",
            rawMessage = "Quota exceeded for metric: generate_content_free_tier_requests, limit: 0",
        )
        assertTrue(GeminiErrorParser.isZeroAllowanceOrBillingError(zeroLimit))
        assertEquals(
            ReadingFailureReason.NO_FREE_ALLOWANCE,
            GeminiErrorParser.classifyHttpFailure(429, zeroLimit),
        )

        val billingNeeded = GoogleErrorInfo(
            shortErrorWord = "RESOURCE_EXHAUSTED",
            rawMessage = "You exceeded your current quota, please check your plan and billing details.",
        )
        assertTrue(GeminiErrorParser.isZeroAllowanceOrBillingError(billingNeeded))
        assertEquals(
            ReadingFailureReason.NO_FREE_ALLOWANCE,
            GeminiErrorParser.classifyHttpFailure(429, billingNeeded),
        )

        val normalRateLimit = GoogleErrorInfo(
            shortErrorWord = "RESOURCE_EXHAUSTED",
            rawMessage = "Too many requests per minute. Please retry in 42s.",
        )
        assertFalse(GeminiErrorParser.isZeroAllowanceOrBillingError(normalRateLimit))
        assertEquals(
            ReadingFailureReason.TOO_MANY_REQUESTS,
            GeminiErrorParser.classifyHttpFailure(429, normalRateLimit),
        )
    }

    @Test
    fun errorParser_classifies400ThinkingRetryVsKeyAndModelErrors() {
        val thinkingRejected = GoogleErrorInfo(
            shortErrorWord = "INVALID_ARGUMENT",
            rawMessage = "Invalid value at 'generation_config.thinking_config.thinking_level'",
        )
        assertTrue(GeminiErrorParser.shouldRetryWithoutThinkingOrSchema(400, thinkingRejected))

        val keyRejected = GoogleErrorInfo(
            shortErrorWord = "API_KEY_INVALID",
            rawMessage = "API key not valid. Please pass a valid API key.",
        )
        assertFalse(GeminiErrorParser.shouldRetryWithoutThinkingOrSchema(400, keyRejected))
        assertEquals(
            ReadingFailureReason.KEY_REJECTED,
            GeminiErrorParser.classifyHttpFailure(400, keyRejected),
        )

        val modelNotFound = GoogleErrorInfo(
            shortErrorWord = "NOT_FOUND",
            rawMessage = "models/gemini-4-hydrogen is not found for API version v1beta.",
        )
        assertTrue(GeminiErrorParser.isModelUnavailableError(404, modelNotFound))
        assertEquals(
            ReadingFailureReason.MODEL_PROBLEM,
            GeminiErrorParser.classifyHttpFailure(404, modelNotFound),
        )
    }

    @Test
    fun requestCoordinator_serializesRequestsAndTracksCooldown() = runBlocking {
        GeminiRequestCoordinator.clearCooldown()
        val now = 1_000_000L
        GeminiRequestCoordinator.recordRateLimitCooldown(waitSeconds = 45, nowEpochMs = now)
        assertEquals(45, GeminiRequestCoordinator.remainingCooldownSeconds(now))
        assertEquals(20, GeminiRequestCoordinator.remainingCooldownSeconds(now + 25_000L))
        assertEquals(0, GeminiRequestCoordinator.remainingCooldownSeconds(now + 45_000L))
        GeminiRequestCoordinator.clearCooldown()
        assertEquals(0, GeminiRequestCoordinator.remainingCooldownSeconds(now))

        val activeCount = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val job1 = async {
            GeminiRequestCoordinator.runSerialized {
                val cur = activeCount.incrementAndGet()
                maxConcurrent.updateAndGet { maxOf(it, cur) }
                delay(40L)
                activeCount.decrementAndGet()
            }
        }
        val job2 = async {
            GeminiRequestCoordinator.runSerialized {
                val cur = activeCount.incrementAndGet()
                maxConcurrent.updateAndGet { maxOf(it, cur) }
                delay(40L)
                activeCount.decrementAndGet()
            }
        }
        job1.await()
        job2.await()
        assertEquals(1, maxConcurrent.get())
    }

    @Test
    fun secureKeyMasker_cleansWhitespaceLineBreaksAndQuotes() {
        assertEquals("AIzaTestKey1234", SecureKeyMasker.cleanKey("  \"AIzaTestKey1234\" \n"))
        assertEquals("AIzaTestKey5678", SecureKeyMasker.cleanKey("\r\n'AIzaTestKey5678'\t"))
        assertEquals("AIzaTestKey9012", SecureKeyMasker.cleanKey(" \u201CAIzaTestKey9012\u201D "))
        assertEquals("AIzaTestKey3456", SecureKeyMasker.cleanKey("`AIzaTestKey3456`"))
        assertEquals("", SecureKeyMasker.cleanKey("  \"\" \n "))
    }

    @Test
    fun secureKeyMasker_masksAllExceptLastFourCharacters() {
        assertEquals("", SecureKeyMasker.maskKey("   "))
        assertEquals("••••", SecureKeyMasker.maskKey("1234"))
        val masked = SecureKeyMasker.maskKey("  \"sample_secret_key_9876\"\n")
        assertTrue(masked.endsWith("9876"))
        assertFalse(masked.contains("sample"))
        assertFalse(masked.contains("secret"))
    }

    @Test
    fun secureKeyMasker_resolvesPhoneKeyBeforeBuildKeyThenEmpty() {
        assertEquals(
            "phone-key-1234",
            SecureKeyMasker.resolveEffectiveKey(" \"phone-key-1234\"\n", "build-key-5678"),
        )
        assertEquals(
            "build-key-5678",
            SecureKeyMasker.resolveEffectiveKey("", "'build-key-5678'"),
        )
        assertEquals(
            "",
            SecureKeyMasker.resolveEffectiveKey("", "MY_GEMINI_API_KEY"),
        )
        assertEquals(
            "",
            SecureKeyMasker.resolveEffectiveKey("  ", "  "),
        )
    }

    @Test
    fun readingDiagnostics_formatsPlainTextAndLogLineWith429ReasonSafely() {
        val diag = ReadingDiagnostics(
            step = ReadingStep.READING_FLYER.label,
            responseCode = "429",
            googleErrorWord = "RESOURCE_EXHAUSTED",
            googleErrorMessage = "Quota exceeded for requests per minute",
            modelName = "gemini-4-hydrogen",
            timestamp = "2026-12-02 14:05:00",
        )
        val plain = diag.toPlainText()
        assertTrue(plain.contains("Step: reading a flyer"))
        assertTrue(plain.contains("Code: 429"))
        assertTrue(plain.contains("Error: RESOURCE_EXHAUSTED"))
        assertTrue(plain.contains("Reason: Quota exceeded for requests per minute"))
        assertTrue(plain.contains("Model: gemini-4-hydrogen"))
        assertTrue(plain.contains("Time: 2026-12-02 14:05:00"))

        val logLine = diag.toLogLine()
        assertEquals(
            "step=reading a flyer code=429 error=RESOURCE_EXHAUSTED reason=Quota exceeded for requests per minute model=gemini-4-hydrogen time=2026-12-02 14:05:00",
            logLine,
        )

        val minimal = ReadingDiagnostics(
            step = ReadingStep.CHECKING_KEY.label,
            responseCode = "403",
            timestamp = "2026-12-02 14:06:00",
        )
        assertFalse(minimal.toPlainText().contains("Error:"))
        assertFalse(minimal.toPlainText().contains("Reason:"))
        assertFalse(minimal.toPlainText().contains("Model:"))
    }

    @Test
    fun waitingItemHelpers_flattenMessageAndFormatSavedTime() {
        val raw = "  🎉 Annual   Gala\n\nSaturday 5 Dec\r\n   at  6:00 pm  ✨  "
        assertEquals(
            "🎉 Annual Gala Saturday 5 Dec at 6:00 pm ✨",
            com.example.domain.DateTimeFormatting.flattenMessagePreview(raw),
        )
        assertEquals("", com.example.domain.DateTimeFormatting.flattenMessagePreview("  \n\t "))

        val zone = ZoneOffset.UTC
        val today = java.time.LocalDate.of(2026, 12, 2)
        val todayMillis = ZonedDateTime.of(2026, 12, 2, 14, 58, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            "Saved today at 2:58 pm",
            com.example.domain.DateTimeFormatting.formatSavedAt(todayMillis, today = today, zoneId = zone),
        )
        val yesterdayMillis = ZonedDateTime.of(2026, 12, 1, 9, 15, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            "Saved yesterday at 9:15 am",
            com.example.domain.DateTimeFormatting.formatSavedAt(yesterdayMillis, today = today, zoneId = zone),
        )
        val earlierMillis = ZonedDateTime.of(2026, 11, 25, 18, 5, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals(
            "Saved 25 Nov at 6:05 pm",
            com.example.domain.DateTimeFormatting.formatSavedAt(earlierMillis, today = today, zoneId = zone),
        )
    }
}
