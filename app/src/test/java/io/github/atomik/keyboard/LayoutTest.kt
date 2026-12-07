package io.github.atomik.keyboard

import io.github.atomik.keyboard.decoder.Dictionary
import io.github.atomik.keyboard.geom.P
import io.github.atomik.keyboard.layout.KeyAction
import io.github.atomik.keyboard.layout.Layouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutTest {
    private val layout = Layouts.MYKBD_ATOMIK

    @Test
    fun hasAllLetters() {
        assertEquals(('a'..'z').toSet(), layout.letterKeys.keys)
    }

    private fun adjacent(a: Char, b: Char): Boolean {
        val d = layout.letterKeys.getValue(a).center.dist(layout.letterKeys.getValue(b).center)
        return d < 1.01f
    }

    @Test
    fun commonWordsAreFullyConnected() {
        for (w in listOf("the", "and", "in", "to", "is", "an", "ten", "net")) {
            val l = Dictionary.lettersOf(w)
            for (i in 0 until l.length - 1) assertTrue("$w: ${l[i]}${l[i + 1]}", adjacent(l[i], l[i + 1]))
        }
    }

    @Test
    fun spaceIsInTheMiddleOfTheLetters() {
        val space = layout.keys.single { it.action == KeyAction.Space }
        for (c in listOf('e', 's', 'n', 'i', 't', 'o')) {
            assertTrue("$c next to space", layout.letterKeys.getValue(c).center.dist(space.center) < 1.01f)
        }
    }

    @Test
    fun hitTestingFindsKeys() {
        val e = layout.letterKeys.getValue('e')
        assertEquals(e, layout.keyAt(P(e.x + 0.3f, e.y - 0.2f)))
    }

    @Test
    fun compactLayoutKeepsLetterPositions() {
        for ((c, k) in layout.letterKeys) {
            val compact = Layouts.COMPACT_LETTERS.letterKeys.getValue(c)
            assertEquals("x of $c", k.x, compact.x, 1e-6f)
            assertEquals("y of $c", k.y, compact.y, 1e-6f)
        }
    }

    private fun texts(l: io.github.atomik.keyboard.layout.KeyboardLayout) =
        l.keys.flatMap { listOfNotNull(it.action, it.altAction) }
            .filterIsInstance<KeyAction.Text>().map { it.text }.toSet()

    @Test
    fun compactLayersCoverEverySymbolOfTheFullLayout() {
        val missing = texts(layout) - texts(Layouts.COMPACT_LETTERS) - texts(Layouts.COMPACT_SYMBOLS)
        assertTrue("missing $missing", missing.isEmpty())
        assertTrue(texts(Layouts.COMPACT_SYMBOLS).containsAll(('0'..'9').map { it.toString() }))
    }

    @Test
    fun compactIsNarrower() {
        assertTrue(Layouts.COMPACT_LETTERS.width < layout.width * 0.75f)
        assertEquals(Layouts.COMPACT_LETTERS.width, Layouts.COMPACT_SYMBOLS.width, 1e-6f)
    }

    @Test
    fun splitKeysUseDiagonal() {
        val plusMinus = layout.keys.single { it.label == "+" }
        assertFalse(layout.isSecondHalf(plusMinus, P(plusMinus.x - 0.2f, plusMinus.y - 0.2f)))
        assertTrue(layout.isSecondHalf(plusMinus, P(plusMinus.x + 0.2f, plusMinus.y + 0.2f)))
    }
}
