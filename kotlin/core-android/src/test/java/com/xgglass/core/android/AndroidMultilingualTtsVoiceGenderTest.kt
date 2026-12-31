package com.xgglass.core.android

import org.junit.Assert.assertEquals
import org.junit.Test

class AndroidMultilingualTtsVoiceGenderTest {
    @Test
    fun `infers English Google TTS voice genders`() {
        assertEquals("female", AndroidMultilingualTts.inferVoiceGenderFromName("en-us-x-sfg-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("en-us-x-tpd-local"))
        assertEquals("female", AndroidMultilingualTts.inferVoiceGenderFromName("en-gb-x-gba-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("en-gb-x-rjs-local"))
    }

    @Test
    fun `infers Cantonese Google TTS voice genders`() {
        assertEquals("female", AndroidMultilingualTts.inferVoiceGenderFromName("yue-hk-x-jar-local"))
        assertEquals("female", AndroidMultilingualTts.inferVoiceGenderFromName("yue-hk-x-yuc-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("yue-hk-x-yud-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("yue-hk-x-yue-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("yue-hk-x-yuf-local"))
    }

    @Test
    fun `infers explicit voice name gender markers`() {
        assertEquals("female", AndroidMultilingualTts.inferVoiceGenderFromName("en-us-x-sfg#female_2-local"))
        assertEquals("male", AndroidMultilingualTts.inferVoiceGenderFromName("en-us-x-sfg#male_1-local"))
        assertEquals(null, AndroidMultilingualTts.inferVoiceGenderFromName("yue-HK-language"))
    }
}
