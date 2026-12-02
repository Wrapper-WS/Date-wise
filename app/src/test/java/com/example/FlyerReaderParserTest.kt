package com.example

import com.example.data.ai.DatewiseAiConfig
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.ai.ReadingDiagnostics
import com.example.data.ai.ReadingFailureReason
import com.example.data.ai.ReadingStep
import com.example.data.prefs.SecureKeyMasker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun aiConfig_usesCentralizedModelSettingAndDirectGeminiEndpoint() {
        assertEquals("gemini-3.8-flash", DatewiseAiConfig.MODEL_NAME)
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models",
            DatewiseAiConfig.MODELS_LIST_URL,
        )
        assertEquals(30_000L, DatewiseAiConfig.READ_TIMEOUT_MS)
        assertEquals(8192, DatewiseAiConfig.MAX_OUTPUT_TOKENS)
        assertEquals(1600, DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX)
        assertEquals("DatewiseReading", DatewiseAiConfig.LOG_TAG)
        val url = DatewiseAiConfig.generateContentUrl()
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/${DatewiseAiConfig.MODEL_NAME}:generateContent",
            url,
        )
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.9-flash:generateContent",
            DatewiseAiConfig.generateContentUrl("models/gemini-3.9-flash"),
        )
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
    fun readingDiagnostics_formatsPlainTextAndLogLineSafely() {
        val diag = ReadingDiagnostics(
            step = ReadingStep.READING_FLYER.label,
            responseCode = "404",
            googleErrorWord = "NOT_FOUND",
            modelName = "gemini-3.8-flash",
            timestamp = "2026-12-02 14:05:00",
        )
        val plain = diag.toPlainText()
        assertTrue(plain.contains("Step: reading a flyer"))
        assertTrue(plain.contains("Code: 404"))
        assertTrue(plain.contains("Error: NOT_FOUND"))
        assertTrue(plain.contains("Model: gemini-3.8-flash"))
        assertTrue(plain.contains("Time: 2026-12-02 14:05:00"))

        val logLine = diag.toLogLine()
        assertEquals(
            "step=reading a flyer code=404 error=NOT_FOUND model=gemini-3.8-flash time=2026-12-02 14:05:00",
            logLine,
        )

        val minimal = ReadingDiagnostics(
            step = ReadingStep.CHECKING_KEY.label,
            responseCode = "403",
            timestamp = "2026-12-02 14:06:00",
        )
        assertFalse(minimal.toPlainText().contains("Error:"))
        assertFalse(minimal.toPlainText().contains("Model:"))
    }
}
