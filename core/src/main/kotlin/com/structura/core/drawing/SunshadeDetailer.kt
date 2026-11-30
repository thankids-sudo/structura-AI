package com.structura.core.drawing

import com.structura.core.rcc.Sunshade
import kotlin.math.min

/**
 * Cross-section through a lintel with its sunshade (chajja), SP 34 practice: top main bars of the cantilever run across
 * the lintel and bend down (anchorage Ld), distribution bars under them, tapered slab root → 75 mm tip; lintel bars and
 * closed stirrups (torsion). Millimetres, UCS "SECTION".
 */
object SunshadeDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(r: Sunshade.Result, lintelB: Double, lintelD: Double, lintelBars: String = "", stirrups: String = ""): Drawing {
        val dwg = Drawing("Lintel ${f0(lintelB)} × ${f0(lintelD)} with sunshade ${f0(r.projection)}")
        val txt = ((lintelB + r.projection) / 25).coerceIn(14.0, 40.0)
        val s = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        val b = lintelB; val d = lintelD; val p = r.projection
        // masonry below / above (hatched), lintel, sunshade
        s.rect(0.0, -300.0, b, 300.0, Layer.CONCRETE); s.hatchRect(0.0, -300.0, b, 300.0, 40.0)
        s.rect(0.0, d, b, 300.0, Layer.CONCRETE); s.hatchRect(0.0, d, b, 300.0, 40.0)
        s.rect(0.0, 0.0, b, d, Layer.CONCRETE)
        s.line(b, d, b + p, d, Layer.CONCRETE); s.line(b + p, d, b + p, d - r.tTip, Layer.CONCRETE); s.line(b + p, d - r.tTip, b, d - r.tRoot, Layer.CONCRETE)
        // lintel cage
        val c = 25.0
        s.rect(c, c, b - 2 * c, d - 2 * c, Layer.STIRRUP)
        for (x in listOf(c + 14, b - c - 14)) for (y in listOf(c + 14, d - c - 14)) s.circle(x, y, 6.0, Layer.REBAR, filled = true)
        // sunshade top bars: from inside the lintel, bent down by the anchorage, to the tip with a small bend
        val yb = d - 20 - r.dia / 2
        val xin = c + 8
        val down = min(r.anchor - (b + p - xin), d - 2 * c).coerceAtLeast(10 * r.dia)
        s.line(xin, yb, b + p - 25, yb, Layer.REBAR)
        s.line(xin, yb, xin, yb - down, Layer.REBAR)
        s.line(b + p - 25, yb, b + p - 25, yb - r.tTip + 40, Layer.REBAR)
        for (k in 1..3) s.circle(b + p * k / 4, yb - r.dia, r.distDia / 2, Layer.REBAR, filled = true)
        s.dimH(b, b + p, d, txt * 2.5, txt, "projection ${f0(p)}")
        s.dimH(0.0, b, 0.0, -txt * 2.5 - 300, txt, "b ${f0(b)}")
        s.dimV(0.0, d, 0.0, -txt * 2.5, txt, "D ${f0(d)}")
        s.dimV(d - r.tRoot, d, b + 10, txt * 1.2, txt * 0.7, "${f0(r.tRoot)}")
        s.dimV(d - r.tTip, d, b + p, txt * 1.5, txt * 0.7, "${f0(r.tTip)}")
        s.text(b + p * 0.2, d + txt * 4.5, txt * 0.85, "φ${f0(r.dia)} @ ${f0(r.spacing)} top, bent down Ld ${f0(r.anchor)}")
        s.text(b + p * 0.2, d - r.tRoot - txt * 2, txt * 0.85, "dist. φ${f0(r.distDia)} @ ${f0(r.distSpacing)}")
        if (lintelBars.isNotEmpty()) s.text(-txt * 14, d / 2, txt * 0.8, "lintel $lintelBars")
        if (stirrups.isNotEmpty()) s.text(-txt * 14, d / 2 - txt * 1.5, txt * 0.8, "closed $stirrups (torsion)")
        s.text((b + p) / 2, -300 - txt * 6, txt * 1.1, "SECTION THROUGH LINTEL AND SUNSHADE", centered = true)
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, -300 - txt * 10)))
        (listOf("NOTES (IS 456, SP 34)") + r.steps + listOf(
            "Sunshade cast monolithic with the lintel; main bars at the TOP (cantilever), cover 20 mm; slope the top 1:50 away from the wall with a drip groove at the tip.",
            "Lintel stirrups closed with 135° hooks for torsion (IS 456 Cl. 26.5.1.7); lintel bearing ≥ max(150, span/10) on each side.",
        ) + r.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
            .forEachIndexed { k, t -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.72, t) }
        return dwg
    }
}
