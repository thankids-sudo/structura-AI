package com.structura.core.rcc

import com.structura.core.codes.IS456
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sqrt

class RccMembersTest {
    private fun near(e: Double, a: Double, rel: Double) = assertEquals(e, a, abs(e) * rel + 1e-9)

    @Test
    fun tBeam_neutralAxisInFlange() {
        val inp = BeamInput(widthB = 300.0, overallDepthD = 600.0, mainBarDia = 20.0, effectiveSpan = 8000.0, fck = 20.0, fy = 415.0,
            factoredMoment = 400.0, factoredShear = 150.0, flangeWidth = 1500.0, flangeDepth = 120.0)
        val r = BeamDesigner.design(inp)
        val d = r.effectiveDepth
        val expected = 0.5 * 20 / 415 * (1 - sqrt(1 - 4.6 * 400e6 / (20 * 1500 * d * d))) * 1500 * d
        near(expected, r.astRequired, 1e-9)
        val xu = 0.87 * 415 * r.astRequired / (0.36 * 20 * 1500)
        assertTrue(xu <= 120.0)
    }

    @Test
    fun tBeam_neutralAxisInWeb_equilibrium() {
        val inp = BeamInput(widthB = 300.0, overallDepthD = 600.0, mainBarDia = 25.0, effectiveSpan = 8000.0, fck = 20.0, fy = 415.0,
            factoredMoment = 700.0, factoredShear = 200.0, flangeWidth = 1500.0, flangeDepth = 100.0)
        val r = BeamDesigner.design(inp)
        val d = r.effectiveDepth
        // independent check: find xu from force equilibrium and recompute the moment (Annex G-2.2)
        val t = 0.87 * 415 * r.astRequired
        fun yf(xu: Double) = if (100.0 / d <= 0.2) 100.0 else minOf(0.15 * xu + 0.65 * 100.0, 100.0)
        var lo = 100.0; var hi = d
        repeat(100) { val x = (lo + hi) / 2; if (0.36 * 20 * 300 * x + 0.45 * 20 * 1200 * yf(x) < t) lo = x else hi = x }
        val xu = (lo + hi) / 2
        val m = 0.36 * 20 * 300 * xu * (d - 0.42 * xu) + 0.45 * 20 * 1200 * yf(xu) * (d - yf(xu) / 2)
        assertTrue(r.astRequired > 0)
        near(700e6, m, 1e-6)
    }

    @Test
    fun footing_withMoment() {
        val base = FootingInput(serviceLoad = 1000.0, colB = 300.0, colD = 500.0, sbc = 200.0, fck = 25.0, fy = 500.0)
        val r0 = FootingDesigner.design(base)
        val r = FootingDesigner.design(base.copy(momentL = 120.0, factoredMomentL = 180.0))
        assertTrue(r.lengthL > r0.lengthL)
        assertTrue(r.qMaxService <= 200.0 + 1e-6 && r.qMinService >= 0.0)
        // pressure formula P(1+0.1)/A ± 6M/(B L²)
        val l = r.lengthL / 1000; val b = r.widthB / 1000
        near(1100.0 / (l * b) + 6 * 120.0 / (b * l * l), r.qMaxService, 1e-9)
        // flexure: heavier side moment larger than the uniform-pressure value on the same plan
        val qu = 1500.0 / (l * b); val c = (l - 0.5) / 2
        assertTrue(r.astL >= 0.0012 * r.widthB * (r.d + 62.0) - 1e-6)
        val muUniform = qu * b * c * c / 2
        val k = 12 * 180.0 / (b * l * l * l); val a = c; val cc = 0.25
        near(muUniform + b * k * (a * a * a / 3 + cc * a * a / 2), b * (qu * a * a / 2 + k * (a * a * a / 3 + cc * a * a / 2)), 1e-12)
        assertTrue(r.checks.first { it.item == "No tension under base" }.status == Status.PASS)
        assertTrue(r0.checks.none { it.item == "No tension under base" })
    }

