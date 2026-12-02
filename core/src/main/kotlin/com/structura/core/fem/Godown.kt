package com.structura.core.fem

import com.structura.core.roof.ArchRoof
import kotlin.math.abs
import kotlin.math.asin

/**
 * Loads of a self-supporting arch roof ([ArchSpec]) on its eave (gutter) beams, per metre run of each eave:
 *  • vertical: sheet DL g·S/2 (S = arc length), live (IS 875-2 curved-roof rule on plan) q·L/2;
 *  • horizontal thrust outward H = w·L²/(8h) for DL and LL (two-hinged arch, UDL on plan) — none when tied;
 *  • RCC gutter channel on the beam: two 100 mm upstands (DL) and water full (LL, 10 kN/m³).
 * Wind uplift on the sheet is checked in the Arch roof module (Roof rail); here it is conservative to omit it.
 */
object ArchRoofLoads {
    data class Line(val vDL: Double, val vLL: Double, val hDL: Double, val hLL: Double, val gDL: Double, val gLL: Double, val wUp: Double = 0.0)

    /** Design wind pressure at the crown (IS 875-3 Cl. 7.2, Kd·Ka·Kc = 0.81 as in the Arch roof module), kN/m². */
    fun windPressure(a: ArchSpec): Double {
        val vz = a.vb * LateralLoads.k2(a.z + a.rise, a.terrain)
        return 0.81 * 0.6 * vz * vz / 1000
    }

    /** Net uplift per eave per m: mean Cpe of the thirds (−0.6, −0.8, −0.5) with Cpi +0.2 over the plan, half to each eave. */
    fun uplift(a: ArchSpec): Double = ((0.6 + 0.8 + 0.5) / 3 + 0.2) * windPressure(a) * a.span / 2

    /** Full check of the corrugated sheet (IS 801 / IS 800, arch FEM with buckling) for this roof. */
    fun sheet(a: ArchSpec): ArchRoof.Result = ArchRoof.design(ArchRoof.Input(span = a.span, rise = a.rise,
        profile = ArchRoof.Profile(depth = a.profileDepth, t = a.sheetT), vb = a.vb, terrain = a.terrain, height = a.z))

    fun arcLength(span: Double, rise: Double): Double {
        val r = (span * span / 4 + rise * rise) / (2 * rise)
        return 2 * r * asin((span / 2) / r)
    }

    fun sheetWeight(a: ArchSpec): Double =
        ArchRoof.props(ArchRoof.Profile(depth = a.profileDepth, t = a.sheetT)).area * 1e-6 * 78.5 + 0.05

    fun perEave(a: ArchSpec): Line {
        val l = a.span; val h = a.rise
        val g = sheetWeight(a); val q = ArchRoof.curvedLive(h, l)
        val s = arcLength(l, h)
        val gPlan = g * s / l
        val hD = if (a.tied) 0.0 else gPlan * l * l / (8 * h)
        val hL = if (a.tied) 0.0 else q * l * l / (8 * h)
        return Line(g * s / 2, q * l / 2, hD, hL, 25 * 2 * 0.1 * a.gutterD, 10 * a.gutterW * a.gutterD, uplift(a))
    }

    /** Eave members: horizontal members at springing level on the two eave lines; second = sign of the outward direction. */
    fun eaves(m: FrameModel, a: ArchSpec): List<Pair<Member, Double>> = m.members.mapNotNull { mem ->
        val p = m.node(mem.i).pos; val q = m.node(mem.j).pos
        if (abs(p.z - q.z) > 0.05 || abs(p.z - a.z) > 0.6) return@mapNotNull null
        val tol = 0.05
        if (a.spanAlongX) when {
            abs(p.x - a.x0) < tol && abs(q.x - a.x0) < tol -> mem to -1.0
            abs(p.x - a.x1) < tol && abs(q.x - a.x1) < tol -> mem to 1.0
            else -> null
        } else when {
            abs(p.y - a.y0) < tol && abs(q.y - a.y0) < tol -> mem to -1.0
            abs(p.y - a.y1) < tol && abs(q.y - a.y1) < tol -> mem to 1.0
            else -> null
        }
    }

    fun loads(m: FrameModel): List<MemberLoad> {
        val a = m.arch ?: return emptyList()
        val l = perEave(a)
        val hz = if (a.spanAlongX) LoadDir.GLOBAL_X else LoadDir.GLOBAL_Y
        return eaves(m, a).flatMap { (mem, out) ->
            listOfNotNull(
                MemberLoad(mem.id, LoadDir.GLOBAL_Z, -(l.vDL + l.gDL), LoadCase.DL),
                MemberLoad(mem.id, LoadDir.GLOBAL_Z, -(l.vLL + l.gLL), LoadCase.LL),
                if (l.hDL > 0) MemberLoad(mem.id, hz, out * l.hDL, LoadCase.DL) else null,
                if (l.hLL > 0) MemberLoad(mem.id, hz, out * l.hLL, LoadCase.LL) else null,
                MemberLoad(mem.id, LoadDir.GLOBAL_Z, l.wUp, LoadCase.WL),                         // wind uplift on the sheet
            )
        }
    }
}

