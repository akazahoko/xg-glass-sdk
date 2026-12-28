package com.example.xgglassapp.logic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageHelperTest {
    @Test
    fun `cantonese tokens match regardless of case and whitespace`() {
        val tokens = listOf(
            "yue",
            "yue-hk",
            "zh",
            "zh-hk",
            "cantonese",
            "zh-hant-hk",
            "cantonese-hk",
            "YUE-HK",
            "ZH-HANT-HK",
            "CANTONESE",
            "  zh-hk  ",
            "\tyue\n",
            "粵語",
            "廣東話",
            "中文",
            " 廣東話 ",
        )
        for (token in tokens) {
            assertTrue("Expected Cantonese for '$token'", LanguageHelper.isCantoneseModelLanguage(token))
            assertFalse("Expected non-English for '$token'", LanguageHelper.isEnglishModelLanguage(token))
            assertEquals("yue-Hant-HK", LanguageHelper.recognitionLanguage(token))
            assertEquals("yue-HK", LanguageHelper.ttsLanguageTag(token))
            assertEquals("yue", LanguageHelper.ocrLanguageHint(token))
        }
    }

    @Test
    fun `english tokens match regardless of case and whitespace`() {
        val tokens = listOf(
            "en",
            "en-us",
            "en-gb",
            "en-au",
            "en-za",
            "en-ca",
            "english",
            "EN",
            "EN-GB",
            "ENGLISH",
            "  en-us  ",
            "\tEnglish\n",
        )
        for (token in tokens) {
            assertTrue("Expected English for '$token'", LanguageHelper.isEnglishModelLanguage(token))
            assertFalse("Expected non-Cantonese for '$token'", LanguageHelper.isCantoneseModelLanguage(token))
            assertEquals("en-US", LanguageHelper.recognitionLanguage(token))
            assertEquals("en-US", LanguageHelper.ttsLanguageTag(token))
            assertEquals("en", LanguageHelper.ocrLanguageHint(token))
        }
    }

    @Test
    fun `null defaults to english branch`() {
        assertFalse(LanguageHelper.isCantoneseModelLanguage(null))
        assertTrue(LanguageHelper.isEnglishModelLanguage(null))
        assertEquals("en-US", LanguageHelper.recognitionLanguage(null))
        assertEquals("en-US", LanguageHelper.ttsLanguageTag(null))
        assertEquals("en", LanguageHelper.ocrLanguageHint(null))
    }

    @Test
    fun `blank and unknown tokens return false for both branches and default tags to english`() {
        val tokens = listOf("", "   ", "\t\n", "fr", "ja", "es")
        for (token in tokens) {
            assertFalse("Expected non-Cantonese for '$token'", LanguageHelper.isCantoneseModelLanguage(token))
            assertFalse("Expected non-English for '$token'", LanguageHelper.isEnglishModelLanguage(token))
            assertEquals("en-US", LanguageHelper.recognitionLanguage(token))
            assertEquals("en-US", LanguageHelper.ttsLanguageTag(token))
            assertEquals("en", LanguageHelper.ocrLanguageHint(token))
        }
    }
}
