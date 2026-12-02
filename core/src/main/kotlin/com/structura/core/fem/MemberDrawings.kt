package com.structura.core.fem

import com.structura.core.drawing.BeamDetailer
import com.structura.core.drawing.ColumnDetailer
import com.structura.core.drawing.Drawing
import com.structura.core.drawing.FootingDetailer
import com.structura.core.drawing.JunctionDetailer
import com.structura.core.rcc.FoundationDesign
import kotlin.math.max

/**
 * Detail drawings of every designed member for the project report: members with the same size and reinforcement are
 * grouped into one type (B1, C1, F1 …) and drawn once, listing the member / node numbers; plus the SP 34 junction details.
 */
object MemberDrawings {
    class Group(val mark: String, val members: List<Int>, val drawing: Drawing)

    fun beam(model: FrameModel, rd: RccModelDesign.MemberDesign, mem: Member): Drawing {
        val fc = RccModelDesign.fck(mem.material) ?: 25.0
        val sup = com.structura.core.codes.IS456.Support.entries.firstOrNull { it.label == rd.support } ?: com.structura.core.codes.IS456.Support.SIMPLY_SUPPORTED
        val inp = com.structura.core.rcc.BeamInput(widthB = rd.b, overallDepthD = rd.d, effectiveSpan = rd.span * 1000, support = sup, fck = fc, fy = 500.0,
            factoredMoment = max(max(rd.mu, rd.muHog), 0.5), factoredShear = max(rd.vu, 0.5))
        val (eA, eB, w) = com.structura.core.viz.ModelScenes.beamJoints(model, mem)
        val opt = BeamDetailer.Options(supportWidth = w.takeIf { it > 50 } ?: 230.0, ductile = true, endA = eA, endB = eB,
            topAtSupport = if (rd.nTop > 0 && rd.dTop > 0) com.structura.core.rcc.BarArrangement(rd.nTop, rd.dTop) else null)
        return BeamDetailer.detail(inp, com.structura.core.rcc.BeamDesigner.design(inp), opt)
    }

    fun column(rd: RccModelDesign.MemberDesign, mem: Member, beamDepth: Double): Drawing? {
        val fc = RccModelDesign.fck(mem.material) ?: 25.0
        if (rd.circular) return com.structura.core.drawing.CircularColumnDetailer.detail(mem.section.h * 1000, rd.nCirc, rd.colDia, rd.tiePitch,
            max(300.0, rd.span * 1000 - beamDepth), fc, beamDepth, rd.checks.map { "${it.item}: ${it.value} (${it.clause}) ${it.status}" })
        if (rd.nb < 2) return null
        val inp = com.structura.core.rcc.ColumnInput(rd.b, rd.d, 40.0, rd.colDia, rd.nb, rd.nd, 8.0, fc, 500.0, max(rd.pu, 1.0), rd.mux, rd.muy, rd.span * 1000)
        return ColumnDetailer.detail(inp, com.structura.core.rcc.ColumnDesigner.design(inp), beamDepth)
    }

    fun footing(model: FrameModel, fd: FoundationDesign.Result): Drawing {
        if (fd.type != FootingType.PAD) {
            val nodes = listOfNotNull(fd.node, fd.partner)
            val ang = Math.toRadians(fd.angle)
            val cols = nodes.map { n ->
                val nd = model.node(n)
                val col = model.members.firstOrNull { (it.i == n || it.j == n) && abs3(model, it) }
                val u = if (fd.type == FootingType.COMBINED) ((nd.x - fd.cx) * kotlin.math.cos(ang) + (nd.y - fd.cy) * kotlin.math.sin(ang)) * 1000 else 0.0
                com.structura.core.drawing.FoundationDetailer.Col(u, (col?.section?.h ?: 0.45) * 1000, (col?.section?.b ?: 0.3) * 1000)
            }
            return com.structura.core.drawing.FoundationDetailer.detail(fd, cols, (model.footings[fd.node]?.depthBelow ?: 1.5) * 1000)
        }
        val col = model.members.firstOrNull { (it.i == fd.node || it.j == fd.node) && abs3(model, it) }
            ?: model.members.firstOrNull { it.i == fd.node || it.j == fd.node }
        val inp = com.structura.core.rcc.FootingInput(fd.pu / 1.5, fd.pu, (col?.section?.b ?: 0.3) * 1000, (col?.section?.h ?: 0.45) * 1000,
            model.footings[fd.node]?.sbc ?: 200.0, col?.let { RccModelDesign.fck(it.material) } ?: 25.0, 500.0, fd.dia)
        return FootingDetailer.detail(inp, com.structura.core.rcc.FootingDesigner.design(inp))
    }

