package com.structura.core.fem

import com.structura.core.rcc.SlabDesigner
import com.structura.core.rcc.SlabEdgeCase
import com.structura.core.rcc.SlabInput
import com.structura.core.rcc.SlabResult
import com.structura.core.rcc.SlabType
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Floor slabs on the main-space frame: finding rectangular beam bays, adding slabs, passing their load to the beams by the
 * 45° rule of IS 456 Cl. 24.5 (Fig. 7: triangle on the short side, trapezoid on the long side, as equivalent UDLs for
 * moment), and designing each slab to IS 456 Annex D — two-way restrained (Table 26) with the edge condition taken from the
 * neighbouring slabs (an edge shared with another slab is continuous), or one-way when ly/lx > 2.
 */
object SlabSystem {
    data class Bay(val x0: Double, val x1: Double, val y0: Double, val y1: Double, val z: Double, val corners: List<Int>) {
        val lx get() = min(x1 - x0, y1 - y0)
        val ly get() = max(x1 - x0, y1 - y0)
    }

    class SlabDesign(val slab: SlabSpec, val bay: Bay, val input: SlabInput, val result: SlabResult, val continuous: List<Boolean>) {
        val ok get() = result.isSafe
        val summary get() = "S${slab.id} ${String.format(java.util.Locale.US, "%.2f × %.2f", bay.lx, bay.ly)} m, D ${(slab.t * 1000).toInt()} · " +
            (if (input.twoWay) "two-way (${input.edgeCase.label.substringAfter("· ")})" else "one-way") +
            " · φ${input.barDia.toInt()} @ ${result.spacingX.toInt()} short / @ ${result.spacingY.toInt()} long ${if (ok) "✔" else "✘"}"
    }

    private const val TOL = 0.01

    /** Rectangular bay of a slab from its corner nodes (null if not a horizontal rectangle). */
    fun bayOf(m: FrameModel, s: SlabSpec): Bay? {
        val ps = s.nodes.mapNotNull { id -> m.nodes.firstOrNull { it.id == id }?.pos }
        if (ps.size != 4) return null
        val z = ps.map { it.z }.average(); if (ps.any { abs(it.z - z) > TOL }) return null
        return Bay(ps.minOf { it.x }, ps.maxOf { it.x }, ps.minOf { it.y }, ps.maxOf { it.y }, z, s.nodes)
    }

    private fun covered(m: FrameModel, a: Vec3, b: Vec3): Boolean {
        val d = b - a; val l = d.length; if (l < TOL) return false; val u = d * (1.0 / l)
        val iv = m.members.mapNotNull { mem ->
            val p = m.node(mem.i).pos; val q = m.node(mem.j).pos
            fun on(x: Vec3) = (x - a - u * ((x - a) dot u)).length < TOL
            if (!on(p) || !on(q)) null else { val t1 = (p - a) dot u; val t2 = (q - a) dot u; min(t1, t2) to max(t1, t2) }
        }.sortedBy { it.first }
        var reach = 0.0
        for ((s, e) in iv) { if (s > reach + TOL) break; reach = max(reach, e) }
        return reach >= l - TOL
    }

    /** All minimal rectangular bays enclosed by beams (axis-aligned, horizontal), optionally at one level only. */
    fun bays(m: FrameModel, level: Double? = null): List<Bay> {
        val out = ArrayList<Bay>()
        val levels = m.nodes.map { it.z }.sorted().fold(ArrayList<Double>()) { acc, z -> if (acc.isEmpty() || z - acc.last() > TOL) acc += z; acc }
            .filter { level == null || abs(it - level) < TOL }
        for (z in levels) {
            val ns = m.nodes.filter { abs(it.z - z) < TOL }
            if (ns.size < 4) continue
            fun uniq(v: List<Double>) = v.sorted().fold(ArrayList<Double>()) { acc, x -> if (acc.isEmpty() || x - acc.last() > TOL) acc += x; acc }
            val xs = uniq(ns.map { it.x }); val ys = uniq(ns.map { it.y })
            fun node(x: Double, y: Double) = ns.firstOrNull { abs(it.x - x) < TOL && abs(it.y - y) < TOL }?.id
            for (i in 0 until xs.size - 1) for (j in 0 until ys.size - 1) {
                // grow to the next corner where all four corners are nodes and all four edges are beams
                for (i2 in i + 1 until xs.size) {
                    val x0 = xs[i]; val x1 = xs[i2]; val y0 = ys[j]; val y1 = ys[j + 1]
                    val c = listOf(node(x0, y0), node(x1, y0), node(x1, y1), node(x0, y1))
                    if (c.any { it == null }) continue
                    val p = c.map { m.node(it!!).pos }
                    if ((0 until 4).all { covered(m, p[it], p[(it + 1) % 4]) }) { out += Bay(x0, x1, y0, y1, z, c.map { it!! }); break }
                }
            }
        }
        // keep minimal bays only (drop a bay that contains another one's interior)
        return out.filter { b -> out.none { o -> o !== b && abs(o.z - b.z) < TOL && o.x0 >= b.x0 - TOL && o.x1 <= b.x1 + TOL && o.y0 >= b.y0 - TOL && o.y1 <= b.y1 + TOL && (o.x1 - o.x0) * (o.y1 - o.y0) < (b.x1 - b.x0) * (b.y1 - b.y0) - TOL } }
    }

