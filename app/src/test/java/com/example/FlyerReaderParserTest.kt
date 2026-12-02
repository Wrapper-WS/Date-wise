package com.example

import com.example.data.ai.DatewiseAiConfig
import com.example.data.ai.ExtractedEventDraft
import com.example.data.ai.ExtractionResult
import com.example.data.ai.GeminiApiFlyerReaderRepository
import com.example.data.prefs.SecureKeyMasker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlyerReaderParserTest {

    @Test
    fun parseStructuredPayload_blankInputReturnsError() {
        val result = ExtractedEventDraft.parseStructuredPayload("   ")
        assertTrue(result is ExtractionResult.Error)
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
        assertEquals(20_000L, DatewiseAiConfig.READ_TIMEOUT_MS)
        assertEquals(1600, DatewiseAiConfig.MAX_IMAGE_LONG_SIDE_PX)
        val url = DatewiseAiConfig.generateContentUrl()
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/${DatewiseAiConfig.MODEL_NAME}:generateContent",
            url,
        )
    }

    @Test
    fun secureKeyMasker_masksAllExceptLastFourCharacters() {
        assertEquals("", SecureKeyMasker.maskKey("   "))
        assertEquals("••••", SecureKeyMasker.maskKey("1234"))
        val masked = SecureKeyMasker.maskKey("sample_secret_key_9876")
        assertTrue(masked.endsWith("9876"))
        assertFalse(masked.contains("sample"))
        assertFalse(masked.contains("secret"))
    }

    @Test
    fun secureKeyMasker_resolvesPhoneKeyBeforeBuildKeyThenEmpty() {
        assertEquals(
            "phone-key-1234",
            SecureKeyMasker.resolveEffectiveKey("phone-key-1234", "build-key-5678"),
        )
        assertEquals(
            "build-key-5678",
            SecureKeyMasker.resolveEffectiveKey("", "build-key-5678"),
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
}
