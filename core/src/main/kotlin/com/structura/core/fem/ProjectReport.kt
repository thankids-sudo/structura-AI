package com.structura.core.fem

import com.structura.core.rcc.FoundationDesign
import com.structura.core.rcc.Status
import com.structura.core.report.ReportDoc
import com.structura.core.steel.SteelModelCheck

/**
 * One report for the whole project: model, loads and analysis ([FemReportDoc]) followed by the design of every
 * member (beam schedule with sagging / hogging steel and stirrups, column schedule, roles), the footing schedule,
 * the clause-wise checks of each element, and the validation list.
 */
object ProjectReport {
    private fun f0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
    private fun f1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
    private fun f2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

    fun build(
        model: FrameModel, results: List<Pair<LoadCombination, FrameResults>>, rcc: List<RccModelDesign.MemberDesign>,
        steel: List<SteelModelCheck.MemberCheck>, footings: List<FoundationDesign.Result>, validation: Validation.Report,
        project: String = model.title, engineer: String = "", slabs: List<SlabSystem.SlabDesign> = emptyList(),
        steelDet: com.structura.core.steel.SteelDetailing.ModelDetail? = null,
        arch: com.structura.core.roof.ArchRoof.Result? = null,
        gutter: com.structura.core.rcc.Gutter.Result? = null,
        drawings: Boolean = true,
    ): ReportDoc {
        val base = FemReportDoc.build(model, results, steel, ResultCheck.review(model, results))
        val rb = ReportDoc.Builder("", "")
        val beams = rcc.filter { it.nBot > 0 || it.kind != "Column" && it.kind != "Raking" && it.nb == 0 && !it.circular }
        val cols = rcc.filter { it.kind == "Column" || it.kind == "Raking" }
        rb.h("Design summary")
        rb.kv(
            "Project" to project, "Engineer" to engineer.ifEmpty { "—" },
            "Members designed" to "${rcc.size} RCC (${beams.size} beams, ${cols.size} columns) + ${steel.size} steel",
            "Footings" to "${footings.size} (${footings.groupBy { it.type.label }.entries.joinToString { "${it.value.size} ${it.key.lowercase()}" }})",
            "Result" to "${validation.errors} error(s), ${validation.warnings} warning(s)" + if (validation.errors == 0) " — design satisfies the checks" else " — see the validation list",
            "Codes" to "IS 456:2000, IS 800:2007, IS 875 (Parts 1–3, 5), IS 1893 (Part 1), IS 13920:2016",
        )
        if (beams.isNotEmpty()) {
            rb.h("Beam schedule (IS 456 Cl. 38, 40, 23.2, 26)")
            rb.table(listOf("Member", "Type", "b × D (mm)", "M+ / M− (kN·m)", "Vu (kN)", "Bottom", "Top", "Stirrups", "η", ""),
                beams.sortedBy { it.member }.map { d ->
                    listOf("M${d.member}", d.kind, "${f0(d.b)} × ${f0(d.d)}", "${f1(d.mu)} / ${f1(d.muHog)}", f1(d.vu), d.bottom, d.top, d.stirrups, f2(d.utilisation), if (d.ok) "✔" else "✘")
                }, listOf(0.7f, 1.1f, 1f, 1.1f, 0.7f, 1f, 1f, 1f, 0.5f, 0.3f))
        }
        if (cols.isNotEmpty()) {
            rb.h("Column schedule (IS 456 Cl. 25, 26.5.3, 39)")
            rb.table(listOf("Member", "Section (mm)", "Pu (kN)", "Mux / Muy (kN·m)", "Bars", "Interaction", ""),
                cols.sortedBy { it.member }.map { d ->
                    listOf("M${d.member}", if (d.circular) "Ø ${f0(d.d)}" else "${f0(d.b)} × ${f0(d.d)}", f0(d.pu), "${f1(d.mux)} / ${f1(d.muy)}", d.bottom, f2(d.utilisation), if (d.ok) "✔" else "✘")
                }, listOf(0.7f, 1f, 0.8f, 1.1f, 1.8f, 0.8f, 0.3f))
        }
        if (steel.isNotEmpty()) {
            rb.h("Steel members (IS 800:2007)")
            rb.table(listOf("Member", "Section", "Grade", "Governing combination", "η", ""),
                steel.sortedBy { it.member }.map { listOf("M${it.member}", it.section, it.grade, it.combination, f2(it.utilisation), if (it.ok) "✔" else "✘") })
        }
        if (slabs.isNotEmpty()) {
            rb.h("Slab schedule (IS 456 Annex D, Cl. 24.5 load to beams)")
            rb.table(listOf("Slab", "lx × ly (m)", "D (mm)", "Type / edges", "wu (kN/m²)", "Short span", "Long span", ""),
                slabs.sortedBy { it.slab.id }.map { d ->
                    listOf("S${d.slab.id}", "${f2(d.bay.lx)} × ${f2(d.bay.ly)}", f0(d.slab.t * 1000), if (d.input.twoWay) d.input.edgeCase.label else "one-way",
                        f2(d.result.wu), "φ${f0(d.input.barDia)} @ ${f0(d.result.spacingX)}", "φ${f0(d.input.barDia)} @ ${f0(d.result.spacingY)}", if (d.ok) "✔" else "✘")
                }, listOf(0.5f, 1f, 0.6f, 2f, 0.7f, 1f, 1f, 0.3f))
        }
        if (footings.isNotEmpty()) {
            rb.h("Footing schedule (IS 456 Cl. 34)")
            rb.table(listOf("Node", "Type", "L × B (m)", "D (mm)", "Pu (kN)", "Bottom ∥ L", "Bottom ∥ B", "Top", "Concrete (m³)", ""),
                footings.sortedBy { it.node }.map { f ->
                    listOf("N${f.node}" + (f.partner?.let { "+N$it" } ?: ""), f.type.label, "${f2(f.l)} × ${f2(f.b)}", if (f.edge < f.depth) "${f0(f.depth)}/${f0(f.edge)}" else f0(f.depth),
                        f0(f.pu), f.barsL, f.barsB, f.barsTop.ifEmpty { "—" }, f2(f.concrete), if (f.ok) "✔" else "✘")
                }, listOf(0.8f, 1.1f, 1f, 0.8f, 0.7f, 1.2f, 1.2f, 0.8f, 0.8f, 0.3f))
            rb.p("Total footing concrete ${f2(footings.sumOf { it.concrete })} m³. Service loads are taken as factored reactions / 1.5; " +
                "confirm the safe bearing capacity from the soil report and add the weight of backfill over the footing where it is significant.")
        }
        if (model.sunshades.isNotEmpty()) {
            rb.h("Lintels with sunshades (IS 456 Cl. 23.2, 41; SP 34)")
            rb.table(listOf("Member", "Lintel b × D", "Projection", "Thickness", "Top steel", "Distribution", ""),
                model.sunshades.toSortedMap().mapNotNull { (id, pj) ->
                    val mem = model.members.firstOrNull { it.id == id } ?: return@mapNotNull null
                    val r = com.structura.core.rcc.Sunshade.design(pj * 1000, mem.section.b * 1000, RccModelDesign.fck(mem.material) ?: 25.0)
                    listOf("M$id", "${f0(mem.section.b * 1000)} × ${f0(mem.section.h * 1000)}", f0(pj * 1000), "${f0(r.tRoot)}/${f0(r.tTip)}",
                        "φ${f0(r.dia)} @ ${f0(r.spacing)}", "φ${f0(r.distDia)} @ ${f0(r.distSpacing)}", if (r.ok) "✔" else "✘")
                }, listOf(0.7f, 1f, 0.8f, 0.8f, 1f, 1f, 0.3f))
        }
        if (model.walls.isNotEmpty()) {
            rb.h("Retaining walls (IS 456 Cl. 20, 38, 40)")
            for (w in model.walls) {
                val d = runCatching { RetainingWalls.design(w) }.getOrNull() ?: continue
                rb.p(d.summary)
                rb.checks(d.checks)
                if (drawings) runCatching { com.structura.core.drawing.RetainingWallDetailer.detail(d) }.getOrNull()?.let { dw ->
                    com.structura.core.report.DrawingFigure.all(dw).forEach { rb.fig(it) } }
            }
        }
        if (model.stairs.isNotEmpty()) {
            rb.h("Staircases (IS 456 Cl. 33, SP 34)")
            for (st in model.stairs) {
                val r = runCatching { com.structura.core.rcc.Staircase.design(st) }.getOrNull() ?: continue
                rb.p(r.summary); rb.steps(r.steps); rb.checks(r.checks)
                rb.steps(StairLoads.supports(model, st).map { s -> "Support (${s.label}): ${s.member?.let { "M$it" } ?: "no beam found — provide a beam / wall and add the load"} · DL ${f2(s.dl)}, LL ${f2(s.ll)} kN/m" })
                if (drawings) com.structura.core.report.DrawingFigure.all(com.structura.core.drawing.StairDetailer.detail(r)).forEach { rb.fig(it) }
            }
        }
        if (model.arch != null) {
            val a = model.arch
            rb.h("Arch roof, gutters and gables")
            val l = ArchRoofLoads.perEave(a)
            rb.kv("Roof" to "self-supporting arch, span ${f2(a.span)} m, rise ${f2(a.rise)} m, length ${f2(a.length)} m${if (a.tied) ", tied" else ""}; sheet ${f0(a.profileDepth)} × ${f2(a.sheetT)} mm",
                "Per eave (kN/m)" to "DL ${f2(l.vDL + l.gDL)}, LL ${f2(l.vLL + l.gLL)}, thrust DL/LL ${f2(l.hDL)}/${f2(l.hLL)}, wind uplift ${f2(l.wUp)}")
            arch?.let { rb.p("Sheet: η ${f2(it.maxUtil)}, λcr ${if (it.lambdaCr > 1e6) "—" else f2(it.lambdaCr)}, thrust ${f2(it.thrust)} kN/m, service deflection ${f0(it.deflection)} mm (full report from Design ▸ Arch sheet).") }
            gutter?.let { rb.p(it.summary); rb.steps(it.steps); rb.checks(it.checks) }
            rb.checks(Godown.gableWall(model))
        }
        if (steelDet != null && (steelDet.cleats.isNotEmpty() || steelDet.bases.isNotEmpty())) {
            rb.h("Steel connections (IS 800:2007, SP 6(1))")
            rb.table(listOf("Member", "Node", "Connection", ""), steelDet.cleats.map { listOf("M${it.member}", "N${it.node}", it.summary, if (it.checks.none { c -> c.status == Status.FAIL }) "✔" else "✘") } +
                steelDet.bases.map { listOf("M${it.member}", "N${it.node}", it.summary, if (it.checks.none { c -> c.status == Status.FAIL }) "✔" else "✘") }, listOf(0.6f, 0.6f, 4f, 0.3f))
            rb.steps(com.structura.core.steel.SteelDetailing.notes)
        }
        if (rcc.isNotEmpty()) {
            rb.h("Detailing rules applied (SP 34, IS 456, IS 13920)")
            rb.steps(listOf(
                "Beam bars stop at column faces; continuous through interior joints; at exterior joints 90° bend at the far face inside the column bars, anchorage Ld + 10φ − 8φ (IS 13920 Fig. 2).",
                "Curtailment SP 34 Fig. 8.15: ≥ ½ bottom bars into supports, rest at 0.1 l / 0.15 l; two top bars through, extra top bars to 0.15 l and 0.25 l (IS 456 Cl. 26.2.3.3–4).",
                "Beam links first at 50 mm, 2d hinge zones at min(d/4, 8φ, 100), d/2 elsewhere (IS 13920 Cl. 6.3.5); column hoops over lo = max(D, lc/6, 450) at min(Dmin/4, 6φ, 100), through the joint (Cl. 7.4, 9.1).",
                "Column laps only in the middle half, cranked 1:6; starters on the footing mat with 90° legs; footings founded at the set depth on a 100 mm PCC bed with a pedestal.",
                "Slabs: bottom bars into the beams, top bars 0.3 l over continuous and 0.1 l over discontinuous edges (SP 34 Sec. 9, Annex D-1.7); 135° hooks max(10φ, 75).",
            ))
        }
        if (drawings) {
            val fig = com.structura.core.report.DrawingFigure
            val groups = runCatching { MemberDrawings.groups(model, rcc, footings) }.getOrDefault(emptyList())
            if (groups.isNotEmpty()) {
                rb.h("Member detail drawings (SP 34 / IS 456 / IS 13920)")
                rb.table(listOf("Type", "Members / nodes", "Drawing"), groups.map { g ->
                    listOf(g.mark, g.members.joinToString(", ") { (if (g.mark.startsWith("F")) "N" else "M") + it }, g.drawing.title)
                }, listOf(0.5f, 3f, 2.5f))
                for (g in groups) {
                    rb.p("${g.mark} — ${g.drawing.title} · ${if (g.mark.startsWith("F")) "nodes" else "members"} ${g.members.joinToString(", ")}")
                    fig.all(g.drawing).forEach { rb.fig(it) }
                    rb.steps(fig.notes(g.drawing))
                }
            }
            val junctions = runCatching { MemberDrawings.junctions(model, rcc, footings) }.getOrDefault(emptyList())
            if (junctions.isNotEmpty()) {
                rb.h("Junction details (SP 34, IS 13920)")
                rb.p("Typical details drawn with the governing beam and column of this project; apply at every joint of the same type.")
                for (j in junctions) { fig.all(j).forEach { rb.fig(it) }; rb.steps(fig.notes(j)) }
            }
            if (model.sunshades.isNotEmpty()) {
                rb.h("Lintel and sunshade details")
                model.sunshades.entries.groupBy { (id, pj) -> pj to model.members.firstOrNull { it.id == id }?.section }.forEach { (key, items) ->
                    val sec = key.second ?: return@forEach
                    val mem = model.members.first { it.id == items.first().key }
                    val r = com.structura.core.rcc.Sunshade.design(key.first * 1000, sec.b * 1000, RccModelDesign.fck(mem.material) ?: 25.0)
                    val dwg = com.structura.core.drawing.SunshadeDetailer.detail(r, sec.b * 1000, sec.h * 1000)
                    rb.p("Members ${items.joinToString(", ") { "M" + it.key }}"); fig.all(dwg).forEach { rb.fig(it) }
                }
            }
            if (gutter != null && model.arch != null) {
                val eb = ArchRoofLoads.eaves(model, model.arch).firstOrNull()?.first
                val dwg = com.structura.core.drawing.GutterDetailer.detail(gutter, (eb?.section?.h ?: 0.6) * 1000)
                rb.h("Eave beam and gutter detail"); fig.all(dwg).forEach { rb.fig(it) }
            }
            if (steelDet != null) {
                val shown = HashSet<String>()
                val dwgs = ArrayList<com.structura.core.drawing.Drawing>()
                for (c in steelDet.cleats) { val sec = steelDet.sections[c.member] ?: continue; if (shown.add("c" + c.summary + sec.name)) dwgs += com.structura.core.drawing.SteelDetailer.cleat(c, sec) }
                for (b in steelDet.bases) { val sec = steelDet.sections[b.member] ?: continue; if (shown.add("b" + b.summary + sec.name)) dwgs += com.structura.core.drawing.SteelDetailer.basePlate(b, sec) }
                if (dwgs.isNotEmpty()) { rb.h("Steel connection details (IS 800, SP 6(1))"); dwgs.take(20).forEach { d -> fig.all(d).forEach { rb.fig(it) } } }
            }
        }
        rb.h("Element checks")
        for (d in rcc.sortedBy { it.member }) { rb.p("M${d.member} — ${d.summary}"); rb.checks(d.checks) }
        for (s in steel.sortedBy { it.member }) { rb.p("M${s.member} — steel ${s.section} ${s.grade}, η ${f2(s.utilisation)} (${s.combination})"); rb.checks(s.result.checks) }
        for (d in slabs.sortedBy { it.slab.id }) { rb.p("Slab ${d.summary}"); rb.checks(d.result.checks) }
        for (f in footings.sortedBy { it.node }) { rb.p("Footing N${f.node} — ${f.summary}"); rb.steps(f.steps); rb.checks(f.checks) }
        rb.h("Validation")
        rb.table(listOf("", "Topic", "Finding", "Clause"), validation.items.map { v ->
            listOf(when (v.level) { Validation.Level.ERROR -> "✘"; Validation.Level.WARN -> "⚠"; Validation.Level.INFO -> "ℹ"; Validation.Level.OK -> "✔" }, v.topic, v.message, v.clause)
        }, listOf(0.3f, 1.2f, 3.5f, 1.2f))
        rb.p("Prepared with Structura AI. The designer remains responsible for verifying inputs, load assumptions, soil data and detailing before construction.")
        val extra = rb.build()
        return ReportDoc("Structural design report — $project", "Analysis and design of all members and foundations · IS 456 / IS 800 / IS 1893 / IS 13920",
            base.blocks + extra.blocks)
    }

    @Suppress("unused") private val keep = Status.PASS
}