    /** Bays enclosed by a selection (selected nodes / both ends of selected beams). */
    fun baysInSelection(m: FrameModel, s: ModelOps.Sel): List<Bay> {
        val ids = ModelOps.nodesOf(m, s)
        return bays(m).filter { b -> b.corners.count { it in ids } >= 3 || (s.members.isNotEmpty() && edgesSelected(m, b, s.members) >= 2) }
    }

    private fun edgesSelected(m: FrameModel, b: Bay, mem: Set<Int>): Int {
        val p = b.corners.map { m.node(it).pos }
        return (0 until 4).count { k ->
            val a = p[k]; val c = p[(k + 1) % 4]; val d = c - a; val l = d.length; val u = d * (1.0 / l)
            m.members.any { it.id in mem && listOf(m.node(it.i).pos, m.node(it.j).pos).all { x -> (x - a - u * ((x - a) dot u)).length < TOL } }
        }
    }

    fun addSlabs(m: FrameModel, bays: List<Bay>, t: Double, live: Double, finishes: Double, fck: Double, action: Int = 0): FrameModel {
        var id = (m.slabs.maxOfOrNull { it.id } ?: 0) + 1
        val existing = m.slabs.mapNotNull { bayOf(m, it) }
        val add = bays.filter { b -> existing.none { e -> abs(e.x0 - b.x0) < TOL && abs(e.x1 - b.x1) < TOL && abs(e.y0 - b.y0) < TOL && abs(e.y1 - b.y1) < TOL && abs(e.z - b.z) < TOL } }
            .map { SlabSpec(id++, it.corners, t, live, finishes, fck, action) }
        return m.copy(slabs = m.slabs + add)
    }

    /** Equivalent UDL coefficient (× w) on an edge of length [edge] for a bay lx × ly (IS 456 Cl. 24.5, Fig. 7). */
    fun edgeCoefficient(edge: Double, lx: Double, ly: Double, action: Int = 0): Double = when {
        action == 1 || (action == 0 && ly / lx > 2.0) -> if (abs(edge - ly) < TOL && ly > lx + TOL) lx / 2 else 0.0   // one-way: long beams carry half each (square bays: caller picks two edges)
        abs(lx - ly) < TOL || abs(edge - lx) < TOL -> lx / 3                           // triangle
        else -> lx / 6 * (3 - (lx / ly) * (lx / ly))                                   // trapezoid
    }

    /** The model with the slab self-weight + finishes (DL) and live load (LL) added to the supporting beams. */
    /** Model with the area loads applied: slabs (Cl. 24.5), sunshades on lintels, the arch roof and gutters on the eave beams. */
    fun withSlabLoads(m: FrameModel): FrameModel {
        if (m.slabs.isEmpty() && m.sunshades.isEmpty() && m.arch == null && m.stairs.isEmpty()) return m
        val add = ArrayList<MemberLoad>()
        for ((id, proj) in m.sunshades) {
            if (m.members.none { it.id == id }) continue
            val r = com.structura.core.rcc.Sunshade.design(proj * 1000)
            add += MemberLoad(id, LoadDir.GLOBAL_Z, -r.udlDL, LoadCase.DL)
            add += MemberLoad(id, LoadDir.GLOBAL_Z, -r.udlLL, LoadCase.LL)
        }
        add += ArchRoofLoads.loads(m)
        add += StairLoads.loads(m)
        for (s in m.slabs) {
            val b = bayOf(m, s) ?: continue
            val p = b.corners.map { m.node(it).pos }
            val gk = 25 * s.t + s.finishes
            for (k in 0 until 4) {
                val a = p[k]; val c = p[(k + 1) % 4]; val d = c - a; val l = d.length; if (l < TOL) continue; val u = d * (1.0 / l)
                val coef = if (s.action == 1 && abs(b.lx - b.ly) < TOL) (if (k % 2 == 0) b.lx / 2 else 0.0) else edgeCoefficient(l, b.lx, b.ly, s.action); if (coef <= 0) continue
                m.members.filter { mem -> listOf(m.node(mem.i).pos, m.node(mem.j).pos).all { x -> (x - a - u * ((x - a) dot u)).length < TOL && ((x - a) dot u) > -TOL && ((x - a) dot u) < l + TOL } }
                    .forEach { mem ->
                        add += MemberLoad(mem.id, LoadDir.GLOBAL_Z, -gk * coef, LoadCase.DL)
                        if (s.live > 0) add += MemberLoad(mem.id, LoadDir.GLOBAL_Z, -s.live * coef, LoadCase.LL)
                    }
            }
        }
        return m.copy(memberLoads = m.memberLoads + add)
    }

