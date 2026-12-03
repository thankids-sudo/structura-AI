package com.structura.app.ui.studio

import com.structura.core.fem.FrameModel
import com.structura.core.fem.LoadDir
import com.structura.core.fem.Material
import com.structura.core.fem.Member
import com.structura.core.fem.MemberLoad
import com.structura.core.fem.NodalLoad
import com.structura.core.fem.Node
import com.structura.core.fem.PointLoad
import com.structura.core.fem.Section
import com.structura.core.fem.Support
import org.json.JSONArray
import org.json.JSONObject
import com.structura.core.fem.Vec3

/**
 * Structura AI project file (*.structura.json). Plain JSON so colleagues can read or edit it;
 * materials and sections are stored once and referenced by index.
 */
object ProjectJson {
    const val FORMAT = "structura-ai-project"
    const val VERSION = 1

    fun write(m: FrameModel): String {
        val mats = m.members.map { it.material }.distinct()
        val secs = m.members.map { it.section }.distinct()
        val o = JSONObject()
        o.put("format", FORMAT); o.put("version", VERSION)
        o.put("title", m.title); o.put("selfWeight", m.selfWeight); o.put("beamTheory", m.beamTheory.name)
        o.put("units", "kN, m; global Z up")
        o.put("materials", JSONArray(mats.map { JSONObject().put("name", it.name).put("E", it.e).put("G", it.g).put("gamma", it.gamma) }))
        o.put("sections", JSONArray(secs.map {
            JSONObject().put("name", it.name).put("A", it.a).put("Iy", it.iy).put("Iz", it.iz).put("J", it.j).put("b", it.b).put("h", it.h)
                .put("Asy", it.asy).put("Asz", it.asz).put("shape", it.shape).put("t", it.t).put("tw", it.tw).put("Iw", it.iw)
        }))
        o.put("nodes", JSONArray(m.nodes.map { JSONObject().put("id", it.id).put("x", it.x).put("y", it.y).put("z", it.z) }))
        o.put("members", JSONArray(m.members.map {
            JSONObject().put("id", it.id).put("i", it.i).put("j", it.j)
                .put("material", mats.indexOf(it.material)).put("section", secs.indexOf(it.section))
                .put("beta", it.betaDeg).put("hingeI", it.hingeI).put("hingeJ", it.hingeJ)
                .apply { it.springI?.let { k -> put("springI", k) }; it.springJ?.let { k -> put("springJ", k) } }
                .put("offsetI", it.offsetI).put("offsetJ", it.offsetJ).put("truss", it.truss).put("tensionOnly", it.tensionOnly)
                .put("warpI", it.warpI).put("warpJ", it.warpJ).put("warpContI", it.warpContI).put("warpContJ", it.warpContJ)
        }))
        o.put("supports", JSONArray(m.supports.map { s -> JSONObject().put("node", s.node).put("restraints", JSONArray(s.restraints)).apply { s.springs?.let { put("springs", JSONArray(it)) }; s.inclination?.let { put("inclination", JSONArray(it)) } } }))
        o.put("planeXZ", m.planeXZ)
        o.put("nodalLoads", JSONArray(m.nodalLoads.map { JSONObject().put("node", it.node).put("case", it.case).put("values", JSONArray(it.values)) }))
        o.put("memberLoads", JSONArray(m.memberLoads.map { l ->
            JSONObject().put("member", l.member).put("case", l.case).put("dir", l.dir.name).put("w", l.w)
                .apply { l.a?.let { put("a", it) }; l.b?.let { put("b", it) }; l.w2?.let { put("w2", it) } }
        }))
        o.put("panels", JSONArray(m.panels.map {
            JSONObject().put("id", it.id).put("nodes", JSONArray(it.nodes)).put("t", it.t).put("E", it.e).put("G", it.g)
                .put("nu", it.nu).put("gamma", it.gamma).put("pressure", it.pressure).put("case", it.case).put("name", it.name)
        }))
        o.put("slabs", JSONArray(m.slabs.map { sl -> JSONObject().put("id", sl.id).put("n", JSONArray(sl.nodes)).put("t", sl.t).put("ll", sl.live).put("ff", sl.finishes).put("fck", sl.fck).put("act", sl.action) }))
        o.put("cad", JSONArray(m.cad.map { e ->
            JSONObject().put("k", e.kind.name).put("l", e.layer).put("c", e.closed).put("r", e.r).put("a0", e.a0).put("a1", e.a1).put("t", e.text).put("h", e.h)
                .put("p", JSONArray(e.pts.map { JSONArray(listOf(it.x, it.y, it.z)) }))
        }))
        o.put("roles", JSONObject().apply { m.roles.forEach { (k, v) -> put(k.toString(), v.name) } })
        o.put("sunshades", JSONObject().apply { m.sunshades.forEach { (k, v) -> put(k.toString(), v) } })
        m.grids?.let { g -> o.put("grids", JSONObject().put("x", JSONArray(g.xs)).put("y", JSONArray(g.ys)).put("z", JSONArray(g.levels))) }
        o.put("stairs", org.json.JSONArray().apply { m.stairs.forEach { t -> put(JSONObject().put("id", t.id).put("x", t.x).put("y", t.y).put("z0", t.z0).put("h", t.height)
            .put("type", t.type.name).put("w", t.width).put("r", t.riser).put("t", t.tread).put("ax", t.alongX).put("ll", t.live).put("ff", t.finish).put("fck", t.fck)) } })
        o.put("walls", org.json.JSONArray().apply { m.walls.forEach { w -> put(JSONObject().put("id", w.id).put("x0", w.x0).put("y0", w.y0).put("x1", w.x1).put("y1", w.y1)
            .put("z", w.z).put("type", w.type.name).put("h", w.height).put("g", w.gamma).put("phi", w.phi).put("q", w.surcharge).put("sbc", w.sbc).put("mu", w.mu)
            .put("fck", w.fck).put("s", w.spacing)) } })
        m.arch?.let { a -> o.put("arch", JSONObject().put("x0", a.x0).put("x1", a.x1).put("y0", a.y0).put("y1", a.y1).put("z", a.z).put("rise", a.rise)
            .put("alongX", a.spanAlongX).put("tied", a.tied).put("gw", a.gutterW).put("gd", a.gutterD).put("pd", a.profileDepth).put("t", a.sheetT)) }
        o.put("footings", JSONObject().apply { m.footings.forEach { (k, f) ->
            put(k.toString(), JSONObject().put("type", f.type.name).put("sbc", f.sbc).put("depthBelow", f.depthBelow).apply { f.partner?.let { put("partner", it) } }) } })
        o.put("pointLoads", JSONArray(m.pointLoads.map {
            JSONObject().put("member", it.member).put("case", it.case).put("dir", it.dir.name).put("p", it.p).put("a", it.a)
        }))
        return o.toString(2)
    }

