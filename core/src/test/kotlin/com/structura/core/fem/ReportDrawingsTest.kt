package com.structura.core.fem

import com.structura.core.drawing.JunctionDetailer
import com.structura.core.drawing.Layer
import com.structura.core.drawing.Prim
import com.structura.core.report.ReportDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportDrawingsTest {
    @Test
    fun junctionDrawings() {
        val d = JunctionDetailer.Data()
        val all = JunctionDetailer.all(d)
        assertEquals(5, all.size)
        all.forEach { dw -> assertTrue(dw.views.first().prims.filterIsInstance<Prim.Line>().count { it.layer == Layer.REBAR } >= 3) }
        // exterior joint: bottom bar leg = max(12φ, Ld + 10φ − 8φ − horizontal)
        val ext = all[0].views.last().prims.filterIsInstance<Prim.Text>().joinToString(" ") { it.text }
        assertTrue(ext.contains("IS 13920") && ext.contains(String.format(java.util.Locale.US, "%.0f", com.structura.core.rcc.Sp34.exteriorAnchorage(16.0, 25.0))))
    }

    @Test
    fun reportHasAllMemberDrawingsAndJunctions() {
        val m = Benchmarks.building()
        val res = FrameSolver.analyseAll(m, LoadCombination.forModel(m.loadCases))
        val rcc = RccModelDesign.design(m, res)
        val f = RccModelDesign.designFootings(m, res)
        val groups = MemberDrawings.groups(m, rcc, f)
        // every designed beam, column and footing appears in exactly one group
        val members = groups.filter { !it.mark.startsWith("F") }.flatMap { it.members }
        assertEquals(rcc.filter { it.nBot > 0 || it.nb > 0 }.map { it.member }.sorted(), members.sorted())
        assertEquals(f.map { it.node }.sorted(), groups.filter { it.mark.startsWith("F") }.flatMap { it.members }.sorted())
        val st = com.structura.core.steel.SteelModelCheck.check(m, res)
        val v = Validation.run(m, res, rcc, st, f, emptyList())
        val doc = ProjectReport.build(m, res, rcc, st, f, v)
        val heads = doc.blocks.filterIsInstance<ReportDoc.Block.Heading>().map { it.text }
        assertTrue(heads.any { it.startsWith("Member detail drawings") } && heads.any { it.startsWith("Junction details") })
        assertTrue(doc.blocks.count { it is ReportDoc.Block.Figure } >= groups.size + 5)
    }
}
