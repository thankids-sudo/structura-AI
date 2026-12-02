package com.structura.core.rcc

import com.structura.core.codes.IS456
import com.structura.core.fem.StairSpec
import com.structura.core.fem.StairType
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * RCC waist-slab staircase spanning longitudinally (IS 456 Cl. 33): each flight with its landing(s) as a simply supported
 * slab between the floor beam and the landing beam / wall.
 *  • Effective span = going + landing width (Cl. 33.1(b)/(c)); for a straight flight going + 2 × 150 bearing.
 *  • Loads on plan: waist 25·t·√(R² + T²)/T, steps 25·R/2, finishes, imposed (IS 875-2); 1.5 factor.
 *  • Mu = wu·L²/8 per metre width, Ast with 0.12 % minimum, distribution 0.12 %, spacing ≤ min(3d, 300) / min(5d, 450).
 *  • Shear τv ≤ k·τc (Cl. 40.2.1.1); deflection L/d ≤ 20·kt (Cl. 23.2.1); 15 % of span-load reduction for embedded landings not taken.
 *  • SP 34: bottom bars continuous over the kink into the landing, with top (hogging) bars at the kinks and at the supports to 0.3 L.
 */
object Staircase {
    class Result(
        val spec: StairSpec, val nFlight: Int, val risersPerFlight: Int, val riser: Double, val going: Double, val span: Double, val t: Double, val d: Double,
        val wu: Double, val mu: Double, val dia: Double, val spacing: Double, val distDia: Double, val distSpacing: Double, val reaction: Double,
        val checks: List<DesignCheck>, val steps: List<String>,
        /** Characteristic dead and imposed loads on plan, kN/m². */ val gk: Double = 0.0, val qk: Double = 0.0,
    ) {
        /** Characteristic support reactions per metre width of flight, kN/m. */
        val reactionDL get() = gk * span / 2
        val reactionLL get() = qk * span / 2
        val ok get() = checks.none { it.status == Status.FAIL }
        val summary get() = "${spec.type.label} S${spec.id}: ${nFlight} × ${risersPerFlight} risers of ${f0(riser)} / tread ${f0(spec.tread)}, span ${f2(span)} m, waist ${f0(t)} mm, " +
            "φ${f0(dia)} @ ${f0(spacing)} main, φ${f0(distDia)} @ ${f0(distSpacing)} dist. · ${if (ok) "✔" else "✘"}"
    }

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

