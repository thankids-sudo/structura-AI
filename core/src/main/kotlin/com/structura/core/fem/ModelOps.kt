package com.structura.core.fem

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Operations on a selection of nodes and members (STAAD-style translational repeat, move, mirror, rotate,
 * property assignment). Every function returns a new [FrameModel]; coincident nodes are merged afterwards so
 * copied bays connect to the existing structure.
 */
object ModelOps {
    data class Sel(val nodes: Set<Int> = emptySet(), val members: Set<Int> = emptySet()) {
        val isEmpty get() = nodes.isEmpty() && members.isEmpty()
        val count get() = nodes.size + members.size
    }

    /** All nodes touched by the selection (selected nodes + ends of selected members). */
    fun nodesOf(m: FrameModel, s: Sel): Set<Int> = s.nodes + m.members.filter { it.id in s.members }.flatMap { listOf(it.i, it.j) }

    private fun transform(m: FrameModel, s: Sel, f: (Vec3) -> Vec3): FrameModel {
        val ids = nodesOf(m, s)
        return m.copy(nodes = m.nodes.map { if (it.id in ids) f(it.pos).let { p -> Node(it.id, p.x, p.y, p.z) } else it })
    }

    fun move(m: FrameModel, s: Sel, d: Vec3): FrameModel = merge(transform(m, s) { it + d })

    /**
     * Copies the selection [times] times, each copy offset by [f] applied repeatedly to the previous copy's points.
     * Loads on copied nodes / members are copied too when [withLoads]. Returns the model and the last copy's selection.
     */
    fun copyWith(m: FrameModel, s: Sel, times: Int, withLoads: Boolean = true, withSupports: Boolean = true, f: (Vec3, Int) -> Vec3): Pair<FrameModel, Sel> {
        var model = m
        val srcNodes = nodesOf(m, s)
        val srcMembers = m.members.filter { it.id in s.members }
        var last = Sel()
        for (k in 1..times.coerceIn(1, 100)) {
            val map = HashMap<Int, Int>()
            for (id in srcNodes) {
                val p = f(m.node(id).pos, k)
                val (mm, nid) = ModelEditor.addNode(model, p); model = mm; map[id] = nid
            }
            val newMembers = ArrayList<Int>()
            for (mem in srcMembers) {
                val i = map.getValue(mem.i); val j = map.getValue(mem.j)
                if (i == j || model.members.any { (it.i == i && it.j == j) || (it.i == j && it.j == i) }) continue
                val id = ModelEditor.nextMemberId(model)
                model = model.copy(members = model.members + mem.copy(id = id, i = i, j = j),
                    roles = m.roles[mem.id]?.let { r -> model.roles + (id to r) } ?: model.roles,
                    sunshades = m.sunshades[mem.id]?.let { r -> model.sunshades + (id to r) } ?: model.sunshades)
                newMembers += id
                if (withLoads) model = model.copy(
                    memberLoads = model.memberLoads + m.memberLoads.filter { it.member == mem.id }.map { it.copy(member = id) },
                    pointLoads = model.pointLoads + m.pointLoads.filter { it.member == mem.id }.map { it.copy(member = id) },
                )
            }
            if (withLoads) model = model.copy(nodalLoads = model.nodalLoads + m.nodalLoads.filter { it.node in s.nodes }.map { it.copy(node = map.getValue(it.node)) })
            if (withSupports) for (sp in m.supports.filter { it.node in srcNodes }) {
                val n = map.getValue(sp.node)
                if (model.supports.none { it.node == n }) model = model.copy(supports = model.supports + sp.copy(node = n),
                    footings = m.footings[sp.node]?.let { f -> model.footings + (n to f.copy(partner = null)) } ?: model.footings)
            }
            for (sl in m.slabs.filter { sl -> sl.nodes.all { it in map } }) model = model.copy(slabs = model.slabs + sl.copy(id = (model.slabs.maxOfOrNull { it.id } ?: 0) + 1, nodes = sl.nodes.map { map.getValue(it) }))
            last = Sel(s.nodes.map { map.getValue(it) }.toSet(), newMembers.toSet())
        }
        return merge(model) to last
    }

    fun copy(m: FrameModel, s: Sel, d: Vec3, times: Int = 1, withLoads: Boolean = true) =
        copyWith(m, s, times, withLoads) { p, k -> p + d * k.toDouble() }

