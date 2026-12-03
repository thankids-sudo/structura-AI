package com.structura.core.fem

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GridsTest {
    @Test
    fun spacingParsingSnapAndFrame() {
        assertEquals(listOf(5.0, 4.5, 4.0, 4.0, 4.0), Grids.spacings("5, 4.5, 3@4"))
        assertEquals(listOf(3.0, 3.0), Grids.spacings("2x3"))
        val g = Grids.build("3@5", "4, 4", "3@3.2", plinth = 0.45)
        assertEquals(listOf(0.0, 5.0, 10.0, 15.0), g.xs)
        assertEquals(listOf(0.0, 0.45, 3.65, 6.85, 10.05), g.levels.map { Math.round(it * 100) / 100.0 })
        assertEquals(Vec3(5.0, 4.0, 3.65).x, Grids.snap(g, Vec3(5.2, 3.8, 3.5)).x, 1e-9)
        assertEquals(7.3, Grids.snap(g, Vec3(7.3, 0.0, 0.0)).x, 1e-9)             // beyond tolerance: unchanged
        val m = Grids.frame(g, Grids.FrameSpec(), plinth = true)
        val nInt = 4 * 3
        assertEquals(nInt * 4, m.members.count { it.id in ModelOps.columns(m) })                       // 4 storeys incl. plinth
        assertEquals(4 * (3 * 3 + 4 * 2), ModelOps.beams(m).size)                                      // per level: 3 bays × 3 lines + 2 bays × 4 lines
        assertEquals(nInt, m.supports.size)
        assertTrue(m.roles.values.count { it == MemberRole.PLINTH_BEAM } == 3 * 3 + 4 * 2)
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        assertTrue(res.isNotEmpty())
    }
}
