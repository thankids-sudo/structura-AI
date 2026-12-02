package com.structura.core.drawing

import com.structura.core.rcc.Sp34
import kotlin.math.max
import kotlin.math.min

/**
 * Typical junction details to SP 34 / IS 13920 drawn with the project's own numbers (mm):
 *  1. Exterior beam–column joint — beam bars to the far face inside the column bars, 90° bends, anchorage Ld + 10φ − 8φ.
 *  2. Interior joint — beam bars continuous through the joint, extra top bars to 0.15 l / 0.25 l, hoops through the joint.
 *  3. Roof (top) exterior joint — column bars bent 12φ into the beam, beam top bars bent down into the column.
 *  4. Column splice — lap in the middle half, cranked 1:6, hoops ≤ 150 over the lap, confining zones lo.
 *  5. Footing–column junction — starters with 90° legs on the mat, locating hoops, pedestal, PCC bed.
 */
object JunctionDetailer {
    data class Data(
        val beamB: Double = 300.0, val beamD: Double = 500.0, val nBot: Int = 3, val dBot: Double = 16.0, val nTop: Int = 3, val dTop: Double = 16.0,
        val span: Double = 5000.0, val colB: Double = 300.0, val colD: Double = 450.0, val dCol: Double = 16.0, val storey: Double = 3000.0,
        val footD: Double = 500.0, val footDia: Double = 12.0, val founding: Double = 1500.0, val fck: Double = 25.0, val fy: Double = 500.0,
    )

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private const val C = 40.0           // cover to main bars (column / beam), mm
    private const val LINK = 8.0

    fun all(d: Data): List<Drawing> = listOf(exterior(d), interior(d), roof(d), splice(d), footing(d))

    private fun hoopsY(v: View, x0: Double, x1: Double, y0: Double, y1: Double, s: Double) { var y = y0; while (y <= y1 + 1e-6) { v.line(x0, y, x1, y, Layer.STIRRUP); y += s } }
    private fun linksX(v: View, x0: Double, x1: Double, y0: Double, y1: Double, s: Double) { var x = x0; while (x <= x1 + 1e-6) { v.line(x, y0, x, y1, Layer.STIRRUP); x += s } }

