package com.structura.core.fem

import com.structura.core.codes.IS456
import com.structura.core.viz.ModelScenes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ElementPaletteTest {
    @Test
    fun rolesDriveSupportAndTeeBeam() {
        var m = Benchmarks.building()
        val b = ModelOps.beams(m).first()
        val mem = m.members.first { it.id == b }
        assertEquals(IS456.Support.CANTILEVER, RccModelDesign.beamSupport(ModelOps.setRole(m, setOf(b), MemberRole.CANTILEVER), mem))
        assertEquals(IS456.Support.SIMPLY_SUPPORTED, RccModelDesign.beamSupport(ModelOps.setRole(m, setOf(b), MemberRole.SIMPLE_BEAM), mem))
        m = ModelOps.setRole(m, setOf(b), MemberRole.T_BEAM)
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val d = RccModelDesign.design(m, res).first { it.member == b }
        assertTrue(d.checks.any { it.item == "T-beam flange" })
    }

    @Test
    fun retainingWallsDesignAnd3D() {
        val m0 = Benchmarks.building()
        val cw = RetainingWallSpec(1, 0.0, -3.0, 8.0, -3.0, 0.0, WallType.CANTILEVER, height = 4.0)
        val cf = RetainingWallSpec(2, 0.0, -6.0, 12.0, -6.0, 0.0, WallType.COUNTERFORT, height = 7.0, sbc = 200.0)
        val m = m0.copy(walls = listOf(cw, cf))
        val d1 = RetainingWalls.design(cw); val d2 = RetainingWalls.design(cf)
        assertTrue(d1.ok && d2.ok)
        assertTrue(d1.b in 1.6..4.5 && d2.b > d1.b)
        val sc = ModelScenes.build(m, null, null)
        assertTrue(sc.stages.contains("Retaining walls"))
        val st = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val doc = ProjectReport.build(m, st, RccModelDesign.design(m, st), emptyList(), emptyList(),
            Validation.run(m, st, RccModelDesign.design(m, st), emptyList(), emptyList(), emptyList()), drawings = false)
        assertTrue(doc.blocks.filterIsInstance<com.structura.core.report.ReportDoc.Block.Heading>().any { it.text.startsWith("Retaining walls") })
    }
}

class StairWallDrawingTest {
    @Test
    fun staircaseDesignSceneAndDrawing() {
        val s = StairSpec(1, 0.0, 0.0, 0.0, 3.0)
        val r = com.structura.core.rcc.Staircase.design(s)
        assertTrue(r.ok)
        assertEquals(20, r.risersPerFlight * r.nFlight)                       // 3000 / 150
        assertEquals(2.7 + 1.2 + 0.15, r.span, 1e-9)                           // 9 treads × 300 + landing + bearing
        // wu·L²/8 by hand with the chosen waist
        val waist = 25 * r.t / 1000 * Math.sqrt(150.0 * 150 + 300.0 * 300) / 300
        val wu = 1.5 * (waist + 25 * 0.15 / 2 + 1.0 + 3.0)
        assertEquals(wu * r.span * r.span / 8, r.mu, 1e-9)
        val m = Benchmarks.building().copy(stairs = listOf(s))
        assertTrue(ModelScenes.build(m, null, null).stages.contains("Staircases"))
        assertEquals(2, com.structura.core.drawing.StairDetailer.detail(r).views.size)
    }

    @Test
    fun retainingWallDrawings() {
        for (t in WallType.entries) {
            val d = RetainingWalls.design(RetainingWallSpec(1, 0.0, 0.0, 9.0, 0.0, 0.0, t, height = if (t == WallType.CANTILEVER) 4.0 else 7.0, sbc = 200.0))
            val dw = com.structura.core.drawing.RetainingWallDetailer.detail(d)
            assertEquals(if (t == WallType.CANTILEVER) listOf("SECTION", "NOTES") else listOf("SECTION", "PLAN", "NOTES"), dw.views.map { it.title })
            assertTrue(d.bars.isNotEmpty())
        }
    }
}

class StairLoadsTest {
    @Test
    fun reactionsGoToTheBeams() {
        val m0 = Benchmarks.building()
        val st = StairSpec(1, 0.0, 0.2, 3.2, 3.2, StairType.STRAIGHT, width = 1.2, riser = 160.0, tread = 263.0)   // going 19 × 263 = 5.0 m: beams at x = 0 and x = 5
        val m = m0.copy(stairs = listOf(st))
        val sup = StairLoads.supports(m, st)
        assertTrue(sup.all { it.member != null })
        val r = com.structura.core.rcc.Staircase.design(st)
        val len = 4.0                                                          // beams along y span 4 m
        assertEquals(r.reactionDL * 1.2 / len, sup[0].dl, 1e-9)
        val loaded = SlabSystem.withSlabLoads(m)
        assertEquals(4, loaded.memberLoads.size - m.memberLoads.size)
    }
}

class SlabActionTest {
    @Test
    fun oneWayTwoWayAndWholeLevel() {
        val m0 = Benchmarks.building()
        val top = m0.nodes.maxOf { it.z }
        val bays = SlabSystem.bays(m0, top)
        val all = SlabSystem.addSlabs(m0, bays, 0.15, 2.0, 1.0, 25.0, action = 1)
        assertEquals(bays.size, all.slabs.size)
        val d1 = SlabSystem.design(all)
        assertTrue(d1.all { !it.input.twoWay })
        val two = SlabSystem.addSlabs(m0, bays, 0.15, 2.0, 1.0, 25.0, action = 2)
        assertTrue(SlabSystem.design(two).all { it.input.twoWay })
        // one-way loads only the long-edge beams (or two opposite edges of a square bay): total load conserved
        val l1 = SlabSystem.withSlabLoads(all).memberLoads.size - all.memberLoads.size
        val l2 = SlabSystem.withSlabLoads(two).memberLoads.size - two.memberLoads.size
        assertTrue(l1 < l2)
    }
}
