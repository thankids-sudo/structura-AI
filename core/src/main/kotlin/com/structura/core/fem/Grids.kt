package com.structura.core.fem

import kotlin.math.abs

/**
 * Structural grid tools for drawing without a mouse: spacing strings ("3@5, 4.5"), grid snapping and ETABS-style
 * frame generation (columns at every intersection, beams on every grid line at each floor, plinth beams, supports
 * and footings at the base).
 */
object Grids {
    /** Parses spacings: "5, 4.5, 3@4" → [5, 4.5, 4, 4, 4]; also "3x4" or "3*4" for repeats. */
    fun spacings(spec: String): List<Double> = spec.split(',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { tok ->
        val m = Regex("""^(\d+)\s*[@x*×]\s*([0-9.]+)$""").find(tok)
        if (m != null) List(m.groupValues[1].toInt()) { m.groupValues[2].toDouble() } else listOfNotNull(tok.toDoubleOrNull())
    }.filter { it > 0 }

    fun cumulative(sp: List<Double>, start: Double = 0.0): List<Double> = sp.runningFold(start) { a, b -> a + b }

    /** Grid from spacing strings; [plinth] > 0 adds a plinth level above the base, storey heights follow it. */
    fun build(x: String, y: String, storeys: String, plinth: Double = 0.0): GridSystem {
        val xs = cumulative(spacings(x)); val ys = cumulative(spacings(y))
        val h = spacings(storeys)
        val levels = if (plinth > 0) listOf(0.0) + cumulative(h, plinth) else cumulative(h)
        require(xs.size >= 2 && ys.size >= 1 && levels.size >= 2) { "Need at least two X grid lines and one storey" }
        return GridSystem(xs, ys, levels)
    }

    /** Snaps each coordinate to the nearest grid line / level within [tol] m. */
    fun snap(g: GridSystem, p: Vec3, tol: Double = 0.4): Vec3 {
        fun near(v: Double, list: List<Double>) = list.minByOrNull { abs(it - v) }?.takeIf { abs(it - v) <= tol } ?: v
        return Vec3(near(p.x, g.xs), near(p.y, g.ys), near(p.z, g.levels))
    }

    data class FrameSpec(
        val col: Section = Section.rect(0.3, 0.45), val beam: Section = Section.rect(0.23, 0.45), val plinthBeam: Section = Section.rect(0.23, 0.38),
        val fck: Double = 25.0, val sbc: Double = 200.0, val footing: FootingType = FootingType.PAD, val founding: Double = 1.5,
    )

    /** Columns at every intersection, beams along every grid line at each level above the base (plinth beams at the plinth level). */
    fun frame(g: GridSystem, f: FrameSpec, plinth: Boolean, title: String = "Grid frame"): FrameModel {
        val mat = Material.concrete(f.fck)
        val nodes = ArrayList<Node>(); val members = ArrayList<Member>(); val supports = ArrayList<Support>()
        val roles = HashMap<Int, MemberRole>()
        val id = HashMap<Triple<Int, Int, Int>, Int>()
        var nid = 1
        for ((k, z) in g.levels.withIndex()) for ((j, y) in g.ys.withIndex()) for ((i, x) in g.xs.withIndex()) { id[Triple(i, j, k)] = nid; nodes += Node(nid++, x, y, z) }
        var mid = 1
        for (k in 0 until g.levels.size - 1) for (j in g.ys.indices) for (i in g.xs.indices) {
            val m = Member(mid++, id.getValue(Triple(i, j, k)), id.getValue(Triple(i, j, k + 1)), mat, f.col); members += m; roles[m.id] = MemberRole.COLUMN
        }
        for (k in 1 until g.levels.size) {
            val isPlinth = plinth && k == 1
            val sec = if (isPlinth) f.plinthBeam else f.beam
            for (j in g.ys.indices) for (i in 0 until g.xs.size - 1) { val m = Member(mid++, id.getValue(Triple(i, j, k)), id.getValue(Triple(i + 1, j, k)), mat, sec); members += m; if (isPlinth) roles[m.id] = MemberRole.PLINTH_BEAM }
            for (i in g.xs.indices) for (j in 0 until g.ys.size - 1) { val m = Member(mid++, id.getValue(Triple(i, j, k)), id.getValue(Triple(i, j + 1, k)), mat, sec); members += m; if (isPlinth) roles[m.id] = MemberRole.PLINTH_BEAM }
        }
        for (j in g.ys.indices) for (i in g.xs.indices) supports += Support.fixed(id.getValue(Triple(i, j, 0)))
        return FrameModel(nodes, members, supports, title = title, roles = roles, grids = g,
            footings = supports.associate { it.node to FootingSpec(f.footing, f.sbc, depthBelow = f.founding) })
    }
}
