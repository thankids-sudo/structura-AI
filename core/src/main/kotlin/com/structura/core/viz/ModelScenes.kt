package com.structura.core.viz

import com.structura.core.fem.FrameModel
import com.structura.core.fem.FrameSolver
import com.structura.core.fem.FootingType
import com.structura.core.fem.LoadDir
import com.structura.core.fem.RccModelDesign
import com.structura.core.rcc.FoundationDesign
import com.structura.core.viz.Scene3D.Load
import com.structura.core.viz.Scene3D.Mat
import com.structura.core.viz.Scene3D.V
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

/**
 * The whole main-space structure as an animated 3D construction sequence: excavation and footings → columns → beams →
 * slabs → reinforcement (from the member and footing design) → loads → dimensions. [only] limits the scene to some
 * members (single-member detail view, with every stirrup / tie drawn).
 */
object ModelScenes {
    /**
     * Level of the slab top for a bay: the beams are modelled on their centre lines, so the slab top is lifted by half the
     * deepest edge-beam depth to be flush with the beam top (slab cast monolithic with the beams, IS 456 Cl. 23.1.2).
     */
    fun slabTop(model: com.structura.core.fem.FrameModel, corners: List<Int>, z: Double): Double {
        var h = 0.0
        for (k in corners.indices) {
            val a = corners[k]; val b = corners[(k + 1) % corners.size]
            val pa = model.node(a).pos; val pb = model.node(b).pos
            for (m in model.members) {
                val mi = model.node(m.i).pos; val mj = model.node(m.j).pos
                if (abs(mi.z - z) > 1e-3 || abs(mj.z - z) > 1e-3) continue
                // member collinear with and overlapping the edge a–b
                val e = pb - pa; val el = e.length; if (el < 1e-9) continue
                val u = e * (1.0 / el)
                fun off(p: com.structura.core.fem.Vec3) = (p - pa).let { d -> val t = d.x * u.x + d.y * u.y + d.z * u.z; Pair(t, (d - u * t).length) }
                val (ti, di) = off(mi); val (tj, dj) = off(mj)
                if (di < 1e-3 && dj < 1e-3 && maxOf(ti, tj) > 1e-3 && minOf(ti, tj) < el - 1e-3) h = maxOf(h, m.section.h)
            }
        }
        return z + h / 2
    }

    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun v(p: com.structura.core.fem.Vec3) = V(p.x, p.y, p.z)