    /** Mirror about the plane x = [at] (axis 'X') or y = [at] (axis 'Y') or z = [at] ('Z'); [keep] = copy, else move. */
    fun mirror(m: FrameModel, s: Sel, axis: Char, at: Double, keep: Boolean = true): Pair<FrameModel, Sel> {
        val f: (Vec3) -> Vec3 = when (axis.uppercaseChar()) {
            'X' -> { p -> Vec3(2 * at - p.x, p.y, p.z) }
            'Y' -> { p -> Vec3(p.x, 2 * at - p.y, p.z) }
            else -> { p -> Vec3(p.x, p.y, 2 * at - p.z) }
        }
        return if (keep) copyWith(m, s, 1) { p, _ -> f(p) } else merge(transform(m, s, f)) to s
    }

    /** Rotation about the vertical axis through ([cx], [cy]) by [deg] (anticlockwise seen from above). */
    fun rotate(m: FrameModel, s: Sel, deg: Double, cx: Double, cy: Double, keep: Boolean = false, times: Int = 1): Pair<FrameModel, Sel> {
        fun rot(p: Vec3, k: Int): Vec3 {
            val a = Math.toRadians(deg * k); val dx = p.x - cx; val dy = p.y - cy
            return Vec3(cx + dx * cos(a) - dy * sin(a), cy + dx * sin(a) + dy * cos(a), p.z)
        }
        return if (keep) copyWith(m, s, times) { p, k -> rot(p, k) } else merge(transform(m, s) { rot(it, 1) }) to s
    }

    fun delete(m: FrameModel, s: Sel): FrameModel {
        var model = m
        for (id in s.members) if (model.members.any { it.id == id }) model = ModelEditor.deleteMember(model, id)
        for (id in s.nodes) if (model.nodes.any { it.id == id }) model = ModelEditor.deleteNode(model, id)
        return tidy(model)
    }

    /** Sunshade (chajja) on lintels: projection m (0 removes); members get the LINTEL role. */
    fun setSunshade(m: FrameModel, members: Set<Int>, projection: Double): FrameModel =
        if (projection <= 0) m.copy(sunshades = m.sunshades - members)
        else m.copy(sunshades = m.sunshades + members.associateWith { projection }, roles = m.roles + members.associateWith { MemberRole.LINTEL })

    /** Drops roles / footings that refer to deleted members / unsupported nodes. */
    fun tidy(m: FrameModel): FrameModel {
        val ids = m.members.map { it.id }.toSet(); val sup = m.supports.map { it.node }.toSet(); val ns = m.nodes.map { it.id }.toSet()
        return if (m.roles.keys.all { it in ids } && m.sunshades.keys.all { it in ids } && m.footings.keys.all { it in sup } && m.slabs.all { sl -> sl.nodes.all { it in ns } }) m
        else m.copy(roles = m.roles.filterKeys { it in ids }, sunshades = m.sunshades.filterKeys { it in ids }, footings = m.footings.filterKeys { it in sup }, slabs = m.slabs.filter { sl -> sl.nodes.all { it in ns } })
    }

    fun setRole(m: FrameModel, members: Set<Int>, role: MemberRole) =
        m.copy(roles = if (role == MemberRole.AUTO) m.roles - members else m.roles + members.associateWith { role })

    fun setFootings(m: FrameModel, nodes: Set<Int>, spec: FootingSpec): FrameModel {
        val sup = m.supports.map { it.node }.toSet()
        val ns = nodes.filter { it in sup }
        if (spec.type == FootingType.COMBINED && ns.size >= 2) {
            val (a, b) = ns.take(2)
            return m.copy(footings = m.footings + (a to spec.copy(partner = b)) + (b to spec.copy(partner = a)))
        }
        return m.copy(footings = m.footings + ns.associateWith { spec.copy(type = if (spec.type == FootingType.COMBINED) FootingType.PAD else spec.type, partner = null) })
    }

