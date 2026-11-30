package com.structura.core.drawing

import com.structura.core.rcc.FootingInput
import com.structura.core.rcc.FootingResult
import kotlin.math.max
import kotlin.math.min

/**
 * Reinforcement detail of an isolated pad footing (IS 456 Cl. 34, SP 34):
 *  • Plan — UCS "PLAN" (origin: bottom-left corner): outline, column, bottom mesh both ways with spacings, central band note.
 *  • Section A-A — UCS "SECTION_A-A" (origin: underside at the left edge): PCC bed, footing depth, bottom bars with legs
 *    up at both ends, cross bars, column with starter bars bent 300 mm on the mesh, ground line, cover 50 mm.
 *  • Notes. Millimetres.
 */
object FootingDetailer {
    fun detail(inp: FootingInput, res: FootingResult, columnBars: String = "column starter bars as per column"): Drawing {
        val l = res.lengthL; val b = res.widthB; val dd = res.depth; val c = inp.clearCover; val phi = inp.barDia
        val dwg = Drawing("Isolated footing ${l.toInt()} × ${b.toInt()} × ${dd.toInt()}")
        val txt = (max(l, b) / 28).coerceIn(50.0, 120.0)
        // ---------------- plan
        val p = dwg.view("PLAN", Ucs("PLAN", P2(0.0, 0.0)))
        p.rect(0.0, 0.0, l, b, Layer.CONCRETE)
        val cx0 = (l - inp.colD) / 2; val cy0 = (b - inp.colB) / 2
        p.rect(cx0, cy0, inp.colD, inp.colB, Layer.CONCRETE)
        p.hatchRect(cx0, cy0, inp.colD, inp.colB, 40.0)
        val nL = min(res.barsL, 40); val nB = min(res.barsB, 40)
        for (k in 0 until nL) { val y = c + phi / 2 + (b - 2 * c - phi) * k / max(1, nL - 1); p.line(c, y, l - c, y, Layer.REBAR) }
        for (k in 0 until nB) { val x = c + phi / 2 + (l - 2 * c - phi) * k / max(1, nB - 1); p.line(x, c, x, b - c, Layer.STIRRUP) }
        p.dimH(0.0, l, 0.0, -txt * 2.5, txt, "L = ${l.toInt()}")
        p.dimV(0.0, b, 0.0, -txt * 2.5, txt, "B = ${b.toInt()}")
        p.dimH(cx0, cx0 + inp.colD, b, txt * 1.8, txt * 0.8, "${inp.colD.toInt()}")
        p.text(l + txt, b * 0.7, txt, "${res.barsL}-${phi.toInt()} φ @ ${res.spacingL.toInt()} c/c ∥ L (bottom layer)")
        p.text(l + txt, b * 0.7 - 1.7 * txt, txt, "${res.barsB}-${phi.toInt()} φ @ ${res.spacingB.toInt()} c/c ∥ B (second layer)")
        if (res.centralBandBars < res.barsB) p.text(l + txt, b * 0.7 - 3.4 * txt, txt, "${res.centralBandBars} of ${res.barsB} short bars in the central band of width B (Cl. 34.3.1(c))")
        p.line(-txt, b / 2, l + txt * 0.5, b / 2, Layer.CENTER)
        p.text(-txt * 2, b / 2, txt, "A"); p.text(l + txt * 0.8, b / 2 - txt * 1.6, txt, "A")
        p.text(l / 2, -txt * 5, txt * 1.2, "PLAN", centered = true)
        // ---------------- section A-A (below the plan)
        val oy = -txt * 9 - dd - 900
        val s = dwg.view("SECTION A-A", Ucs("SECTION_A-A", P2(0.0, oy)))
        val pcc = 100.0
        s.rect(-150.0, -pcc, l + 300, pcc, Layer.CONCRETE)
        s.hatchRect(-150.0, -pcc, l + 300, pcc, 50.0)
        s.rect(0.0, 0.0, l, dd, Layer.CONCRETE)
        s.rect(cx0, dd, inp.colD, 900.0, Layer.CONCRETE)
        s.line(-600.0, dd + 600, l + 600, dd + 600, Layer.CENTER)
        s.text(l + 650, dd + 600, txt * 0.8, "GL (founding depth as per soil report)")
        // bottom bars ∥ L with legs up at both ends
        val yb = c + phi / 2; val leg = max(dd - 2 * c - phi, 150.0)
        s.line(c, yb, l - c, yb, Layer.REBAR); s.line(c, yb, c, yb + leg, Layer.REBAR); s.line(l - c, yb, l - c, yb + leg, Layer.REBAR)
        // cross bars (dots) on top of the first layer
        val nDots = min(res.barsB, 30)
        for (k in 0 until nDots) { val x = c + phi + (l - 2 * c - 2 * phi) * k / max(1, nDots - 1); s.circle(x, yb + phi, phi / 2, Layer.REBAR, filled = true) }
        // column starters bent on the mesh
        for (x in listOf(cx0 + 40 + phi, cx0 + inp.colD - 40 - phi)) {
            s.line(x, yb + 2 * phi, x, dd + 900, Layer.REBAR)
            val dir = if (x < l / 2) -1 else 1
            s.line(x, yb + 2 * phi, x + dir * 300, yb + 2 * phi, Layer.REBAR)
        }
        for (y in listOf(dd - 100.0, dd + 150, dd + 450)) s.line(cx0 + 40, y, cx0 + inp.colD - 40, y, Layer.STIRRUP)
        s.dimH(0.0, l, 0.0, -pcc - txt * 2.5, txt, "${l.toInt()}")
        s.dimV(0.0, dd, l, txt * 2.5, txt, "D = ${dd.toInt()}")
        s.dimV(0.0, c, 0.0, -txt * 1.6, txt * 0.7, "${c.toInt()}")
        s.text(l + txt * 4, dd * 0.4, txt * 0.9, "${res.barsL}-${phi.toInt()} φ ∥ L, legs ${leg.toInt()} up")
        s.text(l + txt * 4, dd * 0.4 - 1.6 * txt, txt * 0.9, "PCC 1:4:8, 100 mm, 150 projection")
        s.text(cx0 + inp.colD + txt, dd + 700, txt * 0.9, columnBars)
        s.text(l / 2, -pcc - txt * 5.5, txt * 1.2, "SECTION A-A", centered = true)
        // ---------------- notes
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, oy - pcc - txt * 9)))
        listOf(
            "NOTES",
            "1. Concrete M${inp.fck.toInt()}, steel Fe${inp.fy.toInt()}; clear cover ${c.toInt()} mm (IS 456 Cl. 26.4.2.2), on 100 mm PCC 1:4:8.",
            "2. SBC ${inp.sbc.toInt()} kN/m² assumed — confirm from the soil investigation; service qmax ${String.format(java.util.Locale.US, "%.1f", res.qMaxService)} kN/m².",
            "3. Effective depth d = ${res.d.toInt()} mm checked for flexure, one-way shear and punching shear (Cl. 34.2.4, 31.6).",
            "4. Bars spaced ≤ min(3d, 300) (Cl. 26.3.3(b)); bars developed beyond the column face (Cl. 34.2.4.3); legs turned up at the ends.",
            "5. Column starter bars rest on the mesh with 300 mm (≥ 12φ) 90° legs; dowel length ≥ Ld in compression (Cl. 34.4), e.g. φ16: ${com.structura.core.rcc.Sp34.ld(16.0, inp.fck, inp.fy, true).toInt()} mm.",
            "6. SP 34: ≥ 2 locating hoops inside the footing; first column lap above the plinth in the middle half of the storey (IS 13920 Cl. 7.2.1), hoops ≤ 150 over the lap.",
            "7. SP 34: mesh bars ≥ 10 mm, end legs turned up to the top cover; Ld of mesh φ${inp.barDia.toInt()} = ${com.structura.core.rcc.Sp34.ld(inp.barDia, inp.fck, inp.fy).toInt()} mm from the column face (Cl. 26.2.1).",
        ).forEachIndexed { k, line -> nv.text(0.0, -k * txt * 1.7, if (k == 0) txt * 1.1 else txt * 0.85, line) }
        return dwg
    }
}