    fun build(model: FrameModel, rcc: List<RccModelDesign.MemberDesign>?, footings: List<FoundationDesign.Result>?, only: Set<Int>? = null,
              slabs: List<com.structura.core.fem.SlabSystem.SlabDesign>? = null,
              steelDet: com.structura.core.steel.SteelDetailing.ModelDetail? = null): Scene3D {
        val detail = only != null
        val members = model.members.filter { only == null || it.id in only }
        val design = rcc?.associateBy { it.member } ?: emptyMap()
        val sb = Scene3D.Builder(if (detail) "Member detail — ${members.joinToString { "M${it.id}" }}" else "Structure — ${model.title}")
        fun vertical(m: com.structura.core.fem.Member): Boolean {
            val d = model.node(m.j).pos - model.node(m.i).pos
            return abs(d.z) > 0.9 * d.length
        }
        // ---- 0 footings
        sb.stage("Excavation and footings")
        val nodesUsed = members.flatMap { listOf(it.i, it.j) }.toSet()
        val fts = footings?.filter { !detail || it.node in nodesUsed || (it.partner ?: -1) in nodesUsed } ?: emptyList()
        if (!detail && model.nodes.isNotEmpty()) {
            val xs = model.nodes.map { it.x }; val ys = model.nodes.map { it.y }; val z0 = model.nodes.minOf { it.z }
            sb.solid(Solids.box((xs.min() + xs.max()) / 2, (ys.min() + ys.max()) / 2, z0 - 0.04, z0, xs.max() - xs.min() + 4, ys.max() - ys.min() + 4), Mat.GROUND)
        }
        // footing geometry: founded at depthBelow under the support node (IS 1904 practice), long side along the column depth D,
        // 100 mm PCC bed, pedestal (column section) from the footing top up to the support node
        class FG(val f: FoundationDesign.Result, val l: Double, val b: Double, val nL: Int, val nB: Int, val ang: Double, val bot: Double, val top: Double)
        val fg = fts.map { f ->
            val n = model.node(f.node)
            val df = (model.footings[f.node]?.depthBelow ?: 1.5).coerceAtLeast(f.depth / 1000)
            val bot = n.z - df; val top = min(n.z, bot + f.depth / 1000)
            val swap = f.type != FootingType.COMBINED && colAlongY(model, f.node)
            if (swap) FG(f, f.b, f.l, f.nB, f.nL, 0.0, bot, top) else FG(f, f.l, f.b, f.nL, f.nB, f.angle, bot, top)
        }
        val fgAt = fg.associateBy { it.f.node }
        for (g in fg) {
            val f = g.f; val n = model.node(f.node)
            val bot = g.bot; val top = g.top
            val (cxe, cye) = colXY(model, f.node)
            sb.solid(Solids.box(f.cx, f.cy, bot - 0.1, bot, g.l + 0.3, g.b + 0.3, g.ang), Mat.SOIL)                 // PCC 1:4:8 bed
            when (f.type) {
                FootingType.SLOPED -> {
                    sb.solid(Solids.box(f.cx, f.cy, bot, bot + f.edge / 1000, g.l, g.b), Mat.CONCRETE)
                    sb.solid(Solids.frustum(f.cx, f.cy, bot + f.edge / 1000, top, g.l, g.b, cxe + 0.15, cye + 0.15), Mat.CONCRETE)
                }
                FootingType.STEPPED -> {
                    sb.solid(Solids.box(f.cx, f.cy, bot, bot + f.edge / 1000, g.l, g.b), Mat.CONCRETE)
                    sb.solid(Solids.box(f.cx, f.cy, bot + f.edge / 1000, top, (g.l + cxe + 0.15) / 2, (g.b + cye + 0.15) / 2), Mat.CONCRETE)
                }
                else -> sb.solid(Solids.box(f.cx, f.cy, bot, top, g.l, g.b, g.ang), Mat.CONCRETE)
            }
            // pedestal: column section from the footing top to the support node (below ground)
            val partners = listOfNotNull(f.node, f.partner)
            for (pn in partners) if (top < model.node(pn).z - 0.02) {
                val c = model.members.firstOrNull { (it.i == pn || it.j == pn) && vertical(it) }
                val p0 = model.node(pn)
                if (c != null) {
                    val ax = FrameSolver.axes(model, c)
                    val ey = V(ax.y.x, ax.y.y, ax.y.z); val ez = V(ax.z.x, ax.z.y, ax.z.z)
                    val ring = if (c.section.shape == "CIRCLE") Solids.circleRing(c.section.h) else Solids.rectRing(c.section.b, c.section.h)
                    sb.solid(Solids.sweep(V(p0.x, p0.y, top), V(p0.x, p0.y, p0.z), ey, ez, ring), Mat.CONCRETE)
                }
            }
            sb.label(V(f.cx + g.l / 2, f.cy, bot), "F${f.node} ${f.type.label.lowercase()} ${f2(f.l)}×${f2(f.b)}×${f0(f.depth)} at −${f2(n.z - bot)} m", strong = detail)
        }
        // ---- 1 columns, 2 beams
        sb.stage("Columns")
        val cols = members.filter { vertical(it) }; val beams = members.filter { !vertical(it) }
        fun body(m: com.structura.core.fem.Member) {
            val ax = FrameSolver.axes(model, m)
            val a = v(model.node(m.i).pos); val b = v(model.node(m.j).pos)
            val ey = V(ax.y.x, ax.y.y, ax.y.z); val ez = V(ax.z.x, ax.z.y, ax.z.z)
            val s = m.section
            val concrete = RccModelDesign.fck(m.material) != null
            fun part(u0: Double, u1: Double, w0: Double, w1: Double) = sb.solid(Solids.sweep(a, b, ey, ez, listOf(u0 to w0, u1 to w0, u1 to w1, u0 to w1)), Mat.STEEL)
            when {
                (s.shape == "I" || s.shape == "CHANNEL") && s.t > 0 && s.tw > 0 -> {          // rolled steel profile: flanges + web
                    val tf = s.t; val tw = s.tw; val bb = s.b; val hh = s.h
                    part(-bb / 2, bb / 2, -hh / 2, -hh / 2 + tf); part(-bb / 2, bb / 2, hh / 2 - tf, hh / 2)
                    if (s.shape == "I") part(-tw / 2, tw / 2, -hh / 2 + tf, hh / 2 - tf) else part(-bb / 2, -bb / 2 + tw, -hh / 2 + tf, hh / 2 - tf)
                }
                s.shape == "CIRCLE" -> sb.solid(Solids.sweep(a, b, ey, ez, Solids.circleRing(s.h)), Mat.CONCRETE)
                s.shape == "RECT" -> sb.solid(Solids.sweep(a, b, ey, ez, Solids.rectRing(s.b, s.h)), if (concrete) Mat.CONCRETE else Mat.STEEL)
                else -> sb.member(a, b, max(40.0, s.h * 1000 * 0.35))
            }
            if (detail || members.size <= 40) sb.label((a + b) * 0.5, "M${m.id} ${s.name}")
        }
        cols.forEach { body(it) }
        sb.stage("Beams")
        beams.forEach { body(it) }
        if (!detail && model.slabs.isNotEmpty()) {
            sb.stage("Slabs")
            for (sl in model.slabs) {
                val b = com.structura.core.fem.SlabSystem.bayOf(model, sl) ?: continue
                val zt = slabTop(model, b.corners, b.z)
                sb.solid(Solids.box((b.x0 + b.x1) / 2, (b.y0 + b.y1) / 2, zt - sl.t, zt, b.x1 - b.x0, b.y1 - b.y0), Mat.CONCRETE)
                sb.label(V((b.x0 + b.x1) / 2, (b.y0 + b.y1) / 2, zt + 0.05), "S${sl.id} D${(sl.t * 1000).toInt()}")
            }
        }
        // ---- sunshades (chajja) on lintels: tapered cantilever slab from the outer face, top bars anchored into the lintel
        val ssm = members.filter { it.id in model.sunshades }
        if (ssm.isNotEmpty()) {
            sb.stage("Lintels and sunshades")
            val cxm = model.nodes.map { it.x }.average(); val cym = model.nodes.map { it.y }.average()
            for (m in ssm) {
                val proj = model.sunshades.getValue(m.id)
                val r = com.structura.core.rcc.Sunshade.design(proj * 1000, m.section.b * 1000, RccModelDesign.fck(m.material) ?: 25.0)
                val a0 = v(model.node(m.i).pos); val b0 = v(model.node(m.j).pos)
                val along = (b0 - a0).let { d -> V(d.x, d.y, 0.0) * (1.0 / max(1e-9, kotlin.math.hypot(d.x, d.y))) }
                var out = V(-along.y, along.x, 0.0)
                val mid = (a0 + b0) * 0.5
                if ((mid.x - cxm) * out.x + (mid.y - cym) * out.y < 0) out = out * -1.0
                val up = V(0.0, 0.0, 1.0)
                val zTop = m.section.h / 2
                val face = out * (m.section.b / 2)
                val ring = listOf(0.0 to zTop, proj to zTop, proj to zTop - r.tTip / 1000, 0.0 to zTop - r.tRoot / 1000)
                sb.solid(Solids.sweep(a0 + face, b0 + face, out, up, ring), Mat.CONCRETE)
                // bars: top main bars across the projection, bent down into the lintel (anchorage Ld), distribution below them
                val len = (b0 - a0).let { d -> kotlin.math.sqrt(d.x * d.x + d.y * d.y + d.z * d.z) }
                val nBars = min(if (detail) 60 else 12, max(2, (len / (r.spacing / 1000)).toInt() + 1))
                val zb = zTop - 0.02 - r.dia / 2000
                for (k in 0 until nBars) {
                    val s0 = 0.05 + (len - 0.1) * k / max(1, nBars - 1)
                    val p = a0 + along * s0 + up * zb
                    val inner = p + face - out * (m.section.b - 0.04)
                    val tip = p + face + out * (proj - 0.025)
                    sb.bar(listOf(inner - up * min(0.3, m.section.h - 0.06), inner, tip, tip - up * 0.04), r.dia)
                }
                for (k in 1..3) {
                    val u = proj * k / 4
                    sb.bar(listOf(a0 + face + out * u + up * (zb - r.dia / 1000) + along * 0.03, b0 + face + out * u + up * (zb - r.dia / 1000) - along * 0.03), r.distDia, main = false)
                }
                sb.label(mid + face + out * proj + up * (zTop + 0.1), "SS ${f0(proj * 1000)} on M${m.id}")
            }
        }
        // ---- staircases: steps on a waist slab, mid landing for dog-legged stairs
        if (!detail && model.stairs.isNotEmpty()) {
            sb.stage("Staircases")
            for (st in model.stairs) {
                val r = runCatching { com.structura.core.rcc.Staircase.design(st) }.getOrNull() ?: continue
                val w = st.width; val tw = r.t / 1000; val R = r.riser / 1000; val T = st.tread / 1000
                fun at(sAlong: Double, sAcross: Double) = if (st.alongX) (st.x + sAlong) to (st.y + sAcross) else (st.x + sAcross) to (st.y + sAlong)
                fun box(s0: Double, s1: Double, c0: Double, c1: Double, z0: Double, z1: Double) {
                    val (xa, ya) = at(s0, c0); val (xb, yb) = at(s1, c1)
                    sb.solid(Solids.box((xa + xb) / 2, (ya + yb) / 2, z0, z1, kotlin.math.abs(xb - xa), kotlin.math.abs(yb - ya)), Mat.CONCRETE)
                }
                val n = r.risersPerFlight
                fun flight(c0: Double, zStart: Double, forward: Boolean, sStart: Double) {
                    for (k in 0 until n - 1) {
                        val zTop = zStart + (k + 1) * R
                        val sa = if (forward) sStart + k * T else sStart - (k + 1) * T
                        box(sa, sa + T, c0, c0 + w, zTop - R - tw, zTop)
                    }
                }
                if (st.type == com.structura.core.fem.StairType.DOG_LEGGED) {
                    flight(0.0, st.z0, true, 0.0)
                    val zl = st.z0 + n * R
                    box(r.going, r.going + w, 0.0, 2 * w + 0.1, zl - tw, zl)                       // mid landing
                    flight(w + 0.1, zl, false, r.going)
                } else flight(0.0, st.z0, true, 0.0)
                val (lx, ly) = at(r.going / 2, w)
                sb.label(V(lx, ly, st.z0 + st.height / 2 + 0.3), "S${st.id} ${st.type.label.lowercase()} · waist ${f0(r.t)} ${if (r.ok) "✔" else "✘"}", strong = true)
            }
        }
        // ---- retaining walls (cantilever / counterfort) along their lines, retained earth on the left of the line
        if (!detail && model.walls.isNotEmpty()) {
            sb.stage("Retaining walls")
            for (w in model.walls) {
                val dz = runCatching { com.structura.core.fem.RetainingWalls.design(w) }.getOrNull() ?: continue
                val l = w.length.coerceAtLeast(1e-6)
                val ax = V((w.x1 - w.x0) / l, (w.y1 - w.y0) / l, 0.0); val nl = V(-ax.y, ax.x, 0.0); val up = V(0.0, 0.0, 1.0)
                val hs = w.height - dz.base
                val zb = w.z - hs                                  // top of base
                val p0 = V(w.x0, w.y0, zb); val p1 = V(w.x1, w.y1, zb)
                val heelEnd = dz.b - dz.toe
                sb.solid(Solids.sweep(p0, p1, nl, up, listOf(-dz.toe to -dz.base, heelEnd to -dz.base, heelEnd to 0.0, -dz.toe to 0.0)), Mat.CONCRETE)     // base
                sb.solid(Solids.sweep(p0, p1, nl, up, listOf(0.0 to 0.0, dz.stemBot to 0.0, dz.stemTop to hs, 0.0 to hs)), Mat.CONCRETE)                 // stem
                if (w.type == com.structura.core.fem.WallType.COUNTERFORT) {
                    val n = kotlin.math.max(1, (l / w.spacing).toInt())
                    for (k in 0..n) {
                        val s0 = (l * k / n - 0.2).coerceIn(0.0, l - 0.4)
                        sb.solid(Solids.sweep(p0 + ax * s0, p0 + ax * (s0 + 0.4), nl, up, listOf(dz.stemBot to 0.0, heelEnd to 0.0, dz.stemTop to hs)), Mat.CONCRETE)
                    }
                }
                sb.solid(Solids.sweep(p0, p1, nl, up, listOf(dz.stemBot + 0.02 to 0.0, heelEnd + 1.0 to 0.0, heelEnd + 1.0 to hs, dz.stemTop + 0.02 to hs)), Mat.SOIL) // retained earth
                sb.label(p0 + ax * (l / 2) + up * (hs + 0.3), "W${w.id} ${w.type.label.lowercase()} H ${f2(w.height)} · base ${f2(dz.b)} m ${if (dz.ok) "✔" else "✘"}", strong = true)
            }
        }
        // ---- self-supporting arch roof on RCC gutters over the eave beams (godown)
        val arch = model.arch
        if (!detail && arch != null) {
            sb.stage("Arch roof and gutters")
            val l = arch.span; val h = arch.rise
            val r = (l * l / 4 + h * h) / (2 * h)
            val zs = arch.z + 0.1 + arch.gutterD
            val n = 28
            fun pt(t: Double, sAlong: Double): V {
                val c = l * t; val zz = zs + kotlin.math.sqrt(max(0.0, r * r - (c - l / 2) * (c - l / 2))) - (r - h)
                return if (arch.spanAlongX) V(arch.x0 + c, arch.y0 + sAlong, zz) else V(arch.x0 + sAlong, arch.y0 + c, zz)
            }
            val faces = ArrayList<List<V>>()
            for (k in 0 until n) faces += listOf(pt(k.toDouble() / n, 0.0), pt((k + 1.0) / n, 0.0), pt((k + 1.0) / n, arch.length), pt(k.toDouble() / n, arch.length))
            sb.solid(faces, Mat.SHEET)
            for (k in 0..n step 2) sb.member(pt(k.toDouble() / n, 0.0), pt(k.toDouble() / n, arch.length), 8.0)          // corrugation / seam lines
            // gutters: U-channel (base 100, upstands 100 × gutterD) centred on each eave line
            for (c in listOf(0.0, l)) {
                val w = arch.gutterW + 0.2
                val a0 = if (arch.spanAlongX) V(arch.x0 + c, arch.y0, arch.z) else V(arch.x0, arch.y0 + c, arch.z)
                val b0 = if (arch.spanAlongX) V(arch.x0 + c, arch.y1, arch.z) else V(arch.x1, arch.y0 + c, arch.z)
                val across = if (arch.spanAlongX) V(1.0, 0.0, 0.0) else V(0.0, 1.0, 0.0)
                // convex pieces: base slab and two upstands
                for (q in listOf(listOf(-w / 2 to 0.0, w / 2 to 0.0, w / 2 to 0.1, -w / 2 to 0.1),
                        listOf(-w / 2 to 0.1, -w / 2 + 0.1 to 0.1, -w / 2 + 0.1 to 0.1 + arch.gutterD, -w / 2 to 0.1 + arch.gutterD),
                        listOf(w / 2 - 0.1 to 0.1, w / 2 to 0.1, w / 2 to 0.1 + arch.gutterD, w / 2 - 0.1 to 0.1 + arch.gutterD)))
                    sb.solid(Solids.sweep(a0, b0, across, V(0.0, 0.0, 1.0), q), Mat.CONCRETE)
            }
            // gable walls (230 masonry) under the arch at both ends, with a 4 m wide rolling-shutter opening in the middle
            val zBase = model.nodes.minOf { it.z }
            val along = if (arch.spanAlongX) V(0.0, 1.0, 0.0) else V(1.0, 0.0, 0.0)
            val acrossV = if (arch.spanAlongX) V(1.0, 0.0, 0.0) else V(0.0, 1.0, 0.0)
            val org = V(arch.x0, arch.y0, 0.0)
            val door = min(4.0, l / 3); val doorH = min(4.0, arch.z - zBase - 0.6)
            for (s0 in listOf(0.0, arch.length - 0.23)) for (k in 0 until n) {
                val c0 = l * k / n; val c1 = l * (k + 1) / n
                val z0 = pt(k.toDouble() / n, 0.0).z; val z1 = pt((k + 1.0) / n, 0.0).z
                val inDoor = abs((c0 + c1) / 2 - l / 2) < door / 2 && doorH > 2.0
                val zb = if (inDoor) zBase + doorH else zBase
                sb.solid(Solids.sweep(org + along * s0, org + along * (s0 + 0.23), acrossV, V(0.0, 0.0, 1.0),
                    listOf(c0 to zb, c1 to zb, c1 to z1, c0 to z0)), Mat.MASONRY)
            }
            if (doorH > 2.0) sb.label(org + acrossV * (l / 2) + V(0.0, 0.0, zBase + doorH + 0.3), "rolling shutter ${f2(door)} × ${f2(doorH)} m")
            if (arch.tied) for (k in 0..(arch.length / 3.0).toInt()) {
                val sAl = min(arch.length, k * 3.0)
                sb.member(pt(0.0, sAl), pt(1.0, sAl), 20.0)                                                            // tie rods
            }
            val mid = pt(0.5, arch.length / 2)
            sb.label(mid + V(0.0, 0.0, 0.3), "Arch roof ${f2(l)} m span, rise ${f2(h)} m${if (arch.tied) ", tied" else ""}; gutters ${f0(arch.gutterW * 1000)}×${f0(arch.gutterD * 1000)}", strong = true)
        }
        if (!detail && model.panels.isNotEmpty()) {
            sb.stage("Slabs")
            for (p in model.panels) {
                val pts = p.nodes.map { v(model.node(it).pos) }
                val t = p.t
                val top = pts.map { it + V(0.0, 0.0, t / 2) }; val bot = pts.map { it - V(0.0, 0.0, t / 2) }
                val faces = arrayListOf<List<V>>(top, bot.reversed())
                for (k in pts.indices) { val k2 = (k + 1) % pts.size; faces += listOf(bot[k], bot[k2], top[k2], top[k]) }
                sb.solid(faces, Mat.CONCRETE)
            }
        }
        // ---- reinforcement, detailed per SP 34 / IS 456 / IS 13920 (see rcc/Sp34): beam bars stop at the column
        // faces — continuous through interior joints, anchored with 90° bends at exterior joints inside the column bars —
        // with SP 34 Fig. 8.15 curtailment; 2d hinge zones; column hoops with lo confinement continued through the
        // joint, laps in the middle half (cranked 1:6), starters on the footing mat and 90° bends at the roof.
        sb.stage("Reinforcement")
        val maxLinks = if (detail) 200 else 30
        fun <T> thin(xs: List<T>, cap: Int): List<T> = if (xs.size <= cap) xs else (0 until cap).map { xs[(it * (xs.size - 1).toDouble() / (cap - 1)).toInt()] }
        val c = 0.04
        val ftAt = fts.associateBy { it.node }
        for (m in members) {
            val d = design[m.id] ?: continue
            val fck = RccModelDesign.fck(m.material) ?: 25.0
            val ax = FrameSolver.axes(model, m)
            val a = v(model.node(m.i).pos); val b = v(model.node(m.j).pos)
            val ex = V(ax.x.x, ax.x.y, ax.x.z); val ey = V(ax.y.x, ax.y.y, ax.y.z); val ez = V(ax.z.x, ax.z.y, ax.z.z)
            val len = ax.length
            val bw = m.section.b; val hh = m.section.h
            if (d.circular || d.nb > 0) {
                // ------------------------------------------------ column
                val lowerIsI = model.node(m.i).z <= model.node(m.j).z
                val nLo = if (lowerIsI) m.i else m.j; val nHi = if (lowerIsI) m.j else m.i
                val pLo = if (lowerIsI) a else b; val pHi = if (lowerIsI) b else a
                val zLo = pLo.z; val zHi = pHi.z
                fun at(z: Double, u: Double, w: Double) = pLo + (pHi - pLo) * ((z - zLo) / (zHi - zLo)) + ey * u + ez * w
                val hbLo = beamDepthAt(model, nLo); val hbHi = beamDepthAt(model, nHi)
                val below = colOther(model, m, nLo, up = false); val above = colOther(model, m, nHi, up = true)
                val zc0 = zLo + (if (below != null) hbLo / 2 else 0.0); val zc1 = zHi - hbHi / 2
                val hc = max(0.3, zc1 - zc0)
                val phi = d.colDia / 1000
                val plan = com.structura.core.rcc.Sp34.columnPlan(bw * 1000, hh * 1000, hc * 1000, d.colDia, d.tiePitch, fck)
                val lap = plan.lap / 1000
                val offs: List<Pair<Double, Double>> = if (d.circular) {
                    val r = hh / 2 - c - phi / 2
                    (0 until d.nCirc).map { k -> val t = 2 * Math.PI * k / d.nCirc; r * Math.cos(t) to r * Math.sin(t) }
                } else {
                    val yb = bw / 2 - c - phi / 2; val zb = hh / 2 - c - phi / 2
                    val pos = LinkedHashSet<Pair<Double, Double>>()
                    for (k in 0 until d.nb) { val u = -yb + 2 * yb * k / max(1, d.nb - 1); pos += u to -zb; pos += u to zb }
                    for (k in 0 until d.nd) { val w = -zb + 2 * zb * k / max(1, d.nd - 1); pos += -yb to w; pos += yb to w }
                    pos.toList()
                }
                // bottom of the bars: lap start in the middle half (cranked inside the bars below), or starters on the footing mat
                val ft = ftAt[nLo]; val ftg = fgAt[nLo]
                val zStart = when {
                    below != null -> zc0 + hc / 4
                    ft != null && ftg != null -> ftg.bot + 0.05 + 2 * ft.dia / 1000
                    else -> zLo
                }
                // top of the bars: into the column above to its lap end, or 90° bend into the roof beam
                val aboveHc = above?.let { o -> val zz = listOf(model.node(o.i).z, model.node(o.j).z); (zz.max() - zz.min()) - hbHi / 2 - beamDepthAt(model, if (model.node(o.i).z > model.node(o.j).z) o.i else o.j) / 2 } ?: 0.0
                val zEnd = if (above != null) zHi + hbHi / 2 + max(0.3, aboveHc) / 4 + lap else zHi + (if (hbHi > 0) hbHi / 2 else 0.0) - c - phi
                for ((u, w) in offs) {
                    val inward = kotlin.math.hypot(u, w).let { r -> if (r < 1e-9) 0.0 to 0.0 else -u / r to -w / r }
                    val pts = ArrayList<V>()
                    if (below == null && ft != null) {                               // L-starter on the mat, leg outward
                        val leg = max(12 * phi, 0.15)
                        pts += at(zStart, u - inward.first * leg, w - inward.second * leg)
                    }
                    if (below != null) {                                             // crank 1:6 at the lap (inside the lower bars)
                        pts += at(zStart, u + inward.first * phi, w + inward.second * phi)
                        pts += at(zStart + lap, u + inward.first * phi, w + inward.second * phi)
                        pts += at(zStart + lap + 6 * phi, u, w)
                    } else pts += at(zStart, u, w)
                    pts += at(zEnd, u, w)
                    if (above == null && hbHi > 0) pts += at(zEnd, u + inward.first * 12 * phi, w + inward.second * 12 * phi)
                    sb.bar(pts, d.colDia)
                }
                // hoops: confining zones lo at both ends, general pitch between, continued through the joint above
                val tieZ = plan.ties.map { zc0 + it / 1000 }.toMutableList()
                if (hbHi > 0) { var z = zc1 + plan.sc / 1000; while (z < zHi + hbHi / 2 - 0.03) { tieZ += z; z += plan.sc / 1000 } }
                if (below == null && ft != null && ftg != null) {                    // 2 locating ties in the footing, pedestal ties to the plinth
                    tieZ += ftg.bot + ft.depth / 2000; tieZ += ftg.top - 0.05
                    var z = ftg.top + 0.05; while (z < zc0 - 0.02) { tieZ += z; z += max(0.075, plan.sc / 1000) }
                }
                for (z in thin(tieZ.sorted(), maxLinks)) {
                    if (d.circular) {
                        val ring = Solids.circleRing(hh - 2 * c + 0.01, 12)
                        sb.bar((ring + ring.first()).map { (u, w) -> at(z, u, w) }, 8.0, main = false)
                    } else sb.bar(rectLink(at(z, 0.0, 0.0), ey, ez, bw - 2 * c + 0.012, hh - 2 * c + 0.012), 8.0, main = false)
                }
                if (detail) {
                    sb.label(at(zc0 + plan.lo / 2000, bw / 2 + 0.2, 0.0), "lo ${plan.lo.toInt()} @ ${plan.sc.toInt()}", strong = true)
                    sb.label(at(zc0 + hc / 2, bw / 2 + 0.2, 0.0), "ties @ ${d.tiePitch.toInt()}")
                    if (below != null) sb.label(at(zStart + lap / 2, -bw / 2 - 0.2, 0.0), "lap ${plan.lap.toInt()} (middle half)")
                    if (hbHi > 0) sb.label(at(zHi, -bw / 2 - 0.25, 0.0), "joint hoops @ ${plan.sc.toInt()}")
                }
                continue
            }
            if (d.nBot <= 0) continue
            // ---------------------------------------------------- beam
            val jA = beamEnd(model, m, m.i, ex); val jB = beamEnd(model, m, m.j, ex * -1.0)
            val ln = max(0.3, len - jA.face - jB.face)
            val dEff = hh - c - d.dBot / 2000 - 0.008
            val plan = com.structura.core.rcc.Sp34.beamPlan(ln * 1000, dEff * 1000, jA.end, jB.end, d.nBot, d.dBot, max(2, d.nTop), d.dTop.takeIf { it > 0 } ?: 12.0,
                d.sv.takeIf { it > 0 } ?: 150.0, fck, colWidthA = jA.width * 1000, colWidthB = jB.width * 1000)
            val yb = bw / 2 - c - 0.008 - d.dBot / 2000
            val zb = hh / 2 - c - 0.008 - d.dBot / 2000; val zt = hh / 2 - c - 0.008 - d.dTop / 2000
            val free = jA.end == com.structura.core.rcc.Sp34.End.FREE || jB.end == com.structura.core.rcc.Sp34.End.FREE
            /** Polyline of a bar at lateral offset [u], level [w] (local z), running from s0 to s1 along the member;
             *  an end that reaches the support is carried through (interior) or anchored with a 90° bend (exterior). */
            fun beamBar(u: Double, w: Double, phiMm: Double, s0: Double?, s1: Double?, bendDir: Double) {
                val phi = phiMm / 1000
                val pts = ArrayList<V>()
                fun p(s: Double, ww: Double) = a + ex * s + ey * u + ez * ww
                val anchor = com.structura.core.rcc.Sp34.exteriorAnchorage(phiMm, fck) / 1000
                fun endPts(j: Joint, atStart: Boolean): List<V> {
                    val sFace = if (atStart) j.face else len - j.face
                    val dir = if (atStart) -1.0 else 1.0
                    return when (j.end) {
                        com.structura.core.rcc.Sp34.End.INTERIOR -> listOf(p(sFace + dir * (2 * j.face - c), w))
                        com.structura.core.rcc.Sp34.End.FREE -> listOf(p(if (atStart) c else len - c, w))
                        else -> {
                            val sBend = sFace + dir * max(0.05, 2 * j.face - c - 0.012 - j.colBar)
                            val horiz = abs(sBend - sFace)
                            val leg = max(12 * phi, anchor - horiz)
                            val l = listOf(p(sBend, w), p(sBend, w + bendDir * leg))
                            if (atStart) l.reversed() else l
                        }
                    }
                }
                if (s0 == null) pts += endPts(jA, true) else pts += p(s0, w)
                if (s1 == null) pts += endPts(jB, false) else pts += p(s1, w)
                sb.bar(pts, phiMm)
            }
            // bottom: continuing bars into both supports, the rest curtailed 0.1 l / 0.15 l from the faces
            val nB = d.nBot
            val cont = if (free) (0 until nB).toSet() else (0 until plan.nBotCont).map { if (plan.nBotCont == 1) 0 else Math.round(it * (nB - 1).toDouble() / (plan.nBotCont - 1)).toInt() }.toSet()
            for (k in 0 until nB) {
                val u = if (nB == 1) 0.0 else -yb + 2 * yb * k / (nB - 1)
                if (k in cont) beamBar(u, zb, d.dBot, null, null, -1.0)
                else beamBar(u, zb, d.dBot, jA.face + plan.botStopA / 1000, len - jB.face - plan.botStopB / 1000, -1.0)
            }
            // top: two hangers through; extra bars over each support to 0.15 l and 0.25 l from the face
            val nT = max(2, d.nTop)
            val extras = (1 until nT - 1).toList()
            for (k in 0 until nT) {
                val u = -yb + 2 * yb * k / (nT - 1)
                if (k !in extras || free) { beamBar(u, -zt, d.dTop, null, null, 1.0); continue }
                val second = extras.indexOf(k) % 2 == 1
                if (jA.end != com.structura.core.rcc.Sp34.End.FREE) beamBar(u, -zt, d.dTop, null, jA.face + (if (second) plan.topSecondA else plan.topFirstA) / 1000, 1.0)
                if (jB.end != com.structura.core.rcc.Sp34.End.FREE) beamBar(u, -zt, d.dTop, len - jB.face - (if (second) plan.topSecondB else plan.topFirstB) / 1000, null, 1.0)
            }
            for (s in thin(plan.links, maxLinks)) sb.bar(rectLink(a + ex * (jA.face + s / 1000), ey, ez, bw - 2 * c + 0.012, hh - 2 * c + 0.012), 8.0, main = false)
            if (detail) {
                sb.label(a + ex * (jA.face + ln * 0.5) + ez * (hh / 2 + 0.15), "bottom ${d.bottom} (${plan.nBotCont} through)", strong = true)
                sb.label(a + ex * (jA.face + ln * 0.2) - ez * (hh / 2 + 0.12), "top ${d.top}", strong = true)
                sb.label(a + ex * (jA.face + plan.hinge / 2000) + ez * (hh / 2 + 0.3), "2d ${plan.hinge.toInt()} @ ${plan.sh.toInt()}")
                sb.label(a + ex * (jA.face + ln * 0.5) + ez * (hh / 2 + 0.3), "links @ ${plan.sv.toInt()}")
                sb.label(a - ez * (hh / 2 + 0.2), "${jA.end.name.lowercase()} joint")
                sb.label(b - ez * (hh / 2 + 0.2), "${jB.end.name.lowercase()} joint")
            }
        }
        for (g in fg) {
            val f = g.f; val n = model.node(f.node)
            val z = g.bot + 0.06
            val ang = Math.toRadians(g.ang)
            val ex = V(Math.cos(ang), Math.sin(ang), 0.0); val ey = V(-Math.sin(ang), Math.cos(ang), 0.0)
            val cc = V(f.cx, f.cy, z)
            val nL = min(g.nL, if (detail) 40 else 14); val nB = min(g.nB, if (detail) 40 else 14)
            // SP 34: mesh legs turned up at the edges to the top cover (edge depth for sloped / stepped)
            val up = V(0.0, 0.0, max(0.1, (if (f.type == FootingType.SLOPED || f.type == FootingType.STEPPED) f.edge else f.depth) / 1000 - 0.12))
            for (k in 0 until nL) { val u = -g.b / 2 + 0.06 + (g.b - 0.12) * k / max(1, nL - 1); val p0 = cc + ey * u - ex * (g.l / 2 - 0.06); val p1 = cc + ey * u + ex * (g.l / 2 - 0.06); sb.bar(listOf(p0 + up, p0, p1, p1 + up), f.dia) }
            for (k in 0 until nB) { val u = -g.l / 2 + 0.06 + (g.l - 0.12) * k / max(1, nB - 1); val lift = V(0.0, 0.0, f.dia / 1000); val p0 = cc + ex * u - ey * (g.b / 2 - 0.06) + lift; val p1 = cc + ex * u + ey * (g.b / 2 - 0.06) + lift; sb.bar(listOf(p0 + up, p0, p1, p1 + up), f.dia, main = false) }
            if (f.type == FootingType.COMBINED) {
                val zt = g.top - 0.06
                for (k in 0 until min(10, nL)) { val u = -g.b / 2 + 0.06 + (g.b - 0.12) * k / max(1, min(10, nL) - 1); sb.bar(listOf(V(f.cx, f.cy, zt) + ey * u - ex * (g.l / 2 - 0.06), V(f.cx, f.cy, zt) + ey * u + ex * (g.l / 2 - 0.06)), f.dia) }
            }
        }
        // ---- slab reinforcement per SP 34 Section 9 / IS 456 Annex D: bottom bars both ways into the beams (to the beam
        // centre line), top bars over continuous edges to 0.3·lx, over discontinuous edges 50 % of the span steel to 0.1·lx.
        if (!detail && slabs != null) for (sd in slabs) {
            val bay = sd.bay; val t = sd.slab.t; val cv = 0.02
            val phi = sd.input.barDia; val pm = phi / 1000
            val zs = slabTop(model, bay.corners, bay.z)          // slab top flush with the beam top (SP 34 Fig. 9.x)
            val zb = zs - t + cv + pm / 2; val zt = zs - cv - pm / 2
            val shortAlongX = (bay.x1 - bay.x0) <= (bay.y1 - bay.y0) + 1e-9
            fun rows(sp: Double, from: Double, to: Double, cap: Int): List<Double> {
                val n = max(2, ((to - from) / max(sp / 1000, 0.05)).toInt() + 1)
                val all = (0 until n).map { from + (to - from) * it / (n - 1) }
                return thin(all, cap)
            }
            val cap = 12
            // short-span bars (lowest layer), long-span bars above them
            val sx = sd.result.spacingX; val syv = sd.result.spacingY
            val dia2 = if (sd.input.twoWay) phi else sd.input.distBarDia
            if (shortAlongX) {
                for (y in rows(sx, bay.y0 + 0.05, bay.y1 - 0.05, cap)) sb.bar(listOf(V(bay.x0, y, zb), V(bay.x1, y, zb)), phi)
                for (x in rows(syv, bay.x0 + 0.05, bay.x1 - 0.05, cap)) sb.bar(listOf(V(x, bay.y0, zb + pm), V(x, bay.y1, zb + pm)), dia2, main = false)
            } else {
                for (x in rows(sx, bay.x0 + 0.05, bay.x1 - 0.05, cap)) sb.bar(listOf(V(x, bay.y0, zb), V(x, bay.y1, zb)), phi)
                for (y in rows(syv, bay.y0 + 0.05, bay.y1 - 0.05, cap)) sb.bar(listOf(V(bay.x0, y, zb + pm), V(bay.x1, y, zb + pm)), dia2, main = false)
            }
            // top bars perpendicular to each edge
            val p = bay.corners.map { model.node(it).pos }
            val cx = (bay.x0 + bay.x1) / 2; val cy = (bay.y0 + bay.y1) / 2
            val top = sd.result.top
            for (k in 0 until 4) {
                val a0 = p[k]; val a1 = p[(k + 1) % 4]
                val edgeLen = (a1 - a0).length
                val longEdge = abs(edgeLen - bay.ly) < 0.01 && bay.ly > bay.lx + 0.01
                val cont = sd.continuous.getOrElse(k) { false }
                val spNeg = if (longEdge) top?.spacingXNeg ?: 0.0 else top?.spacingYNeg ?: 0.0
                val span = if (longEdge) sx else syv
                val sp = if (cont) (spNeg.takeIf { it > 0 } ?: span) else 2 * span      // discontinuous: 50 % of span steel
                val ext = (if (cont) 0.3 else 0.1) * bay.lx
                val along = V(a1.x - a0.x, a1.y - a0.y, 0.0) * (1.0 / max(edgeLen, 1e-9))
                var inward = V(-along.y, along.x, 0.0)
                val mid = V((a0.x + a1.x) / 2, (a0.y + a1.y) / 2, 0.0)
                if ((cx - mid.x) * inward.x + (cy - mid.y) * inward.y < 0) inward = inward * -1.0
                val leg = V(0.0, 0.0, -(t - 2 * cv - pm))
                for (s0 in rows(sp, 0.05, edgeLen - 0.05, if (cont) 8 else 5)) {
                    val e = V(a0.x, a0.y, zt) + along * s0
                    val outer = if (cont) e - inward * 0.12 else e                    // over the beam (the neighbour carries its 0.3·l)
                    val inner = e + inward * ext
                    sb.bar(listOf(outer + (if (cont) V(0.0, 0.0, 0.0) else leg * 0.6), outer, inner, inner + leg), phi, main = false)
                }
            }
        }
        // ---- steel connections (IS 800:2007 / SP 6(1)): double web cleats with bolts, slab base plates with HD bolts
        if (steelDet != null && (steelDet.cleats.isNotEmpty() || steelDet.bases.isNotEmpty())) {
            sb.stage("Steel connections")
            val ids = members.map { it.id }.toSet()
            for (c in steelDet.cleats.filter { it.member in ids }) {
                val m = model.members.first { it.id == c.member }
                val ax = FrameSolver.axes(model, m)
                val ex0 = V(ax.x.x, ax.x.y, ax.x.z); val ey = V(ax.y.x, ax.y.y, ax.y.z); val ez = V(ax.z.x, ax.z.y, ax.z.z)
                val into = if (c.node == m.i) ex0 else ex0 * -1.0
                val p0 = v(model.node(c.node).pos)
                val face = beamEnd(model, m, c.node, into).face
                val tw = m.section.tw.takeIf { it > 0 } ?: 0.008
                val ta = c.tAngle / 1000; val leg = c.leg / 1000; val len = c.length / 1000
                val s0 = face + 0.01
                for (sg in listOf(-1.0, 1.0)) {
                    val u0 = sg * (tw / 2); val u1 = sg * (tw / 2 + ta)
                    // web leg (along the beam) and outstanding leg (on the support face)
                    sb.solid(Solids.sweep(p0 + into * s0, p0 + into * (s0 + leg), ey, ez, listOf(u0 to -len / 2, u1 to -len / 2, u1 to len / 2, u0 to len / 2)), Mat.STEEL)
                    sb.solid(Solids.sweep(p0 + into * s0, p0 + into * (s0 + ta), ey, ez, listOf(u0 to -len / 2, sg * (tw / 2 + leg) to -len / 2, sg * (tw / 2 + leg) to len / 2, u0 to len / 2)), Mat.STEEL)
                    for (k in 0 until c.nWeb) {
                        val w = -len / 2 + c.edge / 1000 + k * c.pitch / 1000
                        val q = p0 + into * s0 + ey * (sg * (tw / 2 + c.gauge / 1000)) + ez * w
                        sb.member(q - into * 0.02, q + into * (ta + 0.02), c.bolts.dia)                 // bolt into the support
                    }
                }
                for (k in 0 until c.nWeb) {
                    val w = -len / 2 + c.edge / 1000 + k * c.pitch / 1000
                    val q = p0 + into * (s0 + c.gauge / 1000) + ez * w
                    sb.member(q - ey * (tw / 2 + ta + 0.02), q + ey * (tw / 2 + ta + 0.02), c.bolts.dia)  // bolt through the web, double shear
                }
                if (detail) sb.label(p0 + into * (s0 + leg) - ez * (len / 2 + 0.1), c.summary, strong = true)
            }
            for (bp in steelDet.bases.filter { it.member in ids }) {
                val m = model.members.first { it.id == bp.member }
                val ax = FrameSolver.axes(model, m)
                val ey = V(ax.y.x, ax.y.y, ax.y.z); val ez = V(ax.z.x, ax.z.y, ax.z.z)
                val p0 = v(model.node(bp.node).pos)
                val t = bp.t / 1000; val gr = bp.grout / 1000; val up = V(0.0, 0.0, 1.0)
                sb.solid(Solids.sweep(p0 - up * t, p0, ey, ez, Solids.rectRing(bp.b / 1000, bp.l / 1000)), Mat.STEEL)
                sb.solid(Solids.sweep(p0 - up * (t + gr), p0 - up * t, ey, ez, Solids.rectRing(bp.b / 1000, bp.l / 1000)), Mat.CONCRETE)
                val perSide = bp.nBolts / 2
                for (sw in listOf(-1.0, 1.0)) for (k in 0 until perSide) {
                    val u = if (perSide == 1) 0.0 else -bp.boltY / 2000 + bp.boltY / 1000 * k / (perSide - 1)
                    val q = p0 + ey * u + ez * (sw * bp.boltX / 2000)
                    sb.member(q + up * 0.06, q - up * (bp.embed / 1000 + t + gr), bp.bolts.dia)
                }
                if (detail) sb.label(p0 + ez * (bp.l / 2000 + 0.15), bp.summary, strong = true)
            }
        }
        // ---- loads
        sb.stage("Loads")
        val span = max(1.0, model.nodes.maxOfOrNull { it.z }?.let { it - model.nodes.minOf { n -> n.z } } ?: 1.0)
        val arrowLen = 0.12 * span.coerceIn(2.0, 20.0)
        val ids = members.map { it.id }.toSet()
        for (l in model.memberLoads.filter { it.member in ids && it.dir == LoadDir.GLOBAL_Z }.distinctBy { it.member }) {
            val m = model.members.first { it.id == l.member }
            val a = v(model.node(m.i).pos); val b = v(model.node(m.j).pos)
            val top = m.section.h / 2 + 0.05
            for (t in listOf(0.15, 0.38, 0.62, 0.85)) { val p = a + (b - a) * t + V(0.0, 0.0, top); sb.arrow(p + V(0.0, 0.0, arrowLen), p, Load.GRAVITY) }
        }
        for (nl in model.nodalLoads.filter { detail.not() || it.node in nodesUsed }) {
            val p = v(model.node(nl.node).pos); val f = V(nl.values[0], nl.values[1], nl.values[2])
            val len = kotlin.math.sqrt(f.x * f.x + f.y * f.y + f.z * f.z); if (len < 1e-9) continue
            sb.arrow(p - f * (arrowLen * 1.5 / len), p, Load.GRAVITY)
        }
        // ---- dimensions
        sb.stage("Dimensions")
        if (detail) for (m in members) {
            val a = v(model.node(m.i).pos); val b = v(model.node(m.j).pos)
            val ax = FrameSolver.axes(model, m); val ez = V(ax.z.x, ax.z.y, ax.z.z); val ey = V(ax.y.x, ax.y.y, ax.y.z)
            val off = ez * (m.section.h / 2 + 0.35)
            sb.dim(a + off, b + off, "${f2(ax.length)} m")
            sb.dim(a - ey * (m.section.b / 2) - ez * (m.section.h / 2 + 0.2), a + ey * (m.section.b / 2) - ez * (m.section.h / 2 + 0.2), "b ${f0(m.section.b * 1000)}")
        } else if (model.nodes.isNotEmpty()) {
            val xs = model.nodes.map { it.x }; val ys = model.nodes.map { it.y }; val zs = model.nodes.map { it.z }
            val y0 = ys.min() - 1.0; val x1 = xs.max() + 1.0
            if (xs.max() - xs.min() > 1e-6) sb.dim(V(xs.min(), y0, zs.min()), V(xs.max(), y0, zs.min()), "${f2(xs.max() - xs.min())} m")
            if (ys.max() - ys.min() > 1e-6) sb.dim(V(x1, ys.min(), zs.min()), V(x1, ys.max(), zs.min()), "${f2(ys.max() - ys.min())} m")
            if (zs.max() - zs.min() > 1e-6) sb.dim(V(xs.min() - 1.0, y0, zs.min()), V(xs.min() - 1.0, y0, zs.max()), "${f2(zs.max() - zs.min())} m")
        }
        return sb.build()
    }

