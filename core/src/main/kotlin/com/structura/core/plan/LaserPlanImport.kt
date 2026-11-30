package com.structura.core.plan

import com.structura.core.fem.CadEnt
import com.structura.core.fem.CadKind
import com.structura.core.fem.FootingSpec
import com.structura.core.fem.FootingType
import com.structura.core.fem.FrameModel
import com.structura.core.fem.LoadCase
import com.structura.core.fem.LoadDir
import com.structura.core.fem.Material
import com.structura.core.fem.Member
import com.structura.core.fem.MemberLoad
import com.structura.core.fem.MemberRole
import com.structura.core.fem.ModelEditor
import com.structura.core.fem.ModelOps
import com.structura.core.fem.Section
import com.structura.core.fem.Support
import com.structura.core.fem.Vec3
import com.structura.core.util.MiniJson
import com.structura.core.util.arr
import com.structura.core.util.bool
import com.structura.core.util.dbl
import com.structura.core.util.obj
import com.structura.core.util.str
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * LaserPlan (laser-measured survey) → Structura. Reads a `.laserplan.json` project (rooms per floor as walls of bearing
 * a° and length L from a start point, wall type main / partition with thickness, openings by code, slab thickness) and
 * builds (1) the CAD drawing layer of the survey and (2) an RCC frame on it: columns at main-wall corners (and on long
 * walls so no span exceeds [Options.maxSpan]), beams on every main wall at each floor, plinth beams, isolated footings,
 * wall loads from the measured walls less openings (IS 875-1, brick 20 kN/m³), and slab loads on the beams by the
 * 45° rule of IS 456 Cl. 24.5 (rectangular rooms: triangle / trapezoid equivalent UDLs; other rooms: w·A / perimeter).
 * LaserPlan uses y downwards on screen; Structura uses y upwards, so y is mirrored.
 */
object LaserPlanImport {
    data class Wall(val a: Vec3, val b: Vec3, val t: Double, val partition: Boolean, val external: Boolean, val openingArea: Double, val label: String)
    data class Room(val name: String, val floor: String, val height: Double, val closed: Boolean, val terrace: Boolean, val poly: List<Vec3>, val walls: List<Wall>)
    class Doc(val name: String, val rooms: List<Room>, val floors: List<String>, val level: Map<String, Double>, val top: Map<String, Double>,
              val slabT: Double, val parapetH: Double, val parapetT: Double, val cad: List<CadEnt>)

    data class Options(
        val colB: Double = 0.23, val colD: Double = 0.45, val beamB: Double = 0.23, val beamD: Double = 0.45,
        val plinthB: Double = 0.23, val plinthD: Double = 0.30, val fck: Double = 25.0, val maxSpan: Double = 5.0,
        val depthBelow: Double = 1.5, val liveFloor: Double = 2.0, val liveRoof: Double = 1.5, val finishes: Double = 1.0,
        val wallGamma: Double = 20.0, val sbc: Double = 200.0, val plinth: Boolean = true,
    )

    private val ORDER = listOf("Basement", "GF", "FF", "SF", "TF", "4F", "Terrace")

    fun isLaserPlan(text: String) = text.trimStart().startsWith("{") && text.contains("\"rooms\"") && text.contains("\"walls\"")

