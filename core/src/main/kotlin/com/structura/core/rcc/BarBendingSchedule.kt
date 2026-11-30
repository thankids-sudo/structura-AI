package com.structura.core.rcc

import kotlin.math.ceil
import kotlin.math.max

/** One row of a bar bending schedule. Lengths in mm, weights in kg. */
data class BbsRow(
    val member: String,
    val mark: String,
    val description: String,
    val dia: Double,
    val count: Int,
    val shape: String,
    val cutLength: Double,
    val formula: String,
) {
    /** Unit weight d²/162 kg/m (IS 1786 nominal mass). */
    val unitWeight: Double get() = dia * dia / 162.0
    val totalLength: Double get() = count * cutLength / 1000.0
    val weight: Double get() = totalLength * unitWeight
}

/**
 * Bar bending schedules (IS 2502 practice): 90° bend deduction 2φ, 135° deduction 3φ, hook / anchorage
 * extension 10φ for stirrups and ties, 12φ legs for main bars. Formulas are listed per row so a
 * colleague can check them. Cutting lengths are rounded up to 10 mm.
 */
object BarBendingSchedule {
    private fun r10(v: Double) = ceil(v / 10) * 10

    /**
     * Beam BBS detailed per SP 34 (see [Sp34]): continuing and curtailed bottom bars, hangers, extra top bars over the
     * supports to 0.15 l / 0.25 l, exterior-joint anchorage Ld + 10φ − 8φ with a 90° leg, links with 2d hinge zones.
     * An interior (continuous) end is cut at the support centre line — the adjoining span's bars carry on.
     */
    fun beam(
        inp: BeamInput, res: BeamResult, supportWidth: Double = 230.0, name: String = "Beam",
        endA: Sp34.End? = null, endB: Sp34.End? = null, topAtSupport: BarArrangement? = null, ductile: Boolean? = null,
    ): List<BbsRow> {
        val cantilever = inp.support == com.structura.core.codes.IS456.Support.CANTILEVER
        val clear = if (cantilever) inp.effectiveSpan else inp.effectiveSpan - supportWidth
        val lt = if (cantilever) supportWidth + clear else clear + 2 * supportWidth
        val c = inp.clearCover
        val rows = ArrayList<BbsRow>()
        val m = res.tensionBars
        val sv = res.stirrupSpacing ?: 150.0
        val a = inp.widthB - 2 * c - inp.stirrupDia     // c/c of stirrup legs
        val bb = inp.overallDepthD - 2 * c - inp.stirrupDia
        val stirLen = r10(2 * (a + bb) + 2 * Sp34.hookExtension(inp.stirrupDia) - 3 * 2 * inp.stirrupDia - 2 * 3 * inp.stirrupDia)
        val stirFormula = "2(a + b) + 2×max(10φ, 75) − 3×2φ − 2×3φ, a = ${a.toInt()}, b = ${bb.toInt()}"
        if (cantilever) {
            val leg = 12 * m.dia
            val anchor = Sp34.ld(m.dia, inp.fck, inp.fy)
            rows += BbsRow(name, "A", "Main top bars (tension), Ld ${anchor.toInt()} into support", m.dia, m.count, "⌐ (90° leg at the tip)",
                r10(clear - c + anchor + leg - 2 * m.dia), "clear − c + Ld + 12φ − 2φ")
            val top = res.compressionBars ?: BarArrangement(2, inp.compBarDia)
            rows += BbsRow(name, "B", "Bottom bars", top.dia, top.count, "— straight", r10(lt - 2 * c), "L − 2c")
            val n = (ceil((clear - 50 - c) / sv) + 1).toInt()
            rows += BbsRow(name, "C", "${inp.stirrupLegs}-legged stirrups @ ${sv.toInt()} c/c", inp.stirrupDia, n, "▭ with 135° hooks", stirLen, stirFormula)
            return rows
        }
        val defEnd = if (inp.support == com.structura.core.codes.IS456.Support.CONTINUOUS) Sp34.End.INTERIOR else Sp34.End.SIMPLE
        val eA = endA ?: defEnd; val eB = endB ?: defEnd
        val duct = ductile ?: (inp.support == com.structura.core.codes.IS456.Support.CONTINUOUS || eA == Sp34.End.EXTERIOR || eB == Sp34.End.EXTERIOR)
        val hang = res.compressionBars ?: BarArrangement(2, inp.compBarDia)
        val topSup = topAtSupport ?: hang
        val plan = Sp34.beamPlan(clear, res.effectiveDepth, eA, eB, m.count, m.dia, topSup.count, topSup.dia, sv, inp.fck, inp.fy, duct, supportWidth, supportWidth)
        /** Length beyond the support face and its formula, for a bar of [phi] reaching an end of type [e]. */
        fun ext(e: Sp34.End, phi: Double): Pair<Double, String> = when (e) {
            Sp34.End.INTERIOR -> supportWidth / 2 to "w/2 (continuous)"
            Sp34.End.EXTERIOR -> {
                val horiz = supportWidth - c - 16
                val leg = maxOf(12 * phi, Sp34.exteriorAnchorage(phi, inp.fck, inp.fy) - horiz)
                horiz + leg - 2 * phi to "(w − c − 16) + leg ${leg.toInt()} − 2φ"
            }
            else -> supportWidth - c + 12 * phi - 2 * phi to "(w − c) + 12φ − 2φ"
        }
        fun through(phi: Double): Pair<Double, String> { val (ea, fa) = ext(eA, phi); val (eb, fb) = ext(eB, phi); return clear + ea + eb to "clear ${clear.toInt()} + $fa + $fb" }
        val (lBot, fBot) = through(m.dia)
        rows += BbsRow(name, "A1", "Bottom bars into both supports (SP 34 Fig. 8.15)", m.dia, plan.nBotCont, "⌐¬ / — by end type", r10(lBot), fBot)
        if (plan.nBotCont < m.count)
            rows += BbsRow(name, "A2", "Bottom bars curtailed ${"%.2f".format(java.util.Locale.US, plan.botStopA / clear)} l / ${"%.2f".format(java.util.Locale.US, plan.botStopB / clear)} l from faces", m.dia,
                m.count - plan.nBotCont, "— straight", r10(clear - plan.botStopA - plan.botStopB), "clear − ${plan.botStopA.toInt()} − ${plan.botStopB.toInt()}")
        val (lTop, fTop) = through(hang.dia)
        rows += BbsRow(name, "B1", if (res.compressionBars != null) "Compression bars (through)" else "Hanger / continuous top bars (≥ 2, IS 13920 Cl. 6.2.1)", hang.dia, hang.count, "⌐¬ / — by end type", r10(lTop), fTop)
        val extras = Sp34.topExtras(topSup.count)
        if (extras > 0) {
            val first = (extras + 1) / 2; val second = extras - first
            for ((k, n) in listOf(1 to first, 2 to second)) if (n > 0) {
                for ((e, stop) in listOf(eA to (if (k == 1) plan.topFirstA else plan.topSecondA), eB to (if (k == 1) plan.topFirstB else plan.topSecondB))) {
                    if (e == Sp34.End.FREE) continue
                    val (ee, fe) = ext(e, topSup.dia)
                    rows += BbsRow(name, "B${rows.count { it.mark.startsWith("B") } + 1}", "Extra top bars over ${if (e == eA) "left" else "right"} support to ${stop.toInt()} from face",
                        topSup.dia, n, "⌐ / — by end type", r10(stop + ee), "${stop.toInt()} + $fe")
                }
            }
        }
        rows += BbsRow(name, "C", "${inp.stirrupLegs}-legged links: 2d zones @ ${plan.sh.toInt()}, else @ ${plan.sv.toInt()} c/c", inp.stirrupDia, plan.links.size, "▭ with 135° hooks", stirLen, stirFormula)
        return rows
    }

