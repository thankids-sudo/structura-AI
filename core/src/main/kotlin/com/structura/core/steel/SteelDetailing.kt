package com.structura.core.steel

import com.structura.core.rcc.DesignCheck
import com.structura.core.rcc.Status
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Standard detailing of steel frames to IS 800:2007 with the gauges and back marks of SP 6(1) (Handbook for
 * Structural Engineers — Structural Steel Sections) and Indian fabrication practice. Millimetres, kN.
 *
 *  • Holes d0 = d + 1/2/3 mm (Cl. 10.2.1, Table 19); pitch ≥ 2.5d, practice 3d (Cl. 10.2.2); pitch ≤ min(32t, 300)
 *    (Cl. 10.2.3.1); end / edge ≥ 1.7 d0 sheared or 1.5 d0 rolled / machine-cut (Cl. 10.2.4.2), ≤ 12tε (Cl. 10.2.4.3).
 *  • Bolts: bearing type, Vdsb = fub·(nn·Anb + ns·Asb)/(√3·γmb), Vdpb = 2.5·kb·d·t·fu/γmb (Cl. 10.3.3, 10.3.4);
 *    tension Tdb = 0.9·fub·An/γmb ≤ fyb·Asb·γmb/γm0 (Cl. 10.3.5).
 *  • Simple beam-end shear connection: double web cleats (SP 6(1) back marks), bolts through the beam web in double
 *    shear and through the column / girder in single shear; cleat length ≤ clear web depth; ≥ 2 bolts per line.
 *  • Column base: slab base plate, bearing 0.6 fck (Cl. 7.4.1), ts = √(2.5·w·(a² − 0.3b²)·γm0/fy) ≥ tf (Cl. 7.4.3.1);
 *    ≥ 4 holding-down bolts M20, 25–50 mm non-shrink grout; anchor bolt tension from the base moment.
 */
object SteelDetailing {
    private fun r5(v: Double) = ceil(v / 5) * 5
    private fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private const val GMB = 1.25
    private const val GM0 = 1.10

    fun holeDia(d: Double) = d + if (d <= 14) 1.0 else if (d <= 24) 2.0 else 3.0
    /** Standard pitch (3d practice, ≥ 2.5d, Cl. 10.2.2), rounded up to 5 mm. */
    fun pitch(d: Double) = r5(3 * d)
    /** Standard end / edge distance for sheared or flame-cut edges (1.7 d0, Cl. 10.2.4.2), rounded up to 5 mm. */
    fun edge(d: Double, rolled: Boolean = false) = r5((if (rolled) 1.5 else 1.7) * holeDia(d))
    fun maxPitch(t: Double) = min(32 * t, 300.0)
    fun maxEdge(t: Double, fy: Double) = 12 * t * sqrt(250 / fy)

    /** SP 6(1) back mark (gauge from the heel) for an angle leg, mm. */
    fun angleGauge(leg: Double): Double = when {
        leg <= 45 -> 25.0; leg <= 50 -> 28.0; leg <= 65 -> 35.0; leg <= 75 -> 40.0; leg <= 80 -> 45.0
        leg <= 90 -> 50.0; leg <= 100 -> 55.0; leg <= 110 -> 60.0; leg <= 130 -> 75.0; else -> 90.0
    }
    /** Cross-centres of flange holes for an I-section of flange width bf (SP 6(1) practice ≈ 0.55 bf, ≥ tw + 2·edge clearances). */
    fun flangeGauge(bf: Double, tw: Double, d: Double) = max(r5(0.55 * bf), r5(tw + 2 * 1.5 * holeDia(d)))

    data class Bolts(val dia: Double, val grade: String, val fub: Double, val fyb: Double) {
        val asb get() = Math.PI * dia * dia / 4
        val anb get() = 0.78 * asb
        override fun toString() = "M${dia.toInt()} gr. $grade"
    }
    val boltOptions = listOf(Bolts(16.0, "4.6", 400.0, 240.0), Bolts(20.0, "4.6", 400.0, 240.0), Bolts(20.0, "8.8", 800.0, 640.0), Bolts(24.0, "8.8", 800.0, 640.0))

    fun shearValue(b: Bolts, planes: Int) = b.fub * planes * b.anb / (sqrt(3.0) * GMB) / 1e3
    fun bearingValue(b: Bolts, t: Double, fu: Double, e: Double, p: Double): Double {
        val d0 = holeDia(b.dia)
        val kb = minOf(e / (3 * d0), p / (3 * d0) - 0.25, b.fub / fu, 1.0)
        return 2.5 * kb * b.dia * t * fu / GMB / 1e3
    }
    fun tensionValue(b: Bolts) = min(0.9 * b.fub * b.anb / GMB, b.fyb * b.asb * GMB / GM0) / 1e3