    fun design(s: StairSpec, fy: Double = 500.0): Result {
        val checks = ArrayList<DesignCheck>(); val steps = ArrayList<String>()
        val nFlight = if (s.type == StairType.DOG_LEGGED) 2 else 1
        val nTotal = max(2, ceil(s.height * 1000 / s.riser - 1e-9).toInt())
        val perFlight = ceil(nTotal.toDouble() / nFlight).toInt()
        val r = s.height * 1000 / (perFlight * nFlight)
        val going = (perFlight - 1) * s.tread / 1000                       // treads = risers − 1 per flight
        val span = if (s.type == StairType.DOG_LEGGED) going + s.width + 0.15 else going + 0.3
        steps += "${nFlight} flight(s) × $perFlight risers = ${perFlight * nFlight} × ${f0(r)} mm; going ${f2(going)} m; effective span ${f2(span)} m (going + landing / bearing, Cl. 33.1)"
        checks += DesignCheck("Riser / tread", "R ${f0(r)}, T ${f0(s.tread)}, 2R + T = ${f0(2 * r + s.tread)}", "R ≤ 190, T ≥ 250 (NBC Part 4), 2R + T ≈ 550–700",
            if (r <= 190 && s.tread >= 250 && 2 * r + s.tread in 550.0..700.0) Status.PASS else Status.INFO, "NBC 2016 Part 4")
        val dia = 10.0
        var t = max(125.0, ceil((span * 1000 / 28 + 20 + dia / 2) / 10) * 10)   // start slim; deflection (20·kt) and shear govern
        lateinit var res: Result
        var guard = 0
        while (true) {
            val d = t - 20 - dia / 2
            val waist = 25 * t / 1000 * sqrt(r * r + s.tread * s.tread) / s.tread
            val stepsW = 25 * r / 1000 / 2
            val w = waist + stepsW + s.finish + s.live
            val wu = 1.5 * w
            val mu = wu * span * span / 8
            val astReq = max(SlabDesigner.astFor(mu, d, s.fck, fy), 0.0012 * 1000 * t)
            val a = Math.PI * dia * dia / 4
            val sp = floor(min(min(1000 * a / astReq, 3 * d), 300.0) / 10) * 10
            val ast = 1000 * a / sp
            val distA = Math.PI * 8.0 * 8.0 / 4
            val dsp = floor(min(min(1000 * distA / (0.0012 * 1000 * t), 5 * d), 450.0) / 10) * 10
            val vu = wu * span / 2
            val pt = 100 * ast / (1000 * d)
            val k = when { t >= 300 -> 1.0; t <= 150 -> 1.3; else -> 1.3 - 0.3 * (t - 150) / 150 }
            val tv = vu * 1000 / (1000 * d); val tc = k * IS456.tauC(pt, s.fck)
            val fs = 0.58 * fy * astReq / ast
            val ldAllow = 20 * IS456.kt(pt, fs)
            val cs = ArrayList<DesignCheck>()
            cs += DesignCheck("Flexure", "Mu ${f2(mu)} kN·m/m, Ast ${f0(astReq)}", "provided φ${f0(dia)} @ ${f0(sp)} = ${f0(ast)} mm²/m", Status.PASS, IS456.ref("Cl. 38.1, Annex G"))
            cs += DesignCheck("Shear", "τv ${f3(tv)} MPa", "≤ k·τc = ${f3(tc)} MPa", if (tv <= tc) Status.PASS else Status.FAIL, IS456.ref("Cl. 40.2.1.1"))
            cs += DesignCheck("Deflection", "L/d = ${f2(span * 1000 / d)}", "≤ 20 × kt = ${f2(ldAllow)}", if (span * 1000 / d <= ldAllow) Status.PASS else Status.FAIL, IS456.ref("Cl. 23.2.1"))
            cs += DesignCheck("Spacing", "main ${f0(sp)}, distribution φ8 @ ${f0(dsp)}", "≤ min(3d, 300) / min(5d, 450)", Status.PASS, IS456.ref("Cl. 26.3.3(b)"))
            if ((cs.any { it.status == Status.FAIL }) && guard++ < 20) { t += 10; continue }
            steps += "Waist t = ${f0(t)} mm (d = ${f0(d)}): loads on plan — waist ${f2(waist)}, steps ${f2(stepsW)}, finishes ${f2(s.finish)}, imposed ${f2(s.live)} → w = ${f2(w)}, wu = ${f2(wu)} kN/m²"
            steps += "Mu = wu·L²/8 = ${f2(mu)} kN·m/m → φ${f0(dia)} @ ${f0(sp)} c/c bottom; distribution φ8 @ ${f0(dsp)}; reaction ${f2(vu / 1.5)} kN/m (service) on the supporting beams"
            steps += "SP 34: bottom bars continuous through the kinks into the landings; top bars φ${f0(dia)} @ ${f0(2 * sp)} at the kinks and supports extending 0.3 L = ${f0(300 * span)} mm"
            checks += cs
            res = Result(s, nFlight, perFlight, r, going, span, t, d, wu, mu, dia, sp, 8.0, dsp, vu / 1.5, checks, steps, waist + stepsW + s.finish, s.live)
            break
        }
        return res
    }

    fun nextId(m: com.structura.core.fem.FrameModel) = (m.stairs.maxOfOrNull { it.id } ?: 0) + 1
}
