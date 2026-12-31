package com.xgglass.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AssistLanguageTest {
    @Test
    fun cantoneseTokensMatchRegardlessOfCaseAndWhitespace() {
        val tokens = listOf(
            "yue", "yue-hk", "zh", "zh-hk", "zh-hant", "zh-hant-hk",
            "cantonese", "cantonese-hk", "YUE-HK", "ZH-HANT-HK", "CANTONESE",
            "  zh-hk  ", "\tyue\n", "粵語", "廣東話", "中文", " 廣東話 ",
        )
        for (token in tokens) {
            assertTrue(AssistLanguage.isCantonese(token), "Expected Cantonese for '$token'")
            assertFalse(AssistLanguage.isEnglish(token), "Expected non-English for '$token'")
            assertEquals("yue-Hant-HK", AssistLanguage.recognitionLanguageTag(token))
            assertEquals("yue-HK", AssistLanguage.ttsLanguageTag(token))
            assertEquals("yue", AssistLanguage.ocrLanguageHint(token))
        }
    }

    @Test
    fun englishTokensMatchRegardlessOfCaseAndWhitespace() {
        val tokens = listOf(
            "en", "en-us", "en-gb", "en-au", "en-za", "en-ca", "english",
            "EN", "EN-GB", "ENGLISH", "  en-us  ", "\tEnglish\n",
        )
        for (token in tokens) {
            assertTrue(AssistLanguage.isEnglish(token), "Expected English for '$token'")
            assertFalse(AssistLanguage.isCantonese(token), "Expected non-Cantonese for '$token'")
            assertEquals("en-US", AssistLanguage.recognitionLanguageTag(token))
            assertEquals("en-US", AssistLanguage.ttsLanguageTag(token))
            assertEquals("en", AssistLanguage.ocrLanguageHint(token))
        }
    }

    @Test
    fun nullDefaultsToEnglishBranch() {
        assertFalse(AssistLanguage.isCantonese(null))
        assertTrue(AssistLanguage.isEnglish(null))
        assertEquals("en-US", AssistLanguage.recognitionLanguageTag(null))
        assertEquals("en-US", AssistLanguage.ttsLanguageTag(null))
        assertEquals("en", AssistLanguage.ocrLanguageHint(null))
    }

    @Test
    fun blankAndUnknownTokensReturnFalseForBothBranchesAndDefaultToEnglish() {
        val tokens = listOf("", "   ", "\t\n", "fr", "ja", "es")
        for (token in tokens) {
            assertFalse(AssistLanguage.isCantonese(token), "Expected non-Cantonese for '$token'")
            assertFalse(AssistLanguage.isEnglish(token), "Expected non-English for '$token'")
            assertEquals("en-US", AssistLanguage.recognitionLanguageTag(token))
            assertEquals("en-US", AssistLanguage.ttsLanguageTag(token))
            assertEquals("en", AssistLanguage.ocrLanguageHint(token))
        }
    }
}