    // ------------------------------------------------------------ beam end: double web cleats
    data class Cleat(
        val member: Int, val node: Int, val angle: String, val leg: Double, val tAngle: Double,
        val bolts: Bolts, val nWeb: Int, val nSupport: Int, val pitch: Double, val edge: Double, val gauge: Double, val length: Double,
        val vu: Double, val webCap: Double, val supportCap: Double, val checks: List<DesignCheck>, val support: String,
    ) {
        val summary get() = "2-$angle × ${f0(length)} long, ${nWeb}-$bolts through the web (double shear), ${nSupport}-$bolts to the $support"
    }

    fun cleat(member: Int, node: Int, vu: Double, sec: SteelSection, fu: Double, fy: Double, support: String = "column"): Cleat {
        val clearWeb = sec.depth - 2 * sec.tf - 2 * max(sec.tf, 8.0)
        val (leg, ta) = if (sec.depth <= 300) 75.0 to 8.0 else 90.0 to 10.0
        val vd = vu                                // design shear (kN); ≥ 2 bolts per line regardless
        var chosen: Cleat? = null
        for (b in boltOptions) {
            val p = pitch(b.dia); val e = edge(b.dia)
            // web leg: double shear, bearing on the thinner of the web and 2 × cleat
            val webBolt = min(shearValue(b, 2), bearingValue(b, min(sec.tw, 2 * ta), fu, e, p))
            val supBolt = min(shearValue(b, 1), bearingValue(b, ta, fu, e, p))
            val nWeb = max(2, ceil(vd / webBolt).toInt())
            val nSup = max(2, ceil(vd / (2 * supBolt)).toInt())
            val n = max(nWeb, nSup)
            val length = (n - 1) * p + 2 * e
            if (length <= clearWeb || b == boltOptions.last()) {
                val g = angleGauge(leg)
                val checks = ArrayList<DesignCheck>()
                checks += DesignCheck("Bolts through web", "$n × ${f1(webBolt)} = ${f1(n * webBolt)} kN", "≥ Vu = ${f1(vd)} kN (double shear / bearing)",
                    if (n * webBolt >= vd) Status.PASS else Status.FAIL, "IS 800 Cl. 10.3.3, 10.3.4")
                checks += DesignCheck("Bolts to $support", "2 × $n × ${f1(supBolt)} = ${f1(2 * n * supBolt)} kN", "≥ Vu = ${f1(vd)} kN",
                    if (2 * n * supBolt >= vd) Status.PASS else Status.FAIL, "IS 800 Cl. 10.3.3")
                checks += DesignCheck("Pitch", "${f0(p)} mm", "2.5d = ${f0(2.5 * b.dia)} ≤ p ≤ min(32t, 300) = ${f0(maxPitch(ta))}",
                    if (p >= 2.5 * b.dia && p <= maxPitch(ta)) Status.PASS else Status.FAIL, "IS 800 Cl. 10.2.2, 10.2.3.1")
                checks += DesignCheck("End / edge distance", "${f0(e)} mm", "≥ 1.7·d0 = ${f1(1.7 * holeDia(b.dia))} (sheared), ≤ 12tε = ${f0(maxEdge(ta, fy))}",
                    if (e >= 1.7 * holeDia(b.dia) && e <= maxEdge(ta, fy)) Status.PASS else Status.INFO, "IS 800 Cl. 10.2.4.2, 10.2.4.3")
                checks += DesignCheck("Back mark", "${f0(g)} mm on ${f0(leg)} leg", "SP 6(1) gauge; edge from toe ${f0(leg - g)} ≥ ${f1(1.5 * holeDia(b.dia))}",
                    if (leg - g >= 1.5 * holeDia(b.dia)) Status.PASS else Status.INFO, "SP 6(1)")
                checks += DesignCheck("Cleat length", "${f0(length)} mm", "≤ clear web depth ${f0(clearWeb)} mm",
                    if (length <= clearWeb) Status.PASS else Status.FAIL, "SP 6(1) practice")
                val vCleat = 2 * length * ta * fy / (sqrt(3.0) * GM0) / 1e3
                checks += DesignCheck("Cleat shear yielding", "${f1(vCleat)} kN", "≥ Vu = ${f1(vd)} kN", if (vCleat >= vd) Status.PASS else Status.FAIL, "IS 800 Cl. 8.4.1")
                chosen = Cleat(member, node, "ISA ${f0(leg)}×${f0(leg)}×${f0(ta)}", leg, ta, b, n, 2 * n, p, e, g, length, vd, n * webBolt, 2 * n * supBolt, checks, support)
                break
            }
        }
        return chosen!!
    }