    fun read(text: String): Doc {
        val p = MiniJson.parse(text).obj()
        val spec = p["spec"].obj()
        val mainT = spec["mainT"].dbl(0.23); val partT = spec["partT"].dbl(0.115); val slabT = spec["slabT"].dbl(0.125)
        val ops = p["openings"].arr().associate { o -> o.obj()["code"].str() to (o.obj()["w"].dbl() * o.obj()["h"].dbl()) }
        val rooms = ArrayList<Room>()
        for (ro in p["rooms"].arr()) {
            val r = ro.obj(); val ws = r["walls"].arr(); if (ws.isEmpty()) continue
            val st = r["start"].obj()
            var x = st["x"].dbl(); var y = st["y"].dbl()
            val pts = arrayListOf(Vec3(x, -y, 0.0)); val walls = ArrayList<Wall>()
            for (wo in ws) {
                val w = wo.obj(); val k = Math.toRadians(w["a"].dbl()); val l = w["L"].dbl()
                val a = Vec3(x, -y, 0.0); x += l * cos(k); y += l * sin(k); val b = Vec3(x, -y, 0.0)
                pts += b
                val part = w["type"].str() == "part"
                val opA = w["ops"].arr().sumOf { o -> (ops[o.obj()["code"].str()] ?: 0.0) * o.obj()["n"].dbl(1.0) }
                val lab = w["ops"].arr().filter { o -> o.obj()["n"].dbl() > 0 }.joinToString(" ") { o -> o.obj()["code"].str() + (if (o.obj()["n"].dbl() > 1) "x" + o.obj()["n"].dbl().toInt() else "") }
                walls += Wall(a, b, w["t"].dbl(if (part) partT else mainT).takeIf { it > 0 } ?: (if (part) partT else mainT), part, w["ext"].bool(), opA, lab)
            }
            val closed = r["closed"].bool()
            rooms += Room(r["name"].str("Room"), r["floor"].str("GF"), r["height"].dbl(3.0), closed, r["terrace"].bool(), if (closed) pts.dropLast(1) else pts, walls)
        }
        val floors = rooms.map { it.floor }.distinct().sortedBy { ORDER.indexOf(it).let { i -> if (i < 0) 99 else i } }
        val level = HashMap<String, Double>(); val top = HashMap<String, Double>()
        var acc = if (floors.firstOrNull() == "Basement") -(rooms.filter { it.floor == "Basement" }.maxOf { it.height } + slabT) else 0.0
        for (f in floors) { level[f] = acc; acc += rooms.filter { it.floor == f }.maxOf { it.height } + slabT; top[f] = acc }
        // drawing layer: room outlines, wall lengths, opening tags, room names, plus LaserPlan's own CAD entities
        val cad = ArrayList<CadEnt>()
        for (r in rooms) {
            val z = level.getValue(r.floor)
            cad += CadEnt(CadKind.PLINE, r.poly.map { Vec3(it.x, it.y, z) }, "WALLS", closed = r.closed)
            for (w in r.walls) {
                val mid = (w.a + w.b) * 0.5
                cad += CadEnt(CadKind.TEXT, listOf(Vec3(mid.x, mid.y, z)), "DIMS", text = String.format(java.util.Locale.US, "%.0f", (w.b - w.a).length * 1000), h = 0.12)
                if (w.label.isNotEmpty()) cad += CadEnt(CadKind.TEXT, listOf(Vec3(mid.x, mid.y - 0.25, z)), "OPENINGS", text = w.label, h = 0.10)
            }
            val c = r.poly.reduce { a, b -> a + b } * (1.0 / r.poly.size)
            cad += CadEnt(CadKind.TEXT, listOf(Vec3(c.x, c.y, z)), "ROOMS", text = "${r.name} (${r.floor})", h = 0.18)
        }
        for (eo in p["cad"].obj()["ents"].arr()) {
            val e = eo.obj(); val z = level[e["floor"].str("GF")] ?: 0.0; val layer = e["layer"].str("0")
            fun pt(o: Any?) = o.obj().let { Vec3(it["x"].dbl(), -it["y"].dbl(), z) }
            when (e["t"].str()) {
                "line" -> cad += CadEnt(CadKind.LINE, listOf(pt(e["a"]), pt(e["b"])), layer)
                "pline" -> cad += CadEnt(CadKind.PLINE, e["pts"].arr().map { pt(it) }, layer, closed = e["closed"].bool())
                "circle" -> cad += CadEnt(CadKind.CIRCLE, listOf(pt(e["c"])), layer, r = e["r"].dbl())
                "arc" -> cad += CadEnt(CadKind.ARC, listOf(pt(e["c"])), layer, r = e["r"].dbl(), a0 = -e["a1"].dbl(), a1 = -e["a0"].dbl())
                "text" -> cad += CadEnt(CadKind.TEXT, listOf(pt(e["p"])), layer, text = e["s"].str(), h = e["h"].dbl(0.15))
                "dim" -> cad += CadEnt(CadKind.DIM, listOf(pt(e["a"]), pt(e["b"]), pt(e["o"])), layer)
            }
        }
        return Doc(p["name"].str("LaserPlan survey"), rooms, floors, level, top, slabT, spec["parapetH"].dbl(0.9), spec["parapetT"].dbl(0.115), cad)
    }

