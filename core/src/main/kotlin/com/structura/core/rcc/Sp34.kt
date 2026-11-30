package com.structura.core.rcc

import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * Detailing rules of SP 34:1987 (Handbook on Concrete Reinforcement and Detailing) read with IS 456:2000 and
 * IS 13920:2016, in one place so the 3D scene, the 2D detail drawings, the BBS and the reports all use the same numbers.
 * Lengths are in mm unless stated.
 *
 *  • Development length Ld = φ·0.87fy / (4 τbd), τbd +60 % for deformed bars, +25 % in compression — IS 456 Cl. 26.2.1.
 *  • Bend anchorage value 4φ per 45°, max 16φ — 90° bend = 8φ (Cl. 26.2.2.1(b)).
 *  • Anchorage of beam bars at an exterior joint = Ld + 10φ − 90° bend allowance, measured from the inner face of the
 *    column, bars bent at the far face inside the column bars — IS 13920 Cl. 6.2.5, Fig. 2; SP 34 Section 8.
 *  • Simplified curtailment (SP 34 Fig. 8.15, coefficient-designed members): bottom bars — at least half run into the
 *    supports (≥ 1/3 SS, ≥ 1/4 continuous, Cl. 26.2.3.3), the rest stop 0.1 l from an end support and 0.15 l from an
 *    intermediate support face. Top bars over a support — first group to 0.15 l, the rest to 0.25 l from the face
 *    (Cl. 26.2.3.4: ≥ 1/3 beyond the point of inflection by d, 12φ or ln/16). At a simple support, top bars of half the
 *    bottom area to 0.1 l.
 *  • Beam links: first at 50 mm from the face; 2d hinge zone at min(d/4, 8φ, 100) — IS 13920 Cl. 6.3.5; d/2 elsewhere.
 *  • Column hoops: confining zone lo = max(D, lc/6, 450) at min(Dmin/4, 6φ, 100) — IS 13920 Cl. 8.1, 8.2 (2016: 7.4);
 *    continued through the joint (Cl. 9.1); laps only in the middle half with hoops ≤ 150 (Cl. 7.3.5 / 2016: 7.2.1).
 *  • Hoops and links: 135° hooks with 10φ, ≥ 75 mm extension (IS 13920 Cl. 4.3, SP 34 Fig. 8.4).
 *  • Lap ≥ Ld in tension, not within a joint, within 2d of a face or at a hinge — IS 13920 Cl. 6.2.6.
 *  • Column bars at the roof bent 90° into the beam / slab by 12φ; column starters rest on the footing mat with a
 *    90° L-leg (SP 34 Fig. 7.4/8.x practice, Cl. 34.4 dowels ≥ Ld in compression).
 */
object Sp34 {
    /** Design bond stress for deformed bars in tension, IS 456 Cl. 26.2.1.1 (+60 %). */
    fun tauBd(fck: Double): Double = 1.6 * when {
        fck >= 40 -> 1.9; fck >= 35 -> 1.7; fck >= 30 -> 1.5; fck >= 25 -> 1.4; fck >= 20 -> 1.2; else -> 1.0
    }

    /** Development length Ld, mm (Cl. 26.2.1). */
    fun ld(phi: Double, fck: Double, fy: Double = 500.0, compression: Boolean = false): Double =
        phi * 0.87 * fy / (4 * tauBd(fck) * (if (compression) 1.25 else 1.0))

    /** Anchorage value of a 90° standard bend, Cl. 26.2.2.1(b). */
    fun bend90(phi: Double) = 8 * phi

    /** Required anchorage of a beam bar at an exterior joint, measured from the inner column face (IS 13920 Fig. 2). */
    fun exteriorAnchorage(phi: Double, fck: Double, fy: Double = 500.0) = ld(phi, fck, fy) + 10 * phi - bend90(phi)

    /** Hook extension of a 135° hook on a hoop / link. */
    fun hookExtension(phi: Double) = max(10 * phi, 75.0)

    /** Lap length in tension (= Ld, IS 13920 Cl. 6.2.6; IS 456 Cl. 26.2.5.1 ≥ max(Ld, 30φ)). */
    fun lapTension(phi: Double, fck: Double, fy: Double = 500.0) = max(ld(phi, fck, fy), 30 * phi)

    /** Column lap (bars in compression/tension reversal): ≥ Ld in tension, 50φ common practice. */
    fun lapColumn(phi: Double, fck: Double, fy: Double = 500.0) = max(lapTension(phi, fck, fy), 50 * phi).let { ceil(it / 10) * 10 }

    // ---------------------------------------------------------------- beams

    enum class End { EXTERIOR, INTERIOR, SIMPLE, FREE }

    /** Hinge-zone (IS 13920 Cl. 6.3.5) and general link spacing for a beam of effective depth d. */
    fun beamHingeSpacing(d: Double, phiMin: Double): Double = floor(min(min(d / 4, 8 * phiMin), 100.0) / 5) * 5
    fun beamGeneralSpacing(d: Double, designed: Double): Double = floor(min(designed, d / 2) / 5) * 5

