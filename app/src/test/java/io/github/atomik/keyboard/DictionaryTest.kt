package io.github.atomik.keyboard

import io.github.atomik.keyboard.decoder.Dictionary
import io.github.atomik.keyboard.text.CharCycle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DictionaryTest {
    private fun dict() = Dictionary.parse(
        sequenceOf("# comment", "the\t1000", "then\t200", "they\t300", "theory\t10", "don't\t150", "I\t900", "rare\t1"),
    )

    @Test
    fun completionsAreRankedByFrequency() {
        assertEquals(listOf("the", "they", "then"), dict().completions("the", 3).map { it.word })
    }

    @Test
    fun completionsIgnoreApostrophes() {
        assertEquals("don't", dict().completions("dont", 1).single().word)
    }

    @Test
    fun learningNeverLowersFrequency() {
        val d = dict()
        val before = d.lookup("the")!!.freq
        d.learn("the")
        assertTrue(d.lookup("the")!!.freq >= before)
    }

    @Test
    fun learningBoostsAndAddsWords() {
        val d = dict()
        val before = d.lookup("rare")!!.freq
        d.learn("rare")
        assertTrue(d.lookup("rare")!!.freq > before)
        d.learn("atomik")
        assertNotNull(d.lookup("atomik"))
        assertEquals("atomik", d.completions("ato", 1).single().word)
        assertTrue(d.byEnds('a', 'k').any { it.word == "atomik" })
    }

    @Test
    fun caseIsPreservedButLookupIsCaseInsensitive() {
        assertEquals("I", dict().lookup("i")!!.word)
    }

    @Test
    fun cycleKeyWrapsAround() {
        var c = 'e'
        val seen = mutableListOf(c)
        repeat(6) { c = CharCycle.next(c)!!; seen += c }
        assertEquals("eèéêëēe", seen.joinToString(""))
    }
}
