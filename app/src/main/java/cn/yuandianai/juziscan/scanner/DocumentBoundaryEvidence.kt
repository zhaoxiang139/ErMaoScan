package cn.yuandianai.juziscan.scanner

import kotlin.math.hypot

/** Pure Kotlin guards for accepting an automatically detected document boundary. */
internal object DocumentBoundaryEvidence {
    fun isSupported(contrasts: FloatArray): Boolean {
        if (contrasts.size < 2 || contrasts.any { !it.isFinite() || it < 0f }) return false
        val strongest = contrasts.maxOrNull() ?: return false
        val consistentOffsets = contrasts.count { it >= 14f }
        return strongest >= 22f && consistentOffsets >= 2
    }

    /** Points must be ordered TL, TR, BR, BL in normalized image coordinates. */
    fun isValidQuad(points: List<Pair<Float, Float>>): Boolean {
        if (points.size != 4 || points.any { !it.first.isFinite() || !it.second.isFinite() }) return false
        if (points.any { it.first !in 0f..1f || it.second !in 0f..1f }) return false

        val edges = points.indices.map { index ->
            val a = points[index]
            val b = points[(index + 1) % 4]
            hypot((b.first - a.first).toDouble(), (b.second - a.second).toDouble())
        }
        if (edges.any { it < 0.025 || !it.isFinite() }) return false
        if (edges.maxOrNull()!! / edges.minOrNull()!! > 40.0) return false

        val crosses = points.indices.map { index ->
            val a = points[index]
            val b = points[(index + 1) % 4]
            val c = points[(index + 2) % 4]
            (b.first - a.first) * (c.second - b.second) -
                (b.second - a.second) * (c.first - b.first)
        }
        if (crosses.any { kotlin.math.abs(it) < 0.0001f }) return false
        val positive = crosses.all { it > 0f }
        val negative = crosses.all { it < 0f }
        if (!positive && !negative) return false

        var twiceArea = 0.0
        for (index in points.indices) {
            val a = points[index]
            val b = points[(index + 1) % 4]
            twiceArea += a.first * b.second - b.first * a.second
        }
        val area = kotlin.math.abs(twiceArea) / 2.0
        return area in 0.025..0.92
    }
}
