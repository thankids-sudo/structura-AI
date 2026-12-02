package com.structura.core.drawing

import com.structura.core.fem.FootingType
import com.structura.core.rcc.FoundationDesign
import kotlin.math.max
import kotlin.math.min

/**
 * Detail drawing of any main-space foundation (pad, sloped, stepped, combined) from its [FoundationDesign.Result], mm:
 * plan with the column(s) and bottom (and top) bars, section along L with the true profile (slope / step / combined
 * slab), PCC bed, starters with 90° legs (SP 34), notes with the design steps and checks.
 */
object FoundationDetailer {
    /** Column on the footing: offset [u] along L from the footing centre, size [along] L × [across] (mm). */
    data class Col(val u: Double, val along: Double, val across: Double, val dia: Double = 16.0)

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(r: FoundationDesign.Result, cols: List<Col>, founding: Double = 1500.0): Drawing {
        val l = r.l * 1000; val b = r.b * 1000; val dd = r.depth; val e = r.edge; val c = 50.0; val phi = r.dia
        val dwg = Drawing("${r.type.label} footing F${r.node}${r.partner?.let { "+$it" } ?: ""} — ${f0(l)} × ${f0(b)} × ${f0(dd)}${if (e < dd) "/${f0(e)}" else ""}")
        val txt = (max(l, b) / 28).coerceIn(50.0, 140.0)
        // ---------------- plan
        val p = dwg.view("PLAN", Ucs("PLAN", P2(0.0, 0.0)))
        p.rect(0.0, 0.0, l, b, Layer.CONCRETE)
        val lc = (cols.maxOfOrNull { it.along } ?: 450.0) + 150; val bc = (cols.maxOfOrNull { it.across } ?: 300.0) + 150
        if (r.type == FootingType.SLOPED) {                                   // slope lines to the pedestal outline
            val x0 = (l - lc) / 2; val y0 = (b - bc) / 2
            p.rect(x0, y0, lc, bc, Layer.CONCRETE)
            p.line(0.0, 0.0, x0, y0, Layer.CONCRETE); p.line(l, 0.0, x0 + lc, y0, Layer.CONCRETE); p.line(0.0, b, x0, y0 + bc, Layer.CONCRETE); p.line(l, b, x0 + lc, y0 + bc, Layer.CONCRETE)
        }
        if (r.type == FootingType.STEPPED) { val l2 = (l + lc) / 2; val b2 = (b + bc) / 2; p.rect((l - l2) / 2, (b - b2) / 2, l2, b2, Layer.CONCRETE) }
        for (cl in cols) {
            val x0 = l / 2 + cl.u - cl.along / 2; val y0 = (b - cl.across) / 2
            p.rect(x0, y0, cl.along, cl.across, Layer.CONCRETE); p.hatchRect(x0, y0, cl.along, cl.across, 40.0)
        }
        val nL = min(r.nL, 40); val nB = min(r.nB, 40)
        for (k in 0 until nL) { val y = c + phi / 2 + (b - 2 * c - phi) * k / max(1, nL - 1); p.line(c, y, l - c, y, Layer.REBAR) }
        for (k in 0 until nB) { val x = c + phi / 2 + (l - 2 * c - phi) * k / max(1, nB - 1); p.line(x, c, x, b - c, Layer.STIRRUP) }
        p.dimH(0.0, l, 0.0, -txt * 2.5, txt, "L = ${f0(l)}")
        p.dimV(0.0, b, 0.0, -txt * 2.5, txt, "B = ${f0(b)}")
        if (cols.size == 2) p.dimH(l / 2 + cols[0].u, l / 2 + cols[1].u, b, txt * 1.8, txt * 0.8, "c/c ${f0(cols[1].u - cols[0].u)}")
        p.text(l + txt, b * 0.75, txt, "bottom ∥ L: ${r.barsL}")
        p.text(l + txt, b * 0.75 - 1.7 * txt, txt, "bottom ∥ B: ${r.barsB}")
        if (r.barsTop.isNotEmpty()) p.text(l + txt, b * 0.75 - 3.4 * txt, txt, "top ∥ L between columns: ${r.barsTop}")
        p.line(-txt, b / 2, l + txt * 0.5, b / 2, Layer.CENTER); p.text(-txt * 0.9, b / 2 + txt * 0.3, txt, "A"); p.text(l + txt * 0.8, b / 2 - txt * 1.6, txt, "A")
        p.text(l / 2, -txt * 5, txt * 1.2, "PLAN", centered = true)
        // ---------------- section A-A
        val oy = -txt * 9 - dd - founding
        val s = dwg.view("SECTION A-A", Ucs("SECTION_A-A", P2(0.0, oy)))
        s.rect(-150.0, -100.0, l + 300, 100.0, Layer.CONCRETE); s.hatchRect(-150.0, -100.0, l + 300, 100.0, 50.0)
        val ped = max(0.0, founding - dd)
        when (r.type) {
            FootingType.SLOPED -> {
                val x0 = (l - lc) / 2
                s.line(0.0, 0.0, l, 0.0, Layer.CONCRETE); s.line(0.0, 0.0, 0.0, e, Layer.CONCRETE); s.line(l, 0.0, l, e, Layer.CONCRETE)
                s.line(0.0, e, x0, dd, Layer.CONCRETE); s.line(l, e, x0 + lc, dd, Layer.CONCRETE); s.line(x0, dd, x0 + lc, dd, Layer.CONCRETE)
                s.dimV(0.0, e, l, txt * 2, txt * 0.8, "edge ${f0(e)}")
            }
            FootingType.STEPPED -> {
                val l2 = (l + lc) / 2
                s.rect(0.0, 0.0, l, e, Layer.CONCRETE); s.rect((l - l2) / 2, e, l2, dd - e, Layer.CONCRETE)
                s.dimV(0.0, e, l, txt * 2, txt * 0.8, "step ${f0(e)}")
            }
            else -> s.rect(0.0, 0.0, l, dd, Layer.CONCRETE)
        }
        s.dimV(0.0, dd, 0.0, -txt * 2.5, txt, "D = ${f0(dd)}")
        s.line(-600.0, founding, l + 600, founding, Layer.CENTER); s.text(l + 650, founding, txt * 0.8, "support / GL")
        // mesh with legs turned up to the (edge) top cover
        val ym = c + phi / 2
        s.line(c, ym, l - c, ym, Layer.REBAR); s.line(c, ym, c, e - c, Layer.REBAR); s.line(l - c, ym, l - c, e - c, Layer.REBAR)
        for (k in 0 until min(nB, 30)) { val x = c + phi + (l - 2 * c - 2 * phi) * k / max(1, min(nB, 30) - 1); s.circle(x, ym + phi, phi / 2, Layer.REBAR, filled = true) }
        if (r.barsTop.isNotEmpty() && cols.size == 2) {
            val yt = dd - c - phi / 2
            s.line(l / 2 + cols[0].u - cols[0].along / 2, yt, l / 2 + cols[1].u + cols[1].along / 2, yt, Layer.REBAR)
            s.text(l / 2, yt - txt * 1.4, txt * 0.8, "top ${r.barsTop}", centered = true)
        }
        for (cl in cols) {
            val x0 = l / 2 + cl.u - cl.along / 2
            s.rect(x0, dd, cl.along, ped + 600, Layer.CONCRETE)
            val leg = max(12 * cl.dia, 150.0)
            for ((x, sg) in listOf(x0 + 40 + cl.dia / 2 to -1.0, x0 + cl.along - 40 - cl.dia / 2 to 1.0)) {
                val y0 = ym + 2 * phi
                s.line(x + sg * leg, y0, x, y0, Layer.REBAR); s.line(x, y0, x, dd + ped + 600, Layer.REBAR)
            }
            var y = dd + 50.0; while (y < dd + ped + 560) { s.line(x0 + 30, y, x0 + cl.along - 30, y, Layer.STIRRUP); y += 100.0 }
        }
        s.text(l / 2, -100 - txt * 3, txt * 1.2, "SECTION A-A", centered = true)
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, oy - 100 - txt * 7)))
        (listOf("NOTES (IS 456 Cl. 34, SP 34)") + r.steps + listOf(
            "Founded ${f0(founding)} mm below the support on 100 mm PCC 1:4:8; clear cover 50 mm (IS 456 Cl. 26.4.2.2); mesh legs turned up to the top cover.",
            "Column starters rest on the mesh with 90° legs ≥ 12φ; dowels ≥ Ld in compression (Cl. 34.4); two locating hoops in the footing, pedestal hoops ≤ 100 c/c.",
        ) + r.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
            .forEachIndexed { k, t -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.72, t) }
        return dwg
    }
}