    fun slab(inp: SlabInput, res: SlabResult, name: String = "Slab"): List<BbsRow> {
        val lx = minOf(inp.lx, inp.ly) * 1000; val ly = maxOf(inp.lx, inp.ly) * 1000
        val c = inp.clearCover
        val rows = ArrayList<BbsRow>()
        val nx = ceil(ly / res.spacingX).toInt() + 1
        rows += BbsRow(name, "S1", "Short-span bars @ ${res.spacingX.toInt()} c/c", inp.barDia, nx, "— straight (hooks/cranks as detailed)",
            r10(lx + 2 * 10 * inp.barDia - 2 * c), "lx − 2c + 2×10φ anchorage")
        val dia2 = if (inp.twoWay) inp.barDia else inp.distBarDia
        val ny = ceil(lx / res.spacingY).toInt() + 1
        rows += BbsRow(name, "S2", if (inp.twoWay) "Long-span bars @ ${res.spacingY.toInt()} c/c" else "Distribution bars @ ${res.spacingY.toInt()} c/c",
            dia2, ny, "— straight", r10(ly + 2 * 10 * dia2 - 2 * c), "ly − 2c + 2×10φ")
        res.top?.let { t ->
            val leg = inp.thickness - 2 * c
            val e = inp.edgeCase
            val contLong = 2 - e.discLong; val contShort = 2 - e.discShort
            if (t.spacingXNeg > 0 && contLong > 0) {
                val n = (ceil(ly / t.spacingXNeg).toInt() + 1) * contLong
                rows += BbsRow(name, "S3", "Top bars over continuous long edge(s) ×$contLong @ ${t.spacingXNeg.toInt()} c/c", inp.barDia, n, "⌐¬ (legs down to bottom cover)",
                    r10(0.3 * lx + 2 * leg - 2 * 2 * inp.barDia), "0.3·lx (this panel) + 2 × leg ${leg.toInt()} − 2×2φ; add the 0.3·l on the adjoining panel side")
            }
            if (t.spacingYNeg > 0 && contShort > 0) {
                val n = (ceil(lx / t.spacingYNeg).toInt() + 1) * contShort
                rows += BbsRow(name, "S4", "Top bars over continuous short edge(s) ×$contShort @ ${t.spacingYNeg.toInt()} c/c", inp.barDia, n, "⌐¬ (legs down to bottom cover)",
                    r10(0.3 * lx + 2 * leg - 2 * 2 * inp.barDia), "0.3·lx + 2 × leg − 2×2φ (adjoining side extra)")
            }
            if (t.torsionFullCorners + t.torsionHalfCorners > 0 && t.torsionSpacing > 0) {
                val ext = t.torsionExtent * 1000
                val perLayer = ceil(ext / t.torsionSpacing).toInt() + 1
                val nFull = perLayer * 4 * t.torsionFullCorners
                val nHalf = (ceil(ext / (2 * t.torsionSpacing)).toInt() + 1) * 4 * t.torsionHalfCorners
                rows += BbsRow(name, "S5", "Corner torsion mesh, 4 layers (${t.torsionFullCorners} full @ ${t.torsionSpacing.toInt()}, ${t.torsionHalfCorners} half @ ${(2 * t.torsionSpacing).toInt()})",
                    inp.barDia, nFull + nHalf, "— straight", r10(ext - c), "lx/5 − c")
            }
        }
        return rows
    }