    /**
     * Masonry wall load on beams as a dead-load UDL: γ·t·(h − slab/beam depth)·(1 − openings), e.g. 20 kN/m³ brick (IS 875-1 Table 1).
     * Lintels get the triangular masonry load within the 60° dispersion (equal-sided triangle on the span), as two linear parts.
     */
    fun addWallLoad(m: FrameModel, members: Set<Int>, t: Double, h: Double, gamma: Double = 20.0, openings: Double = 0.0): FrameModel {
        var model = m
        for (id in members) {
            val mem = model.members.firstOrNull { it.id == id } ?: continue
            val l = (model.node(mem.j).pos - model.node(mem.i).pos).length
            if (m.roles[id] == MemberRole.LINTEL) {
                val wMax = gamma * t * minOf(h, l * kotlin.math.sqrt(3.0) / 2)
                model = model.copy(memberLoads = model.memberLoads +
                    MemberLoad(id, LoadDir.GLOBAL_Z, 0.0, LoadCase.DL, 0.0, l / 2, -wMax) + MemberLoad(id, LoadDir.GLOBAL_Z, -wMax, LoadCase.DL, l / 2, l, 0.0))
            } else model = ModelEditor.addMemberUdl(model, id, LoadDir.GLOBAL_Z, -gamma * t * h * (1 - openings.coerceIn(0.0, 0.9)), LoadCase.DL)
        }
        return model
    }

    /** Merges nodes closer than [tol]; members become connected, duplicates and zero-length members are dropped. */
    fun merge(m: FrameModel, tol: Double = ModelEditor.MERGE_TOL): FrameModel {
        val keep = ArrayList<Node>(); val map = HashMap<Int, Int>()
        for (n in m.nodes) {
            val hit = keep.firstOrNull { (it.pos - n.pos).length <= tol }
            if (hit == null) { keep += n; map[n.id] = n.id } else map[n.id] = hit.id
        }
        if (keep.size == m.nodes.size) return m
        val seen = HashSet<Pair<Int, Int>>()
        val members = m.members.map { it.copy(i = map.getValue(it.i), j = map.getValue(it.j)) }.filter { mem ->
            val key = minOf(mem.i, mem.j) to maxOf(mem.i, mem.j)
            mem.i != mem.j && seen.add(key)
        }
        val alive = members.map { it.id }.toSet()
        return m.copy(
            nodes = keep, members = members,
            supports = m.supports.map { it.copy(node = map.getValue(it.node)) }.distinctBy { it.node },
            nodalLoads = m.nodalLoads.map { it.copy(node = map.getValue(it.node)) },
            memberLoads = m.memberLoads.filter { it.member in alive }, pointLoads = m.pointLoads.filter { it.member in alive },
            panels = m.panels.map { p -> p.copy(nodes = p.nodes.map { map.getValue(it) }) },
            roles = m.roles.filterKeys { it in alive },
            sunshades = m.sunshades.filterKeys { it in alive },
            slabs = m.slabs.map { sl -> sl.copy(nodes = sl.nodes.map { map.getValue(it) }) }.filter { it.nodes.toSet().size == 4 },
            footings = m.footings.entries.associate { (n, f) -> map.getValue(n) to f.copy(partner = f.partner?.let { map[it] }) },
        )
    }

    fun setSection(m: FrameModel, members: Set<Int>, section: Section, material: Material? = null) =
        m.copy(members = m.members.map { if (it.id in members) it.copy(section = section, material = material ?: it.material) else it })

    fun setReleases(m: FrameModel, members: Set<Int>, hingeI: Boolean, hingeJ: Boolean, truss: Boolean = false) =
        m.copy(members = m.members.map { if (it.id in members) it.copy(hingeI = hingeI, hingeJ = hingeJ, truss = truss) else it })

    fun setSupports(m: FrameModel, nodes: Set<Int>, type: ModelEditor.SupportType) = nodes.fold(m) { acc, n -> ModelEditor.setSupport(acc, n, type) }

    fun addNodalLoads(m: FrameModel, nodes: Set<Int>, f: Vec3, case: String) = nodes.fold(m) { acc, n -> ModelEditor.addNodalLoad(acc, n, f, case) }

    fun addUdls(m: FrameModel, members: Set<Int>, w: Double, case: String, dir: LoadDir = LoadDir.GLOBAL_Z) =
        members.fold(m) { acc, id -> ModelEditor.addMemberUdl(acc, id, dir, w, case) }

    fun clearLoads(m: FrameModel, s: Sel) = m.copy(
        nodalLoads = m.nodalLoads.filter { it.node !in s.nodes }, memberLoads = m.memberLoads.filter { it.member !in s.members },
        pointLoads = m.pointLoads.filter { it.member !in s.members },
    )

