package com.structura.core.fem

import com.structura.core.drawing.ColumnDetailer
import com.structura.core.drawing.DxfWriter
import com.structura.core.drawing.FootingDetailer
import com.structura.core.drawing.Prim
import com.structura.core.rcc.BeamDesigner
import com.structura.core.rcc.BeamInput
import com.structura.core.rcc.ColumnDesigner
import com.structura.core.rcc.ColumnInput
import com.structura.core.rcc.FootingDesigner
import com.structura.core.rcc.FootingInput
import com.structura.core.rcc.MemberReports
import com.structura.core.report.ReportDoc
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DetailReportsTest {
    @Test
    fun columnDetail_andReport() {
        val inp = ColumnInput(300.0, 450.0, 40.0, 16.0, 3, 3, 8.0, 25.0, 500.0, 1200.0, 60.0, 30.0, 3000.0)
        val r = ColumnDesigner.design(inp)
        val d = ColumnDetailer.detail(inp, r)
        assertEquals(listOf("CROSS-SECTION", "ELEVATION", "NOTES"), d.views.map { it.title })
        val bars = d.views[0].prims.filterIsInstance<Prim.Circle>().count { it.filled }
        assertEquals(8, bars)                                              // 2·3 + 2·3 − 4
        assertTrue(DxfWriter.write(d).contains("S-REBAR"))
        val rep = MemberReports.column(inp, r)
        assertTrue(rep.blocks.count { it is ReportDoc.Block.Figure } >= 2)
        assertTrue(rep.blocks.any { it is ReportDoc.Block.Table })
    }

    @Test
    fun footingDetail_andReport() {
        val inp = FootingInput(1000.0, 1500.0, 300.0, 450.0, 200.0, 25.0, 500.0, 12.0)
        val r = FootingDesigner.design(inp)
        val d = FootingDetailer.detail(inp, r)
        assertEquals(listOf("PLAN", "SECTION A-A", "NOTES"), d.views.map { it.title })
        val meshLines = d.views[0].prims.filterIsInstance<Prim.Line>().count { it.layer == com.structura.core.drawing.Layer.REBAR }
        assertEquals(minOf(r.barsL, 40), meshLines)
        val rep = MemberReports.footing(inp, r)
        assertTrue(rep.blocks.count { it is ReportDoc.Block.Figure } >= 2)
        val beam = BeamInput(widthB = 300.0, overallDepthD = 500.0, effectiveSpan = 5000.0, fck = 25.0, fy = 500.0, factoredMoment = 120.0, factoredShear = 90.0)
        assertTrue(MemberReports.beam(beam, BeamDesigner.design(beam)).blocks.any { it is ReportDoc.Block.Figure })
    }
}
