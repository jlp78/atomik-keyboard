package io.github.atomik.keyboard.geom

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max

/** A point in layout units, where adjacent key centers are exactly 1 unit apart. */
data class P(val x: Float, val y: Float) {
    operator fun minus(o: P) = P(x - o.x, y - o.y)
    operator fun plus(o: P) = P(x + o.x, y + o.y)
    fun dist(o: P): Float = hypot(x - o.x, y - o.y)
}

data class TimedPoint(val x: Float, val y: Float, val t: Long) {
    val p: P get() = P(x, y)
}

object PathMath {
    fun length(pts: List<P>): Float {
        var l = 0f
        for (i in 1 until pts.size) l += pts[i].dist(pts[i - 1])
        return l
    }

    /** Resamples a polyline into [n] points spaced evenly along its length. */
    fun resample(pts: List<P>, n: Int): List<P> {
        require(n >= 2)
        if (pts.isEmpty()) return emptyList()
        val total = length(pts)
        if (pts.size == 1 || total < 1e-6f) return List(n) { pts[0] }
        val step = total / (n - 1)
        val out = ArrayList<P>(n)
        out.add(pts[0])
        var carried = 0f
        var prev = pts[0]
        var i = 1
        while (i < pts.size && out.size < n - 1) {
            val cur = pts[i]
            val seg = prev.dist(cur)
            if (seg > 0f && carried + seg >= step) {
                val t = (step - carried) / seg
                val q = P(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(q)
                prev = q
                carried = 0f
            } else {
                carried += seg
                prev = cur
                i++
            }
        }
        while (out.size < n - 1) out.add(pts.last())
        out.add(pts.last())
        return out
    }

    fun resampleBySpacing(pts: List<P>, spacing: Float): List<P> {
        val n = max(2, ceil(length(pts) / spacing).toInt() + 1)
        return resample(pts, n)
    }

    /** Translates to the centroid and scales so the larger bounding-box side is 1. */
    fun normalize(pts: List<P>): List<P> {
        var cx = 0f
        var cy = 0f
        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (p in pts) {
            cx += p.x; cy += p.y
            if (p.x < minX) minX = p.x
            if (p.x > maxX) maxX = p.x
            if (p.y < minY) minY = p.y
            if (p.y > maxY) maxY = p.y
        }
        cx /= pts.size; cy /= pts.size
        val s = max(max(maxX - minX, maxY - minY), 1e-3f)
        return pts.map { P((it.x - cx) / s, (it.y - cy) / s) }
    }

    /** Absolute turning angle in degrees between direction vectors [a] and [b]. */
    fun turnDegrees(a: P, b: P): Float {
        if ((a.x == 0f && a.y == 0f) || (b.x == 0f && b.y == 0f)) return 0f
        val cross = a.x * b.y - a.y * b.x
        val dot = a.x * b.x + a.y * b.y
        return abs(Math.toDegrees(atan2(cross, dot).toDouble())).toFloat()
    }
}