    /**
     * Link positions measured from the left face over a clear span [ln] (mm): first link 50 mm from each face,
     * hinge zones of 2d at each end that frames into a support ([hingeA], [hingeB]) at [sh], [sv] elsewhere.
     */
    fun linkPositions(ln: Double, d: Double, sv: Double, sh: Double, hingeA: Boolean, hingeB: Boolean): List<Double> {
        if (ln < 120) return listOf(ln / 2)
        val out = ArrayList<Double>()
        val zA = if (hingeA) min(2 * d, ln / 2) else 0.0
        val zB = if (hingeB) max(ln - 2 * d, ln / 2) else ln
        var x = 50.0
        while (x <= ln - 50 + 1e-6) {
            out += x
            val s = if (x < zA || x >= zB) sh else sv
            // do not overshoot into a hinge zone at the general spacing
            x = if (x < zB && x + s > zB && s > sh) zB else x + s
        }
        if (out.isEmpty() || ln - 50 - out.last() > 1.0) out += ln - 50
        return out
    }

    /** Curtailment of bottom (span) bars measured from the face at that end, as a fraction of the clear span. */
    fun bottomStopFraction(end: End) = when (end) { End.INTERIOR -> 0.15; End.EXTERIOR -> 0.10; End.SIMPLE -> 0.10; End.FREE -> 0.0 }

    /** Number of bottom bars that must run into the supports: ≥ half (SP 34 Fig. 8.15), never fewer than 2. */
    fun bottomContinuing(n: Int) = if (n <= 2) n else max(2, ceil(n / 2.0).toInt())

    /** Top bars over a support: two corner bars run through as hangers (IS 13920 Cl. 6.2.1 — ≥ 2 bars throughout). */
    fun topExtras(n: Int) = max(0, n - 2)

    /** Distances from the support face to the ends of the first / second group of extra top bars. */
    fun topStopFirst(ln: Double, end: End) = if (end == End.SIMPLE) 0.10 * ln else 0.15 * ln
    fun topStopSecond(ln: Double, end: End) = if (end == End.SIMPLE) 0.10 * ln else 0.25 * ln

    /** Cl. 26.2.3.4: negative bars must extend beyond the point of inflection by max(d, 12φ, ln/16). */
    fun inflectionExtension(d: Double, phi: Double, ln: Double) = max(max(d, 12 * phi), ln / 16)

    /** Detailing summary of a beam for the drawing / BBS / report, lengths in mm. */
    data class BeamPlan(
        val ln: Double, val endA: End, val endB: End,
        val nBot: Int, val dBot: Double, val nBotCont: Int, val botStopA: Double, val botStopB: Double,
        val nTop: Int, val dTop: Double, val nHang: Int, val topFirstA: Double, val topSecondA: Double, val topFirstB: Double, val topSecondB: Double,
        val anchorBot: Double, val anchorTop: Double, val ldBot: Double, val ldTop: Double,
        val sv: Double, val sh: Double, val hinge: Double, val links: List<Double>, val lap: Double,
        val notes: List<String>,
    )

    fun beamPlan(
        ln: Double, d: Double, endA: End, endB: End, nBot: Int, dBot: Double, nTop: Int, dTop: Double,
        svDesigned: Double, fck: Double, fy: Double = 500.0, ductile: Boolean = true, colWidthA: Double = 300.0, colWidthB: Double = 300.0,
    ): BeamPlan {
        val phiMin = min(dBot, dTop)
        val sh = if (ductile) beamHingeSpacing(d, phiMin) else beamGeneralSpacing(d, svDesigned)
        val sv = (if (ductile) beamGeneralSpacing(d, svDesigned) else svDesigned).coerceAtLeast(sh)
        fun hinged(e: End) = ductile && (e == End.EXTERIOR || e == End.INTERIOR)
        val links = linkPositions(ln, d, sv, sh, hinged(endA), hinged(endB))
        val nCont = bottomContinuing(nBot)
        val ldB = ld(dBot, fck, fy); val ldT = ld(dTop, fck, fy)
        val ext = inflectionExtension(d, dTop, ln)
        fun first(e: End) = if (e == End.FREE) 0.0 else max(topStopFirst(ln, e), 0.0)
        fun second(e: End) = if (e == End.FREE) 0.0 else max(topStopSecond(ln, e), ldT).coerceAtMost(ln / 2)
        val notes = ArrayList<String>()
        notes += "Bottom bars: $nCont of $nBot run into both supports (≥ 1/4 continuous, ≥ 1/3 simply supported — IS 456 Cl. 26.2.3.3; SP 34 Fig. 8.15); " +
            "the rest stop at ${String.format(java.util.Locale.US, "%.2f", bottomStopFraction(endA))} l / ${String.format(java.util.Locale.US, "%.2f", bottomStopFraction(endB))} l from the faces."
        if (topExtras(nTop) > 0) notes += "Top bars over supports: 2 hangers through; extra bars to 0.15 l and 0.25 l from the face (SP 34 Fig. 8.15), " +
            "≥ 1/3 beyond the point of inflection by ${ext.toInt()} mm (Cl. 26.2.3.4)."
        notes += "Exterior joint anchorage Ld + 10φ − 8φ = ${exteriorAnchorage(dBot, fck, fy).toInt()} (bottom) / ${exteriorAnchorage(dTop, fck, fy).toInt()} (top) mm from the inner column face, 90° bend inside the column bars (IS 13920 Fig. 2)."
        if (ductile) notes += "Links: first at 50 mm; ${(2 * d).toInt()} mm (2d) hinge zones at ${sh.toInt()} c/c = min(d/4, 8φ, 100) (IS 13920 Cl. 6.3.5), ${sv.toInt()} c/c elsewhere (≤ d/2); 135° hooks, ${hookExtension(8.0).toInt()} mm extension."
        notes += "No laps within the joint, within 2d of a face or in the quarter span at supports; lap ≥ ${lapTension(max(dBot, dTop), fck, fy).toInt()} mm with links ≤ 150 over it (IS 13920 Cl. 6.2.6)."
        if (colWidthA < 20 * max(dBot, dTop) || colWidthB < 20 * max(dBot, dTop)) notes += "Column width < 20 × beam bar φ (IS 13920 Cl. 7.1.2) — use smaller bars or a wider column."
        return BeamPlan(
            ln, endA, endB, nBot, dBot, nCont, bottomStopFraction(endA) * ln, bottomStopFraction(endB) * ln,
            nTop, dTop, min(2, nTop), first(endA), second(endA), first(endB), second(endB),
            exteriorAnchorage(dBot, fck, fy), exteriorAnchorage(dTop, fck, fy), ldB, ldT, sv, sh, 2 * d, links,
            lapTension(max(dBot, dTop), fck, fy), notes,
        )
    }

