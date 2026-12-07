package io.github.atomik.keyboard

import io.github.atomik.keyboard.decoder.Dictionary
import io.github.atomik.keyboard.decoder.StrokeDecoder
import io.github.atomik.keyboard.gesture.StrokeAnalyzer
import io.github.atomik.keyboard.layout.Layouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import java.io.File

class DecoderTest {

    companion object {
        lateinit var dict: Dictionary
        lateinit var words: List<String>

        @BeforeClass
        @JvmStatic
        fun load() {
            val file = File("src/main/assets/en_words.tsv")
            dict = file.inputStream().use { Dictionary.load(it) }
            words = file.readLines()
                .filter { !it.startsWith("#") }
                .map { it.substringBefore('\t') }
        }
    }

    private val layout = Layouts.MYKBD_ATOMIK

    private fun strokeable(w: String): Boolean {
        val l = Dictionary.lettersOf(w)
        return l.length >= 2 && l.toSet().size >= 2
    }

    private fun evaluate(
        count: Int,
        pause: Boolean = false,
        weights: StrokeDecoder.Weights = StrokeDecoder.Weights(),
        seed: Long = 42,
        analyze: (List<io.github.atomik.keyboard.geom.TimedPoint>) -> io.github.atomik.keyboard.gesture.StrokeFeatures =
            { StrokeAnalyzer.analyze(it) },
    ): Pair<Double, Double> {
        val decoder = StrokeDecoder(layout, dict, weights)
        val sim = StrokeSimulator(layout, seed)
        val sample = words.filter(::strokeable).take(count)
        var top1 = 0
        var top4 = 0
        val misses = ArrayList<String>()
        for (w in sample) {
            val f = analyze(sim.stroke(w, pauseAtCorners = pause))
            val result = decoder.decode(f, 4).map { it.word }
            if (result.firstOrNull() == w) top1++ else if (misses.size < 25) misses += "$w→${result.take(3)}"
            if (w in result) top4++
        }
        println("n=${sample.size} top1=${top1.toDouble() / sample.size} top4=${top4.toDouble() / sample.size}")
        println("misses: $misses")
        return top1.toDouble() / sample.size to top4.toDouble() / sample.size
    }

    @Test
    fun decodesCommonWords() {
        val (top1, top4) = evaluate(1000)
        assertTrue("top1 $top1", top1 >= 0.75)
        assertTrue("top4 $top4", top4 >= 0.93)
    }

    @Test
    fun pausesAtLettersDoNotHurt() {
        val (top1, _) = evaluate(300, pause = true)
        assertTrue("top1 $top1", top1 >= 0.75)
    }

    @Test
    fun decodesOnCompactLayout() {
        val compact = Layouts.COMPACT_LETTERS
        val decoder = StrokeDecoder(compact, dict)
        val sim = StrokeSimulator(compact, seed = 5)
        val sample = words.filter(::strokeable).take(300)
        val hits = sample.count { w -> decoder.decode(StrokeAnalyzer.analyze(sim.stroke(w)), 4).any { it.word == w } }
        assertTrue("top4 $hits/${sample.size}", hits >= sample.size * 0.95)
    }

    @Test
    fun decodesTheOnFullyConnectedPath() {
        val decoder = StrokeDecoder(layout, dict)
        val sim = StrokeSimulator(layout, seed = 7)
        for (w in listOf("the", "and", "you", "that", "this", "have")) {
            val result = decoder.decode(StrokeAnalyzer.analyze(sim.stroke(w)), 3).map { it.word }
            assertEquals("for $w got $result", w, result.first())
        }
    }

    /** Weight sweep; run with ATOMIK_TUNE=1 ./gradlew testDebugUnitTest -i */
    @Test
    fun tune() {
        if (System.getenv("ATOMIK_TUNE") == null) return
        val base = StrokeDecoder.Weights()
        val variants = listOf(
            Triple("base", base, 5 to 50f),
            Triple("prior0.4", base.copy(priorWeight = 0.4), 5 to 50f),
            Triple("ends0.35", base.copy(sigmaEnds = 0.35), 5 to 50f),
            Triple("loc0.25", base.copy(sigmaLocation = 0.25), 5 to 50f),
            Triple("w6/45", base, 6 to 45f),
        )
        for ((name, w, a) in variants) {
            val (a1, a4) = evaluate(1500, weights = w, seed = 11, analyze = {
                StrokeAnalyzer.analyze(it, cornerDegrees = a.second, cornerWindow = a.first)
            })
            println("TUNE $name top1=$a1 top4=$a4")
        }
    }

    @Test
    fun decodeIsFast() {
        val decoder = StrokeDecoder(layout, dict)
        val sim = StrokeSimulator(layout, seed = 3)
        val strokes = words.filter(::strokeable).take(200).map { StrokeAnalyzer.analyze(sim.stroke(it)) }
        strokes.forEach { decoder.decode(it) }
        val t0 = System.nanoTime()
        strokes.forEach { decoder.decode(it) }
        val ms = (System.nanoTime() - t0) / 1e6 / strokes.size
        println("avg decode ms: $ms")
        assertTrue("avg $ms ms", ms < 20)
    }
}
