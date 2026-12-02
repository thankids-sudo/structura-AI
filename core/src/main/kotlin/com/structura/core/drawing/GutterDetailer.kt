package com.structura.core.drawing

import com.structura.core.rcc.Gutter

/** Section through an eave beam with the RCC gutter on top: upstands, bars anchored into the beam, sheet resting on the inner kerb. */
object GutterDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(g: Gutter.Result, beamD: Double, beamBars: String = ""): Drawing {
        val dwg = Drawing("RCC gutter ${f0(g.w)} × ${f0(g.h)} on eave beam ${f0(g.beamB)} × ${f0(beamD)}")
        val txt = (g.beamB / 16).coerceIn(14.0, 40.0)
        val s = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        val b = g.beamB; val d = beamD; val t = g.t; val h = g.h
        s.rect(0.0, 0.0, b, d, Layer.CONCRETE)
        val x0 = (b - g.w) / 2 - t
        s.rect(x0, d, t, h, Layer.CONCRETE); s.rect(x0 + t + g.w, d, t, h, Layer.CONCRETE)
        s.line(x0 + t, d + 0.8 * h, x0 + t + g.w, d + 0.8 * h, Layer.CENTER)                     // water level
        s.text(x0 + t + 5, d + 0.8 * h + txt * 0.3, txt * 0.6, "▽ 80 %")
        // beam cage
        val c = 30.0
        s.rect(c, c, b - 2 * c, d - 2 * c, Layer.STIRRUP)
        for (x in listOf(c + 14, b / 2, b - c - 14)) for (y in listOf(c + 14, d - c - 14)) s.circle(x, y, 7.0, Layer.REBAR, filled = true)
        // upstand bars: vertical U bars into the beam
        for (xb in listOf(x0 + t / 2, x0 + t + g.w + t / 2)) {
            s.line(xb, d + h - 30, xb, d - g.anchor.coerceAtMost(d - 2 * c), Layer.REBAR)
            for (k in 1..3) s.circle(xb + (if (xb < b / 2) 1.0 else -1.0) * g.dia, d + h * k / 4, g.dia / 2, Layer.REBAR, filled = true)
        }
        // arch sheet bearing on the inner kerb
        s.line(x0 + t + g.w, d + h, x0 + t + g.w + 400, d + h + 140, Layer.STEEL)
        s.text(x0 + t + g.w + 120, d + h + 160, txt * 0.7, "arch sheet on kerb, J-bolts")
        s.dimH(x0 + t, x0 + t + g.w, d + h, txt * 1.8, txt * 0.8, "w ${f0(g.w)}")
        s.dimV(d, d + h, x0, -txt * 2, txt * 0.8, "h ${f0(h)}")
        s.dimH(0.0, b, 0.0, -txt * 2.5, txt, "b ${f0(b)}")
        s.dimV(0.0, d, b, txt * 2.5, txt, "D ${f0(d)}")
        s.text(-txt * 12, d / 2, txt * 0.75, "upstands φ${f0(g.dia)} @ ${f0(g.spacing)} both ways")
        if (beamBars.isNotEmpty()) s.text(-txt * 12, d / 2 - txt * 1.5, txt * 0.75, "beam $beamBars")
        s.text(b / 2, -txt * 6, txt * 1.1, "SECTION THROUGH EAVE BEAM AND GUTTER", centered = true)
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, -txt * 10)))
        (listOf("NOTES (IS 456, IS 3370, SP 34, NBC Part 9)") + g.steps + listOf(
            "Gutter cast monolithic with the beam (no construction joint at the upstand base, or with a PVC water-bar); 1:200 fall screed to the outlets; waterproof lining.",
            "Rain-water outlets with grating at ${g.outlets} points @ ${String.format(java.util.Locale.US, "%.1f", g.spacingOutlets)} m; overflow spouts at the gable ends.",
        ) + g.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
            .forEachIndexed { k, t2 -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.72, t2) }
        return dwg
    }
}
