package com.structura.core.drawing

import com.structura.core.rcc.ColumnInput
import com.structura.core.rcc.ColumnResult
import kotlin.math.max
import kotlin.math.min

/**
 * Reinforcement detail of a designed rectangular column (IS 456 Cl. 26.5.3, SP 34):
 *  • Cross-section — UCS "SECTION" (origin: bottom-left corner), bars, peripheral tie with 135° hooks, cross-ties to
 *    intermediate bars (Cl. 26.5.3.2(b)), cover, dimensions.
 *  • Elevation — UCS "ELEVATION" (origin: floor level at the left face): clear height, beam bands, main bars lapped
 *    in the middle half and cranked 1:6 (SP 34, IS 13920 Cl. 7.2.1), confining hoops over lo at both ends and
 *    through the joint (IS 13920 Cl. 7.4, 9.1), ≤ 150 over the lap.
 *  • Notes.
 * Millimetres.
 */
object ColumnDetailer {
    fun detail(inp: ColumnInput, res: ColumnResult, beamDepth: Double = 450.0): Drawing {
        val b = inp.b; val d = inp.d; val c = inp.clearCover; val phi = inp.barDia; val t = inp.tieDia
        val dwg = Drawing("RCC column ${b.toInt()} × ${d.toInt()}")
        val txt = (max(b, d) / 12).coerceIn(25.0, 60.0)
        // ---------------- cross-section
        val s = dwg.view("CROSS-SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        s.rect(0.0, 0.0, b, d, Layer.CONCRETE)
        val ti = c + t / 2
        s.rect(ti, ti, b - 2 * ti, d - 2 * ti, Layer.STIRRUP)
        // 135° hooks at the top-left corner (10φ extension)
        val hk = max(10 * t, 75.0) * 0.7
        s.line(ti, d - ti, ti + hk, d - ti - hk, Layer.STIRRUP); s.line(ti + 4, d - ti, ti + 4 + hk, d - ti - hk, Layer.STIRRUP)
        val xb0 = c + t + phi / 2; val xb1 = b - c - t - phi / 2
        val yb0 = c + t + phi / 2; val yb1 = d - c - t - phi / 2
        val bars = LinkedHashSet<P2>()
        for (k in 0 until inp.nb) { val x = xb0 + (xb1 - xb0) * k / max(1, inp.nb - 1); bars += P2(x, yb0); bars += P2(x, yb1) }
        for (k in 0 until inp.nd) { val y = yb0 + (yb1 - yb0) * k / max(1, inp.nd - 1); bars += P2(xb0, y); bars += P2(xb1, y) }
        bars.forEach { s.circle(it.x, it.y, phi / 2, Layer.REBAR, filled = true) }
        // cross-ties to intermediate bars more than 75 mm from a tied bar (Cl. 26.5.3.2(b)(1)): one link per inner bar line
        if (inp.nb >= 3) for (k in 1 until inp.nb - 1) { val x = xb0 + (xb1 - xb0) * k / (inp.nb - 1); if (k % 2 == 1 || (xb1 - xb0) / (inp.nb - 1) > 75) s.line(x, ti, x, d - ti, Layer.STIRRUP) }
        if (inp.nd >= 3) for (k in 1 until inp.nd - 1) { val y = yb0 + (yb1 - yb0) * k / (inp.nd - 1); if (k % 2 == 1 || (yb1 - yb0) / (inp.nd - 1) > 75) s.line(ti, y, b - ti, y, Layer.STIRRUP) }
        s.dimH(0.0, b, 0.0, -txt * 2.2, txt, "b = ${b.toInt()}")
        s.dimV(0.0, d, 0.0, -txt * 2.2, txt, "D = ${d.toInt()}")
        s.dimH(0.0, c, d, txt * 1.6, txt * 0.7, "${c.toInt()}")
        val n = 2 * inp.nb + 2 * inp.nd - 4
        s.text(b + txt, d * 0.75, txt, "$n-${phi.toInt()} φ (Asc ${res.asc.toInt()} mm²)")
        s.text(b + txt, d * 0.75 - 1.6 * txt, txt, "φ${t.toInt()} ties @ ${res.tiePitch.toInt()} c/c, 135° hooks")
        s.text(b + txt, d * 0.75 - 3.2 * txt, txt, "clear cover ${c.toInt()} mm")
        s.text(b / 2, -txt * 4.5, txt * 1.1, "SECTION  (Mux about the axis ∥ b)", centered = true)
        // ---------------- elevation (beside the section)
        val h = inp.unsupportedLength
        val S = com.structura.core.rcc.Sp34
        val plan = S.columnPlan(b, d, h, phi, res.tiePitch, inp.fck, inp.fy)
        val lap = plan.lap
        val l0 = h / 4                                                                    // laps in the middle half
        val ox = b + 12 * txt + 400
        val e = dwg.view("ELEVATION", Ucs("ELEVATION", P2(ox, 0.0)))
        e.rect(0.0, 0.0, d, h, Layer.CONCRETE)
        e.rect(-300.0, h, d + 600, beamDepth, Layer.CONCRETE)                           // beam / slab band above
        e.hatchRect(-300.0, h, d + 600, beamDepth, 80.0)
        e.rect(-300.0, -beamDepth, d + 600, beamDepth, Layer.CONCRETE)                  // floor beam below
        e.hatchRect(-300.0, -beamDepth, d + 600, beamDepth, 80.0)
        e.line(-400.0, 0.0, d + 400, 0.0, Layer.CENTER)
        e.text(d + 420, 0.0, txt * 0.8, "FL")
        val top = h + beamDepth + l0
        val xs = listOf(c + t + phi / 2, d / 2, d - c - t - phi / 2)
        for (x in xs) {
            val inward = if (x < d / 2) phi else if (x > d / 2) -phi else 0.0
            e.line(x, -beamDepth - 200, x, l0 + lap, Layer.REBAR)                         // bars of the storey below, lapped in the middle half
            e.line(x + inward, l0, x + inward, l0 + lap, Layer.REBAR)                     // this storey's bars inside them,
            e.line(x + inward, l0 + lap, x, l0 + lap + 6 * phi, Layer.REBAR)              // cranked 1:6
            e.line(x, l0 + lap + 6 * phi, x, top + lap, Layer.REBAR)                      // through the joint into the next lap
        }
        // hoops: lo zones at sc, ≤ 150 over the lap, tie pitch elsewhere, sc through the joint
        val sp = res.tiePitch
        var y = 50.0
        var count = 0
        while (y < h - 10 && count < 120) {
            e.line(c, y, d - c, y, Layer.STIRRUP); count++
            val inLo = y < plan.lo || y > h - plan.lo
            val inLap = y >= l0 && y <= l0 + lap
            y += if (inLo) plan.sc else if (inLap) minOf(sp, 150.0) else sp
        }
        y = h + plan.sc / 2
        while (y < h + beamDepth - 10) { e.line(c, y, d - c, y, Layer.STIRRUP); y += plan.sc }
        e.dimV(0.0, h, d, txt * 3, txt, "clear H = ${h.toInt()}")
        e.dimV(0.0, plan.lo, -40.0, -txt * 2.5, txt * 0.8, "lo ${plan.lo.toInt()} @ ${plan.sc.toInt()}")
        e.dimV(h - plan.lo, h, -40.0, -txt * 2.5, txt * 0.8, "lo @ ${plan.sc.toInt()}")
        e.dimV(l0, l0 + lap, d, txt * 7, txt * 0.8, "lap ${lap.toInt()}")
        e.text(d + txt * 9.5, h * 0.5, txt, "hoops φ${t.toInt()} @ ${sp.toInt()} c/c")
        e.text(d + txt * 9.5, h * 0.5 - 1.6 * txt, txt, "lo zones @ ${plan.sc.toInt()}; joint @ ${plan.sc.toInt()}")
        e.text(d + txt * 9.5, h * 0.5 - 3.2 * txt, txt, "laps in middle half, cranked 1:6")
        e.text(d / 2, -beamDepth - txt * 4.5, txt * 1.1, "ELEVATION (SP 34 / IS 13920)", centered = true)
        // ---------------- notes
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, -beamDepth - 16 * txt)))
        (listOf(
            "NOTES",
            "1. Concrete M${inp.fck.toInt()}, steel Fe${inp.fy.toInt()}; clear cover ${c.toInt()} mm to ties (IS 456 Cl. 26.4.2.1).",
            "2. Longitudinal steel ${String.format(java.util.Locale.US, "%.2f", 100 * res.asc / (b * d))} % (0.8–4 %, Cl. 26.5.3.1); bars ≥ 12 mm, ≥ 4 bars.",
            "3. Ties: φ ≥ max(φ/4, 6 mm), pitch ≤ least of b, 16φ, 300 mm (Cl. 26.5.3.2(c)); 135° hooks with 10φ extension.",
            "4. Interaction ratio ${String.format(java.util.Locale.US, "%.3f", res.interaction)} (Cl. 39.6); design moments include minimum eccentricity (Cl. 25.4).",
        ) + plan.notes.mapIndexed { k, n -> "${5 + k}. SP 34: $n" }).forEachIndexed { k, line -> nv.text(0.0, -k * txt * 1.7, if (k == 0) txt * 1.1 else txt * 0.85, line) }
        return dwg
    }
}
