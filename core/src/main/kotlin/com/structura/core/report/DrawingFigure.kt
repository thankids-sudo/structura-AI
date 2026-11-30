package com.structura.core.report

import com.structura.core.drawing.Drawing
import com.structura.core.drawing.Layer
import com.structura.core.drawing.Prim
import com.structura.core.drawing.View
import kotlin.math.cos
import kotlin.math.sin

/** Turns detail-drawing views into report figures (B&W: rebar heavy, concrete medium, dims / hatch light, centre lines dashed). */
object DrawingFigure {
    fun of(v: View, caption: String = v.title, heightPt: Float = 230f): ReportDoc.Block.Figure {
        val lines = ArrayList<ReportDoc.FLine>(); val texts = ArrayList<ReportDoc.FText>()
        fun w(l: Layer) = when (l) { Layer.REBAR -> 3; Layer.CONCRETE, Layer.STEEL -> 2; else -> 1 }
        for (p in v.wcsPrims()) when (p) {
            is Prim.Line -> lines += ReportDoc.FLine(p.a.x, p.a.y, p.b.x, p.b.y, w(p.layer), p.layer == Layer.CENTER)
            is Prim.Circle -> {
                val n = if (p.filled) 8 else 16
                for (k in 0 until n) {
                    val t0 = 2 * Math.PI * k / n; val t1 = 2 * Math.PI * (k + 1) / n
                    lines += ReportDoc.FLine(p.c.x + p.r * cos(t0), p.c.y + p.r * sin(t0), p.c.x + p.r * cos(t1), p.c.y + p.r * sin(t1), w(p.layer))
                    if (p.filled) lines += ReportDoc.FLine(p.c.x, p.c.y, p.c.x + p.r * cos(t0), p.c.y + p.r * sin(t0), w(p.layer))
                }
            }
            is Prim.Text -> if (p.rotationDeg == 0.0 || p.rotationDeg == 90.0) texts += ReportDoc.FText(
                if (p.centered) p.at.x - p.height * 0.28 * p.text.length else p.at.x, p.at.y, p.text, 6.5f)
        }
        return ReportDoc.Block.Figure(caption, lines, texts, heightPt)
    }

    fun all(d: Drawing, heightPt: Float = 230f) = d.views.filter { it.title != "NOTES" }.map { of(it, "${d.title} — ${it.title.lowercase()}", heightPt) }
    fun notes(d: Drawing): List<String> = d.views.firstOrNull { it.title == "NOTES" }?.prims?.filterIsInstance<Prim.Text>()?.drop(1)?.map { it.text } ?: emptyList()
}