    /** Continuity of each edge (k → k+1) of a slab: shared with another slab on the same level. */
    fun continuity(m: FrameModel, s: SlabSpec): List<Boolean> {
        val b = bayOf(m, s) ?: return List(4) { false }
        val others = m.slabs.filter { it.id != s.id }.mapNotNull { bayOf(m, it) }.filter { abs(it.z - b.z) < TOL }
        val p = b.corners.map { m.node(it).pos }
        return (0 until 4).map { k ->
            val a = p[k]; val c = p[(k + 1) % 4]
            others.any { o ->
                val q = o.corners.map { m.node(it).pos }
                (0 until 4).any { j -> val e0 = q[j]; val e1 = q[(j + 1) % 4]
                    // overlapping collinear edges
                    val d = c - a; val l = d.length; val u = d * (1.0 / l)
                    fun on(x: Vec3) = (x - a - u * ((x - a) dot u)).length < TOL
                    on(e0) && on(e1) && min((e0 - a) dot u, (e1 - a) dot u) < l - TOL && max((e0 - a) dot u, (e1 - a) dot u) > TOL }
            }
        }
    }

    /** Least thickness (5 mm steps, ≥ 100 mm) for which every bay passes all Annex D checks (deflection l/d governs). */
    fun suggestThickness(bays: List<Bay>, live: Double, finishes: Double, fck: Double, fy: Double = 500.0): Double {
        var t = 100.0
        while (t < 300) {
            val ok = bays.all { b ->
                val type = if (b.ly / b.lx > 2.0) SlabType.ONE_WAY_SS else SlabType.TWO_WAY_RESTRAINED
                runCatching { SlabDesigner.design(SlabInput(b.lx, b.ly, t, 20.0, 10.0, 8.0, finishes, live, fck, fy, type, SlabEdgeCase.FOUR)).isSafe }.getOrDefault(false)
            }
            if (ok) return t
            t += 5
        }
        return t
    }

    fun design(m: FrameModel, fy: Double = 500.0): List<SlabDesign> = m.slabs.mapNotNull { s ->
        val b = bayOf(m, s) ?: return@mapNotNull null
        val cont = continuity(m, s)
        val p = b.corners.map { m.node(it).pos }
        val lens = (0 until 4).map { (p[(it + 1) % 4] - p[it]).length }
        // short edges have length lx; count discontinuous short / long edges
        var ds = 0; var dl = 0
        for (k in 0 until 4) if (!cont[k]) { if (abs(lens[k] - b.lx) < TOL && b.lx < b.ly - TOL) ds++ else if (abs(lens[k] - b.ly) < TOL) dl++ else ds++ }
        val edge = when (ds to dl) {
            0 to 0 -> SlabEdgeCase.INTERIOR; 1 to 0 -> SlabEdgeCase.ONE_SHORT; 0 to 1 -> SlabEdgeCase.ONE_LONG; 1 to 1 -> SlabEdgeCase.TWO_ADJACENT
            2 to 0 -> SlabEdgeCase.TWO_SHORT; 0 to 2 -> SlabEdgeCase.TWO_LONG; 2 to 1 -> SlabEdgeCase.THREE_LONG_CONT; 1 to 2 -> SlabEdgeCase.THREE_SHORT_CONT
            else -> SlabEdgeCase.FOUR
        }
        val type = when (s.action) { 1 -> SlabType.ONE_WAY_SS; 2 -> SlabType.TWO_WAY_RESTRAINED; else -> if (b.ly / b.lx > 2.0) SlabType.ONE_WAY_SS else SlabType.TWO_WAY_RESTRAINED }
        val inp = SlabInput(b.lx, b.ly, s.t * 1000, 20.0, 10.0, 8.0, s.finishes, s.live, s.fck, fy, type, edge)
        // drawing edges: 0 / 2 run along lx, 1 / 3 along ly; the model's edge 0 runs along X
        val drawCont = if (b.x1 - b.x0 <= b.y1 - b.y0 + TOL) cont else listOf(cont[3], cont[0], cont[1], cont[2])
        runCatching { SlabDesign(s, b, inp, SlabDesigner.design(inp), drawCont) }.getOrNull()
    }
}
