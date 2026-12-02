package com.structura.core.drawing

import com.structura.core.rcc.Sp34
import kotlin.math.cos
import kotlin.math.sin

/** Circular RCC column: section with n bars on a circle and circular hoops; elevation with lo zones, lap in the middle half (IS 456, IS 13920, SP 34). */
object CircularColumnDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(dia: Double, nBars: Int, barDia: Double, tiePitch: Double, height: Double, fck: Double, beamDepth: Double = 450.0, extra: List<String> = emptyList()): Drawing {
        val dwg = Drawing("Circular column Ø${f0(dia)} — $nBars-φ${f0(barDia)}")
        val txt = (dia / 12).coerceIn(25.0, 60.0)
        val cv = 40.0; val t = 8.0
        val sec = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        val r = dia / 2
        val seg = 48
        fun circle(v: View, rr: Double, layer: Layer) { for (k in 0 until seg) { val a0 = 2 * Math.PI * k / seg; val a1 = 2 * Math.PI * (k + 1) / seg; v.line(r + rr * cos(a0), r + rr * sin(a0), r + rr * cos(a1), r + rr * sin(a1), layer) } }
        circle(sec, r, Layer.CONCRETE); circle(sec, r - cv + t / 2, Layer.STIRRUP)
        val rb = r - cv - t - barDia / 2
        for (k in 0 until nBars) { val a = 2 * Math.PI * k / nBars; sec.circle(r + rb * cos(a), r + rb * sin(a), barDia / 2, Layer.REBAR, filled = true) }
        sec.dimH(0.0, dia, 0.0, -txt * 2.5, txt, "Ø ${f0(dia)}")
        sec.text(dia + txt, r + txt, txt, "$nBars-φ${f0(barDia)} equally spaced")
        sec.text(dia + txt, r - txt, txt, "circular hoops φ8, lapped 135° hooks")
        sec.text(r, -txt * 5, txt * 1.1, "SECTION", centered = true)
        val plan = Sp34.columnPlan(dia, dia, height, barDia, tiePitch, fck)
        val ox = dia + txt * 18
        val el = dwg.view("ELEVATION", Ucs("ELEVATION", P2(ox, 0.0)))
        el.rect(0.0, 0.0, dia, height, Layer.CONCRETE)
        el.rect(-300.0, height, dia + 600, beamDepth, Layer.CONCRETE); el.hatchRect(-300.0, height, dia + 600, beamDepth, 80.0)
        val l0 = height / 4
        for (x in listOf(cv + t + barDia / 2, dia - cv - t - barDia / 2)) {
            val inw = if (x < dia / 2) barDia else -barDia
            el.line(x, -200.0, x, l0 + plan.lap, Layer.REBAR)
            el.line(x + inw, l0, x + inw, l0 + plan.lap, Layer.REBAR); el.line(x + inw, l0 + plan.lap, x, l0 + plan.lap + 6 * barDia, Layer.REBAR)
            el.line(x, l0 + plan.lap + 6 * barDia, x, height + beamDepth + 200, Layer.REBAR)
        }
        for (y in plan.ties) el.line(cv, y, dia - cv, y, Layer.STIRRUP)
        var y = height + plan.sc / 2; while (y < height + beamDepth - 10) { el.line(cv, y, dia - cv, y, Layer.STIRRUP); y += plan.sc }
        el.dimV(0.0, plan.lo, 0.0, -txt * 2.5, txt * 0.8, "lo ${f0(plan.lo)} @ ${f0(plan.sc)}")
        el.dimV(height - plan.lo, height, 0.0, -txt * 2.5, txt * 0.8, "lo @ ${f0(plan.sc)}")
        el.dimV(l0, l0 + plan.lap, dia, txt * 2.5, txt * 0.8, "lap ${f0(plan.lap)}")
        el.dimV(0.0, height, dia, txt * 6, txt, "H ${f0(height)}")
        el.text(dia / 2, -txt * 5, txt * 1.1, "ELEVATION", centered = true)
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, -txt * 9 - 200)))
        (listOf("NOTES (IS 456 Cl. 26.5.3, IS 13920, SP 34)",
            "At least 6 bars in a circular column (IS 456 Cl. 26.5.3.1(c)); circular hoops lapped with 135° hooks and 10φ extension, or a helix.") + plan.notes + extra)
            .forEachIndexed { k, s -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.75, s) }
        return dwg
    }
}
