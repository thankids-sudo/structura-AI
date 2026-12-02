package com.structura.core.fem

import kotlin.math.abs

/**
 * Transfers staircase reactions to the frame: each flight rests on a beam at its foot and at its landing / head
 * (beam lines across the flight). A horizontal member lying on that line (within 0.35 m, at the support level ± 0.6 m,
 * parallel to the line) receives the reaction × flight width spread over its length as DL and LL UDLs.
 */
object StairLoads {
    class Support(val label: String, val member: Int?, val dl: Double, val ll: Double)

    private fun lineMember(m: FrameModel, st: StairSpec, sAlong: Double, c0: Double, c1: Double, z: Double): Member? {
        val (px, py) = if (st.alongX) (st.x + sAlong) to (st.y + (c0 + c1) / 2) else (st.x + (c0 + c1) / 2) to (st.y + sAlong)
        return m.members.filter { mem ->
            val a = m.node(mem.i).pos; val b = m.node(mem.j).pos
            if (abs(a.z - b.z) > 0.05 || abs(a.z - z) > 0.6) return@filter false
            val parallel = if (st.alongX) abs(a.x - b.x) < 0.05 else abs(a.y - b.y) < 0.05
            val near = if (st.alongX) abs(a.x - px) < 0.35 else abs(a.y - py) < 0.35
            val spans = if (st.alongX) py in minOf(a.y, b.y) - 0.05..maxOf(a.y, b.y) + 0.05 else px in minOf(a.x, b.x) - 0.05..maxOf(a.x, b.x) + 0.05
            parallel && near && spans
        }.minByOrNull { mem -> abs(m.node(mem.i).z - z) }
    }

    fun supports(m: FrameModel, st: StairSpec): List<Support> {
        val r = runCatching { com.structura.core.rcc.Staircase.design(st) }.getOrNull() ?: return emptyList()
        val w = st.width
        val out = ArrayList<Support>()
        fun add(label: String, sAlong: Double, c0: Double, c1: Double, z: Double) {
            val mem = lineMember(m, st, sAlong, c0, c1, z)
            val len = mem?.let { (m.node(it.j).pos - m.node(it.i).pos).length } ?: 1.0
            out += Support(label, mem?.id, r.reactionDL * w / len, r.reactionLL * w / len)
        }
        if (st.type == StairType.DOG_LEGGED) {
            val zl = st.z0 + r.risersPerFlight * r.riser / 1000
            add("flight 1 foot", 0.0, 0.0, w, st.z0)
            add("landing beam", r.going + w, 0.0, 2 * w + 0.1, zl)
            add("flight 2 head", 0.0, w + 0.1, 2 * w + 0.1, st.z0 + st.height)
        } else {
            add("foot", 0.0, 0.0, w, st.z0)
            add("head", r.going, 0.0, w, st.z0 + st.height)
        }
        return out
    }

    fun loads(m: FrameModel): List<MemberLoad> = m.stairs.flatMap { st ->
        supports(m, st).filter { it.member != null }.flatMap { s ->
            listOf(MemberLoad(s.member!!, LoadDir.GLOBAL_Z, -s.dl, LoadCase.DL), MemberLoad(s.member, LoadDir.GLOBAL_Z, -s.ll, LoadCase.LL))
        }
    }
}
