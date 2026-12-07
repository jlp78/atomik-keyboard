package io.github.atomik.keyboard

import io.github.atomik.keyboard.decoder.Dictionary
import io.github.atomik.keyboard.geom.P
import io.github.atomik.keyboard.geom.PathMath
import io.github.atomik.keyboard.geom.TimedPoint
import io.github.atomik.keyboard.layout.KeyboardLayout
import java.util.Random

/** Produces human-like strokes: imprecise key targets, rounded corners and jitter. */
class StrokeSimulator(private val layout: KeyboardLayout, seed: Long = 42) {
    private val rnd = Random(seed)

    fun stroke(
        word: String,
        targetSigma: Double = 0.15,
        jitterSigma: Double = 0.03,
        smoothing: Int = 2,
        pauseAtCorners: Boolean = false,
    ): List<TimedPoint> {
        val letters = Dictionary.lettersOf(word)
        val targets = ArrayList<P>()
        for (c in letters) {
            val k = layout.letterKeys.getValue(c)
            val p = P(k.x + gauss(targetSigma), k.y + gauss(targetSigma))
            if (targets.isEmpty() || layout.letterKeys.getValue(c) != layout.nearestLetter(targets.last())) targets += p
        }
        var path: List<P> = targets
        var cut = 0.3f
        repeat(smoothing) { path = roundCorners(path, cut); cut /= 2 }
        val dense = PathMath.resampleBySpacing(path, 0.05f)
        val out = ArrayList<TimedPoint>()
        var t = 0L
        for ((i, p) in dense.withIndex()) {
            out += TimedPoint(p.x + gauss(jitterSigma), p.y + gauss(jitterSigma), t)
            t += 4
            if (pauseAtCorners && i in 1 until dense.size - 1 && targets.drop(1).dropLast(1).any { it.dist(p) < 0.05f }) {
                repeat(10) { out += TimedPoint(p.x + gauss(0.02), p.y + gauss(0.02), t); t += 16 }
            }
        }
        return out
    }

    private fun gauss(s: Double) = (rnd.nextGaussian() * s).toFloat()

    /** Replaces each interior vertex with two points [cut] units back along its segments. */
    private fun roundCorners(pts: List<P>, cut: Float): List<P> {
        if (pts.size < 3) return pts
        val out = ArrayList<P>()
        out += pts.first()
        for (i in 1 until pts.size - 1) {
            out += toward(pts[i], pts[i - 1], cut)
            out += toward(pts[i], pts[i + 1], cut)
        }
        out += pts.last()
        return out
    }

    private fun toward(from: P, to: P, d: Float): P {
        val len = from.dist(to)
        if (len < 1e-4f) return from
        val t = minOf(d, len / 3) / len
        return P(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t)
    }
}
