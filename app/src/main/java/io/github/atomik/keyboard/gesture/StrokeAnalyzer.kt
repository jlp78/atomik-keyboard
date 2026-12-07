package io.github.atomik.keyboard.gesture

import io.github.atomik.keyboard.geom.P
import io.github.atomik.keyboard.geom.PathMath
import io.github.atomik.keyboard.geom.TimedPoint

enum class AnchorKind { START, END, CORNER, DWELL }

/** A point the user clearly meant to hit: the ends of the stroke, sharp turns, and pauses. */
class Anchor(val p: P, val pos: Float, val kind: AnchorKind)

class StrokeFeatures(
    val raw: List<TimedPoint>,
    /** The path resampled every [StrokeAnalyzer.SPACING] layout units. */
    val dense: List<P>,
    val length: Float,
    val anchors: List<Anchor>,
) {
    val start: P get() = dense.first()
    val end: P get() = dense.last()
}

object StrokeAnalyzer {
    const val SPACING = 0.1f
    private const val CORNER_MIN_GAP = 0.4f

    fun analyze(
        raw: List<TimedPoint>,
        cornerDegrees: Float = 50f,
        cornerWindow: Int = 5,
        dwellRadius: Float = 0.2f,
        dwellMillis: Long = 120,
    ): StrokeFeatures {
        require(raw.isNotEmpty())
        val pts = raw.map { it.p }
        val dense = PathMath.resampleBySpacing(pts, SPACING)
        val length = PathMath.length(pts)
        val last = (dense.size - 1).coerceAtLeast(1).toFloat()

        val anchors = ArrayList<Anchor>()
        anchors += Anchor(dense.first(), 0f, AnchorKind.START)

        val w = cornerWindow
        val angles = FloatArray(dense.size)
        for (i in w until dense.size - w) {
            angles[i] = PathMath.turnDegrees(dense[i] - dense[i - w], dense[i + w] - dense[i])
        }
        var i = w
        var lastCornerIdx = -1000
        while (i < dense.size - w) {
            if (angles[i] >= cornerDegrees) {
                var best = i
                var j = i
                while (j < dense.size - w && angles[j] >= cornerDegrees) {
                    if (angles[j] > angles[best]) best = j
                    j++
                }
                if ((best - lastCornerIdx) * SPACING >= CORNER_MIN_GAP) {
                    anchors += Anchor(dense[best], best / last, AnchorKind.CORNER)
                    lastCornerIdx = best
                }
                i = j
            } else {
                i++
            }
        }

        var k = 0
        while (k < raw.size) {
            var j = k
            while (j + 1 < raw.size && raw[j + 1].p.dist(raw[k].p) <= dwellRadius) j++
            if (raw[j].t - raw[k].t >= dwellMillis) {
                var cx = 0f
                var cy = 0f
                for (m in k..j) { cx += raw[m].x; cy += raw[m].y }
                val c = P(cx / (j - k + 1), cy / (j - k + 1))
                val idx = dense.indices.minByOrNull { dense[it].dist(c) } ?: 0
                val pos = idx / last
                if (pos * length > 0.3f && (1 - pos) * length > 0.3f) {
                    anchors += Anchor(c, pos, AnchorKind.DWELL)
                }
                k = j + 1
            } else {
                k++
            }
        }

        anchors += Anchor(dense.last(), 1f, AnchorKind.END)
        anchors.sortBy { it.pos }
        return StrokeFeatures(raw, dense, length, anchors)
    }
}