    /** Beam end at a node: distance from the node to the support face (m), the joint type, support width, column bar φ (m). */
    private class Joint(val face: Double, val end: com.structura.core.rcc.Sp34.End, val width: Double, val colBar: Double)

    private fun isVertical(model: FrameModel, m: com.structura.core.fem.Member): Boolean {
        val d = model.node(m.j).pos - model.node(m.i).pos
        return abs(d.z) > 0.9 * d.length
    }

    /** [into] is the unit vector from the node into the beam. */
    private fun beamEnd(model: FrameModel, beam: com.structura.core.fem.Member, node: Int, into: V): Joint {
        val others = model.members.filter { it.id != beam.id && (it.i == node || it.j == node) }
        val cols = others.filter { isVertical(model, it) }
        val beams = others.filter { !isVertical(model, it) }
        fun ext(o: com.structura.core.fem.Member): Double {
            val ax = FrameSolver.axes(model, o)
            if (o.section.shape == "CIRCLE") return o.section.h / 2
            return abs(into.x * ax.y.x + into.y * ax.y.y + into.z * ax.y.z) * o.section.b / 2 + abs(into.x * ax.z.x + into.y * ax.z.y + into.z * ax.z.z) * o.section.h / 2
        }
        val collinear = beams.any { o ->
            val far = if (o.i == node) o.j else o.i
            val dv = model.node(far).pos - model.node(node).pos
            val l = dv.length
            l > 1e-9 && (dv.x * into.x + dv.y * into.y + dv.z * into.z) / l < -0.95
        }
        val supports = cols.ifEmpty { beams.filter { o ->
            val far = if (o.i == node) o.j else o.i
            val dv = model.node(far).pos - model.node(node).pos
            abs(dv.x * into.x + dv.y * into.y + dv.z * into.z) / max(dv.length, 1e-9) < 0.5
        } }
        val face = supports.maxOfOrNull { ext(it) } ?: 0.0
        val end = when {
            collinear -> com.structura.core.rcc.Sp34.End.INTERIOR
            supports.isNotEmpty() -> com.structura.core.rcc.Sp34.End.EXTERIOR
            model.supports.any { it.node == node } -> com.structura.core.rcc.Sp34.End.SIMPLE
            else -> com.structura.core.rcc.Sp34.End.FREE
        }
        return Joint(face, end, 2 * face, 0.016)
    }