    fun footing(inp: FootingInput, res: FootingResult, name: String = "Footing"): List<BbsRow> {
        val c = inp.clearCover
        val leg = max(res.depth - 2 * c - 2 * inp.barDia, 0.0)
        return listOf(
            BbsRow(name, "F1", "Bars parallel to L", inp.barDia, res.barsL, "⊔ (legs up at both ends)",
                r10(res.lengthL - 2 * c + 2 * leg - 2 * 2 * inp.barDia), "L − 2c + 2×leg − 2×2φ, leg = ${leg.toInt()}"),
            BbsRow(name, "F2", "Bars parallel to B (${res.centralBandBars} in central band)", inp.barDia, res.barsB, "⊔ (legs up at both ends)",
                r10(res.widthB - 2 * c + 2 * leg - 2 * 2 * inp.barDia), "B − 2c + 2×leg − 2×2φ"),
        )
    }

    /** Column BBS per SP 34 / IS 13920: main bars with lap in the middle half, hoops with lo confinement zones. */
    fun column(inp: ColumnInput, res: ColumnResult, height: Double = inp.unsupportedLength, lap: Double = 0.0, name: String = "Column", beamDepth: Double = 450.0, ductile: Boolean = true): List<BbsRow> {
        val nBars = 2 * inp.nb + 2 * inp.nd - 4
        val c = inp.clearCover
        val a = inp.b - 2 * c - inp.tieDia; val bb = inp.d - 2 * c - inp.tieDia
        val plan = Sp34.columnPlan(inp.b, inp.d, height, inp.barDia, res.tiePitch, inp.fck, inp.fy, ductile)
        val lapL = if (lap > 0) lap * inp.barDia else plan.lap
        val jointTies = (ceil(beamDepth / plan.sc)).toInt()
        val tieLen = r10(2 * (a + bb) + 2 * Sp34.hookExtension(inp.tieDia) - 3 * 2 * inp.tieDia - 2 * 3 * inp.tieDia)
        return listOf(
            BbsRow(name, "K1", "Main bars, lap ${lapL.toInt()} in the middle half (cranked 1:6)", inp.barDia, nBars, "| straight (crank at lap)",
                r10(height + beamDepth + lapL), "clear ${height.toInt()} + beam ${beamDepth.toInt()} + lap ${lapL.toInt()}"),
            BbsRow(name, "K2", "Hoops: lo ${plan.lo.toInt()} @ ${plan.sc.toInt()}, middle @ ${res.tiePitch.toInt()} c/c", inp.tieDia, plan.ties.size, "▭ with 135° hooks", tieLen,
                "2(a + b) + 2×max(10φ, 75) − 3×2φ − 2×3φ"),
            BbsRow(name, "K3", "Hoops through the joint @ ${plan.sc.toInt()} (IS 13920 Cl. 9.1)", inp.tieDia, jointTies, "▭ with 135° hooks", tieLen, "beam depth / ${plan.sc.toInt()}"),
        )
    }

    fun csv(rows: List<BbsRow>): String = buildString {
        appendLine("Structura AI — Bar Bending Schedule (IS 2502 practice; unit weight d²/162 kg/m)")
        appendLine("Member,Mark,Description,Dia (mm),No.,Shape,Cut length (mm),Total length (m),Unit wt (kg/m),Weight (kg),Formula")
        for (r in rows) appendLine(listOf(r.member, r.mark, r.description, r.dia.toInt(), r.count, r.shape, r.cutLength.toInt(),
            "%.2f".format(r.totalLength), "%.3f".format(r.unitWeight), "%.2f".format(r.weight), r.formula).joinToString(",") { "\"$it\"" })
        val byDia = rows.groupBy { it.dia.toInt() }.toSortedMap()
        appendLine()
        appendLine("Summary by diameter")
        for ((d, rs) in byDia) appendLine("\"φ$d\",\"${"%.2f".format(rs.sumOf { it.totalLength })} m\",\"${"%.2f".format(rs.sumOf { it.weight })} kg\"")
        appendLine("\"Total\",,\"${"%.2f".format(rows.sumOf { it.weight })} kg\"")
    }
}