    fun read(text: String): FrameModel {
        val o = JSONObject(text)
        require(o.optString("format") == FORMAT) { "Not a Structura AI project file" }
        fun <T> arr(name: String, f: (JSONObject) -> T): List<T> {
            val a = o.optJSONArray(name) ?: return emptyList()
            return (0 until a.length()).map { f(a.getJSONObject(it)) }
        }
        fun dbl(a: JSONArray) = (0 until a.length()).map { a.getDouble(it) }
        val mats = arr("materials") { Material(it.getString("name"), it.getDouble("E"), it.getDouble("G"), it.getDouble("gamma")) }
        val secs = arr("sections") {
            Section(it.getString("name"), it.getDouble("A"), it.getDouble("Iy"), it.getDouble("Iz"), it.getDouble("J"),
                it.optDouble("b", 0.0), it.optDouble("h", 0.0), it.optDouble("Asy", 0.0), it.optDouble("Asz", 0.0),
                it.optString("shape", "GENERAL"), it.optDouble("t", 0.0), it.optDouble("tw", 0.0), it.optDouble("Iw", 0.0))
        }
        return FrameModel(
            nodes = arr("nodes") { Node(it.getInt("id"), it.getDouble("x"), it.getDouble("y"), it.getDouble("z")) },
            members = arr("members") {
                Member(it.getInt("id"), it.getInt("i"), it.getInt("j"), mats[it.getInt("material")], secs[it.getInt("section")],
                    it.optDouble("beta", 0.0), it.optBoolean("hingeI"), it.optBoolean("hingeJ"),
                    if (it.has("springI")) it.getDouble("springI") else null, if (it.has("springJ")) it.getDouble("springJ") else null,
                    it.optDouble("offsetI", 0.0), it.optDouble("offsetJ", 0.0), it.optBoolean("truss"), it.optBoolean("tensionOnly"),
                    it.optBoolean("warpI"), it.optBoolean("warpJ"), it.optBoolean("warpContI"), it.optBoolean("warpContJ"))
            },
            supports = arr("supports") { s ->
                val r = s.getJSONArray("restraints")
                Support(s.getInt("node"), (0 until 6).map { r.getBoolean(it) }, s.optJSONArray("springs")?.let { k -> (0 until 6).map { k.getDouble(it) } },
                    s.optJSONArray("inclination")?.let { k -> (0 until 3).map { k.getDouble(it) } })
            },
            planeXZ = o.optBoolean("planeXZ", false),
            slabs = o.optJSONArray("slabs")?.let { arr -> (0 until arr.length()).mapNotNull { k -> runCatching {
                val e = arr.getJSONObject(k); val n = e.getJSONArray("n")
                com.structura.core.fem.SlabSpec(e.getInt("id"), (0 until n.length()).map { n.getInt(it) }, e.optDouble("t", 0.125), e.optDouble("ll", 2.0), e.optDouble("ff", 1.0), e.optDouble("fck", 25.0), e.optInt("act", 0))
            }.getOrNull() } } ?: emptyList(),
            cad = o.optJSONArray("cad")?.let { arr -> (0 until arr.length()).mapNotNull { k -> runCatching {
                val e = arr.getJSONObject(k); val ps = e.getJSONArray("p")
                com.structura.core.fem.CadEnt(com.structura.core.fem.CadKind.valueOf(e.getString("k")),
                    (0 until ps.length()).map { q -> ps.getJSONArray(q).let { v -> Vec3(v.getDouble(0), v.getDouble(1), v.getDouble(2)) } },
                    e.optString("l", "0"), e.optBoolean("c"), e.optDouble("r", 0.0), e.optDouble("a0", 0.0), e.optDouble("a1", 0.0), e.optString("t", ""), e.optDouble("h", 0.15))
            }.getOrNull() } } ?: emptyList(),
            grids = o.optJSONObject("grids")?.let { g -> runCatching { fun d(k: String) = g.getJSONArray(k).let { a -> (0 until a.length()).map { a.getDouble(it) } }
                com.structura.core.fem.GridSystem(d("x"), d("y"), d("z")) }.getOrNull() },
            stairs = o.optJSONArray("stairs")?.let { a -> (0 until a.length()).mapNotNull { k -> runCatching { val t = a.getJSONObject(k)
                com.structura.core.fem.StairSpec(t.getInt("id"), t.getDouble("x"), t.getDouble("y"), t.getDouble("z0"), t.optDouble("h", 3.0),
                    com.structura.core.fem.StairType.valueOf(t.optString("type", "DOG_LEGGED")), t.optDouble("w", 1.2), t.optDouble("r", 150.0), t.optDouble("t", 300.0),
                    t.optBoolean("ax", true), t.optDouble("ll", 3.0), t.optDouble("ff", 1.0), t.optDouble("fck", 25.0)) }.getOrNull() } } ?: emptyList(),
            walls = o.optJSONArray("walls")?.let { a -> (0 until a.length()).mapNotNull { k -> runCatching { val w = a.getJSONObject(k)
                com.structura.core.fem.RetainingWallSpec(w.getInt("id"), w.getDouble("x0"), w.getDouble("y0"), w.getDouble("x1"), w.getDouble("y1"), w.getDouble("z"),
                    com.structura.core.fem.WallType.valueOf(w.optString("type", "CANTILEVER")), w.optDouble("h", 4.0), w.optDouble("g", 18.0), w.optDouble("phi", 30.0),
                    w.optDouble("q", 10.0), w.optDouble("sbc", 150.0), w.optDouble("mu", 0.5), w.optDouble("fck", 25.0), w.optDouble("s", 3.0)) }.getOrNull() } } ?: emptyList(),
            sunshades = o.optJSONObject("sunshades")?.let { r -> r.keys().asSequence().mapNotNull { k -> runCatching { k.toInt() to r.getDouble(k) }.getOrNull() }.toMap() } ?: emptyMap(),
            arch = o.optJSONObject("arch")?.let { a -> runCatching { com.structura.core.fem.ArchSpec(a.getDouble("x0"), a.getDouble("x1"), a.getDouble("y0"), a.getDouble("y1"),
                a.getDouble("z"), a.getDouble("rise"), a.getBoolean("alongX"), a.optBoolean("tied"), a.optDouble("gw", 0.3), a.optDouble("gd", 0.25), a.optDouble("pd", 60.0), a.optDouble("t", 1.0)) }.getOrNull() },
            roles = o.optJSONObject("roles")?.let { r -> r.keys().asSequence().mapNotNull { k -> runCatching { k.toInt() to com.structura.core.fem.MemberRole.valueOf(r.getString(k)) }.getOrNull() }.toMap() } ?: emptyMap(),
            footings = o.optJSONObject("footings")?.let { r -> r.keys().asSequence().mapNotNull { k -> runCatching {
                val f = r.getJSONObject(k)
                k.toInt() to com.structura.core.fem.FootingSpec(com.structura.core.fem.FootingType.valueOf(f.getString("type")), f.optDouble("sbc", 200.0),
                    if (f.has("partner")) f.getInt("partner") else null, f.optDouble("depthBelow", 1.5))
            }.getOrNull() }.toMap() } ?: emptyMap(),
            nodalLoads = arr("nodalLoads") { NodalLoad(it.getInt("node"), dbl(it.getJSONArray("values")), it.optString("case", "DL")) },
            memberLoads = arr("memberLoads") {
                MemberLoad(it.getInt("member"), LoadDir.valueOf(it.getString("dir")), it.getDouble("w"), it.optString("case", "DL"),
                    if (it.has("a")) it.getDouble("a") else null, if (it.has("b")) it.getDouble("b") else null,
                    if (it.has("w2")) it.getDouble("w2") else null)
            },
            panels = arr("panels") { p ->
                val ns = p.getJSONArray("nodes")
                com.structura.core.fem.Panel(p.getInt("id"), (0 until ns.length()).map { ns.getInt(it) }, p.getDouble("t"), p.getDouble("E"),
                    p.getDouble("G"), p.getDouble("nu"), p.getDouble("gamma"), p.optDouble("pressure", 0.0), p.optString("case", "LL"),
                    p.optString("name", "Panel"))
            },
            selfWeight = o.optBoolean("selfWeight", true),
            beamTheory = runCatching { com.structura.core.fem.BeamTheory.valueOf(o.optString("beamTheory", "EULER")) }.getOrDefault(com.structura.core.fem.BeamTheory.EULER),
            title = o.optString("title", "Project"),
            pointLoads = arr("pointLoads") {
                PointLoad(it.getInt("member"), LoadDir.valueOf(it.getString("dir")), it.getDouble("p"), it.getDouble("a"), it.optString("case", "DL"))
            },
        )
    }
}
