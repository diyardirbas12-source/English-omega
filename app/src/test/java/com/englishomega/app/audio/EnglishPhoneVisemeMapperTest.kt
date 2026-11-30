package com.englishomega.app.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class EnglishPhoneVisemeMapperTest {
    @Test
    fun mapsBilabialClosures() {
        listOf("M", "B", "P", "m", "b", "p").forEach {
            assertEquals(it, "closed", EnglishPhoneVisemeMapper.map(it))
        }
    }

    @Test
    fun mapsDentalAndLabiodentalPhones() {
        listOf("F", "V", "TH", "DH", "θ", "ð").forEach {
            assertEquals(it, "teeth", EnglishPhoneVisemeMapper.map(it))
        }
    }

    @Test
    fun mapsOpenAndRoundedVowels() {
        listOf("AA", "AE", "AH", "AW", "AY").forEach {
            assertEquals(it, "open", EnglishPhoneVisemeMapper.map(it))
        }
        listOf("AO", "OW", "OY", "UH", "UW").forEach {
            assertEquals(it, "round", EnglishPhoneVisemeMapper.map(it))
        }
    }

    @Test
    fun mapsSpreadVowelsAndSibilants() {
        listOf("EH", "ER", "EY", "IH", "IY", "CH", "JH", "SH", "ZH").forEach {
            assertEquals(it, "wide", EnglishPhoneVisemeMapper.map(it))
        }
    }

    @Test
    fun mapsActualMfaIpaLikePhoneLabels() {
        assertEquals("ʋ", "teeth", EnglishPhoneVisemeMapper.map("ʋ"))
        assertEquals("ɒ", "round", EnglishPhoneVisemeMapper.map("ɒ"))
        assertEquals("əw", "round", EnglishPhoneVisemeMapper.map("əw"))
        assertEquals("ɹ", "wide", EnglishPhoneVisemeMapper.map("ɹ"))
        assertEquals("cʰ", "neutral", EnglishPhoneVisemeMapper.map("cʰ"))
        assertEquals("ʈ", "neutral", EnglishPhoneVisemeMapper.map("ʈ"))
    }

    @Test
    fun doesNotTreatEveryNasalAsClosedLips() {
        listOf("N", "NG", "L").forEach {
            assertEquals(it, "neutral", EnglishPhoneVisemeMapper.map(it))
        }
    }

    @Test
    fun stripsStressAndRecognizesSilence() {
        assertEquals("AA1", "open", EnglishPhoneVisemeMapper.map("AA1"))
        assertEquals("sil", "rest", EnglishPhoneVisemeMapper.map("sil"))
        assertEquals("sp", "rest", EnglishPhoneVisemeMapper.map("sp"))
    }
}