    // ------------------------------------------------------------ column base: slab base plate
    data class BasePlate(
        val member: Int, val node: Int, val l: Double, val b: Double, val t: Double, val bolts: Bolts, val nBolts: Int,
        val boltX: Double, val boltY: Double, val embed: Double, val grout: Double, val pu: Double, val mu: Double, val tension: Double,
        val checks: List<DesignCheck>, val steps: List<String>,
    ) {
        val summary get() = "Base plate ${f0(l)} × ${f0(b)} × ${f0(t)} mm, $nBolts-$bolts HD bolts × ${f0(embed)} embedment, ${f0(grout)} mm grout"
    }

    fun basePlate(member: Int, node: Int, pu: Double, mu: Double, sec: SteelSection, fck: Double = 25.0, fy: Double = 250.0): BasePlate {
        val steps = ArrayList<String>(); val checks = ArrayList<DesignCheck>()
        val h = sec.depth; val bf = sec.width
        val aReq = pu * 1e3 / (0.6 * fck)
        var l = r5(max(h + 200, sqrt(aReq * h / bf)))
        var b = r5(max(bf + 200, aReq / l))
        // moment: keep the bearing pressure under 0.6 fck with a linear distribution
        fun qmax() = pu * 1e3 / (l * b) + 6 * mu * 1e6 / (b * l * l)
        while (qmax() > 0.6 * fck && l < 3 * h + 600) { l += 25.0; b = r5(max(b, l * bf / h)) }
        val w = pu * 1e3 / (l * b)
        val a = (l - 0.95 * h) / 2; val bb = (b - 0.8 * bf) / 2
        val big = max(a, bb); val small = min(a, bb)
        val ts = max(r5(sqrt(max(0.0, 2.5 * max(w, qmax()) * (big * big - 0.3 * small * small) * GM0 / fy))), sec.tf).let { max(it, 12.0) }
        steps += "Required bearing area Pu/(0.6 fck) = ${f0(aReq)} mm² → plate ${f0(l)} × ${f0(b)} mm (Cl. 7.4.1)"
        steps += "w = ${f1(w)} MPa, qmax with Mu = ${f1(qmax())} MPa; projections a = ${f0(a)}, b = ${f0(bb)} mm"
        steps += "ts = √(2.5·w·(a² − 0.3b²)·γm0/fy) → ${f0(ts)} mm (≥ tf = ${f1(sec.tf)}, Cl. 7.4.3.1)"
        // anchor bolts: 4 minimum; tension on one side from the moment
        val lever = l - 2 * 50.0
        val tension = max(0.0, mu * 1e3 / lever - pu / 2)                     // kN on one side
        val bolt = if (tension <= 2 * tensionValue(boltOptions[1])) boltOptions[1] else boltOptions[3]
        val perSide = max(2, ceil(tension / tensionValue(bolt)).toInt())
        val n = 2 * perSide
        val ld = 0.87 * 240 * bolt.dia / (4 * 1.2)                          // plain bar bond in M20+ concrete, IS 456 Cl. 26.2.1.1
        val embed = r5(max(450.0, max(ld, 20 * bolt.dia)))
        steps += "Anchor tension T = Mu/z − Pu/2 = ${f1(tension)} kN per side (z = ${f0(lever)} mm) → $perSide-$bolt per side, Tdb = ${f1(tensionValue(bolt))} kN (Cl. 10.3.5)"
        checks += DesignCheck("Bearing pressure", "${f1(qmax())} MPa", "≤ 0.6 fck = ${f1(0.6 * fck)} MPa", if (qmax() <= 0.6 * fck + 1e-9) Status.PASS else Status.FAIL, "IS 800 Cl. 7.4.1")
        checks += DesignCheck("Plate thickness", "${f0(ts)} mm", "≥ tf and ≥ √(2.5w(a² − 0.3b²)γm0/fy)", Status.PASS, "IS 800 Cl. 7.4.3.1")
        checks += DesignCheck("Holding-down bolts", "$n-$bolt", "≥ 4 bolts; tension ${f1(tension)} ≤ $perSide × ${f1(tensionValue(bolt))} kN",
            if (perSide * tensionValue(bolt) >= tension) Status.PASS else Status.FAIL, "IS 800 Cl. 10.3.5; SP 6(1)")
        checks += DesignCheck("Bolt edge distance", "50 mm", "≥ 1.7·d0 = ${f1(1.7 * holeDia(bolt.dia))} (oversize holes d+6 with plate washers)",
            if (50 >= 1.7 * holeDia(bolt.dia)) Status.PASS else Status.INFO, "IS 800 Cl. 10.2.4.2")
        checks += DesignCheck("Shear at base", "friction 0.45·Pu = ${f1(0.45 * pu)} kN", "shear key if Vu exceeds it", Status.INFO, "IS 800 Cl. 7.4 practice")
        return BasePlate(member, node, l, b, ts, bolt, n, l - 2 * 50, b - 2 * 50, embed, 40.0, pu, mu, tension, checks, steps)
    }

