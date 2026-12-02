package com.structura.core.drawing

import com.structura.core.rcc.Staircase
import com.structura.core.rcc.Sp34

/** Longitudinal section of a staircase flight with its landing (SP 34 Sec. 9 practice): steps, waist, bars, dimensions, notes (mm). */
object StairDetailer {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)

    fun detail(r: Staircase.Result): Drawing {
        val s = r.spec
        val dwg = Drawing("Staircase S${s.id} — ${s.type.label.lowercase()}, flight 1")
        val n = r.risersPerFlight; val R = r.riser; val T = s.tread; val t = r.t
        val land = if (s.type == com.structura.core.fem.StairType.DOG_LEGGED) s.width * 1000 else 0.0
        val txt = ((n * T + land) / 30).coerceIn(40.0, 110.0)
        val v = dwg.view("SECTION", Ucs("SECTION", P2(0.0, 0.0)))
        val goingMm = (n - 1) * T
        // steps profile: start at x = 0 (floor), rise R then tread T …
        var x = 0.0; var y = 0.0
        for (k in 0 until n) {
            v.line(x, y, x, y + R, Layer.CONCRETE); y += R
            val nx = if (k == n - 1) x + land.coerceAtLeast(300.0) else x + T
            v.line(x, y, nx, y, Layer.CONCRETE); x = nx
        }
        val slope = (n - 1) * R / goingMm
        val cosT = 1 / kotlin.math.sqrt(1 + slope * slope)
        val tv = t / cosT
        // waist soffit: from (0, −tv·?) parallel to the pitch line through the nosings, then landing soffit
        val yTopLand = n * R
        v.line(0.0, -t, goingMm, (n - 1) * R - tv + R, Layer.CONCRETE)
        v.line(goingMm, (n - 1) * R - tv + R, x, yTopLand - t, Layer.CONCRETE)
        v.line(x, yTopLand - t, x, yTopLand, Layer.CONCRETE)
        v.rect(-300.0, -t - 300, 300.0, 300 + t, Layer.CONCRETE); v.hatchRect(-300.0, -t - 300, 300.0, 300 + t, 60.0)       // floor beam
        // bottom main bars parallel to the soffit, continuing into the landing; top bars at the kink and supports
        val c = 20.0 + r.dia / 2
        v.line(-250.0, -t + c, goingMm, (n - 1) * R - tv + R + c, Layer.REBAR)
        v.line(goingMm - 200, (n - 1) * R - tv + R + c, x - 25, yTopLand - t + c, Layer.REBAR)
        v.line(x - 25, yTopLand - t + c, x - 25, yTopLand - c, Layer.REBAR)
        val l03 = 300 * r.span
        v.line(goingMm - l03 * 0.8, (n - 1) * R - l03 * 0.8 * slope + R - c, goingMm + 300, yTopLand - c, Layer.REBAR)       // top at kink
        v.line(-250.0, -c, l03, l03 * slope - c, Layer.REBAR)                                                                 // top at the floor support
        for (k in 1..8) { val xx = goingMm * k / 9; v.circle(xx, -t + c + xx * slope + r.dia, 4.0, Layer.REBAR, filled = true) }
        v.dimH(0.0, goingMm, -t - 300, -txt * 2, txt * 0.8, "going ${f0(goingMm)} (${n - 1} × ${f0(T)})")
        if (land > 0) v.dimH(goingMm, x, yTopLand, txt * 2, txt * 0.8, "landing ${f0(land)}")
        v.dimV(0.0, yTopLand, -300.0, -txt * 2, txt * 0.8, "${n} × ${f0(R)} = ${f0(yTopLand)}")
        v.text(goingMm * 0.25, yTopLand * 0.25 - t - txt * 2, txt * 0.8, "waist ${f0(t)}: φ${f0(r.dia)} @ ${f0(r.spacing)} bottom, φ8 @ ${f0(r.distSpacing)} dist.")
        v.text(goingMm * 0.55, yTopLand + txt * 1.5, txt * 0.75, "top φ${f0(r.dia)} @ ${f0(2 * r.spacing)} to 0.3 L at kinks / supports")
        v.text(goingMm / 2, -t - 300 - txt * 6, txt * 1.1, "LONGITUDINAL SECTION OF FLIGHT", centered = true)
        val nv = dwg.view("NOTES", Ucs("NOTES", P2(0.0, -t - 300 - txt * 10)))
        (listOf("NOTES (IS 456 Cl. 33, SP 34 Sec. 9)") + r.steps + listOf(
            "Bottom bars run continuous past the kink into the landing, anchored Ld = ${f0(Sp34.ld(r.dia, s.fck))} mm beyond the kink (no lap at a re-entrant corner); cover 20 mm.",
            "Nosings 25 mm; non-slip finish; handrail at 900 mm (NBC Part 4).",
        ) + r.checks.map { "${it.item}: ${it.value} — ${it.requirement} (${it.clause}) ${it.status}" })
            .forEachIndexed { k, tt -> nv.text(0.0, -k * txt * 1.6, if (k == 0) txt else txt * 0.72, tt) }
        return dwg
    }
}
