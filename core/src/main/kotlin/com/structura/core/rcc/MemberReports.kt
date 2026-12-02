package com.structura.core.rcc

import com.structura.core.drawing.BeamDetailer
import com.structura.core.drawing.ColumnDetailer
import com.structura.core.drawing.FootingDetailer
import com.structura.core.report.DrawingFigure
import com.structura.core.report.ReportDoc

/** PDF-ready reports for the single-member designers, each with its detail drawing and bar bending schedule. */
object MemberReports {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

    private fun bbs(rb: ReportDoc.Builder, rows: List<BbsRow>) {
        rb.h("Bar bending schedule (IS 2502, unit mass d²/162 kg/m)")
        rb.table(listOf("Mark", "Description", "φ", "No.", "Shape", "Cut length (mm)", "Weight (kg)"),
            rows.map { listOf(it.mark, it.description, f0(it.dia), it.count.toString(), it.shape, f0(it.cutLength), f2(it.weight)) } +
                listOf(listOf("", "Total", "", "", "", "", f2(rows.sumOf { it.weight }))),
            listOf(0.6f, 2.6f, 0.5f, 0.5f, 1.2f, 1.1f, 0.9f))
    }

    fun column(inp: ColumnInput, res: ColumnResult, title: String = "RCC column"): ReportDoc {
        val dwg = ColumnDetailer.detail(inp, res)
        val rb = ReportDoc.Builder("$title ${f0(inp.b)} × ${f0(inp.d)} — design and detail", "IS 456:2000 · limit state method · Cl. 25, 26.5.3, 39")
        rb.h("1. Data").kv(
            "Section" to "${f0(inp.b)} × ${f0(inp.d)} mm, clear cover ${f0(inp.clearCover)} mm",
            "Materials" to "M${f0(inp.fck)}, Fe${f0(inp.fy)}",
            "Loads (factored)" to "Pu ${f1(inp.pu)} kN, Mux ${f1(inp.mux)} kN·m, Muy ${f1(inp.muy)} kN·m",
            "Unsupported length" to "${f0(inp.unsupportedLength)} mm, k = ${inp.kx} / ${inp.ky} (Table 28)",
            "Reinforcement" to "${2 * inp.nb + 2 * inp.nd - 4}-φ${f0(inp.barDia)} (Asc ${f0(res.asc)} mm²), ties φ${f0(inp.tieDia)} @ ${f0(res.tiePitch)}",
        )
        rb.h("2. Calculation").steps(res.steps)
        rb.h("3. Checks").checks(res.checks)
        rb.p("Result: interaction ${f3(res.interaction)} — " + if (res.isSafe) "the column is adequate." else "revise the section or reinforcement.")
        rb.h("4. Detail drawing")
        DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.steps(DrawingFigure.notes(dwg))
        bbs(rb, BarBendingSchedule.column(inp, res))
        return rb.build()
    }

    fun footing(inp: FootingInput, res: FootingResult, title: String = "Isolated footing"): ReportDoc {
        val dwg = FootingDetailer.detail(inp, res)
        val rb = ReportDoc.Builder("$title ${f0(res.lengthL)} × ${f0(res.widthB)} × ${f0(res.depth)} — design and detail", "IS 456:2000 · Cl. 34 · limit state method")
        rb.h("1. Data").kv(
            "Column" to "${f0(inp.colB)} × ${f0(inp.colD)} mm",
            "Loads" to "P ${f1(inp.serviceLoad)} kN (service), Pu ${f1(inp.factoredLoad)} kN" +
                (if (inp.momentL != 0.0 || inp.momentB != 0.0) ", M ${f1(inp.momentL)} / ${f1(inp.momentB)} kN·m" else ""),
            "Soil" to "SBC ${f0(inp.sbc)} kN/m² (self-weight allowance ${f0(100 * inp.selfWeightAllowance)} %)",
            "Materials" to "M${f0(inp.fck)}, Fe${f0(inp.fy)}, cover ${f0(inp.clearCover)} mm",
            "Result" to "${f0(res.lengthL)} × ${f0(res.widthB)} mm, D ${f0(res.depth)} mm (d ${f0(res.d)}), ${res.barsL}-φ${f0(inp.barDia)} @ ${f0(res.spacingL)} ∥ L, ${res.barsB}-φ${f0(inp.barDia)} @ ${f0(res.spacingB)} ∥ B",
        )
        rb.h("2. Calculation").steps(res.steps)
        rb.h("3. Checks").checks(res.checks)
        rb.p("Result: " + if (res.isSafe) "the footing is adequate." else "revise the footing.")
        rb.h("4. Detail drawing")
        DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.steps(DrawingFigure.notes(dwg))
        bbs(rb, BarBendingSchedule.footing(inp, res))
        return rb.build()
    }