    /** SP 34 joint type at each end of a beam and the larger support width (mm), for the 2D detail / BBS. */
    fun beamJoints(model: FrameModel, beam: com.structura.core.fem.Member): Triple<com.structura.core.rcc.Sp34.End, com.structura.core.rcc.Sp34.End, Double> {
        val ax = FrameSolver.axes(model, beam); val ex = V(ax.x.x, ax.x.y, ax.x.z)
        val a = beamEnd(model, beam, beam.i, ex); val b = beamEnd(model, beam, beam.j, ex * -1.0)
        return Triple(a.end, b.end, max(a.width, b.width) * 1000)
    }

    /** Deepest beam framing into a node (m), 0 if none. */
    private fun beamDepthAt(model: FrameModel, node: Int) =
        model.members.filter { (it.i == node || it.j == node) && !isVertical(model, it) }.maxOfOrNull { it.section.h } ?: 0.0

    /** The column continuing above ([up]) or below a column at [node]. */
    private fun colOther(model: FrameModel, m: com.structura.core.fem.Member, node: Int, up: Boolean) =
        model.members.firstOrNull { o ->
            o.id != m.id && (o.i == node || o.j == node) && isVertical(model, o) &&
                model.node(if (o.i == node) o.j else o.i).z.let { if (up) it > model.node(node).z else it < model.node(node).z }
        }

