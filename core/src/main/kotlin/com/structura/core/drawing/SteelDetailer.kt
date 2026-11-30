package com.structura.core.drawing

import com.structura.core.steel.SteelDetailing
import com.structura.core.steel.SteelSection
import kotlin.math.max

/**
 * Steel connection detail drawings to IS 800:2007 / SP 6(1) practice (millimetres, named UCS per view):
 *  • Column base: plan (I-section outline, plate, HD bolt holes, edge / bolt-centre dimensions) and section (plate,
 *    grout, pedestal, holding-down bolts with embedment and anchor plate), notes.
 *  • Beam-end cleat: elevation of the beam end on the support face (web, double cleats, bolt rows at pitch / end
 *    distance), plan (cleats either side of the web, back mark), notes.
 */
object SteelDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    private fun iOutline(v: View, cx: Double, cy: Double, sec: SteelSection) {
        val h = sec.depth; val b = sec.width; val tf = sec.tf; val tw = sec.tw
        val x0 = cx - h / 2; val y0 = cy - b / 2
        // flanges along y at x0..x0+tf and x0+h-tf..x0+h, web along x (plan of a column, major axis along x)
        v.rect(x0, y0, tf, b, Layer.STEEL); v.rect(x0 + h - tf, y0, tf, b, Layer.STEEL)
        v.rect(x0 + tf, cy - tw / 2, h - 2 * tf, tw, Layer.STEEL)
    }

    fun basePlate(bp: SteelDetailing.BasePlate, sec: SteelSection): Drawing {
        val dwg = Drawing("Column base plate ${f0(bp.l)} × ${f0(bp.b)} × ${f0(bp.t)} (C${bp.member})")
        val txt = (bp.l / 18).coerceIn(18.0, 45.0)
        val pl = dwg.view("PLAN", Ucs("PLAN", P2(0.0, 0.0)))
        pl.rect(0.0, 0.0, bp.l, bp.b, Layer.STEEL)
        iOutline(pl, bp.l / 2, bp.b / 2, sec)
        val d0 = bp.bolts.dia + 6
        val xs = listOf(50.0, bp.l - 50); val perSide = bp.nBolts / 2
        for (x in xs) for (k in 0 until perSide) {
            val y = if (perSide == 1) bp.b / 2 else 50 + (bp.b - 100) * k / (perSide - 1)
            pl.circle(x, y, d0 / 2, Layer.BOLT); pl.line(x - d0, y, x + d0, y, Layer.CENTER); pl.line(x, y - d0, x, y + d0, Layer.CENTER)
        }
        pl.dimH(0.0, bp.l, 0.0, -txt * 2.5, txt, "L = ${f0(bp.l)}")
        pl.dimH(0.0, 50.0, bp.b, txt * 1.6, txt * 0.7, "50")
        pl.dimH(50.0, bp.l - 50, bp.b, txt * 1.6, txt * 0.7, "${f0(bp.l - 100)} c/c bolts")
        pl.dimV(0.0, bp.b, bp.l, txt * 2.5, txt, "B = ${f0(bp.b)}")
        pl.text(bp.l + txt * 5, bp.b * 0.7, txt, "${sec.name} column")
        pl.text(bp.l + txt * 5, bp.b * 0.7 - 1.7 * txt, txt, "${bp.nBolts}-${bp.bolts} HD bolts, holes ${f0(d0)} φ")
        pl.text(bp.l + txt * 5, bp.b * 0.7 - 3.4 * txt, txt, "6 mm fillet weld all round (IS 816)")
        pl.text(bp.l / 2, -txt * 5, txt * 1.1, "PLAN", centered = true)
        // section
        val oy = -txt * 9 - bp.embed - 300
        val se = dwg.view("SECTION", Ucs("SECTION", P2(0.0, oy)))
        val ped = bp.l + 150
        se.rect(-75.0, -bp.embed - 150, ped, bp.embed + 150, Layer.CONCRETE)                // pedestal
        se.hatchRect(-75.0, -bp.embed - 150, ped, bp.embed + 150, 80.0)
        se.rect(0.0, 0.0, bp.l, bp.grout, Layer.CONCRETE)                                   // grout
        se.rect(0.0, bp.grout, bp.l, bp.t, Layer.STEEL)                                      // plate
        val y1 = bp.grout + bp.t
        se.rect(bp.l / 2 - sec.depth / 2, y1, sec.tf, 600.0, Layer.STEEL)                     // column flanges cut
        se.rect(bp.l / 2 + sec.depth / 2 - sec.tf, y1, sec.tf, 600.0, Layer.STEEL)
        for (x in xs) {
            se.line(x, y1 + 60, x, -bp.embed, Layer.BOLT)                                    // HD bolt
            se.rect(x - 40, -bp.embed, 80.0, 10.0, Layer.STEEL)                              // anchor plate
            se.rect(x - 25, y1, 50.0, 8.0, Layer.STEEL)                                      // plate washer
        }
        se.dimV(-bp.embed, 0.0, bp.l + 75, txt * 2, txt * 0.8, "embed ${f0(bp.embed)}")
        se.dimV(0.0, bp.grout, -75.0, -txt * 2, txt * 0.7, "grout ${f0(bp.grout)}")
        se.dimV(bp.grout, y1, -75.0, -txt * 4, txt * 0.7, "tp ${f0(bp.t)}")
        se.text(bp.l / 2, -bp.embed - 150 - txt * 3, txt * 1.1, "SECTION", centered = true)
        notes(dwg, oy - bp.embed - 150 - txt * 7, txt, bp.steps + bp.checks.map { "${it.item}: ${it.value} (${it.clause}) ${it.status}" })
        return dwg
    }

    fun cleat(c: SteelDetailing.Cleat, sec: SteelSection): Drawing {
        val dwg = Drawing("Beam-end cleat M${c.member} at N${c.node} — ${c.angle}")
        val h = sec.depth; val txt = (h / 14).coerceIn(14.0, 40.0)
        val el = dwg.view("ELEVATION", Ucs("ELEVATION", P2(0.0, 0.0)))
        // support face at x = 0, beam to the right with a 10 mm gap
        el.rect(-80.0, -150.0, 80.0, h + 300, Layer.STEEL)
        el.text(-75.0, h + 160, txt * 0.7, c.support)
        el.line(10.0, 0.0, 10.0 + h * 1.6, 0.0, Layer.STEEL); el.line(10.0, h, 10.0 + h * 1.6, h, Layer.STEEL)
        el.line(10.0, sec.tf, 10.0 + h * 1.6, sec.tf, Layer.STEEL); el.line(10.0, h - sec.tf, 10.0 + h * 1.6, h - sec.tf, Layer.STEEL)
        el.line(10.0, 0.0, 10.0, h, Layer.STEEL)
        val y0 = h / 2 - c.length / 2
        el.rect(0.0, y0, c.leg, c.length, Layer.STEEL)                                       // cleat outstanding / web leg
        val d0 = SteelDetailing.holeDia(c.bolts.dia)
        for (k in 0 until c.nWeb) {
            val y = y0 + c.edge + k * c.pitch
            el.circle(c.gauge, y, d0 / 2, Layer.BOLT)
        }
        el.dimV(y0, y0 + c.edge, c.leg, txt * 1.5, txt * 0.7, "e ${f0(c.edge)}")
        if (c.nWeb > 1) el.dimV(y0 + c.edge, y0 + c.edge + c.pitch, c.leg, txt * 1.5, txt * 0.7, "p ${f0(c.pitch)}")
        el.dimV(y0, y0 + c.length, c.leg, txt * 4, txt * 0.8, "L ${f0(c.length)}")
        el.dimH(0.0, c.gauge, y0, -txt * 1.6, txt * 0.7, "g ${f0(c.gauge)}")
        el.text(10.0 + h * 0.9, h + txt, txt * 0.8, "${sec.name} beam")
        el.text(10.0 + h * 0.9, h / 2, txt * 0.8, c.summary.take(60))
        el.text(h * 0.8, -150 - txt * 3, txt, "ELEVATION", centered = true)
        // plan: cleats either side of the web
        val oy = -150 - txt * 8 - c.leg
        val pl = dwg.view("PLAN", Ucs("PLAN", P2(0.0, oy)))
        pl.rect(-80.0, -sec.width, 80.0, 2 * sec.width, Layer.STEEL)
        pl.rect(10.0, -sec.tw / 2, h * 1.6, sec.tw, Layer.STEEL)
        for (sgn in listOf(-1.0, 1.0)) {
            val yw = sgn * sec.tw / 2
            pl.line(0.0, yw, 0.0, yw + sgn * c.leg, Layer.STEEL); pl.line(0.0, yw + sgn * c.leg, c.tAngle, yw + sgn * c.leg, Layer.STEEL)
            pl.line(0.0, yw, c.leg, yw, Layer.STEEL); pl.line(c.leg, yw, c.leg, yw + sgn * c.tAngle, Layer.STEEL)
            pl.line(c.tAngle, yw + sgn * c.tAngle, c.leg, yw + sgn * c.tAngle, Layer.STEEL); pl.line(c.tAngle, yw + sgn * c.tAngle, c.tAngle, yw + sgn * c.leg, Layer.STEEL)
            pl.line(-90.0, yw + sgn * c.gauge, c.tAngle + 30, yw + sgn * c.gauge, Layer.BOLT)  // bolt to the support
        }
        pl.line(c.gauge, -c.leg - 20, c.gauge, c.leg + 20, Layer.BOLT)                       // bolt through the web
        pl.text(h * 0.8, -sec.width - txt * 3, txt, "PLAN", centered = true)
        notes(dwg, oy - sec.width - txt * 7, txt, c.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
        return dwg
    }

    private fun notes(dwg: Drawing, y: Double, txt: Double, extra: List<String>) {
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, y)))
        (listOf("NOTES (IS 800:2007, SP 6(1))") + SteelDetailing.notes.mapIndexed { k, s -> "${k + 1}. $s" } + extra.map { "• $it" })
            .forEachIndexed { k, s -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.75, s) }
    }
}
