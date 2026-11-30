package com.structura.core.fem

import com.structura.core.drawing.SlabDetailer
import com.structura.core.rcc.MemberReports
import com.structura.core.rcc.SlabEdgeCase
import com.structura.core.report.ReportDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SlabSystemTest {
    /** Two bays 5 × 4 m side by side (X), one storey 3.2 m. */
    private fun frame(): FrameModel {
        val mat = Material.concrete(25.0); val col = Section.rect(0.3, 0.45); val bm = Section.rect(0.23, 0.45)
        var m = FrameModel(emptyList(), emptyList(), emptyList())
        val pts = listOf(0.0, 5.0, 10.0).flatMap { x -> listOf(0.0, 4.0).map { y -> x to y } }
        for ((x, y) in pts) {
            val (m1, a) = ModelEditor.addNode(m, Vec3(x, y, 0.0)); m = m1
            val (m2, b) = ModelEditor.addNode(m, Vec3(x, y, 3.2)); m = m2
            m = ModelEditor.addMember(m, a, b, mat, col).first
            m = m.copy(supports = m.supports + Support.fixed(a))
        }
        fun beam(a: Pair<Double, Double>, b: Pair<Double, Double>) {
            val (m1, i) = ModelEditor.addNode(m, Vec3(a.first, a.second, 3.2)); m = m1
            val (m2, j) = ModelEditor.addNode(m, Vec3(b.first, b.second, 3.2)); m = m2
            m = ModelEditor.addMember(m, i, j, mat, bm).first
        }
        beam(0.0 to 0.0, 5.0 to 0.0); beam(5.0 to 0.0, 10.0 to 0.0); beam(0.0 to 4.0, 5.0 to 4.0); beam(5.0 to 4.0, 10.0 to 4.0)
        beam(0.0 to 0.0, 0.0 to 4.0); beam(5.0 to 0.0, 5.0 to 4.0); beam(10.0 to 0.0, 10.0 to 4.0)
        return m
    }

    @Test
    fun bays_slabLoads_design_andDetail() {
        val m0 = frame()
        val bays = SlabSystem.bays(m0, 3.2)
        assertEquals(2, bays.size)
        val m = SlabSystem.addSlabs(m0, bays, 0.125, 2.0, 1.0, 25.0)
        assertEquals(2, m.slabs.size)
        assertEquals(m, SlabSystem.addSlabs(m, bays, 0.125, 2.0, 1.0, 25.0).let { if (it.slabs.size == 2) m else it })   // no duplicates
        val lm = SlabSystem.withSlabLoads(m)
        // 4 × 5 bay: lx 4, ly 5 → short (4 m) beams triangle w·4/3, long (5 m) beams trapezoid w·4/6·(3 − 0.64)
        val gk = 25 * 0.125 + 1.0
        val dl = lm.memberLoads.filter { it.case == LoadCase.DL }.map { -it.w }
        assertTrue(dl.any { kotlin.math.abs(it - gk * 4.0 / 3) < 1e-9 })
        assertTrue(dl.any { kotlin.math.abs(it - gk * 4.0 / 6 * (3 - 0.64)) < 1e-9 })
        // the shared beam at x = 5 carries both slabs
        val mid = m.members.first { mem -> listOf(m.node(mem.i).pos, m.node(mem.j).pos).all { kotlin.math.abs(it.x - 5.0) < 1e-9 && it.z > 3 } }
        assertEquals(2, lm.memberLoads.count { it.member == mid.id && it.case == LoadCase.DL })
        val res = FrameSolver.analyseAll(lm, LoadCombination.forModel(lm.loadCases))
        assertTrue(res.isNotEmpty())
        val sd = SlabSystem.design(m)
        assertEquals(2, sd.size)
        // each slab has one continuous short edge (shared at x = 5) → Table 26 case 8 (three edges discontinuous, one short continuous)
        assertTrue(sd.all { it.input.edgeCase == SlabEdgeCase.THREE_SHORT_CONT })
        sd.forEach { println(it.summary); it.result.checks.filter { c -> c.status == com.structura.core.rcc.Status.FAIL }.forEach { c -> println("  FAIL ${c.item}: ${c.value} [${c.requirement}] ${c.clause}") } }
        // 125 mm fails l/d for lx = 4 m (Cl. 23.2.1, 24.1); the suggested thickness passes
        val tSug = SlabSystem.suggestThickness(bays, 2.0, 1.0, 25.0)
        println("suggested D = $tSug mm")
        val ok = SlabSystem.design(m.copy(slabs = m.slabs.map { it.copy(t = tSug / 1000) }))
        assertTrue(ok.all { it.ok })
        val dwg = SlabDetailer.detail(sd[0].input, sd[0].result, sd[0].continuous)
        assertEquals(listOf("PLAN", "SECTION", "NOTES"), dwg.views.map { it.title })
        assertTrue(MemberReports.slab(sd[0].input, sd[0].result, sd[0].continuous).blocks.any { it is ReportDoc.Block.Figure })
        // delete a corner node → its slab is dropped
        val gone = ModelOps.delete(m, ModelOps.Sel(nodes = setOf(m.slabs[0].nodes[0])))
        assertEquals(1, gone.slabs.size)
    }
}