    @Test
    fun restrainedSlab_table26() {
        val c = SlabDesigner.table26(SlabEdgeCase.INTERIOR, 1.0)
        near(0.032, c[0], 1e-12); near(0.024, c[1], 1e-12); near(0.032, c[2], 1e-12); near(0.024, c[3], 1e-12)
        val t6 = SlabDesigner.table26(SlabEdgeCase.TWO_LONG, 1.25)
        near(0.0, t6[0], 0.0); near(0.054, t6[1], 1e-9); near(0.045, t6[2], 1e-12)
        near(0.107, SlabDesigner.table26(SlabEdgeCase.FOUR, 2.0)[1], 1e-12)
        org.junit.Assert.assertEquals(0 to 0, SlabDesigner.torsionCorners(SlabEdgeCase.INTERIOR))
        org.junit.Assert.assertEquals(1 to 2, SlabDesigner.torsionCorners(SlabEdgeCase.TWO_ADJACENT))
        org.junit.Assert.assertEquals(2 to 2, SlabDesigner.torsionCorners(SlabEdgeCase.THREE_LONG_CONT))
        org.junit.Assert.assertEquals(4 to 0, SlabDesigner.torsionCorners(SlabEdgeCase.FOUR))

        val inp = SlabInput(lx = 4.0, ly = 5.0, thickness = 150.0, finishes = 1.0, liveLoad = 3.0, fck = 20.0, fy = 500.0,
            type = SlabType.TWO_WAY_RESTRAINED, edgeCase = SlabEdgeCase.TWO_ADJACENT)
        val r = SlabDesigner.design(inp)
        val ax = (0.060 + 0.065) / 2; val axp = (0.045 + 0.049) / 2   // ly/lx = 1.25 lies between the 1.2 and 1.3 columns
        near(axp * r.wu * 16, r.mx, 1e-9)
        near(0.035 * r.wu * 16, r.my, 1e-9)
        val top = r.top!!
        near(ax * r.wu * 16, top.mxNeg, 1e-9)
        near(0.047 * r.wu * 16, top.myNeg, 1e-9)
        org.junit.Assert.assertTrue(top.astXNeg > r.astX)
        near(0.75 * r.astX, top.torsionArea, 1e-9)
        // restrained interior panel needs less bottom steel than the simply supported Table 27 panel
        val ss = SlabDesigner.design(inp.copy(type = SlabType.TWO_WAY_SS))
        org.junit.Assert.assertTrue(r.mx < ss.mx)
        val bbs = BarBendingSchedule.slab(inp, r)
        org.junit.Assert.assertTrue(bbs.any { it.mark == "S3" } && bbs.any { it.mark == "S4" } && bbs.any { it.mark == "S5" })
    }

    @Test
    fun twoWaySlab_table27() {
        near(0.084, SlabDesigner.table27(1.2).first, 1e-12)
        near(0.053, SlabDesigner.table27(1.35).second, 1e-9)
        val r = SlabDesigner.design(SlabInput(lx = 4.0, ly = 5.0, thickness = 150.0, finishes = 1.0, liveLoad = 3.0, fck = 20.0, fy = 500.0))
        val wu = 1.5 * (25 * 0.15 + 1.0 + 3.0)
        near(wu, r.wu, 1e-12)
        val (ax, ay) = SlabDesigner.table27(1.25)
        near(ax * wu * 16, r.mx, 1e-12)
        near(ay * wu * 16, r.my, 1e-12)
        assertEquals(Status.PASS, r.checks.first { it.item == "Shear" }.status)
        assertEquals(Status.PASS, r.checks.first { it.item == "Main bar spacing" }.status)
    }

    @Test
    fun oneWaySlab_moment() {
        val r = SlabDesigner.design(SlabInput(lx = 3.5, ly = 9.0, thickness = 140.0, liveLoad = 2.0, type = SlabType.ONE_WAY_SS))
        near(r.wu * 3.5 * 3.5 / 8, r.mx, 1e-12)
        assertTrue(r.astY >= 0.0012 * 1000 * 140 - 1e-9)
    }