/**
 * Godown / shed: RCC columns along both long sides, gutter (eave) beams at the top carrying a self-supporting arch
 * roof, gable-end tie beams at the eaves, plinth beams with masonry wall loads, isolated footings.
 */
object Godown {
    data class Input(
        val span: Double = 12.0, val bays: Int = 6, val bay: Double = 5.0, val eaves: Double = 6.0,
        val riseRatio: Double = 5.0, val tied: Boolean = false, val walls: Boolean = true,
        val column: Pair<Double, Double> = 0.3 to 0.45, val gutterBeam: Pair<Double, Double> = 0.45 to 0.6,
        val fck: Double = 25.0, val sbc: Double = 200.0,
    )

    fun build(inp: Input): FrameModel {
        val mat = Material.concrete(inp.fck)
        val col = Section.rect(inp.column.first, inp.column.second)
        val gb = Section.rect(inp.gutterBeam.first, inp.gutterBeam.second)
        val pb = Section.rect(0.23, 0.45)
        val nodes = ArrayList<Node>(); val members = ArrayList<Member>(); val supports = ArrayList<Support>()
        val xs = listOf(0.0, inp.span)
        val ys = (0..inp.bays).map { it * inp.bay }
        fun nid(i: Int, j: Int, k: Int) = 1 + k * (2 * ys.size) + j * 2 + i
        for (k in 0..1) for (j in ys.indices) for (i in 0..1) nodes += Node(nid(i, j, k), xs[i], ys[j], if (k == 0) 0.0 else inp.eaves)
        var id = 1
        val roles = HashMap<Int, MemberRole>()
        val plinth = HashSet<Int>()
        for (j in ys.indices) for (i in 0..1) { members += Member(id++, nid(i, j, 0), nid(i, j, 1), mat, col); supports += Support.fixed(nid(i, j, 0)) }
        for (i in 0..1) for (j in 0 until ys.size - 1) {
            members += Member(id++, nid(i, j, 1), nid(i, j + 1, 1), mat, gb)                        // gutter beam
            val pid = id++; members += Member(pid, nid(i, j, 0), nid(i, j + 1, 0), mat, pb); roles[pid] = MemberRole.PLINTH_BEAM; plinth += pid
        }
        for (j in listOf(0, ys.size - 1)) {
            members += Member(id++, nid(0, j, 1), nid(1, j, 1), mat, gb)                            // gable tie beam at eaves
            val pid = id++; members += Member(pid, nid(0, j, 0), nid(1, j, 0), mat, pb); roles[pid] = MemberRole.PLINTH_BEAM; plinth += pid
        }
        val rise = inp.span / inp.riseRatio
        var m = FrameModel(nodes, members, supports, title = "Godown ${fmt(inp.span)} × ${fmt(inp.bays * inp.bay)} m, arch roof",
            roles = roles, footings = supports.associate { it.node to FootingSpec(FootingType.PAD, inp.sbc) },
            arch = ArchSpec(0.0, inp.span, 0.0, inp.bays * inp.bay, inp.eaves + inp.gutterBeam.second / 2, rise, spanAlongX = true, tied = inp.tied,
                gutterW = (inp.gutterBeam.first - 0.2).coerceAtLeast(0.15)))
        if (inp.walls) m = ModelOps.addWallLoad(m, plinth, 0.23, inp.eaves - 0.45 - inp.gutterBeam.second / 2)
        return m
    }

    /** Arch roof over an existing model: the shorter plan side is the span, springing on the top-level beams. */
    fun archOver(m: FrameModel, riseRatio: Double = 5.0, tied: Boolean = false): ArchSpec? {
        if (m.nodes.isEmpty()) return null
        val zTop = m.nodes.maxOf { it.z }
        val top = m.nodes.filter { abs(it.z - zTop) < 0.05 }
        val x0 = top.minOf { it.x }; val x1 = top.maxOf { it.x }; val y0 = top.minOf { it.y }; val y1 = top.maxOf { it.y }
        if (x1 - x0 < 1 || y1 - y0 < 1) return null
        val alongX = x1 - x0 <= y1 - y0
        val span = if (alongX) x1 - x0 else y1 - y0
        val beamH = m.members.filter { mem -> abs(m.node(mem.i).z - zTop) < 0.05 && abs(m.node(mem.j).z - zTop) < 0.05 }.maxOfOrNull { it.section.h } ?: 0.45
        return ArchSpec(x0, x1, y0, y1, zTop + beamH / 2, span / riseRatio, alongX, tied)
    }

    private fun fmt(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
}