    fun slab(inp: SlabInput, res: SlabResult, continuous: List<Boolean> = List(4) { false }, title: String = "RCC slab"): ReportDoc {
        val dwg = com.structura.core.drawing.SlabDetailer.detail(inp, res, continuous)
        val rb = ReportDoc.Builder("$title ${f2(inp.lx)} × ${f2(inp.ly)} m, D ${f0(inp.thickness)} — design and detail", "IS 456:2000 · Annex D · Cl. 24, 26")
        rb.h("1. Data").kv(
            "Panel" to "${f2(inp.lx)} × ${f2(inp.ly)} m (ly/lx ${f2(inp.ly / inp.lx)}), ${inp.type.label}" + if (inp.twoWay) ", ${inp.edgeCase.label}" else "",
            "Thickness / cover" to "${f0(inp.thickness)} mm / ${f0(inp.clearCover)} mm",
            "Loads" to "self-weight ${f2(25 * inp.thickness / 1000)} + finishes ${f2(inp.finishes)} + live ${f2(inp.liveLoad)} kN/m² → wu ${f2(res.wu)} kN/m²",
            "Materials" to "M${f0(inp.fck)}, Fe${f0(inp.fy)}",
            "Steel" to "φ${f0(inp.barDia)} @ ${f0(res.spacingX)} (short), @ ${f0(res.spacingY)} (long)",
        )
        rb.h("2. Calculation").steps(res.steps)
        rb.h("3. Checks").checks(res.checks)
        rb.p("Result: " + if (res.isSafe) "the slab is adequate." else "revise the slab.")
        rb.h("4. Detail drawing")
        DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.steps(DrawingFigure.notes(dwg))
        bbs(rb, BarBendingSchedule.slab(inp, res))
        return rb.build()
    }

    fun beam(inp: BeamInput, res: BeamResult, title: String = "RCC beam", opt: BeamDetailer.Options = BeamDetailer.Options()): ReportDoc {
        val dwg = BeamDetailer.detail(inp, res, opt)
        val rb = ReportDoc.Builder("$title ${f0(inp.widthB)} × ${f0(inp.overallDepthD)} — design and detail", "IS 456:2000 · Cl. 23.2, 26, 38, 40, 41")
        rb.h("1. Data").kv(
            "Section" to "${f0(inp.widthB)} × ${f0(inp.overallDepthD)} mm, cover ${f0(inp.clearCover)} mm",
            "Span / support" to "${f0(inp.effectiveSpan)} mm, ${inp.support.label.lowercase()}",
            "Materials" to "M${f0(inp.fck)}, Fe${f0(inp.fy)}",
            "Factored actions" to "Mu ${f1(inp.factoredMoment)} kN·m, Vu ${f1(inp.factoredShear)} kN",
            "Reinforcement" to "tension ${res.tensionBars}" + (res.compressionBars?.let { ", compression $it" } ?: "") + (res.stirrupSpacing?.let { ", φ${f0(inp.stirrupDia)} stirrups @ ${f0(it)}" } ?: ""),
        )
        rb.h("2. Calculation").steps(res.steps)
        rb.h("3. Checks").checks(res.checks)
        rb.h("4. Detail drawing")
        DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.h("5. Detailing — SP 34 / IS 13920").steps(DrawingFigure.notes(dwg))
        bbs(rb, BarBendingSchedule.beam(inp, res, opt.supportWidth, "Beam", opt.endA, opt.endB, opt.topAtSupport, opt.ductile))
        return rb.build()
    }

