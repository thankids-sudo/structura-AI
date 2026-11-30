package com.structura.core.drawing

import com.structura.core.rcc.SlabInput
import com.structura.core.rcc.SlabResult
import kotlin.math.max
import kotlin.math.min

/**
 * Reinforcement detail of a designed slab (IS 456 Annex D, Cl. 26.3.3, 26.5.2; SP 34):
 *  • Plan — UCS "PLAN": bottom bars both ways (short span in the lower layer), top bars over continuous edges extending
 *    0.3·lx from the support face, corner torsion mats (lx/5) at discontinuous corners.
 *  • Section along the short span — UCS "SECTION": thickness, supporting beams, bottom bars, top bars at continuous ends.
 *  • Notes. Millimetres. [continuous] = edges 0..3 (bottom, right, top, left of the plan) continuous over a support.
 */
object SlabDetailer {
    fun detail(inp: SlabInput, res: SlabResult, continuous: List<Boolean> = List(4) { false }, beamWidth: Double = 230.0): Drawing {
        val lx = inp.lx * 1000; val ly = if (inp.type == com.structura.core.rcc.SlabType.CANTILEVER) 1000.0 else inp.ly * 1000
        val t = inp.thickness; val c = inp.clearCover; val phi = inp.barDia
        val dwg = Drawing("RCC slab ${(lx / 1000).let { String.format(java.util.Locale.US, "%.2f", it) }} × ${String.format(java.util.Locale.US, "%.2f", ly / 1000)} m, D ${t.toInt()}")
        val txt = (max(lx, ly) / 32).coerceIn(50.0, 130.0)
        // ---------------- plan: x = short span (lx), y = long span (ly)
        val p = dwg.view("PLAN", Ucs("PLAN", P2(0.0, 0.0)))
        p.rect(-beamWidth, -beamWidth, lx + 2 * beamWidth, ly + 2 * beamWidth, Layer.CONCRETE)
        p.rect(0.0, 0.0, lx, ly, Layer.CONCRETE)
        val nX = min(40, (ly / res.spacingX).toInt() + 1)
        for (k in 0 until nX) { val y = ly * (k + 0.5) / nX; p.line(-beamWidth / 2, y, lx + beamWidth / 2, y, Layer.REBAR) }
        if (inp.twoWay || true) {
            val nY = min(40, (lx / max(res.spacingY, 50.0)).toInt() + 1)
            for (k in 0 until nY) { val x = lx * (k + 0.5) / nY; p.line(x, -beamWidth / 2, x, ly + beamWidth / 2, Layer.STIRRUP) }
        }
        val top = res.top
        val ext = 0.3 * lx
        // top bars over continuous edges (edge 0 = y = 0 … edge 3 = x = 0)
        continuous.forEachIndexed { k, cont ->
            if (!cont) return@forEachIndexed
            val n = 8
            for (i in 0 until n) {
                when (k) {
                    0 -> { val x = lx * (i + 0.5) / n; p.line(x, -beamWidth, x, ext, Layer.REBAR) }
                    2 -> { val x = lx * (i + 0.5) / n; p.line(x, ly - ext, x, ly + beamWidth, Layer.REBAR) }
                    1 -> { val y = ly * (i + 0.5) / n; p.line(lx - ext, y, lx + beamWidth, y, Layer.REBAR) }
                    3 -> { val y = ly * (i + 0.5) / n; p.line(-beamWidth, y, ext, y, Layer.REBAR) }
                }
            }
        }
        // corner torsion mats where both adjacent edges are discontinuous (D-1.8)
        if (top != null && top.torsionFullCorners > 0) {
            val a = lx / 5
            val corners = listOf(Triple(0.0, 0.0, 3 to 0), Triple(lx - a, 0.0, 0 to 1), Triple(lx - a, ly - a, 1 to 2), Triple(0.0, ly - a, 2 to 3))
            for ((x, y, e) in corners) if (!continuous[e.first] && !continuous[e.second]) {
                p.rect(x, y, a, a, Layer.DIM)
                for (i in 1 until 5) { p.line(x + a * i / 5, y, x + a * i / 5, y + a, Layer.DIM); p.line(x, y + a * i / 5, x + a, y + a * i / 5, Layer.DIM) }
            }
        }
        p.dimH(0.0, lx, -beamWidth, -txt * 2, txt, "lx = ${lx.toInt()}")
        p.dimV(0.0, ly, -beamWidth, -txt * 2, txt, "ly = ${ly.toInt()}")
        p.text(lx + beamWidth + txt, ly * 0.75, txt, "φ${phi.toInt()} @ ${res.spacingX.toInt()} c/c along lx (bottom, outer layer)")
        p.text(lx + beamWidth + txt, ly * 0.75 - 1.7 * txt, txt, "φ${phi.toInt()} @ ${res.spacingY.toInt()} c/c along ly (bottom, inner layer)")
        if (top != null && (top.spacingXNeg > 0 || top.spacingYNeg > 0))
            p.text(lx + beamWidth + txt, ly * 0.75 - 3.4 * txt, txt, "top: φ${phi.toInt()} @ ${top.spacingXNeg.toInt().takeIf { it > 0 } ?: top.spacingYNeg.toInt()} over continuous edges, 0.3·lx")
        if (top != null && top.torsionFullCorners > 0)
            p.text(lx + beamWidth + txt, ly * 0.75 - 5.1 * txt, txt, "corner mats lx/5, φ${phi.toInt()} @ ${top.torsionSpacing.toInt()}, top and bottom (D-1.8)")
        p.text(lx / 2, -beamWidth - txt * 4.5, txt * 1.2, "PLAN — ${inp.type.label.substringBefore(" (")}", centered = true)
        // ---------------- section along lx
        val oy = -beamWidth - txt * 9 - 600
        val s = dwg.view("SECTION", Ucs("SECTION", P2(0.0, oy)))
        s.rect(-beamWidth, 0.0, lx + 2 * beamWidth, t, Layer.CONCRETE)
        for (x in listOf(-beamWidth, lx)) { s.rect(x, -450.0, beamWidth, 450.0, Layer.CONCRETE); s.hatchRect(x, -450.0, beamWidth, 450.0, 60.0) }
        s.line(-beamWidth / 2, c + phi / 2, lx + beamWidth / 2, c + phi / 2, Layer.REBAR)
        val nd = min(30, (lx / max(res.spacingY, 50.0)).toInt() + 1)
        for (k in 0 until nd) s.circle(lx * (k + 0.5) / nd, c + phi * 1.5, phi / 2, Layer.REBAR, filled = true)
        if (continuous.getOrElse(3) { false }) s.line(-beamWidth, t - c - phi / 2, ext, t - c - phi / 2, Layer.REBAR)
        if (continuous.getOrElse(1) { false }) s.line(lx - ext, t - c - phi / 2, lx + beamWidth, t - c - phi / 2, Layer.REBAR)
        s.dimV(0.0, t, lx + beamWidth, txt * 2, txt, "D = ${t.toInt()}")
        s.dimH(0.0, lx, 0.0, -450 - txt * 2, txt, "${lx.toInt()}")
        s.text(lx / 2, -450 - txt * 5, txt * 1.2, "SECTION ALONG THE SHORT SPAN", centered = true)
        // ---------------- notes
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, oy - 450 - txt * 9)))
        listOf(
            "NOTES",
            "1. Concrete M${inp.fck.toInt()}, steel Fe${inp.fy.toInt()}; clear cover ${c.toInt()} mm (IS 456 Cl. 26.4.2.2).",
            "2. Design wu = ${String.format(java.util.Locale.US, "%.2f", res.wu)} kN/m² (finishes ${inp.finishes}, live ${inp.liveLoad} kN/m²); Mx ${String.format(java.util.Locale.US, "%.2f", res.mx)}, My ${String.format(java.util.Locale.US, "%.2f", res.my)} kN·m/m.",
            "3. ${if (inp.twoWay) "Coefficients IS 456 Annex D, ${inp.edgeCase.label}" else "One-way slab: distribution steel 0.12 % (Cl. 26.5.2.1)"}.",
            "4. Bar spacing ≤ min(3d, 300) main, ≤ min(5d, 450) distribution (Cl. 26.3.3(b)); top bars over continuous supports to 0.3·lx.",
            "5. Corner torsion mats at corners with both edges discontinuous (Annex D-1.8, D-1.9); none where edges are continuous (D-1.10).",
            "6. SP 34 Section 9: bottom bars run into the supporting beams to the beam centre line (≥ Ld/3, Cl. 26.2.3.3(c)); at most alternate bottom bars stopped at 0.1·l (end) / 0.15·l (interior).",
            "7. SP 34 / Annex D-1.7: top bars at discontinuous (beam-supported) edges, 50 % of midspan steel, to 0.1·l; top bars over continuous edges to 0.3·l on each side.",
            "8. Slab bars pass over / inside the beam top bars; cover to slab bars ${c.toInt()} mm; chairs @ 1 m to hold top bars (SP 34).",
        ).forEachIndexed { k, line -> nv.text(0.0, -k * txt * 1.7, if (k == 0) txt * 1.1 else txt * 0.85, line) }
        return dwg
    }
}