    /** Splits each selected member into [parts] equal parts. */
    fun subdivide(m: FrameModel, members: Set<Int>, parts: Int): FrameModel {
        var model = m
        for (id in members) {
            var cur = id
            for (k in parts downTo 2) {
                if (model.members.none { it.id == cur }) break
                val (mm, nid) = ModelEditor.splitMember(model, cur, 1.0 / k); model = mm
                cur = model.members.first { it.i == nid && it.id != cur }.id
            }
        }
        return model
    }

    /**
     * Appends [add] to [base], shifted by [offset]; ids are renumbered after the base's, coincident nodes merged.
     * Returns the model and the selection of the appended part.
     */
    fun append(base: FrameModel, add: FrameModel, offset: Vec3): Pair<FrameModel, Sel> {
        val n0 = ModelEditor.nextNodeId(base) - 1; val m0 = ModelEditor.nextMemberId(base) - 1
        val nodes = add.nodes.map { Node(it.id + n0, it.x + offset.x, it.y + offset.y, it.z + offset.z) }
        val members = add.members.map { it.copy(id = it.id + m0, i = it.i + n0, j = it.j + n0) }
        val joined = base.copy(
            nodes = base.nodes + nodes, members = base.members + members,
            supports = base.supports + add.supports.map { it.copy(node = it.node + n0) },
            nodalLoads = base.nodalLoads + add.nodalLoads.map { it.copy(node = it.node + n0) },
            memberLoads = base.memberLoads + add.memberLoads.map { it.copy(member = it.member + m0) },
            pointLoads = base.pointLoads + add.pointLoads.map { it.copy(member = it.member + m0) },
            planeXZ = base.planeXZ && add.planeXZ && base.nodes.isEmpty(),
            roles = base.roles + add.roles.mapKeys { it.key + m0 },
            sunshades = base.sunshades + add.sunshades.mapKeys { it.key + m0 },
            stairs = base.stairs + add.stairs.mapIndexed { k, st -> st.copy(id = (base.stairs.maxOfOrNull { it.id } ?: 0) + k + 1, x = st.x + offset.x, y = st.y + offset.y, z0 = st.z0 + offset.z) },
            walls = base.walls + add.walls.mapIndexed { k, w -> w.copy(id = (base.walls.maxOfOrNull { it.id } ?: 0) + k + 1, x0 = w.x0 + offset.x, x1 = w.x1 + offset.x, y0 = w.y0 + offset.y, y1 = w.y1 + offset.y, z = w.z + offset.z) },
            arch = base.arch ?: add.arch?.let { a -> a.copy(x0 = a.x0 + offset.x, x1 = a.x1 + offset.x, y0 = a.y0 + offset.y, y1 = a.y1 + offset.y, z = a.z + offset.z) },
            cad = base.cad + add.cad.map { e -> e.copy(pts = e.pts.map { it + offset }) },
            slabs = base.slabs + add.slabs.map { sl -> sl.copy(id = sl.id + (base.slabs.maxOfOrNull { it.id } ?: 0), nodes = sl.nodes.map { it + n0 }) },
            footings = base.footings + add.footings.entries.associate { (n, f) -> n + n0 to f.copy(partner = f.partner?.let { it + n0 }) },
        )
        val merged = merge(joined)
        val alive = merged.members.map { it.id }.toSet(); val aliveN = merged.nodes.map { it.id }.toSet()
        return merged to Sel(nodes.map { it.id }.filter { it in aliveN }.toSet(), members.map { it.id }.filter { it in alive }.toSet())
    }

    // ---- dimension editing (parametric grid)

    private fun coord(p: Vec3, axis: Char) = when (axis.uppercaseChar()) { 'X' -> p.x; 'Y' -> p.y; else -> p.z }
    private fun along(axis: Char, d: Double) = when (axis.uppercaseChar()) { 'X' -> Vec3(d, 0.0, 0.0); 'Y' -> Vec3(0.0, d, 0.0); else -> Vec3(0.0, 0.0, d) }

    /** Moves every node whose [axis] coordinate is ≥ [at] (beyond = true) or ≤ [at] (beyond = false) by [delta]. */
    fun stretch(m: FrameModel, axis: Char, at: Double, delta: Double, beyond: Boolean = true, tol: Double = 0.005): FrameModel {
        if (kotlin.math.abs(delta) < 1e-9) return m
        val d = along(axis, delta)
        return merge(m.copy(nodes = m.nodes.map { n ->
            val c = coord(n.pos, axis)
            if ((beyond && c >= at - tol) || (!beyond && c <= at + tol)) Node(n.id, n.x + d.x, n.y + d.y, n.z + d.z) else n
        }))
    }

