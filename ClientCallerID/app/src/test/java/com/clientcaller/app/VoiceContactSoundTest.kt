package com.clientcaller.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A dictated name against the saved one: "call Tzachi from Horizon" must find the contact however the dictation spelled it. */
class VoiceContactSoundTest {
    private fun hit(n: String) = VoiceContact.Hit().apply { name = n }

    @Test fun vowelLettersAndGluedParticleDoNotCount() {
        // "\u05DE\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF" (dictated) = \u05DE + "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF" (saved)
        assertTrue(VoiceContact.soundsLike("\u05DE\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF", "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"))
        assertTrue(VoiceContact.soundsLike("\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF", "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"))
        assertTrue(VoiceContact.soundsLike("\u05DE\u05D4\u05D5\u05E8\u05D9\u05D6\u05DF", "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"))
        assertFalse(VoiceContact.soundsLike("\u05DE\u05D1\u05D6\u05E7", "\u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"))
        assertFalse("a skeleton of one letter meets too much", VoiceContact.soundsLike("\u05DC\u05D0\u05D4", "\u05D0\u05DC"))
    }

    @Test fun severalFirstNamesAreNarrowedByTheNextWord() {
        val all = listOf(hit("\u05E6\u05D7\u05D9 \u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"), hit("\u05E6\u05D7\u05D9 \u05DC\u05D5\u05D9"), hit("\u05E6\u05D7\u05D9"))
        val said = arrayOf("\u05DC\u05E6\u05D7\u05D9", "\u05DE\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF")
        assertEquals(listOf("\u05E6\u05D7\u05D9 \u05D4\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"), VoiceContact.narrow(all, said).map { it.name })
        // the next word is not a name at all ("call Tzachi tomorrow"): everyone stays, the user picks
        assertEquals(3, VoiceContact.narrow(all, arrayOf("\u05DC\u05E6\u05D7\u05D9", "\u05DE\u05D7\u05E8")).size)
        assertEquals(3, VoiceContact.narrow(all, arrayOf("\u05DC\u05E6\u05D7\u05D9")).size)
    }

    @Test fun aCallPhraseIsRecognised() {
        assertTrue(VoiceContact.hasVerb("\u05DC\u05D4\u05EA\u05E7\u05E9\u05E8 \u05DC\u05E6\u05D7\u05D9 \u05DE\u05D0\u05D5\u05E8\u05D9\u05D9\u05D6\u05DF"))
        assertFalse(VoiceContact.hasVerb("\u05DC\u05D4\u05D7\u05DC\u05D9\u05E3 \u05D8\u05D5\u05E0\u05E8 \u05D1\u05DE\u05D3\u05E4\u05E1\u05EA"))
    }
}
