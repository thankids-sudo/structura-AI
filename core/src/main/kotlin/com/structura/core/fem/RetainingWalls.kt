package com.structura.core.fem

import com.structura.core.rcc.DesignCheck
import com.structura.core.rcc.Status
import com.structura.core.walls.CounterfortWall
import com.structura.core.walls.RetainingWall

/** Design of the retaining walls placed in the main space, per metre run, by the Walls modules (IS 456 Cl. 20, 38, 40). */
object RetainingWalls {
    class Design(
        val spec: RetainingWallSpec, val b: Double, val toe: Double, val base: Double, val stemTop: Double, val stemBot: Double,
        val checks: List<DesignCheck>, val report: com.structura.core.report.ReportDoc,
    ) {
        val ok get() = checks.none { it.status == Status.FAIL }
        val heel get() = b - toe - stemBot
        val summary get() = "${spec.type.label} W${spec.id}: H ${f2(spec.height)} m × ${f2(spec.length)} m, base ${f2(b)} m (toe ${f2(toe)}), " +
            "stem ${f0(stemTop * 1000)}/${f0(stemBot * 1000)}, base ${f0(base * 1000)} mm${if (spec.type == WallType.COUNTERFORT) ", counterforts @ ${f2(spec.spacing)} m" else ""} · ${if (ok) "✔" else "✘"}"
    }

    fun design(w: RetainingWallSpec): Design = when (w.type) {
        WallType.CANTILEVER -> {
            val r = RetainingWall.design(RetainingWall.Input(height = w.height, gammaSoil = w.gamma, phi = w.phi, surcharge = w.surcharge, sbc = w.sbc, mu = w.mu, fck = w.fck))
            Design(w, r.st.b, r.st.t, r.st.d, 0.2, r.st.tb, r.checks, r.report)
        }
        WallType.COUNTERFORT -> {
            val r = CounterfortWall.design(CounterfortWall.Input(height = w.height, spacing = w.spacing, gammaSoil = w.gamma, phi = w.phi, surcharge = w.surcharge,
                sbc = w.sbc, mu = w.mu, fck = w.fck))
            Design(w, r.b, r.toe, r.base, r.stem, r.stem, r.checks, r.report)
        }
    }

    fun nextId(m: FrameModel) = (m.walls.maxOfOrNull { it.id } ?: 0) + 1

    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
}