    /**
     * Sets the grid dimension between the lines [from] and [to] (along [axis]) to [newLen]: the lines beyond [to] move
     * (or, with [beyond] = false, the lines before [from] move the other way). Members crossing the bay stretch with it.
     */
    fun setSpan(m: FrameModel, axis: Char, from: Double, to: Double, newLen: Double, beyond: Boolean = true): FrameModel {
        require(newLen > 0.01) { "Length must be more than 10 mm" }
        val delta = newLen - (to - from)
        return if (beyond) stretch(m, axis, to, delta, true) else stretch(m, axis, from, -delta, false)
    }

    enum class LengthMode(val label: String) { STRETCH("Stretch the bay — shift everything beyond the end"), MOVE_J("Move end node j only"), MOVE_I("Move start node i only") }

    /** Changes a member's length: stretch the grid along its axis (axis-aligned members), or move one end node along the member. */
    fun setMemberLength(m: FrameModel, id: Int, newLen: Double, mode: LengthMode = LengthMode.STRETCH): FrameModel {
        require(newLen > 0.01) { "Length must be more than 10 mm" }
        val mem = m.members.first { it.id == id }
        val a = m.node(mem.i).pos; val b = m.node(mem.j).pos
        val d = b - a; val len = d.length
        val dom = listOf('X' to kotlin.math.abs(d.x), 'Y' to kotlin.math.abs(d.y), 'Z' to kotlin.math.abs(d.z)).maxBy { it.second }
        if (mode == LengthMode.STRETCH && dom.second > 0.999 * len) {
            val lo = minOf(coord(a, dom.first), coord(b, dom.first)); val hi = maxOf(coord(a, dom.first), coord(b, dom.first))
            return setSpan(m, dom.first, lo, hi, newLen)
        }
        val u = d * (1.0 / len)
        return if (mode == LengthMode.MOVE_I) ModelEditor.moveNode(m, mem.i, b - u * newLen).let { merge(it) }
        else ModelEditor.moveNode(m, mem.j, a + u * newLen).let { merge(it) }
    }

    /** Grid lines (unique coordinates) along [axis], 10 mm tolerance. */
    fun gridLines(m: FrameModel, axis: Char): List<Double> =
        m.nodes.map { coord(it.pos, axis) }.sorted().fold(ArrayList()) { acc, x -> if (acc.isEmpty() || x - acc.last() > 0.01) acc += x; acc }

    // ---- selection helpers
    private fun dirZ(m: FrameModel, mem: Member): Double {
        val d = m.node(mem.j).pos - m.node(mem.i).pos
        return abs(d.z) / d.length.coerceAtLeast(1e-12)
    }
    fun columns(m: FrameModel) = m.members.filter { dirZ(m, it) > 0.9 }.map { it.id }.toSet()
    fun beams(m: FrameModel) = m.members.filter { dirZ(m, it) < 0.1 }.map { it.id }.toSet()
    fun braces(m: FrameModel) = m.members.map { it.id }.toSet() - columns(m) - beams(m)
    fun atLevel(m: FrameModel, z: Double, tol: Double = 0.01): Sel {
        val ns = m.nodes.filter { abs(it.z - z) <= tol }.map { it.id }.toSet()
        return Sel(ns, m.members.filter { it.i in ns && it.j in ns }.map { it.id }.toSet())
    }
    fun similar(m: FrameModel, member: Int): Set<Int> {
        val ref = m.members.first { it.id == member }
        return m.members.filter { it.section.name == ref.section.name && it.material.name == ref.material.name }.map { it.id }.toSet()
    }
    fun all(m: FrameModel) = Sel(m.nodes.map { it.id }.toSet(), m.members.map { it.id }.toSet())
    fun invert(m: FrameModel, s: Sel) = Sel(m.nodes.map { it.id }.toSet() - s.nodes, m.members.map { it.id }.toSet() - s.members)

    /** Centroid of the selection's nodes (for mirror / rotate defaults). */
    fun centroid(m: FrameModel, s: Sel): Vec3 {
        val ps = nodesOf(m, s).map { m.node(it).pos }
        if (ps.isEmpty()) return Vec3(0.0, 0.0, 0.0)
        return ps.reduce { a, b -> a + b } * (1.0 / ps.size)
    }
}
