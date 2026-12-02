package com.structura.core.fem

import com.structura.core.drawing.CircularColumnDetailer
import com.structura.core.drawing.FoundationDetailer
import com.structura.core.drawing.Layer
import com.structura.core.drawing.Prim
import com.structura.core.rcc.FoundationDesign
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoundationCircularDrawingTest {
    @Test
    fun slopedSteppedCombinedDrawings() {
        for (t in listOf(FootingType.SLOPED, FootingType.STEPPED)) {
            val r = FoundationDesign.isolated(1, t, 800.0, 1200.0, 0.0, 0.0, 300.0, 450.0, 200.0, 25.0, 500.0, 0.0, 0.0)
            val d = FoundationDetailer.detail(r, listOf(FoundationDetailer.Col(0.0, 450.0, 300.0)))
            assertEquals(listOf("PLAN", "SECTION A-A", "NOTES"), d.views.map { it.title })
            assertTrue(d.views[1].prims.filterIsInstance<Prim.Text>().any { "edge" in it.text || "step" in it.text })
        }
        val c = FoundationDesign.combined(1, 2, 600.0, 700.0, 900.0, 1050.0, 0.0, 0.0, 3.0, 0.0, 300.0 to 450.0, 300.0 to 450.0, 200.0, 25.0, 500.0)
        val d = FoundationDetailer.detail(c, listOf(FoundationDetailer.Col(-1500.0, 450.0, 300.0), FoundationDetailer.Col(1500.0, 450.0, 300.0)))
        assertTrue(d.views[0].prims.filterIsInstance<Prim.Text>().any { "c/c 3000" in it.text })
    }

    @Test
    fun circularColumn() {
        val d = CircularColumnDetailer.detail(450.0, 8, 16.0, 190.0, 2600.0, 25.0)
        assertEquals(8, d.views[0].prims.filterIsInstance<Prim.Circle>().count { it.layer == Layer.REBAR })
        assertTrue(d.views[1].prims.filterIsInstance<Prim.Line>().count { it.layer == Layer.STIRRUP } > 2600 / 190)
    }
}
