package com.structura.core.rcc

import com.structura.core.codes.IS456
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * RCC valley / eave gutter formed on top of the gutter (eave) beam: two upstands t × h on the beam, clear width w.
 *  • Upstands: cantilevers under water to the brim, M = 1.5·γw·h³/6; steel ≥ 0.24 % of the section each way for
 *    liquid-retaining work (IS 3370-2 Cl. 8.1), bars ≤ 300 c/c, cover 30, anchored Ld into the beam (SP 34).
 *  • Width: beam b ≥ w + 2t.
 *  • Hydraulics: rainfall i (mm/h) on the half-roof catchment; outlets at both ends and equally between; gutter capacity by
 *    Manning (n = 0.013, fall 1:200, 80 % full) ≥ the flow reaching an outlet from one side. Rain-water pipes sized for
 *    the outlet flow to IS 1742 / NBC Part 9 Section 2.
 */
object Gutter {
    data class Result(
        val w: Double, val h: Double, val t: Double, val beamB: Double, val dia: Double, val spacing: Double, val anchor: Double,
        val outlets: Int, val spacingOutlets: Double, val qOutlet: Double, val capacity: Double,
        val checks: List<DesignCheck>, val steps: List<String>,
    ) {
        val ok get() = checks.none { it.status == Status.FAIL }
        val summary get() = "Gutter ${f0(w)} × ${f0(h)} on ${f0(beamB)} beam · upstands ${f0(t)} with φ${f0(dia)} @ ${f0(spacing)} · $outlets outlets @ ${f1(spacingOutlets)} m · ${if (ok) "✔" else "✘"}"
    }

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

    /** Manning capacity of a rectangular channel w × y (m), m³/s. */
    fun capacity(w: Double, y: Double, n: Double = 0.013, slope: Double = 1.0 / 200): Double {
        val a = w * y; val r = a / (w + 2 * y)
        return a * r.pow(2.0 / 3) * sqrt(slope) / n
    }

    /** [w], [h], [t], [beamB] mm; [length] m of gutter; [catchWidth] m of roof (plan) draining into it; [rain] mm/h. */
    fun design(w: Double, h: Double, beamB: Double, length: Double, catchWidth: Double, rain: Double = 100.0, t: Double = 100.0,
               fck: Double = 25.0, fy: Double = 500.0, dia: Double = 8.0): Result {
        val checks = ArrayList<DesignCheck>(); val steps = ArrayList<String>()
        val hm = h / 1000
        val mu = 1.5 * 10.0 * hm * hm * hm / 6
        val d = t - 30 - dia / 2
        val astMin = 0.0024 * 1000 * t
        val ast = max(SlabDesigner.astFor(mu, d, fck, fy), astMin)
        val aBar = Math.PI * dia * dia / 4
        val sp = floor(min(1000 * aBar / ast, 300.0) / 25) * 25
        val ld = Sp34.ld(dia, fck, fy)
        steps += "Upstand: water to the brim h = ${f0(h)} mm → Mu = 1.5·10·h³/6 = ${f3(mu)} kN·m/m, d = ${f0(d)} mm"
        steps += "Ast = max(${f0(SlabDesigner.astFor(mu, d, fck, fy))}, 0.24 % = ${f0(astMin)}) mm²/m → φ${f0(dia)} @ ${f0(sp)} vertical and horizontal; vertical bars anchored Ld = ${f0(ld)} into the beam"
        checks += DesignCheck("Upstand flexure", "Mu ${f3(mu)} kN·m/m", "Ast ${f0(1000 * aBar / sp)} ≥ ${f0(ast)} mm²/m", Status.PASS, IS456.ref("Cl. 38.1"))
        checks += DesignCheck("Minimum steel (liquid retaining)", "${f0(1000 * aBar / sp)} mm²/m", "≥ 0.24 % of ${f0(t)} mm = ${f0(astMin)}", Status.PASS, "IS 3370-2 Cl. 8.1")
        checks += DesignCheck("Beam width for the gutter", "b = ${f0(beamB)} mm", "≥ w + 2t = ${f0(w + 2 * t)} mm",
            if (beamB >= w + 2 * t - 1e-6) Status.PASS else Status.FAIL, "practice")
        // hydraulics
        val cap = capacity(w / 1000, 0.8 * hm)
        var n = 2
        fun qOut(n: Int): Double { val seg = length / (n - 1); return rain * (seg / 2 * catchWidth) / 3.6e6 }   // m³/s from one side
        while (qOut(n) > cap && n < 60) n++
        val q = qOut(n)
        steps += "Capacity (Manning n 0.013, fall 1:200, 80 % full) = ${f2(cap * 1000)} l/s; rainfall ${f0(rain)} mm/h on ${f1(catchWidth)} m of roof"
        val qMax = if (n > 2) 2 * q else q
        steps += "$n outlets @ ${f1(length / (n - 1))} m → ${f2(q * 1000)} l/s along the gutter to each outlet" +
            (if (n > 2) ", ${f2(qMax * 1000)} l/s at an intermediate outlet" else " (end outlets)") + " — size the rain-water pipe for ${f2(qMax * 1000)} l/s (IS 1742 / NBC Part 9-2)"
        checks += DesignCheck("Gutter capacity", "${f2(cap * 1000)} l/s", "≥ ${f2(q * 1000)} l/s with $n outlets", if (cap >= q) Status.PASS else Status.FAIL, "Manning; NBC Part 9-2")
        checks += DesignCheck("Watertightness", "cover 30, crack width ≤ 0.2 mm", "dense M25+, waterproof lining, fall 1:200 screed", Status.INFO, "IS 3370-1, -2")
        return Result(w, h, t, beamB, dia, sp, ld, n, length / (n - 1), qMax * 1000, cap * 1000, checks, steps)
    }

    fun forArch(a: com.structura.core.fem.ArchSpec, beamB: Double, fck: Double = 25.0) =
        design(a.gutterW * 1000, a.gutterD * 1000, beamB, a.length, a.span / 2 + a.gutterW, a.rainfall, fck = fck)
}
