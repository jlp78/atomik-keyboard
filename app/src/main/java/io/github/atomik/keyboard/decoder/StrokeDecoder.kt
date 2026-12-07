package io.github.atomik.keyboard.decoder

import io.github.atomik.keyboard.geom.P
import io.github.atomik.keyboard.geom.PathMath
import io.github.atomik.keyboard.gesture.AnchorKind
import io.github.atomik.keyboard.gesture.StrokeFeatures
import io.github.atomik.keyboard.layout.KeyboardLayout
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Word-gesture decoder in the style of SHARK²: each dictionary word has an ideal
 * path through its key centers, and a stroke is scored against those paths by
 * location, shape, endpoint, corner/pause and word-frequency evidence.
 */
class StrokeDecoder(
    layout: KeyboardLayout,
    private val dictionary: Dictionary,
    private val weights: Weights = Weights(),
) {
    data class Candidate(val word: String, val score: Double)

    data class Weights(
        val sigmaLocation: Double = 0.30,
        val sigmaShape: Double = 0.22,
        val shapeWeight: Double = 0.5,
        val sigmaEnds: Double = 0.42,
        val sigmaCover: Double = 0.35,
        val anchorSlack: Double = 0.45,
        val sigmaAnchor: Double = 0.2,
        val dwellFactor: Double = 1.5,
        val priorWeight: Double = 0.3,
        val endRadius: Float = 1.05f,
        val coverMax: Float = 0.9f,
    )

    private val keyPos = FloatArray(26 * 2) { Float.NaN }

    init {
        for ((c, k) in layout.letterKeys) {
            keyPos[(c - 'a') * 2] = k.x
            keyPos[(c - 'a') * 2 + 1] = k.y
        }
    }

    private class Template(
        val keys: FloatArray,
        val sampled: FloatArray,
        val normalized: FloatArray,
        val length: Float,
    )

    private val cache = object : LinkedHashMap<String, Template>(512, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Template>?) = size > CACHE_SIZE
    }

    fun decode(f: StrokeFeatures, max: Int = 6): List<Candidate> {
        val w = weights
        val user = flatten(PathMath.resample(f.dense, N))
        val userNorm = flatten(PathMath.normalize(PathMath.resample(f.dense, N)))
        val start = f.start
        val end = f.end
        val interior = f.anchors.filter { it.kind == AnchorKind.CORNER || it.kind == AnchorKind.DWELL }

        val cover = FloatArray(26)
        for (c in 0 until 26) {
            val kx = keyPos[c * 2]
            val ky = keyPos[c * 2 + 1]
            cover[c] = if (kx.isNaN()) Float.MAX_VALUE else f.dense.minOf { hypot(it.x - kx, it.y - ky) }
        }

        val starts = lettersNear(start, w.endRadius)
        val ends = lettersNear(end, w.endRadius)
        val results = ArrayList<Candidate>()

        for (s in starts) for (e in ends) for (entry in dictionary.byEnds(s, e)) {
            val letters = entry.letters
            if (letters.length < 2) continue
            var coverSum = 0.0
            var ok = true
            for (ch in letters) {
                val d = cover[ch - 'a']
                if (d > w.coverMax) { ok = false; break }
                coverSum += d * d
            }
            if (!ok) continue
            val t = template(letters) ?: continue
            if (abs(t.length - f.length) > max(1.5f, 0.6f * f.length)) continue

            val dLoc = meanDistance(user, t.sampled)
            val dShape = meanDistance(userNorm, t.normalized)
            val dStart = hypot(start.x - t.keys[0], start.y - t.keys[1])
            val dEnd = hypot(end.x - t.keys[t.keys.size - 2], end.y - t.keys[t.keys.size - 1])

            var anchorPenalty = 0.0
            for (a in interior) {
                var dmin = Float.MAX_VALUE
                var k = 0
                while (k < t.keys.size) {
                    dmin = min(dmin, hypot(a.p.x - t.keys[k], a.p.y - t.keys[k + 1]))
                    k += 2
                }
                val excess = max(0.0, dmin - w.anchorSlack)
                val factor = if (a.kind == AnchorKind.DWELL) w.dwellFactor else 1.0
                anchorPenalty += factor * excess * excess / (2 * w.sigmaAnchor * w.sigmaAnchor)
            }

            val score =
                -(dLoc * dLoc) / (2 * w.sigmaLocation * w.sigmaLocation) -
                    w.shapeWeight * (dShape * dShape) / (2 * w.sigmaShape * w.sigmaShape) -
                    (dStart * dStart + dEnd * dEnd) / (2 * w.sigmaEnds * w.sigmaEnds) -
                    (coverSum / letters.length) / (2 * w.sigmaCover * w.sigmaCover) -
                    anchorPenalty +
                    w.priorWeight * dictionary.logPrior(entry)
            results += Candidate(entry.word, score)
        }
        results.sortByDescending { it.score }
        return results.take(max)
    }

    private fun lettersNear(p: P, radius: Float): List<Char> {
        val out = ArrayList<Char>()
        for (c in 0 until 26) {
            val kx = keyPos[c * 2]
            if (kx.isNaN()) continue
            if (hypot(p.x - kx, p.y - keyPos[c * 2 + 1]) <= radius) out += 'a' + c
        }
        return out
    }

    private fun template(letters: String): Template? {
        cache[letters]?.let { return it }
        val pts = ArrayList<P>(letters.length)
        for (ch in letters) {
            val i = (ch - 'a') * 2
            if (i !in 0 until keyPos.size || keyPos[i].isNaN()) return null
            val p = P(keyPos[i], keyPos[i + 1])
            if (pts.isEmpty() || pts.last() != p) pts += p
        }
        if (pts.size < 2) return null
        val sampled = PathMath.resample(pts, N)
        val t = Template(flatten(pts), flatten(sampled), flatten(PathMath.normalize(sampled)), PathMath.length(pts))
        cache[letters] = t
        return t
    }

    companion object {
        const val N = 40
        private const val CACHE_SIZE = 4000

        private fun flatten(pts: List<P>): FloatArray {
            val a = FloatArray(pts.size * 2)
            for (i in pts.indices) { a[i * 2] = pts[i].x; a[i * 2 + 1] = pts[i].y }
            return a
        }

        private fun meanDistance(a: FloatArray, b: FloatArray): Double {
            var sum = 0.0
            var i = 0
            while (i < a.size) {
                sum += hypot(a[i] - b[i], a[i + 1] - b[i + 1])
                i += 2
            }
            return sum / (a.size / 2)
        }
    }
}
