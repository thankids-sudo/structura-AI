package com.structura.core.rcc

import com.structura.core.codes.IS456
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * RCC sunshade (chajja) cast monolithic with a lintel — a cantilever slab of projection p (IS 456 / SP 34 practice):
 *  • Loads: self-weight (tapered root t1 → tip 75 mm), finishes 0.5 kN/m², live 0.75 kN/m² (IS 875-2, roofs not accessible).
 *  • Main steel at the TOP (cantilever, hogging), anchored Ld into the lintel and bent down; distribution 0.12 % (Cl. 26.5.2.1).
 *  • l/d ≤ 7 (Cl. 23.2.1), spacing ≤ min(3d, 300) main, ≤ min(5d, 450) distribution (Cl. 26.3.3(b)), shear τv ≤ k·τc (Cl. 40.2.1.1).
 *  • Lintel: extra UDL and torsion T = wu·p·(p/2 + b/2) per metre → Ve = Vu + 1.6T/b, Me = Mu + T(1 + D/b)/1.7 (Cl. 41.3, 41.4).
 */
object Sunshade {
    const val TIP = 75.0
    const val FINISH = 0.5
    const val LIVE = 0.75

    data class Result(
        val projection: Double, val tRoot: Double, val tTip: Double, val d: Double, val mu: Double, val vu: Double,
        val dia: Double, val spacing: Double, val distDia: Double, val distSpacing: Double, val anchor: Double,
        val udlDL: Double, val udlLL: Double, val torsionPerM: Double,
        val checks: List<DesignCheck>, val steps: List<String>,
    ) {
        val ok get() = checks.none { it.status == Status.FAIL }
        val summary get() = "Sunshade ${f0(projection)} mm, ${f0(tRoot)}/${f0(tTip)} thick · top φ${f0(dia)} @ ${f0(spacing)}, dist φ${f0(distDia)} @ ${f0(distSpacing)} · ${if (ok) "✔" else "✘"}"
    }

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f3(v: Double) = String.format(java.util.Locale.US, "%.3f", v)

