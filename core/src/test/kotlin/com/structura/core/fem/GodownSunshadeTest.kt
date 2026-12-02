package com.structura.core.fem

import com.structura.core.rcc.Sunshade
import com.structura.core.viz.ModelScenes
import com.structura.core.viz.Scene3D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GodownSunshadeTest {
    @Test
    fun sunshadeDesign() {
        val r = Sunshade.design(600.0, 230.0, 25.0)
        assertTrue(r.ok)
        assertEquals(110.0, r.tRoot, 1e-9)                         // d ≥ 600/7 = 86 → 86 + 20 + 4 → 110
        // wu = 1.5(25·0.0925 + 0.5 + 0.75) = 5.34 kN/m²; Mu = 5.34·0.36/2 = 0.96 kN·m/m
        assertEquals(0.96, r.mu, 0.01)
        assertTrue(r.spacing <= 3 * r.d && r.spacing <= 300)
    }

    @Test
    fun godownModelLoadsAndScene() {
        val m = Godown.build(Godown.Input(span = 12.0, bays = 4, bay = 5.0, eaves = 6.0))
        assertEquals(16, m.supports.size)                          // 10 columns + 2 × 3 gable wind posts @ 3 m
        val a = m.arch!!
        assertEquals(2.4, a.rise, 1e-9)
        val eaves = ArchRoofLoads.eaves(m, a)
        assertEquals(8, eaves.size)                                // 4 bays × 2 sides
        val loaded = SlabSystem.withSlabLoads(m)
        val l = ArchRoofLoads.perEave(a)
        assertTrue(l.vLL > 0 && l.hDL > 0)
        // live: curved roof rule 0.75 − 0.52(h/l)² = 0.729 kN/m² × 12/2 = 4.375 kN/m per eave
        assertEquals(4.375, l.vLL, 0.01)
        assertTrue(loaded.memberLoads.size >= m.memberLoads.size + 8 * 4)
        val res = FrameSolver.analyseAll(loaded, LoadCombination.forModel(loaded.loadCases))
        val rcc = RccModelDesign.design(loaded, res)
        val f = RccModelDesign.designFootings(loaded, res)
        assertEquals(16, f.size)
        val sc = ModelScenes.build(m, rcc, f)
        assertTrue(sc.stages.any { it.startsWith("Arch roof") })
        // footings are founded 1.5 m below the support node, with a pedestal and PCC bed
        val solids = sc.items.filterIsInstance<Scene3D.Solid>()
        assertTrue(solids.any { s -> s.faces.flatten().minOf { it.z } < -1.5 + 1e-6 })
        // tied arch: no thrust
        assertEquals(0.0, ArchRoofLoads.perEave(a.copy(tied = true)).hDL, 1e-12)
    }

    @Test
    fun sunshadeOnLintel() {
        var m = Benchmarks.building()
        val beams = ModelOps.beams(m)
        val one = setOf(beams.first())
        m = ModelOps.setSunshade(m, one, 0.6)
        assertEquals(MemberRole.LINTEL, m.roles[one.first()])
        val loaded = SlabSystem.withSlabLoads(m)
        assertEquals(2, loaded.memberLoads.size - m.memberLoads.size)
        val res = FrameSolver.analyseAll(loaded, LoadCombination.forModel(loaded.loadCases))
        val d = RccModelDesign.design(loaded, res).first { it.member == one.first() }
        assertTrue(d.checks.any { it.item.startsWith("Sunshade") } && d.checks.any { it.item.startsWith("Lintel torsion") })
        val sc = ModelScenes.build(m, null, null)
        assertTrue(sc.stages.contains("Lintels and sunshades"))
        assertTrue(com.structura.core.drawing.SunshadeDetailer.detail(Sunshade.design(600.0), 230.0, 300.0).views.size == 2)
    }
}

class GodownSheetGutterTest {
    @Test
    fun sheetGutterAndUplift() {
        val m = Godown.build(Godown.Input(span = 12.0, bays = 4, bay = 5.0, eaves = 6.0))
        val a = m.arch!!
        assertEquals(0.25, a.gutterW, 1e-9)                          // 450 beam − 2 × 100 upstands
        // wind: pd = 0.81·0.6·(44·k2)², uplift = (0.633 + 0.2)·pd·L/2
        val up = ArchRoofLoads.uplift(a)
        assertEquals((1.9 / 3 + 0.2) * ArchRoofLoads.windPressure(a) * 6.0, up, 1e-9)
        val loaded = SlabSystem.withSlabLoads(m)
        assertTrue(LoadCase.WL in loaded.loadCases)
        val sheet = ArchRoofLoads.sheet(a)
        assertTrue(sheet.maxUtil > 0 && sheet.thrust > 0)
        val g = com.structura.core.rcc.Gutter.forArch(a, 450.0)
        assertTrue(g.ok)
        assertTrue(g.outlets >= 2)
        assertTrue(g.capacity >= g.qOutlet / 2 - 1e-9 && g.spacing <= 300)
        // 250 × 200 water channel at 1:200 — Manning by hand
        val ar = 0.25 * 0.2; val r = ar / (0.25 + 0.4)
        assertEquals(ar * Math.pow(r, 2.0 / 3) * Math.sqrt(1.0 / 200) / 0.013, com.structura.core.rcc.Gutter.capacity(0.25, 0.2), 1e-12)
        assertEquals(2, com.structura.core.drawing.GutterDetailer.detail(g, 600.0).views.size)
        val sc = ModelScenes.build(m, null, null)
        assertTrue(sc.items.filterIsInstance<Scene3D.Solid>().count { it.mat == Scene3D.Mat.MASONRY } > 20)
    }
}