    private fun abs3(model: FrameModel, m: Member): Boolean { val d = model.node(m.j).pos - model.node(m.i).pos; return kotlin.math.abs(d.z) > 0.9 * d.length }

    /** Grouped drawings of beams, columns and footings ([max] types per kind). */
    fun groups(model: FrameModel, rcc: List<RccModelDesign.MemberDesign>, footings: List<FoundationDesign.Result>, max: Int = 30): List<Group> {
        val out = ArrayList<Group>()
        fun beamDepthAt(n: Int) = model.members.filter { (it.i == n || it.j == n) && !abs3(model, it) }.maxOfOrNull { it.section.h * 1000 } ?: 450.0
        val beams = rcc.filter { it.nBot > 0 && it.nb == 0 && !it.circular }
        beams.groupBy { listOf(it.kind, it.b, it.d, it.bottom, it.top, it.stirrups, it.support) }.values.sortedByDescending { g -> g.first().span }
            .take(max).forEachIndexed { k, g ->
                val rd = g.maxByOrNull { it.span }!!; val mem = model.members.firstOrNull { it.id == rd.member } ?: return@forEachIndexed
                runCatching { out += Group("B${k + 1}", g.map { it.member }.sorted(), beam(model, rd, mem)) }
            }
        val cols = rcc.filter { it.nb > 0 || it.circular }
        cols.groupBy { listOf(it.b, it.d, it.nb, it.nd, it.colDia, it.tiePitch, it.circular) }.values.take(max).forEachIndexed { k, g ->
            val rd = g.first(); val mem = model.members.firstOrNull { it.id == rd.member } ?: return@forEachIndexed
            val top = if (model.node(mem.i).z > model.node(mem.j).z) mem.i else mem.j
            runCatching { column(rd, mem, beamDepthAt(top))?.let { out += Group("C${k + 1}", g.map { it.member }.sorted(), it) } }
        }
        footings.groupBy { listOf(it.type, it.l, it.b, it.depth, it.barsL, it.barsB) }.values.take(max).forEachIndexed { k, g ->
            runCatching { out += Group("F${k + 1}", g.map { it.node }.sorted(), footing(model, g.first())) }
        }
        return out
    }

    /** Junction details drawn with the governing beam / column of the project. */
    fun junctions(model: FrameModel, rcc: List<RccModelDesign.MemberDesign>, footings: List<FoundationDesign.Result>): List<Drawing> {
        val beam = rcc.filter { it.nBot > 0 && it.nb == 0 }.maxByOrNull { it.nBot * it.dBot * it.dBot + it.nTop * it.dTop * it.dTop } ?: return emptyList()
        val col = rcc.filter { it.nb > 0 && !it.circular }.maxByOrNull { it.colDia * 1000 + it.d } ?: return emptyList()
        val colMem = model.members.firstOrNull { it.id == col.member }
        val storey = colMem?.let { (model.node(it.j).pos - model.node(it.i).pos).length * 1000 } ?: 3000.0
        val ft = footings.maxByOrNull { it.depth }
        val df = ft?.let { model.footings[it.node]?.depthBelow } ?: 1.5
        val fck = colMem?.let { RccModelDesign.fck(it.material) } ?: 25.0
        val d = JunctionDetailer.Data(
            beam.b, beam.d, beam.nBot, beam.dBot, max(2, beam.nTop), beam.dTop.takeIf { it > 0 } ?: 12.0, beam.span * 1000,
            col.b, col.d, col.colDia, storey, ft?.depth ?: 500.0, ft?.dia ?: 12.0, max(df * 1000, (ft?.depth ?: 500.0) + 100), fck,
        )
        return JunctionDetailer.all(d)
    }
}