    /** Plan extents (along x, along y) of the column at a node, m. */
    private fun colXY(model: FrameModel, n: Int): Pair<Double, Double> {
        val c = model.members.firstOrNull { (it.i == n || it.j == n) && isVertical(model, it) } ?: return 0.3 to 0.3
        if (c.section.shape == "CIRCLE") return c.section.h to c.section.h
        val ax = FrameSolver.axes(model, c)
        return (abs(ax.y.x) * c.section.b + abs(ax.z.x) * c.section.h) to (abs(ax.y.y) * c.section.b + abs(ax.z.y) * c.section.h)
    }

    /** True when the column depth D (footing L) lies along global y. */
    private fun colAlongY(model: FrameModel, n: Int): Boolean {
        val c = model.members.firstOrNull { (it.i == n || it.j == n) && isVertical(model, it) } ?: return false
        if (c.section.shape == "CIRCLE") return false
        val ax = FrameSolver.axes(model, c)
        return abs(ax.z.y) > abs(ax.z.x)
    }

    private fun colSize(model: FrameModel, n: Int): Pair<Double, Double> {
        val c = model.members.firstOrNull { (it.i == n || it.j == n) } ?: return 0.3 to 0.3
        return c.section.h to c.section.b
    }

    private fun rectLink(o: V, ey: V, ez: V, b: Double, h: Double): List<V> {
        val c = listOf(-b / 2 to -h / 2, b / 2 to -h / 2, b / 2 to h / 2, -b / 2 to h / 2, -b / 2 to -h / 2)
        return c.map { (u, w) -> o + ey * u + ez * w }
    }
}
