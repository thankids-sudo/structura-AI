package com.structura.core.drawing

import com.structura.core.fem.RetainingWalls
import com.structura.core.fem.WallType
import com.structura.core.rcc.Sp34
import kotlin.math.max
import kotlin.math.min

/**
 * Retaining wall detail (mm): cross-section with toe, stem, heel and the main bars (stem bars on the earth face anchored
 * into the base with an L-bend and half curtailed at mid-height, heel top bars, toe bottom bars, distribution bars),
 * weep holes and drain; counterfort walls also get the counterfort outline and a plan with the counterfort spacing.
 * SP 34 / IS 456 notes.
 */
object RetainingWallDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(d: RetainingWalls.Design): Drawing {
        val w = d.spec
        val dwg = Drawing("Retaining wall W${w.id} — ${w.type.label.lowercase()}, H ${f0(w.height * 1000)}")
        val h = w.height * 1000; val b = d.b * 1000; val toe = d.toe * 1000; val base = d.base * 1000
        val st = d.stemTop * 1000; val sb = d.stemBot * 1000; val hs = h - base
        val txt = (h / 30).coerceIn(40.0, 120.0)
        val c = 50.0; val phi = d.bar
        val s = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        // concrete: base 0..b × 0..base; stem front face vertical at x = toe, back face battered
        s.rect(0.0, 0.0, b, base, Layer.CONCRETE)
        s.line(toe, base, toe, h, Layer.CONCRETE); s.line(toe, h, toe + st, h, Layer.CONCRETE); s.line(toe + st, h, toe + sb, base, Layer.CONCRETE)
        if (w.type == WallType.COUNTERFORT) {
            s.line(toe + sb, h, b, base, Layer.CENTER)                                               // counterfort outline (beyond)
            s.text(toe + sb + (b - toe - sb) * 0.45, base + hs * 0.45, txt * 0.7, "counterfort (beyond)")
        }
        s.rect(-150.0, -100.0, b + 300, 100.0, Layer.CONCRETE); s.hatchRect(-150.0, -100.0, b + 300, 100.0, 60.0)      // PCC
        // retained earth / GL lines
        s.line(toe + st, h, b + 600, h, Layer.CENTER); s.text(b + 620, h, txt * 0.8, "retained GL")
        s.line(-600.0, base + 600, toe, base + 600, Layer.CENTER); s.text(-600.0, base + 600 + txt * 0.4, txt * 0.8, "front GL")
        // stem bars on the earth face, L-bend along the base bottom towards the toe (anchorage), half curtailed at mid-height
        val xb = toe + sb - c - phi / 2
        val xbTop = toe + st - c - phi / 2
        val yb = c + phi
        val leg = max(12 * phi, min(toe + sb - 2 * c, Sp34.ld(phi, w.fck) - (base - 2 * c)))
        s.line(xb, yb, xbTop, h - c, Layer.REBAR)
        s.line(xb, yb, xb - leg, yb, Layer.REBAR)
        val xMid = (xb + xbTop) / 2
        s.line(xb + phi * 1.6, yb + phi, xMid + phi * 1.6, base + hs / 2 + Sp34.ld(phi, w.fck), Layer.REBAR)
        s.text(xMid + txt * 0.6, base + hs * 0.75, txt * 0.75, "stem ${d.bars.getOrNull(0)?.getOrNull(1) ?: ""} (alt. bars stop at H/2 + Ld)")
        // front face nominal vertical bars
        s.line(toe + c, base - c, toe + c, h - c, Layer.STIRRUP)
        // heel top bars, toe bottom bars
        s.line(toe + sb - c, base - c - phi / 2, b - c, base - c - phi / 2, Layer.REBAR)
        s.line(b - c, base - c - phi / 2, b - c, c + phi, Layer.REBAR)
        s.line(c, c + phi / 2, b - c, c + phi / 2, Layer.REBAR)
        s.line(c, c + phi / 2, c, base - c, Layer.REBAR)
        s.text(toe + sb + 40, base + txt * 0.6, txt * 0.75, "heel top ${d.bars.getOrNull(1)?.getOrNull(1) ?: ""}")
        s.text(c, -100 - txt * 1.6, txt * 0.75, "toe / base bottom ${d.bars.getOrNull(2)?.getOrNull(1) ?: ""}")
        // distribution bars (dots)
        for (k in 1..5) { s.circle(xb - (xb - xbTop) * k / 6 - phi, yb + (h - c - yb) * k / 6, 5.0, Layer.REBAR, filled = true) }
        for (k in 1..6) { s.circle(c + (b - 2 * c) * k / 7, c + phi * 1.6, 5.0, Layer.REBAR, filled = true); s.circle(c + (b - 2 * c) * k / 7, base - c - phi * 1.6, 5.0, Layer.REBAR, filled = true) }
        // weep holes and filter
        var y = base + 300.0; while (y < h - 300) { s.line(toe - 60, y, toe + sb, y + 40, Layer.CENTER); y += 1500.0 }
        s.rect(toe + sb + 20, base, 300.0, hs - 300, Layer.STIRRUP); s.text(toe + sb + 340, base + 200, txt * 0.65, "graded filter")
        // dimensions
        s.dimH(0.0, b, 0.0, -txt * 4, txt, "B = ${f0(b)}")
        s.dimH(0.0, toe, base, -txt * 1.2 - base, txt * 0.8, "toe ${f0(toe)}")
        s.dimH(toe + st, toe + st, h, txt, txt * 0.7, "")
        s.dimV(0.0, h, -300.0, -txt * 2, txt, "H = ${f0(h)}")
        s.dimV(0.0, base, b, txt * 2, txt * 0.8, "base ${f0(base)}")
        s.text(toe, h + txt * 1.6, txt * 0.75, "stem ${f0(st)} top / ${f0(sb)} bottom")
        s.text(b / 2, -100 - txt * 6, txt * 1.1, "SECTION (per metre run)", centered = true)
        var bottom = -100 - txt * 9
        if (w.type == WallType.COUNTERFORT) {
            val sp = w.spacing * 1000
            val oy = bottom - b - 400
            val p = dwg.view("PLAN", Ucs("PLAN", P2(0.0, oy)))
            val lshow = 3 * sp
            p.rect(0.0, toe, lshow, sb, Layer.CONCRETE)                         // stem (x along the wall, y across)
            p.rect(0.0, 0.0, lshow, b, Layer.CENTER)                            // base outline
            for (k in 0..3) { val x = k * sp - 200; p.rect(max(0.0, x), toe + sb, 400.0 - (if (x < 0) -x else 0.0), b - toe - sb, Layer.CONCRETE) }
            p.dimH(0.0, sp, b, txt * 2, txt * 0.8, "counterforts @ ${f0(sp)} c/c")
            p.text(lshow / 2, -txt * 3, txt * 1.1, "PLAN", centered = true)
            bottom = oy - txt * 6
        }
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, bottom)))
        (listOf("NOTES (IS 456 Cl. 20, 26, 38, 40; SP 34)") + d.bars.map { r -> "${r.getOrNull(0)}: ${r.getOrNull(1)} — ${r.getOrNull(2)}" } + listOf(
            "Stem bars on the earth face anchored into the base with an L-bend, development length Ld = ${f0(Sp34.ld(phi, w.fck))} mm (IS 456 Cl. 26.2.1); alternate bars curtailed at mid-height + Ld.",
            "Distribution 0.12 % bD both faces (Cl. 26.5.2.1); nominal vertical mesh on the exposed face; cover 50 mm (earth faces), 40 mm elsewhere.",
            "Weep holes 100 mm Ø at 1.5 m c/c both ways with a graded filter behind the stem; construction joint at the stem base with a shear key.",
        ) + (if (w.type == WallType.COUNTERFORT) listOf("Counterfort main bars ${d.nCf}-φ${f0(phi)} along the inclined back face; horizontal and vertical ties two-legged into stem and heel (SP 34 Sec. 10).") else emptyList()) +
            d.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
            .forEachIndexed { k, t -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.72, t) }
        return dwg
    }
}