class GodownGableReportTest {
    @Test
    fun gablePostsWallAndReport() {
        val m = Godown.build(Godown.Input(span = 12.0, bays = 4, bay = 5.0, eaves = 6.0))
        val wl = m.memberLoads.filter { it.case == LoadCase.WY && it.dir == LoadDir.GLOBAL_Y }
        assertEquals(6, wl.size)
        val pd = Godown.gablePressure(m.arch!!)
        assertEquals(1.0 * pd * 3.0, wl.maxOf { it.w }, 1e-9)        // windward, tributary 12/4 = 3 m
        val g = Godown.gableWall(m)
        val panel = g.first { it.item == "Gable panel flexure" }
        // M = p s²/12 with s = 3 m; σ = M/(t²/6)
        val sigma = pd * 9 / 12 * 1e6 / (1000 * 230.0 * 230 / 6)
        assertTrue(panel.value.contains(String.format(java.util.Locale.US, "%.3f", sigma)))
        assertEquals(com.structura.core.rcc.Status.PASS, panel.status)
        val loaded = SlabSystem.withSlabLoads(m)
        val res = FrameSolver.analyseAll(loaded, LoadCombination.forModel(loaded.loadCases))
        val rcc = RccModelDesign.design(loaded, res)
        val st = com.structura.core.steel.SteelModelCheck.check(loaded, res)
        val f = RccModelDesign.designFootings(loaded, res)
        val v = Validation.run(loaded, res, rcc, st, f, emptyList())
        val gut = com.structura.core.rcc.Gutter.forArch(m.arch!!, 450.0)
        val doc = ProjectReport.build(loaded, res, rcc, st, f, v, gutter = gut)
        val text = doc.blocks.filterIsInstance<com.structura.core.report.ReportDoc.Block.Heading>().map { it.text }
        assertTrue(text.any { it.startsWith("Arch roof") } && text.any { it.startsWith("Detailing rules") })
    }
}


class LateralApplyTest {
    @Test
    fun windDirectionsAndUplift() {
        val m = Benchmarks.building()
        val wx = LateralApply.wind(m, 44.0, 2, 1.2, 0).model
        val wy = LateralApply.wind(wx, 44.0, 2, 1.2, 1).model
        assertTrue(LoadCase.WL in wy.loadCases && LoadCase.WY in wy.loadCases)
        val combos = LoadCombination.forModel(wy.loadCases)
        assertEquals(1 + 12, combos.size)                                    // 1.5(DL+LL) + 6 per direction
        assertTrue(combos.none { (it.factors[LoadCase.WL] ?: 0.0) != 0.0 && (it.factors[LoadCase.WY] ?: 0.0) != 0.0 })
        val s = LateralApply.seismic(m, 0.16, com.structura.core.fem.Seismic.Soil.II, 1.0, 5.0).model
        assertTrue(LoadCase.EX in s.loadCases && LoadCase.EY in s.loadCases)
        assertEquals(0, LateralApply.remove(wy).nodalLoads.count { it.case == LoadCase.WL || it.case == LoadCase.WY })
        // godown: uplift WU appears in every wind combination with a positive factor
        val g = SlabSystem.withSlabLoads(Godown.build(Godown.Input()))
        val gc = LoadCombination.forModel(g.loadCases).filter { c -> c.factors.keys.any { it == LoadCase.WL || it == LoadCase.WY } }
        assertTrue(gc.isNotEmpty() && gc.all { (it.factors[LoadCase.WU] ?: 0.0) > 0 })
        val gr = FrameSolver.analyseAll(g, LoadCombination.forModel(g.loadCases))
        assertTrue(RccModelDesign.designFootings(g, gr).all { it.ok })          // small post pads enlarged until Ld develops
        assertTrue(RccModelDesign.design(g, gr).all { it.ok })
    }
}