    /** Detailing notes for drawings and reports. */
    val notes = listOf(
        "Steel IS 2062 E250 (unless noted); bolts IS 1363 (4.6) / IS 3757 (8.8, HSFG) with IS 2016 washers; welds IS 816, E7018 electrodes.",
        "Holes drilled or sub-punched and reamed; d0 = d + 2 mm for M16–M24 (IS 800 Cl. 10.2.1); HD bolt holes d + 6 mm with plate washers.",
        "Pitch 3d practice (≥ 2.5d, Cl. 10.2.2), ≤ min(32t, 300) (Cl. 10.2.3.1); edge ≥ 1.7 d0 sheared, ≥ 1.5 d0 rolled (Cl. 10.2.4.2).",
        "Gauges / back marks to SP 6(1); minimum 2 bolts per connection; minimum plate thickness 6 mm (exposed), 8 mm for cleats and gussets.",
        "Fillet weld size ≥ Table 21 minimum, ≤ thinner part − 1.5 mm (Cl. 10.5.8); shop welds, site connections bolted.",
        "Fabrication and erection tolerances per IS 800 Section 17 and IS 7215; surface preparation and painting per IS 1477; grout non-shrink, 25–50 mm.",
        "Members marked with the piece mark and erection mark; column base levels shimmed with steel packs before grouting.",
    )

    // ------------------------------------------------------------ whole model
    class ModelDetail(val cleats: List<Cleat>, val bases: List<BasePlate>, val sections: Map<Int, SteelSection>) {
        val ok get() = cleats.all { c -> c.checks.none { it.status == Status.FAIL } } && bases.all { b -> b.checks.none { it.status == Status.FAIL } }
    }

    /** Standard connections for every checked steel member: cleats at beam ends framing into members, base plates at supported column feet. */
    fun forModel(model: com.structura.core.fem.FrameModel, checks: List<SteelModelCheck.MemberCheck>, fck: Double = 25.0): ModelDetail {
        val cleats = ArrayList<Cleat>(); val bases = ArrayList<BasePlate>(); val secs = HashMap<Int, SteelSection>()
        fun vertical(m: com.structura.core.fem.Member): Boolean { val d = model.node(m.j).pos - model.node(m.i).pos; return kotlin.math.abs(d.z) > 0.9 * d.length }
        for (c in checks) {
            val m = model.members.firstOrNull { it.id == c.member } ?: continue
            val sec = SteelModelCheck.steelSection(m.section) ?: continue
            if (sec.family != SteelSection.Family.I && sec.family != SteelSection.Family.WELDED_I && sec.family != SteelSection.Family.CHANNEL) continue
            secs[m.id] = sec
            val hi = "350" in c.grade
            val fy = if (hi) 350.0 else 250.0; val fu = if (hi) 490.0 else 410.0
            if (vertical(m)) {
                val low = if (model.node(m.i).z <= model.node(m.j).z) m.i else m.j
                if (model.supports.any { it.node == low }) runCatching { bases += basePlate(m.id, low, kotlin.math.abs(c.p).coerceAtLeast(10.0), kotlin.math.abs(c.mMajor), sec, fck, fy) }
            } else for (n in listOf(m.i, m.j)) {
                val others = model.members.filter { it.id != m.id && (it.i == n || it.j == n) }
                if (others.isEmpty() && model.supports.none { it.node == n }) continue
                val sup = if (others.any { vertical(it) }) "column" else if (others.isNotEmpty()) "girder" else "support"
                runCatching { cleats += cleat(m.id, n, kotlin.math.abs(c.v).coerceAtLeast(10.0), sec, fu, fy, sup) }
            }
        }
        return ModelDetail(cleats, bases, secs)
    }
}
