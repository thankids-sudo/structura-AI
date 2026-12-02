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