    fun steelBasePlate(bp: com.structura.core.steel.SteelDetailing.BasePlate, sec: com.structura.core.steel.SteelSection): ReportDoc {
        val dwg = com.structura.core.drawing.SteelDetailer.basePlate(bp, sec)
        val rb = ReportDoc.Builder("Steel column base — ${sec.name} (M${bp.member}, N${bp.node})", "IS 800:2007 · Cl. 7.4, 10.2, 10.3 · SP 6(1)")
        rb.h("1. Data").kv("Column" to sec.name, "Actions" to "Pu ${f1(bp.pu)} kN, Mu ${f1(bp.mu)} kN·m", "Result" to bp.summary)
        rb.h("2. Calculation").steps(bp.steps)
        rb.h("3. Checks").checks(bp.checks)
        rb.h("4. Detail drawing"); DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.h("5. Detailing notes").steps(com.structura.core.steel.SteelDetailing.notes)
        return rb.build()
    }

    fun steelCleat(c: com.structura.core.steel.SteelDetailing.Cleat, sec: com.structura.core.steel.SteelSection): ReportDoc {
        val dwg = com.structura.core.drawing.SteelDetailer.cleat(c, sec)
        val rb = ReportDoc.Builder("Beam-end connection — ${sec.name} (M${c.member} at N${c.node})", "IS 800:2007 · Cl. 10.2, 10.3, 8.4 · SP 6(1)")
        rb.h("1. Data").kv("Beam" to sec.name, "End shear Vu" to "${f1(c.vu)} kN", "Connection" to c.summary,
            "Bolt layout" to "pitch ${f0(c.pitch)}, end ${f0(c.edge)}, back mark ${f0(c.gauge)} mm")
        rb.h("2. Checks").checks(c.checks)
        rb.h("3. Detail drawing"); DrawingFigure.all(dwg).forEach { rb.fig(it) }
        rb.h("4. Detailing notes").steps(com.structura.core.steel.SteelDetailing.notes)
        return rb.build()
    }

    fun sunshade(r: Sunshade.Result, lintelB: Double, lintelD: Double, lintel: String = ""): ReportDoc {
        val dwg = com.structura.core.drawing.SunshadeDetailer.detail(r, lintelB, lintelD)
        val rb = ReportDoc.Builder("Lintel with sunshade (chajja) — projection ${f0(r.projection)} mm", "IS 456:2000 · Cl. 23.2, 26, 40, 41 · SP 34")
        rb.h("1. Data").kv("Lintel" to "${f0(lintelB)} × ${f0(lintelD)} mm $lintel", "Sunshade" to r.summary,
            "Loads" to "finishes ${f1(Sunshade.FINISH)}, live ${f2(Sunshade.LIVE)} kN/m² (IS 875-2)")
        rb.h("2. Calculation").steps(r.steps)
        rb.h("3. Checks").checks(r.checks)
        rb.h("4. Detail drawing"); DrawingFigure.all(dwg).forEach { rb.fig(it) }
        return rb.build()
    }

    fun gutter(g: Gutter.Result, beamD: Double): ReportDoc {
        val dwg = com.structura.core.drawing.GutterDetailer.detail(g, beamD)
        val rb = ReportDoc.Builder("RCC eave gutter — ${f0(g.w)} × ${f0(g.h)} mm", "IS 456 · IS 3370-2 · SP 34 · NBC Part 9")
        rb.h("1. Data").kv("Gutter" to g.summary)
        rb.h("2. Calculation").steps(g.steps)
        rb.h("3. Checks").checks(g.checks)
        rb.h("4. Detail drawing"); DrawingFigure.all(dwg).forEach { rb.fig(it) }
        return rb.build()
    }
}