    /** DXF drawing → CAD layer at level [z]. */
    fun cadFromDxf(plan: DxfPlan, z: Double = 0.0): List<CadEnt> = plan.entities.map { e ->
        when (e) {
            is PlanEntity.Line -> CadEnt(CadKind.LINE, listOf(Vec3(e.x1, e.y1, z), Vec3(e.x2, e.y2, z)), e.layer)
            is PlanEntity.Poly -> CadEnt(CadKind.PLINE, e.pts.map { Vec3(it.first, it.second, z) }, e.layer, closed = e.closed)
            is PlanEntity.Circle -> CadEnt(CadKind.CIRCLE, listOf(Vec3(e.cx, e.cy, z)), e.layer, r = e.r)
        }
    }

    class Frame(val model: FrameModel, val notes: List<String>)

    fun toFrame(doc: Doc, o: Options = Options()): Frame {
        val notes = ArrayList<String>()
        require(doc.rooms.isNotEmpty()) { "The LaserPlan project has no measured rooms" }
        val mat = Material.concrete(o.fck)
        val colS = Section.rect(o.colB, o.colD); val beamS = Section.rect(o.beamB, o.beamD); val plS = Section.rect(o.plinthB, o.plinthD)
        var m = FrameModel(emptyList(), emptyList(), emptyList(), title = doc.name, selfWeight = true)
        val tol = 0.05
        fun key(p: Vec3) = Pair(Math.round(p.x / tol), Math.round(p.y / tol))
        // column points per floor: main-wall ends + divisions of long walls
        val colPts = LinkedHashMap<String, List<Vec3>>()
        for (f in doc.floors) {
            val pts = LinkedHashMap<Pair<Long, Long>, Vec3>()
            for (r in doc.rooms.filter { it.floor == f }) for (w in r.walls.filter { !it.partition }) {
                val l = (w.b - w.a).length; val n = max(1, ceil(l / o.maxSpan - 1e-9).toInt())
                for (k in 0..n) { val p = w.a + (w.b - w.a) * (k.toDouble() / n); pts.putIfAbsent(key(p), p) }
            }
            colPts[f] = pts.values.toList()
        }
        val first = doc.floors.first()
        val base = doc.level.getValue(first) - o.depthBelow
        fun col(p: Vec3, z0: Double, z1: Double) {
            val (m1, a) = ModelEditor.addNode(m, Vec3(p.x, p.y, z0)); m = m1
            val (m2, b) = ModelEditor.addNode(m, Vec3(p.x, p.y, z1)); m = m2
            m = ModelEditor.addMember(m, a, b, mat, colS).first
        }
        fun beam(a3: Vec3, b3: Vec3, s: Section): List<Int> {
            val (m1, a) = ModelEditor.addNode(m, a3); m = m1
            val (m2, b) = ModelEditor.addNode(m, b3); m = m2
            val (m3, id) = ModelEditor.addMember(m, a, b, mat, s); m = m3
            return listOfNotNull(id)
        }
        for ((fi, f) in doc.floors.withIndex()) {
            val z0 = doc.level.getValue(f); val z1 = doc.top.getValue(f)
            for (p in colPts.getValue(f)) {
                if (fi == 0) {
                    col(p, base, z0)                                          // footing to plinth / ground
                    m = m.copy(supports = m.supports + Support.fixed(m.nodes.first { abs(it.x - p.x) < 1e-6 && abs(it.y - p.y) < 1e-6 && abs(it.z - base) < 1e-6 }.id))
                }
                col(p, z0, z1)
            }
        }
        // beams along main walls (split at every column point on the wall line)
        val plinthIds = HashSet<Int>()
        fun wallBeams(r: Room, z: Double, s: Section, pts: List<Vec3>): List<Int> {
            val out = ArrayList<Int>()
            for (w in r.walls.filter { !it.partition }) {
                val d = w.b - w.a; val l = d.length; if (l < 0.05) continue
                val u = d * (1.0 / l)
                val on = pts.mapNotNull { p -> val t = (p - w.a).dot(u); val off = (p - w.a - u * t).length; if (off < tol && t > -tol && t < l + tol) t.coerceIn(0.0, l) else null }
                    .plus(listOf(0.0, l)).sorted().fold(ArrayList<Double>()) { acc, t -> if (acc.isEmpty() || t - acc.last() > tol) acc += t; acc }
                for (k in 0 until on.size - 1) out += beam(Vec3(w.a.x + u.x * on[k], w.a.y + u.y * on[k], z), Vec3(w.a.x + u.x * on[k + 1], w.a.y + u.y * on[k + 1], z), s)
            }
            return out
        }
        for (f in doc.floors) {
            val allPts = colPts.values.flatten()
            for (r in doc.rooms.filter { it.floor == f }) {
                if (f == first && o.plinth) plinthIds += wallBeams(r, doc.level.getValue(f), plS, allPts)
                wallBeams(r, doc.top.getValue(f), beamS, allPts)
            }
        }
        m = ModelOps.merge(splitAtNodes(m))
        m = m.copy(roles = m.members.filter { mem -> plinthIds.isNotEmpty() && abs(m.node(mem.i).z - doc.level.getValue(first)) < 1e-6 && abs(m.node(mem.j).z - doc.level.getValue(first)) < 1e-6 }
            .associate { it.id to MemberRole.PLINTH_BEAM })
        // loads
        val loads = ArrayList<MemberLoad>()
        fun membersOn(a: Vec3, b: Vec3, z: Double): List<Member> {
            val d = Vec3(b.x - a.x, b.y - a.y, 0.0); val l = d.length; if (l < 1e-6) return emptyList(); val u = d * (1.0 / l)
            fun onLine(p: Vec3): Boolean { val q = Vec3(p.x - a.x, p.y - a.y, 0.0); val t = q.dot(u); return abs(p.z - z) < 1e-4 && (q - u * t).length < tol && t > -tol && t < l + tol }
            return m.members.filter { onLine(m.node(it.i).pos) && onLine(m.node(it.j).pos) }
        }
        var partOnSlab = 0
        for (r in doc.rooms) {
            val zW = doc.level.getValue(r.floor); val hW = r.height
            for (w in r.walls) {
                val l = (w.b - w.a).length; if (l < 0.05) continue
                val ms = membersOn(w.a, w.b, zW)
                if (ms.isEmpty()) { if (w.partition) partOnSlab++; continue }
                val open = (w.openingArea / (l * hW)).coerceIn(0.0, 0.9)
                val q = o.wallGamma * w.t * max(0.0, hW - o.beamD) * (1 - open)
                ms.forEach { loads += MemberLoad(it.id, LoadDir.GLOBAL_Z, -q, LoadCase.DL) }
            }
            if (r.terrace) for (w in r.walls.filter { !it.partition }) membersOn(w.a, w.b, doc.top.getValue(r.floor)).forEach {
                loads += MemberLoad(it.id, LoadDir.GLOBAL_Z, -o.wallGamma * doc.parapetT * doc.parapetH, LoadCase.DL)
            }
        }
        if (partOnSlab > 0) notes += "$partOnSlab partition wall(s) stand on the slab, not on a beam — add them to the floor load (IS 875-2 Cl. 3.1.2: ≥ 1 kN/m² for partitions)"
        // slab loads by the 45° rule (IS 456 Cl. 24.5, Fig. 7)
        val topFloor = doc.floors.last()
        for (r in doc.rooms.filter { it.closed && it.walls.size >= 3 }) {
            val z = doc.top.getValue(r.floor)
            val gk = 25 * doc.slabT + o.finishes
            val qk = if (r.floor == topFloor || r.terrace) o.liveRoof else o.liveFloor
            val rect = r.walls.size == 4 && r.walls.zipWithNext().all { (a, b) -> abs((a.b - a.a).dot(b.b - b.a)) < 1e-3 * (a.b - a.a).length * (b.b - b.a).length }
            val area = abs(r.poly.indices.sumOf { k -> val a = r.poly[k]; val b = r.poly[(k + 1) % r.poly.size]; a.x * b.y - b.x * a.y }) / 2
            val per = r.walls.sumOf { (it.b - it.a).length }
            val lx = if (rect) min((r.walls[0].b - r.walls[0].a).length, (r.walls[1].b - r.walls[1].a).length) else 0.0
            val ly = if (rect) max((r.walls[0].b - r.walls[0].a).length, (r.walls[1].b - r.walls[1].a).length) else 0.0
            for (w in r.walls) {
                val l = (w.b - w.a).length
                val coef = when {
                    !rect -> area / per
                    abs(l - lx) < 1e-6 && lx < ly - 1e-6 -> lx / 3                                   // triangle on the short side
                    lx >= ly - 1e-6 -> lx / 3                                                         // square: all triangles
                    else -> lx / 6 * (3 - (lx / ly) * (lx / ly))                                     // trapezoid on the long side
                }
                membersOn(w.a, w.b, z).forEach { mem ->
                    loads += MemberLoad(mem.id, LoadDir.GLOBAL_Z, -gk * coef, LoadCase.DL)
                    loads += MemberLoad(mem.id, LoadDir.GLOBAL_Z, -qk * coef, LoadCase.LL)
                }
            }
        }
        m = m.copy(memberLoads = loads, footings = m.supports.associate { it.node to FootingSpec(FootingType.PAD, o.sbc) }, cad = doc.cad)
        notes += "Built ${m.members.count { abs(m.node(it.i).z - m.node(it.j).z) > 0.1 }} columns, ${m.members.count { abs(m.node(it.i).z - m.node(it.j).z) <= 0.1 }} beams on ${doc.floors.size} floor(s) " +
            "(${doc.floors.joinToString()}), ${m.supports.size} footings; slab ${doc.slabT * 1000} mm: DL ${String.format("%.2f", 25 * doc.slabT + o.finishes)} kN/m², LL ${o.liveFloor} (roof ${o.liveRoof}) kN/m² by the 45° rule (IS 456 Cl. 24.5)"
        return Frame(m, notes)
    }

    /** Splits members at every node lying inside them (so stacked / floating columns and cross walls connect). */
    fun splitAtNodes(model: FrameModel): FrameModel {
        var m = model
        var guard = 0
        while (guard++ < 2000) {
            var done = true
            loop@ for (n in m.nodes) for (mem in m.members) {
                if (n.id == mem.i || n.id == mem.j) continue
                val a = m.node(mem.i).pos; val b = m.node(mem.j).pos; val d = b - a; val l = d.length
                val t = (n.pos - a).dot(d) / (l * l)
                if (t <= 1e-3 || t >= 1 - 1e-3) continue
                if ((a + d * t - n.pos).length > 0.005) continue
                m = ModelOps.merge(ModelEditor.splitMember(m, mem.id, t).first)
                done = false; break@loop
            }
            if (done) break
        }
        return m
    }

    @Suppress("unused") private fun h(a: Double, b: Double) = hypot(a, b)
}
