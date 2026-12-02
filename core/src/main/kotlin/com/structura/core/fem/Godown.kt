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
                MemberLoad(mem.id, LoadDir.GLOBAL_Z, l.wUp, LoadCase.WU),                         // wind uplift on the sheet (never reversed)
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
        /** RCC wind posts in the gable walls at ≤ [postSpacing] m, fixed at the base, tied to the gable beam at the eaves. */
        val gablePosts: Boolean = true, val postSpacing: Double = 3.5, val post: Pair<Double, Double> = 0.23 to 0.3,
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
        val nPosts = if (inp.gablePosts) kotlin.math.ceil(inp.span / inp.postSpacing - 1e-9).toInt() - 1 else 0
        val postSec = Section.rect(inp.post.first, inp.post.second)
        val posts = HashSet<Int>()
        var nextNode = nodes.maxOf { it.id } + 1
        for (j in listOf(0, ys.size - 1)) {
            // gable tie beam and plinth beam, split at the wind posts
            val top = ArrayList<Int>(); val bot = ArrayList<Int>()
            top += nid(0, j, 1); bot += nid(0, j, 0)
            for (k in 1..nPosts) {
                val x = inp.span * k / (nPosts + 1)
                val nb = nextNode++; val nt = nextNode++
                nodes += Node(nb, x, ys[j], 0.0); nodes += Node(nt, x, ys[j], inp.eaves)
                supports += Support.fixed(nb)
                val pid = id++; members += Member(pid, nb, nt, mat, postSec, betaDeg = 90.0); posts += pid   // depth along the wind (Y)
                top += nt; bot += nb
            }
            top += nid(1, j, 1); bot += nid(1, j, 0)
            for (k in 0 until top.size - 1) members += Member(id++, top[k], top[k + 1], mat, gb)   // gable tie beam at eaves
            for (k in 0 until bot.size - 1) { val pid = id++; members += Member(pid, bot[k], bot[k + 1], mat, pb); roles[pid] = MemberRole.PLINTH_BEAM; plinth += pid }
        }
        val rise = inp.span / inp.riseRatio
        var m = FrameModel(nodes, members, supports, title = "Godown ${fmt(inp.span)} × ${fmt(inp.bays * inp.bay)} m, arch roof",
            roles = roles, footings = supports.associate { it.node to FootingSpec(FootingType.PAD, inp.sbc) },
            arch = ArchSpec(0.0, inp.span, 0.0, inp.bays * inp.bay, inp.eaves + inp.gutterBeam.second / 2, rise, spanAlongX = true, tied = inp.tied,
                gutterW = (inp.gutterBeam.first - 0.2).coerceAtLeast(0.15)))
        if (inp.walls) m = ModelOps.addWallLoad(m, plinth, 0.23, inp.eaves - 0.45 - inp.gutterBeam.second / 2)
        // wind along the length on the gable walls, carried by the wind posts (windward Cpe +0.8 − Cpi −0.2; leeward −0.5 − (+0.2))
        if (posts.isNotEmpty()) {
            val pd = gablePressure(m.arch!!)
            val trib = inp.span / (nPosts + 1)
            m = m.copy(memberLoads = m.memberLoads + posts.map { pid ->
                val atStart = m.node(m.members.first { it.id == pid }.i).y < 1e-6
                MemberLoad(pid, LoadDir.GLOBAL_Y, (if (atStart) 1.0 else 0.7) * pd * trib, LoadCase.WY)
            })
        }
        // wind across the span (along X) on the long walls, carried by the columns: windward Cpe +0.7 − Cpi −0.2 = 0.9,
        // leeward Cpe −0.25 − Cpi +0.2 = −0.45 (IS 875-3 Table 5, h/w ≤ ½); both push along +X
        run {
            val pd = gablePressure(m.arch!!)
            val cols = m.members.filter { mem -> val p = m.node(mem.i).pos; val q = m.node(mem.j).pos; abs(p.x - q.x) < 1e-6 && abs(p.y - q.y) < 1e-6 && (abs(p.x) < 1e-6 || abs(p.x - inp.span) < 1e-6) }
            m = m.copy(memberLoads = m.memberLoads + cols.map { c ->
                val y = m.node(c.i).y
                val trib = (if (y < 1e-6 || y > inp.bays * inp.bay - 1e-6) 0.5 else 1.0) * inp.bay
                MemberLoad(c.id, LoadDir.GLOBAL_X, (if (m.node(c.i).x < 1e-6) 0.9 else 0.45) * pd * trib, LoadCase.WL)
            })
        }
        return m
    }

    /** Design wind pressure on the gable walls at eaves height (IS 875-3 Cl. 7.2, Kd·Ka·Kc = 0.81), kN/m². */
    fun gablePressure(a: ArchSpec): Double {
        val vz = a.vb * LateralLoads.k2(a.z, a.terrain)
        return 0.81 * 0.6 * vz * vz / 1000
    }

    /**
     * 230 mm brick gable panel spanning horizontally between wind posts: M = p·s²/12 (continuous), σ = M/Z ≤ 0.14 MPa
     * flexural tension parallel to the bed joints, mortar M1 or richer (IS 1905 Cl. 5.4.2); net p = 1.0·pd (Cpe +0.8, Cpi −0.2).
     */
    fun gableWall(m: FrameModel, t: Double = 0.23): List<com.structura.core.rcc.DesignCheck> {
        val a = m.arch ?: return emptyList()
        val posts = m.members.filter { mem ->
            val p = m.node(mem.i).pos; val q = m.node(mem.j).pos
            abs(p.x - q.x) < 1e-6 && abs(p.y - q.y) < 1e-6 && (if (a.spanAlongX) abs(p.y - a.y0) < 0.05 || abs(p.y - a.y1) < 0.05 else abs(p.x - a.x0) < 0.05 || abs(p.x - a.x1) < 0.05)
        }
        val xs = posts.map { if (a.spanAlongX) m.node(it.i).x else m.node(it.i).y }.distinct().sorted()
        val gap = xs.zipWithNext().maxOfOrNull { (u, v) -> v - u } ?: a.span
        val pd = gablePressure(a); val p = 1.0 * pd
        val mm = p * gap * gap / 12
        val sigma = mm * 1e6 / (1000 * (t * 1000) * (t * 1000) / 6)
        val htop = a.rise
        return listOf(
            com.structura.core.rcc.DesignCheck("Gable wind pressure", "pd ${fmt(pd)} kN/m² at ${fmt(a.z)} m, net 1.0·pd", "IS 875-3 Cl. 7.2, Table 5 walls", com.structura.core.rcc.Status.INFO, "IS 875-3"),
            com.structura.core.rcc.DesignCheck("Gable panel flexure", "s = ${fmt(gap)} m, M = ${fmt(mm)} kN·m/m, σ = ${String.format(java.util.Locale.US, "%.3f", sigma)} MPa",
                "≤ 0.14 MPa (tension ∥ bed joints, M1 mortar)", if (sigma <= 0.14) com.structura.core.rcc.Status.PASS else com.structura.core.rcc.Status.FAIL, "IS 1905 Cl. 5.4.2"),
            com.structura.core.rcc.DesignCheck("Gable above the eaves", "arched tympanum up to ${fmt(htop)} m", "RCC band 230 × 150 along the arch with 4-10 φ, tied to the posts",
                com.structura.core.rcc.Status.INFO, "IS 4326 Cl. 8.4 practice"),
        )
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

    private fun fmt(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
}