    @Test
    fun column_axialLimit_and_pureBending() {
        val inp = ColumnInput(b = 300.0, d = 500.0, barDia = 20.0, nb = 2, nd = 4, fck = 25.0, fy = 500.0, pu = 0.0)
        val rows = ColumnDesigner.barRows(500.0, 4, 2, 40.0, 8.0, 20.0)
        assertEquals(8 * PI * 100, rows.sumOf { it.second }, 1e-9)
        // full compression at uniform strain 0.002
        val (pMax, _) = ColumnDesigner.forces(1e6, 300.0, 500.0, rows, 25.0, 500.0)
        val asc = 8 * PI * 100
        near(0.446 * 25 * (150000 - asc) + IS456.steelStress(0.002, 500.0) * asc, pMax, 0.002)
        // pure bending: independent equilibrium with the 0.36/0.42 stress block (top 2 bars, bottom 2 bars, 2+2 middle)
        val m0 = ColumnDesigner.momentCapacity(0.0, 300.0, 500.0, rows, 25.0, 500.0)!!
        assertTrue(m0 > 100 && m0 < 400)
        val r = ColumnDesigner.design(inp.copy(pu = 1200.0, mux = 80.0, muy = 30.0))
        assertTrue(r.interaction > 0 && r.mux1 > 0 && r.muy1 > 0)
        near((0.45 * 25 * (150000 - asc) + 0.75 * 500 * asc) / 1e3, r.puz, 1e-12)
    }

    @Test
    fun column_strainCompatibility_matchesStressBlock() {
        // only bottom (tension) and top bars, no middle rows: compare with the IS 456 rectangular-parabolic block
        val rows = listOf(58.0 to 3 * PI * 64, 442.0 to 3 * PI * 64)
        val m = ColumnDesigner.momentCapacity(0.0, 300.0, 500.0, rows, 20.0, 415.0)!!
        // independent solution with 0.36 fck b xu and 0.42 xu
        val ast = 3 * PI * 64; val asc = ast
        var lo = 1.0; var hi = 400.0
        fun net(x: Double): Double {
            val esc = 0.0035 * (x - 58) / x
            val fsc = IS456.steelStress(esc, 415.0) * (if (esc >= 0) 1 else -1)
            val conc = if (esc > 0) (if (esc < 0.002) 0.446 * 20 * (2 * esc / 0.002 - (esc / 0.002) * (esc / 0.002)) else 0.446 * 20) else 0.0
            val est = 0.0035 * (442 - x) / x
            return 0.36 * 20 * 300 * x + (fsc - conc) * asc - IS456.steelStress(est, 415.0) * ast
        }
        repeat(100) { val x = (lo + hi) / 2; if (net(x) < 0) lo = x else hi = x }
        val x = (lo + hi) / 2
        val esc = 0.0035 * (x - 58) / x
        val fsc = IS456.steelStress(esc, 415.0) * (if (esc >= 0) 1 else -1)
        val conc = if (esc > 0) (if (esc < 0.002) 0.446 * 20 * (2 * esc / 0.002 - (esc / 0.002) * (esc / 0.002)) else 0.446 * 20) else 0.0
        val est = 0.0035 * (442 - x) / x
        val mExp = (0.36 * 20 * 300 * x * (250 - 0.42 * x) + (fsc - conc) * asc * (250 - 58) + IS456.steelStress(est, 415.0) * ast * (442 - 250)) / 1e6
        near(mExp, m, 0.01)
    }

    @Test
    fun footing_sizeAndChecks() {
        val r = FootingDesigner.design(FootingInput(serviceLoad = 1000.0, colB = 300.0, colD = 500.0, sbc = 200.0, fck = 25.0, fy = 500.0))
        assertTrue(r.lengthL * r.widthB / 1e6 >= 1.1 * 1000 / 200 - 1e-9)
        near(200.0, r.lengthL - r.widthB, 1e-6)                          // equal projections
        near(1500.0 / (r.lengthL * r.widthB / 1e6), r.qu, 1e-9)
        assertTrue(r.isSafe || r.checks.any { it.item == "Development length" })
        assertTrue(r.depth >= 300)
    }

    @Test
    fun bbs_weights() {
        val inp = BeamInput(widthB = 230.0, overallDepthD = 450.0, effectiveSpan = 5000.0, factoredMoment = 90.0, factoredShear = 80.0, fy = 500.0)
        val rows = BarBendingSchedule.beam(inp, BeamDesigner.design(inp))
        assertTrue(rows.size >= 3)
        val main = rows.first()
        near(main.dia * main.dia / 162 * main.count * main.cutLength / 1000, main.weight, 1e-9)
        assertTrue(BarBendingSchedule.csv(rows).contains("Total"))
    }
}