    private fun notes(dwg: Drawing, y: Double, txt: Double, lines: List<String>) {
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, y)))
        (listOf("NOTES") + lines).forEachIndexed { k, s -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.75, s) }
    }

    fun exterior(d: Data): Drawing {
        val dwg = Drawing("Junction 1 — exterior beam–column joint (SP 34, IS 13920 Fig. 2)")
        val v = dwg.view("ELEVATION", Ucs("ELEVATION", P2(0.0, 0.0)))
        val txt = 40.0
        val cw = d.colD; val bd = d.beamD; val h = 1200.0
        val anchorB = Sp34.exteriorAnchorage(d.dBot, d.fck, d.fy); val anchorT = Sp34.exteriorAnchorage(d.dTop, d.fck, d.fy)
        // column (x 0..cw) from −h to bd + h; beam (x cw..cw+1600) at y 0..bd
        v.rect(0.0, -h, cw, bd + 2 * h, Layer.CONCRETE)
        v.rect(cw, 0.0, 1600.0, bd, Layer.CONCRETE)
        val xc1 = C + d.dCol / 2; val xc2 = cw - C - d.dCol / 2
        v.line(xc1, -h, xc1, bd + h, Layer.REBAR); v.line(xc2, -h, xc2, bd + h, Layer.REBAR)
        val plan = Sp34.columnPlan(d.colB, d.colD, d.storey - bd, d.dCol, 150.0, d.fck, d.fy)
        hoopsY(v, C - 10, cw - C + 10, -h + 50, bd + h - 50, plan.sc)
        // beam bars: to the far face inside the column bars, then 90°
        val xb = C + d.dCol + 10
        val yb = C + LINK + d.dBot / 2; val yt = bd - C - LINK - d.dTop / 2
        val legB = max(12 * d.dBot, anchorB - (cw - xb)); val legT = max(12 * d.dTop, anchorT - (cw - xb))
        v.line(xb, yb, cw + 1600, yb, Layer.REBAR); v.line(xb, yb, xb, yb + legB, Layer.REBAR)
        v.line(xb, yt, cw + 1600, yt, Layer.REBAR); v.line(xb, yt, xb, yt - legT, Layer.REBAR)
        val bp = Sp34.beamPlan(d.span, bd - 50, Sp34.End.EXTERIOR, Sp34.End.INTERIOR, d.nBot, d.dBot, d.nTop, d.dTop, 150.0, d.fck, d.fy)
        linksX(v, cw + 50, cw + 50 + bp.hinge, C - 5, bd - C + 5, bp.sh)
        linksX(v, cw + 50 + bp.hinge + bp.sv, cw + 1600, C - 5, bd - C + 5, bp.sv)
        v.dimH(xb, cw, bd, txt * 2, txt * 0.8, "${f0(cw - xb)}")
        v.dimV(yb, yb + legB, xb, -txt * 3, txt * 0.8, "bottom leg ${f0(legB)}")
        v.dimV(yt - legT, yt, xb, -txt * 9, txt * 0.8, "top leg ${f0(legT)}")
        v.dimH(cw, cw + bp.hinge, 0.0, -txt * 2.5, txt * 0.8, "2d = ${f0(bp.hinge)} @ ${f0(bp.sh)}")
        v.dimV(-h, 0.0, cw, txt * 2.5, txt * 0.8, "hoops @ ${f0(plan.sc)} (lo)")
        v.text(cw + 200, bd + txt * 3.5, txt * 0.85, "top ${d.nTop}-φ${f0(d.dTop)}: Ld + 10φ − 8φ = ${f0(anchorT)} from inner face")
        v.text(cw + 200, -txt * 5, txt * 0.85, "bottom ${d.nBot}-φ${f0(d.dBot)}: anchorage ${f0(anchorB)}, bent up")
        v.text(cw / 2, -h - txt * 3, txt, "EXTERIOR JOINT", centered = true)
        notes(dwg, -h - txt * 7, txt, listOf(
            "Beam bars taken to the far face of the column core, inside the column bars, bent 90° (bottom up, top down) — IS 13920 Cl. 6.2.5, Fig. 2; SP 34 Fig. 8.x.",
            "Anchorage from the inner face ≥ Ld + 10φ − 8φ: bottom ${f0(anchorB)}, top ${f0(anchorT)} mm (Ld = φ·0.87fy/4τbd, IS 456 Cl. 26.2.1).",
            "Column hoops continue through the joint at ${f0(plan.sc)} c/c (IS 13920 Cl. 9.1); first beam link 50 mm from the face, 2d zone at ${f0(bp.sh)} c/c (Cl. 6.3.5).",
            "No lap or construction joint inside the joint; column width ≥ 20 × largest beam bar φ (IS 13920 Cl. 7.1.2): ${f0(cw)} vs ${f0(20 * max(d.dBot, d.dTop))}.",
        ))
        return dwg
    }

    fun interior(d: Data): Drawing {
        val dwg = Drawing("Junction 2 — interior beam–column joint (SP 34 Fig. 8.15)")
        val v = dwg.view("ELEVATION", Ucs("ELEVATION", P2(0.0, 0.0)))
        val txt = 40.0
        val cw = d.colD; val bd = d.beamD; val h = 1000.0; val l = 1800.0
        v.rect(0.0, -h, cw, bd + 2 * h, Layer.CONCRETE)
        v.rect(-l, 0.0, l, bd, Layer.CONCRETE); v.rect(cw, 0.0, l, bd, Layer.CONCRETE)
        val xc1 = C + d.dCol / 2; val xc2 = cw - C - d.dCol / 2
        v.line(xc1, -h, xc1, bd + h, Layer.REBAR); v.line(xc2, -h, xc2, bd + h, Layer.REBAR)
        val plan = Sp34.columnPlan(d.colB, d.colD, d.storey - bd, d.dCol, 150.0, d.fck, d.fy)
        hoopsY(v, C - 10, cw - C + 10, -h + 50, bd + h - 50, plan.sc)
        val yb = C + LINK + d.dBot / 2; val yt = bd - C - LINK - d.dTop / 2
        v.line(-l, yb, cw + l, yb, Layer.REBAR); v.line(-l, yt, cw + l, yt, Layer.REBAR)
        val bp = Sp34.beamPlan(d.span, bd - 50, Sp34.End.INTERIOR, Sp34.End.INTERIOR, d.nBot, d.dBot, max(4, d.nTop), d.dTop, 150.0, d.fck, d.fy)
        val y2 = yt - 2.2 * d.dTop
        val s1 = min(bp.topFirstA, l - 50); val s2 = min(bp.topSecondA, l - 20)
        v.line(-s1, y2, cw + s1, y2, Layer.REBAR); v.line(-s2, y2 - 2.2 * d.dTop, cw + s2, y2 - 2.2 * d.dTop, Layer.REBAR)
        linksX(v, cw + 50, cw + 50 + bp.hinge, C - 5, bd - C + 5, bp.sh); linksX(v, -50 - bp.hinge, -50.0, C - 5, bd - C + 5, bp.sh)
        v.dimH(cw, cw + s1, bd, txt * 2, txt * 0.8, "0.15 l = ${f0(bp.topFirstA)}")
        v.dimH(cw, cw + s2, bd, txt * 4.5, txt * 0.8, "0.25 l = ${f0(bp.topSecondA)}")
        v.text(-l + 100, -txt * 3, txt * 0.85, "bottom bars continuous through the joint (≥ ½ into supports)")
        v.text(cw / 2, -h - txt * 3, txt, "INTERIOR JOINT", centered = true)
        notes(dwg, -h - txt * 7, txt, listOf(
            "Top and bottom beam bars run continuous through the joint; laps only away from the joint, not within 2d of a face (IS 13920 Cl. 6.2.6).",
            "Extra top bars over the support stop at 0.15 l and 0.25 l from the face (SP 34 Fig. 8.15); ≥ 1/3 beyond the point of inflection by max(d, 12φ, l/16) (IS 456 Cl. 26.2.3.4).",
            "Joint hoops at ${f0(plan.sc)} c/c; may be relaxed to 150 c/c only where beams frame into all four faces covering ¾ of the column width (IS 13920 Cl. 9.1).",
        ))
        return dwg
    }

    fun roof(d: Data): Drawing {
        val dwg = Drawing("Junction 3 — roof (top) exterior joint (SP 34)")
        val v = dwg.view("ELEVATION", Ucs("ELEVATION", P2(0.0, 0.0)))
        val txt = 40.0
        val cw = d.colD; val bd = d.beamD; val h = 1200.0
        v.rect(0.0, -h, cw, h + bd, Layer.CONCRETE); v.rect(cw, 0.0, 1600.0, bd, Layer.CONCRETE)
        val yt = bd - C - LINK - d.dTop / 2; val yb = C + LINK + d.dBot / 2
        val xc1 = C + d.dCol / 2; val xc2 = cw - C - d.dCol / 2
        for (x in listOf(xc1, xc2)) {
            v.line(x, -h, x, yt - d.dTop - 10, Layer.REBAR)
            v.line(x, yt - d.dTop - 10, x + 12 * d.dCol, yt - d.dTop - 10, Layer.REBAR)    // bent into the beam
        }
        val xb = C + d.dCol + 10
        val anchorT = Sp34.exteriorAnchorage(d.dTop, d.fck, d.fy)
        val legT = max(12 * d.dTop, anchorT - (cw - xb))
        v.line(xb, yt, cw + 1600, yt, Layer.REBAR); v.line(xb, yt, xb, yt - legT, Layer.REBAR)
        val legB = max(12 * d.dBot, Sp34.exteriorAnchorage(d.dBot, d.fck, d.fy) - (cw - xb))
        v.line(xb, yb, cw + 1600, yb, Layer.REBAR); v.line(xb, yb, xb, yb + min(legB, bd - 2 * C), Layer.REBAR)
        val plan = Sp34.columnPlan(d.colB, d.colD, d.storey - bd, d.dCol, 150.0, d.fck, d.fy)
        hoopsY(v, C - 10, cw - C + 10, -h + 50, bd - 60, plan.sc)
        v.dimH(xc2, xc2 + 12 * d.dCol, yt - d.dTop - 10, -txt * 2, txt * 0.8, "12φ = ${f0(12 * d.dCol)}")
        v.dimV(yt - legT, yt, xb, -txt * 3, txt * 0.8, "top bar leg ${f0(legT)}")
        v.text(cw / 2, -h - txt * 3, txt, "ROOF EXTERIOR JOINT", centered = true)
        notes(dwg, -h - txt * 7, txt, listOf(
            "Column bars run up to the top of the beam (below the beam top bars) and are bent 90° into the beam by 12φ = ${f0(12 * d.dCol)} mm (SP 34).",
            "Beam top bars bent down into the column for Ld + 10φ − 8φ = ${f0(anchorT)} mm from the inner face; hoops continue to the top of the joint.",
            "At a corner, bars of both beams pass alternately above / below each other; keep 25 mm clear between layers (IS 456 Cl. 26.3.2).",
        ))
        return dwg
    }

    fun splice(d: Data): Drawing {
        val dwg = Drawing("Junction 4 — column splice and confinement (IS 13920 Cl. 7.2, 7.4; SP 34)")
        val v = dwg.view("ELEVATION", Ucs("ELEVATION", P2(0.0, 0.0)))
        val txt = 40.0
        val cw = d.colD; val bd = d.beamD; val hc = d.storey - bd
        val plan = Sp34.columnPlan(d.colB, d.colD, hc, d.dCol, 150.0, d.fck, d.fy)
        v.rect(0.0, 0.0, cw, hc, Layer.CONCRETE)
        v.rect(-300.0, -bd, cw + 600, bd, Layer.CONCRETE); v.hatchRect(-300.0, -bd, cw + 600, bd, 80.0)
        v.rect(-300.0, hc, cw + 600, bd, Layer.CONCRETE); v.hatchRect(-300.0, hc, cw + 600, bd, 80.0)
        val l0 = hc / 4; val lap = plan.lap
        for (x in listOf(C + d.dCol / 2, cw - C - d.dCol / 2)) {
            val inw = if (x < cw / 2) d.dCol else -d.dCol
            v.line(x, -bd - 200, x, l0 + lap, Layer.REBAR)
            v.line(x + inw, l0, x + inw, l0 + lap, Layer.REBAR); v.line(x + inw, l0 + lap, x, l0 + lap + 6 * d.dCol, Layer.REBAR)
            v.line(x, l0 + lap + 6 * d.dCol, x, hc + bd + 200, Layer.REBAR)
        }
        var y = 50.0
        while (y < hc - 10) { v.line(C - 10, y, cw - C + 10, y, Layer.STIRRUP); y += if (y < plan.lo || y > hc - plan.lo) plan.sc else if (y in l0..(l0 + lap)) 150.0 else 150.0 }
        v.dimV(0.0, plan.lo, 0.0, -txt * 2.5, txt * 0.8, "lo ${f0(plan.lo)} @ ${f0(plan.sc)}")
        v.dimV(hc - plan.lo, hc, 0.0, -txt * 2.5, txt * 0.8, "lo @ ${f0(plan.sc)}")
        v.dimV(l0, l0 + lap, cw, txt * 2.5, txt * 0.8, "lap ${f0(lap)}")
        v.dimV(0.0, l0, cw, txt * 6, txt * 0.8, "hc/4 = ${f0(l0)}")
        v.text(cw / 2, -bd - txt * 4, txt, "COLUMN SPLICE", centered = true)
        notes(dwg, -bd - txt * 8, txt, listOf(
            "Laps only in the middle half of the clear height (from hc/4 = ${f0(l0)}), ≤ 50 % of bars at a section; lap ${f0(lap)} mm ≥ Ld, ≥ 50φ (IS 13920 Cl. 7.2.1; IS 456 Cl. 26.2.5).",
            "Lower bars cranked 1:6 inside the upper bars (SP 34); hoops ≤ 150 c/c over the lap.",
            "Special confining hoops over lo = max(D, hc/6, 450) = ${f0(plan.lo)} at both ends at ${f0(plan.sc)} c/c = min(Dmin/4, 6φ, 100) (IS 13920 Cl. 7.4.1, 7.4.6); 135° hooks, 10φ ≥ 75 mm.",
        ))
        return dwg
    }

    fun footing(d: Data): Drawing {
        val dwg = Drawing("Junction 5 — footing–column junction (SP 34, IS 456 Cl. 34.4)")
        val v = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        val txt = 40.0
        val cw = d.colD; val fw = max(1500.0, 3 * cw); val fd = d.footD
        val x0 = -fw / 2 + cw / 2
        v.rect(x0 - 150, -100.0, fw + 300, 100.0, Layer.CONCRETE); v.hatchRect(x0 - 150, -100.0, fw + 300, 100.0, 60.0)      // PCC
        v.rect(x0, 0.0, fw, fd, Layer.CONCRETE)
        val ped = d.founding - fd
        v.rect(0.0, fd, cw, ped + 600, Layer.CONCRETE)
        v.line(x0 - 400, d.founding, x0 + fw + 400, d.founding, Layer.CENTER); v.text(x0 + fw + 420, d.founding, txt * 0.8, "GL / support")
        val ym = 50 + d.footDia / 2
        v.line(x0 + 50, ym, x0 + fw - 50, ym, Layer.REBAR)
        v.line(x0 + 50, ym, x0 + 50, fd - 60, Layer.REBAR); v.line(x0 + fw - 50, ym, x0 + fw - 50, fd - 60, Layer.REBAR)
        val leg = max(12 * d.dCol, 150.0)
        for ((x, s) in listOf(C + d.dCol / 2 to -1.0, cw - C - d.dCol / 2 to 1.0)) {
            val y0 = ym + d.footDia + d.dCol / 2
            v.line(x + s * leg, y0, x, y0, Layer.REBAR); v.line(x, y0, x, fd + ped + 600, Layer.REBAR)
        }
        for (y in listOf(fd / 2, fd - 60)) v.line(C - 10, y, cw - C + 10, y, Layer.STIRRUP)
        var y = fd + 50.0; while (y < fd + ped + 550) { v.line(C - 10, y, cw - C + 10, y, Layer.STIRRUP); y += 100.0 }
        v.dimH(cw - C - d.dCol / 2, cw - C - d.dCol / 2 + leg, ym, -txt * 2.5, txt * 0.8, "leg ${f0(leg)}")
        v.dimV(0.0, d.founding, x0, -txt * 2.5, txt * 0.8, "founding ${f0(d.founding)}")
        v.dimV(0.0, fd, x0 + fw, txt * 2.5, txt * 0.8, "D ${f0(fd)}")
        v.text(cw / 2, -100 - txt * 3, txt, "FOOTING–COLUMN JUNCTION", centered = true)
        notes(dwg, -100 - txt * 7, txt, listOf(
            "Column starter bars rest on the footing mesh with 90° legs ${f0(leg)} mm (≥ 12φ); vertical embedment ≥ Ld in compression = ${f0(Sp34.ld(d.dCol, d.fck, d.fy, true))} mm (IS 456 Cl. 34.4).",
            "Two locating hoops inside the footing; pedestal hoops at ≤ 100 c/c up to the plinth; first lap of the column bars in the middle half of the ground storey.",
            "Footing founded ${f0(d.founding)} mm below the support on a 100 mm PCC (1:4:8) bed; mesh legs turned up to the top cover; cover 50 mm (IS 456 Cl. 26.4.2.2).",
        ))
        return dwg
    }
}