    /** [p] projection mm, [lintelB] lintel width mm; returns the design per metre run. */
    fun design(p: Double, lintelB: Double = 230.0, fck: Double = 25.0, fy: Double = 500.0, cover: Double = 20.0, dia: Double = 8.0): Result {
        val checks = ArrayList<DesignCheck>(); val steps = ArrayList<String>()
        val dReq = p / 7
        val tRoot = max(100.0, ceil((dReq + cover + dia / 2) / 5) * 5)
        val d = tRoot - cover - dia / 2
        val tAvg = (tRoot + TIP) / 2
        val gk = 25 * tAvg / 1000 + FINISH
        val wu = 1.5 * (gk + LIVE)
        val pm = p / 1000
        val mu = wu * pm * pm / 2
        val vu = wu * pm
        steps += "Root thickness ${f0(tRoot)} mm (l/d ≤ 7 → d ≥ ${f0(dReq)} mm), tip ${f0(TIP)} mm; gk = 25 × ${f0(tAvg)}/1000 + ${f1(FINISH)} = ${f2(gk)} kN/m², qk ${f2(LIVE)} kN/m²"
        steps += "wu = 1.5(gk + qk) = ${f2(wu)} kN/m²; Mu = wu·p²/2 = ${f2(mu)} kN·m/m; Vu = wu·p = ${f2(vu)} kN/m"
        val astMin = 0.0012 * 1000 * tRoot
        val ast = max(SlabDesigner.astFor(mu, d, fck, fy), astMin)
        val aBar = Math.PI * dia * dia / 4
        val sp = floor(min(min(1000 * aBar / ast, 3 * d), 300.0) / 5) * 5
        val distAst = 0.0012 * 1000 * tAvg
        val distSp = floor(min(min(1000 * aBar / distAst, 5 * d), 450.0) / 5) * 5
        steps += "Ast = ${f0(ast)} mm²/m (min 0.12 % = ${f0(astMin)}) → φ${f0(dia)} @ ${f0(sp)} c/c at the top; distribution φ${f0(dia)} @ ${f0(distSp)}"
        val ld = Sp34.ld(dia, fck, fy)
        steps += "Anchorage of the top bars into the lintel ≥ Ld = ${f0(ld)} mm: run across the lintel and bend down (SP 34)"
        checks += DesignCheck("Span / depth", "p/d = ${f2(p / d)}", "≤ 7 (cantilever)", if (p / d <= 7.0 + 1e-9) Status.PASS else Status.FAIL, IS456.ref("Cl. 23.2.1"))
        checks += DesignCheck("Flexure", "Mu ${f2(mu)} kN·m/m", "Ast ${f0(ast)} provided ${f0(1000 * aBar / sp)} mm²/m", Status.PASS, IS456.ref("Cl. 38.1, Annex G"))
        val pt = 100 * (1000 * aBar / sp) / (1000 * d)
        val k = when { tRoot >= 300 -> 1.0; tRoot <= 150 -> 1.3; else -> 1.3 - 0.3 * (tRoot - 150) / 150 }
        val tv = vu * 1000 / (1000 * d); val tc = k * IS456.tauC(pt, fck)
        checks += DesignCheck("Shear", "τv ${f3(tv)} MPa", "≤ k·τc = ${f3(tc)} MPa", if (tv <= tc) Status.PASS else Status.FAIL, IS456.ref("Cl. 40.2.1.1"))
        checks += DesignCheck("Bar spacing", "main ${f0(sp)}, distribution ${f0(distSp)} mm", "≤ min(3d, 300) / min(5d, 450)", Status.PASS, IS456.ref("Cl. 26.3.3(b)"))
        checks += DesignCheck("Anchorage", "Ld ${f0(ld)} mm", "available across lintel ${f0(lintelB - 2 * 25)} mm + bend down", if (lintelB - 50 + 8 * dia + 300 >= ld) Status.PASS else Status.INFO, IS456.ref("Cl. 26.2.1, 26.2.2.1"))
        val torsion = wu * pm * (pm / 2 + lintelB / 2000)
        steps += "To the lintel per metre: DL ${f2(gk * pm)} kN/m, LL ${f2(LIVE * pm)} kN/m (characteristic) and torsion Tu = wu·p(p/2 + b/2) = ${f2(torsion)} kN·m/m"
        return Result(p, tRoot, TIP, d, mu, vu, dia, sp, dia, distSp, ld, gk * pm, LIVE * pm, torsion, checks, steps)
    }

    /** Lintel torsion checks (Cl. 41) for a lintel of span [span] m carrying a sunshade: [vu], [mu] lintel actions (kN, kN·m). */
    fun lintelTorsion(r: Result, span: Double, b: Double, dd: Double, d: Double, vu: Double, mu: Double, muLim: Double, fck: Double): List<DesignCheck> {
        val tu = r.torsionPerM * span / 2                    // fixed-ended lintel: end torsion
        val ve = vu + 1.6 * tu * 1000 / b
        val tve = ve * 1000 / (b * d)
        val me = mu + tu * (1 + dd / b) / 1.7
        return listOf(
            DesignCheck("Lintel torsion from sunshade", "Tu = ${f2(tu)} kN·m → Ve = ${f1(ve)} kN, τve ${f3(tve)} MPa", "≤ τc,max ${f2(IS456.tauCMax(fck))} MPa; closed stirrups (Cl. 41.4.3)",
                if (tve <= IS456.tauCMax(fck)) Status.PASS else Status.FAIL, IS456.ref("Cl. 41.3.1")),
            DesignCheck("Lintel equivalent moment", "Me = Mu + Tu(1 + D/b)/1.7 = ${f2(me)} kN·m", "≤ Mu,lim ${f2(muLim)} kN·m", if (me <= muLim) Status.PASS else Status.FAIL, IS456.ref("Cl. 41.4.2")),
        )
    }
}
