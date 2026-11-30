package com.structura.core.rcc

import com.structura.core.codes.IS456.Support
import com.structura.core.drawing.BeamDetailer
import com.structura.core.drawing.ColumnDetailer
import com.structura.core.drawing.Layer
import com.structura.core.drawing.Prim
import com.structura.core.fem.Benchmarks
import com.structura.core.fem.FrameSolver
import com.structura.core.fem.LoadCombination
import com.structura.core.fem.RccModelDesign
import com.structura.core.viz.ModelScenes
import com.structura.core.viz.Scene3D
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Sp34Test {
    @Test
    fun anchorageAndSpacingNumbers() {
        // Ld = φ·0.87fy/(4τbd) = 16 × 435 / (4 × 1.4 × 1.6) = 776.8 mm (M25, Fe500)
        assertEquals(776.8, Sp34.ld(16.0, 25.0, 500.0), 0.1)
        // exterior anchorage Ld + 10φ − 8φ
        assertEquals(776.8 + 32.0, Sp34.exteriorAnchorage(16.0, 25.0), 0.1)
        assertEquals(100.0, Sp34.beamHingeSpacing(450.0, 16.0), 1e-9)            // min(112.5, 128, 100)
        assertEquals(75.0, Sp34.confiningSpacing(300.0, 16.0), 1e-9)             // min(75, 96, 100)
        assertEquals(450.0, Sp34.confiningLength(450.0, 2550.0), 1e-9)           // max(450, 425, 450)
        assertEquals(75.0, Sp34.hookExtension(6.0), 1e-9)
        val links = Sp34.linkPositions(4000.0, 450.0, 200.0, 100.0, true, true)
        assertEquals(50.0, links[0], 1e-9)
        assertEquals(100.0, links[1] - links[0], 1e-9)                            // hinge zone
        assertTrue(links.zipWithNext().any { (a, b) -> b - a == 200.0 })          // general zone
        assertTrue(links.last() >= 3940.0)
        val ties = Sp34.columnTies(2550.0, 450.0, 75.0, 190.0)
        assertTrue(ties.count { it < 450 } >= 6 && ties.zipWithNext().any { (a, b) -> b - a == 190.0 })
    }

    @Test
    fun beamPlanCurtailment() {
        val p = Sp34.beamPlan(5000.0, 450.0, Sp34.End.EXTERIOR, Sp34.End.INTERIOR, 4, 16.0, 4, 16.0, 180.0, 25.0)
        assertEquals(2, p.nBotCont)                                                // ≥ half into the supports
        assertEquals(500.0, p.botStopA, 1e-9); assertEquals(750.0, p.botStopB, 1e-9)   // 0.1 l / 0.15 l
        assertEquals(750.0, p.topFirstB, 1e-9); assertEquals(1250.0, p.topSecondB, 1e-9) // 0.15 l / 0.25 l
        assertTrue(p.notes.any { "IS 13920" in it })
    }

    @Test
    fun detailsAndBbsFollowSp34() {
        val inp = BeamInput(widthB = 300.0, overallDepthD = 500.0, effectiveSpan = 5000.0, support = Support.CONTINUOUS, fck = 25.0, fy = 500.0, factoredMoment = 150.0, factoredShear = 120.0)
        val res = BeamDesigner.design(inp)
        val opt = BeamDetailer.Options(supportWidth = 400.0, endA = Sp34.End.EXTERIOR, endB = Sp34.End.INTERIOR, topAtSupport = BarArrangement(4, 16.0))
        val dwg = BeamDetailer.detail(inp, res, opt)
        val el = dwg.views.first { it.ucs.name == "ELEVATION" }
        val st = el.prims.filterIsInstance<Prim.Line>().filter { it.layer == Layer.STIRRUP }.map { it.a.x }.sorted()
        assertTrue(st[1] - st[0] <= 100.0 + 1e-6)                                  // hinge zone at the face
        assertTrue(dwg.views.last().prims.filterIsInstance<Prim.Text>().any { "SP 34" in it.text })
        val rows = BarBendingSchedule.beam(inp, res, 400.0, "B", Sp34.End.EXTERIOR, Sp34.End.INTERIOR, BarArrangement(4, 16.0), true)
        assertTrue(rows.any { it.mark == "A1" } && rows.any { it.description.contains("Extra top") })
        val links = rows.first { it.mark == "C" }
        assertTrue(links.count > (5000 - 400) / 200)
        // column: confinement zones and the joint hoops
        val ci = ColumnInput(300.0, 450.0, 40.0, 16.0, 3, 3, 8.0, 25.0, 500.0, 1200.0, 60.0, 30.0, 3000.0)
        val cr = ColumnDesigner.design(ci)
        val cd = ColumnDetailer.detail(ci, cr)
        val ties = cd.views[1].prims.filterIsInstance<Prim.Line>().count { it.layer == Layer.STIRRUP }
        assertTrue(ties > 3000 / cr.tiePitch + 5)
        assertEquals(3, BarBendingSchedule.column(ci, cr).size)
    }

    @Test
    fun sceneAnchorsBeamBarsAtJoints() {
        val m = Benchmarks.building()
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val rcc = RccModelDesign.design(m, res)
        val f = RccModelDesign.designFootings(m, res)
        val beam = rcc.first { it.nBot > 0 }
        val one = ModelScenes.build(m, rcc, f, setOf(beam.member))
        val bars = one.items.filterIsInstance<Scene3D.Bar>().filter { it.main }
        assertTrue(bars.any { it.pts.size >= 3 })                                  // 90° anchorage bends at an exterior joint
        val (eA, eB, w) = ModelScenes.beamJoints(m, m.members.first { it.id == beam.member })
        assertTrue(eA != Sp34.End.FREE && eB != Sp34.End.FREE && w > 200)
        val col = rcc.first { it.nb > 0 }
        val cs = ModelScenes.build(m, rcc, f, setOf(col.member))
        assertTrue(cs.items.filterIsInstance<Scene3D.Bar>().count { !it.main } > 15)
    }

    @Test
    fun slabAndFootingBarsInTheScene() {
        val m0 = Benchmarks.building()
        val top = m0.nodes.maxOf { it.z }
        val m = com.structura.core.fem.SlabSystem.addSlabs(m0, com.structura.core.fem.SlabSystem.bays(m0, top), 0.15, 2.0, 1.0, 25.0)
        val sd = com.structura.core.fem.SlabSystem.design(m)
        assertTrue(sd.isNotEmpty())
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val rcc = RccModelDesign.design(m, res)
        val f = RccModelDesign.designFootings(m, res)
        val without = ModelScenes.build(m, rcc, f).items.count { it is Scene3D.Bar }
        val with = ModelScenes.build(m, rcc, f, slabs = sd)
        assertTrue(with.items.count { it is Scene3D.Bar } > without + sd.size * 10)
        // footing mesh bars have legs turned up (4-point polylines)
        assertTrue(with.items.filterIsInstance<Scene3D.Bar>().count { it.pts.size == 4 } >= f.size)
    }
}