    // ---------------------------------------------------------------- columns

    /** Confining zone length lo at each end of the clear height (IS 13920 Cl. 8.1 / 2016 Cl. 7.4.1). */
    fun confiningLength(dMax: Double, clearHeight: Double) = max(max(dMax, clearHeight / 6), 450.0)

    /** Confining hoop spacing (IS 13920:2016 Cl. 7.4.6). */
    fun confiningSpacing(dMin: Double, phi: Double) = floor(min(min(dMin / 4, 6 * phi), 100.0) / 5) * 5

    /** Hoop positions over a clear height [hc] (from the floor / beam top): lo zones at [sc], [s] in between. */
    fun columnTies(hc: Double, lo: Double, sc: Double, s: Double): List<Double> {
        val out = ArrayList<Double>()
        if (hc <= 0) return out
        var y = min(50.0, hc / 2)
        val zTop = hc - lo
        while (y <= hc - 25 + 1e-6) {
            out += y
            val step = if (y < lo || y >= zTop) sc else s
            y = if (y < zTop && y + step > zTop && step > sc) zTop else y + step
        }
        return out
    }

    data class ColumnPlan(val lo: Double, val sc: Double, val s: Double, val lap: Double, val lapStart: Double, val ties: List<Double>, val jointSpacing: Double, val notes: List<String>)

    fun columnPlan(b: Double, dd: Double, clearHeight: Double, phi: Double, tiePitch: Double, fck: Double, fy: Double = 500.0, ductile: Boolean = true): ColumnPlan {
        val dMin = min(b, dd); val dMax = max(b, dd)
        val lo = if (ductile) confiningLength(dMax, clearHeight) else 0.0
        val sc = if (ductile) confiningSpacing(dMin, phi) else tiePitch
        val lap = lapColumn(phi, fck, fy)
        val lapStart = clearHeight / 4                      // middle half
        val ties = columnTies(clearHeight, lo, sc, tiePitch)
        val notes = ArrayList<String>()
        if (ductile) notes += "Special confining hoops over lo = max(D, lc/6, 450) = ${lo.toInt()} mm at each end at ${sc.toInt()} c/c = min(Dmin/4, 6φ, 100) (IS 13920 Cl. 7.4.1, 7.4.6); ${tiePitch.toInt()} c/c between."
        notes += "Hoops continue through the beam-column joint at ${sc.toInt()} c/c (IS 13920 Cl. 9.1; SP 34 Fig. 8.x); column bars run continuous through the joint."
        notes += "Laps ${lap.toInt()} mm (≥ Ld, ≥ 50φ) only in the middle half of the clear height, ≤ 50 % bars at one section, hoops ≤ 150 over the lap (IS 13920 Cl. 7.2.1; IS 456 Cl. 26.2.5); bars cranked 1:6 at the lap (SP 34)."
        notes += "Roof: bars bent 90° into the beam / slab by 12φ = ${(12 * phi).toInt()} mm. Base: starters on the footing mat with a 90° leg, vertical ≥ Ld in compression = ${ld(phi, fck, fy, true).toInt()} mm (IS 456 Cl. 34.4)."
        if (dMin < 300) notes += "Least column dimension ${dMin.toInt()} < 300 mm (IS 13920 Cl. 7.1.2)."
        return ColumnPlan(lo, sc, tiePitch, lap, lapStart, ties, sc, notes)
    }
}
