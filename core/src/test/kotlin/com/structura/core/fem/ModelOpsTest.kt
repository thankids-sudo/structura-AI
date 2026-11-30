package com.structura.core.fem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelOpsTest {
    private fun portal(): FrameModel {
        val mat = Material.concrete(25.0); val col = Section.rect(0.3, 0.45); val bm = Section.rect(0.3, 0.5)
        val nodes = listOf(Node(1, 0.0, 0.0, 0.0), Node(2, 0.0, 0.0, 3.0), Node(3, 5.0, 0.0, 3.0), Node(4, 5.0, 0.0, 0.0))
        val members = listOf(Member(1, 1, 2, mat, col), Member(2, 2, 3, mat, bm), Member(3, 4, 3, mat, col))
        return FrameModel(nodes, members, listOf(Support.fixed(1), Support.fixed(4)),
            memberLoads = listOf(MemberLoad(2, LoadDir.GLOBAL_Z, -20.0, LoadCase.DL), MemberLoad(2, LoadDir.GLOBAL_Z, -10.0, LoadCase.LL)))
    }

    @Test
    fun copy_bayRepeat_sharesColumnLine() {
        val m = portal()
        // copy the beam and right column 5 m along X twice: shared nodes merge
        val (c, last) = ModelOps.copy(m, ModelOps.Sel(members = setOf(2, 3)), Vec3(5.0, 0.0, 0.0), 2)
        assertEquals(3 + 4, c.members.size)
        assertEquals(4 + 4, c.nodes.size)
        assertEquals(4, c.supports.size)
        assertEquals(2 + 4, c.memberLoads.size)
        assertEquals(2, last.members.size)
        val res = FrameSolver.analyseAll(c, LoadCombination.forModel(c.loadCases))
        assertTrue(res.isNotEmpty())
    }

    @Test
    fun mirror_move_rotate_merge() {
        val m = portal()
        val (mi, _) = ModelOps.mirror(m, ModelOps.Sel(members = setOf(1, 2, 3)), 'X', 5.0, keep = true)
        assertEquals(5, mi.members.size); assertEquals(6, mi.nodes.size)          // the column on x = 5 maps onto itself
        val mv = ModelOps.move(m, ModelOps.Sel(nodes = setOf(2, 3)), Vec3(0.0, 0.0, 0.5))
        assertEquals(3.5, mv.node(3).z, 1e-12)
        val (rt, _) = ModelOps.rotate(m, ModelOps.Sel(members = setOf(1, 2, 3)), 90.0, 0.0, 0.0, keep = true)
        assertEquals(5, rt.members.size); assertEquals(6, rt.nodes.size)          // the left column lies on the axis
        val (ap, s) = ModelOps.append(m, m, Vec3(5.0, 0.0, 0.0))
        assertEquals(5, ap.members.size); assertEquals(2, s.members.size)
        val sub = ModelOps.subdivide(m, setOf(2), 4)
        assertEquals(6, sub.members.size)
        assertEquals(setOf(1, 3), ModelOps.columns(m)); assertEquals(setOf(2), ModelOps.beams(m))
    }

    @Test
    fun dimensions_editGridAndLengths() {
        val m = portal()
        val (two, _) = ModelOps.copy(m, ModelOps.Sel(members = setOf(2, 3)), Vec3(5.0, 0.0, 0.0), 1)   // bays 5 + 5
        // first bay 5 → 6 m: the second bay shifts, keeps 5 m
        val a = ModelOps.setSpan(two, 'X', 0.0, 5.0, 6.0)
        assertEquals(listOf(0.0, 6.0, 11.0), ModelOps.gridLines(a, 'X'))
        assertEquals(a.nodes.size, two.nodes.size)
        // storey 3 → 3.5 m: top nodes rise, base stays
        val b = ModelOps.setSpan(two, 'Z', 0.0, 3.0, 3.5)
        assertEquals(listOf(0.0, 3.5), ModelOps.gridLines(b, 'Z'))
        assertTrue(b.supports.all { b.node(it.node).z == 0.0 })
        // shift before: the first line moves back instead
        val c = ModelOps.setSpan(two, 'X', 5.0, 10.0, 4.0, beyond = false)
        assertEquals(listOf(1.0, 6.0, 10.0), ModelOps.gridLines(c, 'X'))
        // member length: stretch (axis-aligned) and move j (inclined)
        val d = ModelOps.setMemberLength(m, 1, 4.0)                  // column 3 → 4 m stretches the storey
        assertEquals(4.0, d.node(3).z, 1e-9)
        val e = ModelOps.setMemberLength(m, 2, 7.0, ModelOps.LengthMode.MOVE_J)
        assertEquals(7.0, (e.node(3).pos - e.node(2).pos).length, 1e-9)
        assertTrue(FrameSolver.analyseAll(a, LoadCombination.forModel(a.loadCases)).isNotEmpty())
    }

    @Test
    fun rccModelDesign_beamsAndColumns() {
        val m = portal()
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val d = RccModelDesign.design(m, res)
        assertEquals(3, d.size)
        assertEquals(2, d.count { it.kind == "Column" })
        d.forEach { println(it.summary) }
        assertTrue(d.first { it.kind == "Beam" }.mu > 30)
        val beam = d.first { it.kind == "Beam" }
        assertTrue(beam.muHog > 10)                                     // portal beam: hogging at the knees
        assertTrue(beam.checks.any { it.item.startsWith("Hogging") } && beam.checks.any { it.clause.contains("26.2.1") })
        assertTrue(d.filter { it.kind == "Column" }.all { c -> c.checks.any { it.item == "Biaxial interaction" } })
        assertTrue(d.filter { it.kind == "Column" }.all { c -> c.checks.first { it.item == "Longitudinal steel" }.status == com.structura.core.rcc.Status.PASS })
        val v = Validation.run(m, res, d, emptyList())
        println("validation: ${v.errors} errors, ${v.warnings} warnings; " + v.items.joinToString(" | ") { it.topic })
        assertTrue(v.items.isNotEmpty())
    }
}
