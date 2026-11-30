package com.structura.core.steel

import com.structura.core.drawing.DxfWriter
import com.structura.core.drawing.Layer
import com.structura.core.drawing.Prim
import com.structura.core.drawing.SteelDetailer
import com.structura.core.fem.FrameSolver
import com.structura.core.fem.Generators
import com.structura.core.fem.LoadCombination
import com.structura.core.fem.Material
import com.structura.core.rcc.MemberReports
import com.structura.core.rcc.Status
import com.structura.core.viz.ModelScenes
import com.structura.core.viz.Scene3D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SteelDetailingTest {
    private val col = SteelSection.library.first { it.name == "ISHB 200" }
    private val beam = SteelSection.library.first { it.name == "ISMB 300" }

    @Test
    fun boltRules() {
        assertEquals(22.0, SteelDetailing.holeDia(20.0), 1e-9)
        assertEquals(60.0, SteelDetailing.pitch(20.0), 1e-9)                 // 3d
        assertEquals(40.0, SteelDetailing.edge(20.0), 1e-9)                  // 1.7 × 22 = 37.4 → 40
        assertEquals(256.0, SteelDetailing.maxPitch(8.0), 1e-9)              // 32t
        assertEquals(40.0, SteelDetailing.angleGauge(75.0), 1e-9)            // SP 6(1) back mark
        // M20 4.6 single shear: 400 × 0.78 × 314.16 / (√3 × 1.25) = 45.3 kN
        assertEquals(45.3, SteelDetailing.shearValue(SteelDetailing.boltOptions[1], 1), 0.1)
    }

    @Test
    fun cleatAndBasePlate() {
        val c = SteelDetailing.cleat(1, 2, 120.0, beam, 410.0, 250.0)
        assertTrue(c.checks.none { it.status == Status.FAIL })
        assertTrue(c.length <= beam.depth - 2 * beam.tf - 2 * kotlin.math.max(beam.tf, 8.0))
        assertTrue(c.nWeb * kotlin.math.min(SteelDetailing.shearValue(c.bolts, 2), SteelDetailing.bearingValue(c.bolts, kotlin.math.min(beam.tw, 2 * c.tAngle), 410.0, c.edge, c.pitch)) >= 120.0)
        val b = SteelDetailing.basePlate(3, 1, 600.0, 20.0, col)
        assertTrue(b.checks.none { it.status == Status.FAIL })
        assertTrue(b.l >= col.depth + 200 && b.b >= col.width + 200 && b.t >= col.tf && b.nBolts >= 4)
        assertTrue(600e3 / (b.l * b.b) + 6 * 20e6 / (b.b * b.l * b.l) <= 0.6 * 25 + 1e-9)
        val d = SteelDetailer.basePlate(b, col)
        assertEquals(listOf("PLAN", "SECTION", "NOTES"), d.views.map { it.title })
        assertEquals(b.nBolts, d.views[0].prims.filterIsInstance<Prim.Circle>().count { it.layer == Layer.BOLT })
        assertTrue(DxfWriter.write(SteelDetailer.cleat(c, beam)).contains("S-BOLT"))
        assertTrue(MemberReports.steelCleat(c, beam).blocks.isNotEmpty())
    }

    @Test
    fun portalConnectionsIn3D() {
        val m = Generators.portalFrame(listOf(6.0), listOf(4.0), SteelModelCheck.femSection(col), SteelModelCheck.femSection(beam),
            Material.steel(250.0), beamUdl = 12.0, lateral = 10.0, liveUdl = 8.0)
        val res = FrameSolver.analyseAll(m, LoadCombination.isLimitState(true))
        val det = SteelDetailing.forModel(m, SteelModelCheck.check(m, res))
        assertEquals(2, det.bases.size)
        assertEquals(2, det.cleats.size)
        assertTrue(det.ok)
        val sc = ModelScenes.build(m, null, null, steelDet = det)
        assertTrue(sc.items.count { it is Scene3D.Solid } >= 3 * m.members.size + 2 * 4 + 2 * 2)
        assertTrue(sc.items.filterIsInstance<Scene3D.Bar>().count { it.steel } >= 2 * 4 + 2 * 2 * 3)
    }
}
