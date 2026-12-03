package com.structura.app.ui.home

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlinx.coroutines.delay
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.text.style.TextAlign
import com.structura.app.ui.fem.TapInfo
import com.structura.app.ui.fem.Plane
import com.structura.app.ui.fem.WorkPlane
import com.structura.core.fem.ModelOps
import com.structura.core.fem.ModelEditor
import com.structura.core.fem.RccModelDesign
import com.structura.core.fem.Validation
import com.structura.core.viz.ModelScenes
import com.structura.core.fem.LoadCase
import com.structura.core.fem.LoadDir
import com.structura.core.fem.Vec3
import kotlin.math.max
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.Canvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.structura.app.DesignSession
import com.structura.app.Routes
import com.structura.app.Units
import com.structura.app.shareTextFile
import com.structura.app.ui.fem.Camera
import com.structura.app.ui.fem.FrameView3D
import com.structura.app.ui.fem.ResultView
import com.structura.core.fem.Benchmarks
import com.structura.core.fem.FemReport
import com.structura.core.fem.FrameModel
import com.structura.core.fem.FrameResults
import com.structura.core.fem.FrameSolver
import com.structura.core.fem.HtmlReport
import com.structura.core.fem.LoadCombination
import com.structura.core.fem.ResultCheck
import com.structura.core.steel.SteelModelCheck
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

// Workbench palette (logo colours)
// black-and-white "paper" palette (engineering-drawing look)
private val Paper = Color.White
private val InkB = Color(0xFF111111)
private val Grey = Color(0xFF6B6B6B)
private val Hair = Color(0xFFD4D4D4)
private val Ground = Paper
private val Panel = Paper
private val Bar = Color(0xFFFAFAFA)
private val Line = Hair
private val Ink = InkB
private val Muted = Grey
private val Cyan = InkB
private val Orange = InkB
private val Green = InkB
private val Dark = InkB

private enum class Phase(val no: String, val label: String, val title: String, val codes: String) {
    RCC("01", "RCC", "RCC design", "IS 456 · SP 16 · IS 2502"),
    STEEL("02", "Steel", "Steel design", "IS 800:2007 · IS 808"),
    FEM("03", "FEM", "FEM + AI", "3D frames · shells · modal · IS 1893"),
    PLAN("04", "Plan", "Drawing → Structure", "DXF · PDF · photo → model · BOQ"),
    STAAD("05", "STAAD", "STAAD tools", "CEE 330L workflow"),
    ROOF("06", "Roof", "Roof structures", "IS 800 · IS 801 · IS 875"),
    WALL("07", "Walls", "Walls", "IS 456 · IS 1905"),
}

private class Tool(val label: String, val note: String, val route: String, val panel: Int = 0)

private fun tools(p: Phase): List<Tool> = when (p) {
    Phase.RCC -> listOf(
        Tool("Beam design", "Cl. 38, 40, 23 · two layers · flanged", Routes.RCC_BEAM),
        Tool("Beam detail drawing", "UCS views · DXF", Routes.RCC_DRAWING),
        Tool("Slab", "Table 26 restrained · Table 27", Routes.RCC_SLAB),
        Tool("Column", "biaxial · slender · Cl. 39", Routes.RCC_COLUMN),
        Tool("Isolated footing", "with column moments · Cl. 34", Routes.RCC_FOOTING),
        Tool("Loads", "IS 875 Part 1 & 2 · Table 18", Routes.LOADS),
    )
    Phase.STEEL -> listOf(
        Tool("Steel member design", "beam · column · tension · beam-column · angle", Routes.STEEL),
        Tool("Bolts and welds", "Cl. 10", Routes.STEEL),
        Tool("Check all steel in the model", "η colouring in 3D Studio", Routes.STUDIO),
    )
    Phase.FEM -> listOf(
        Tool("3D Studio", "model · analyse · buckling · modal · report", Routes.STUDIO),
        Tool("Frame wizard", "beam · portal · space frame", Routes.FEM),
        Tool("IS 1893 / wind lateral loads", "EX + EY 100 % + 30 % · IS 875-3", Routes.STUDIO, 3),
        Tool("Indian Standards", "codes and load assumptions", Routes.STANDARDS),
    )
    Phase.PLAN -> listOf(
        Tool("Drawing → Structure", "DXF / PDF / photo plan → grid, columns, beams", Routes.PLAN),
        Tool("Take-down, sizes, BOQ", "Excel · EstimateX JSON", Routes.PLAN),
    )
    Phase.ROOF -> listOf(
        Tool("Roof truss", "Fink · Pratt · Howe · Fan — loads, analysis, angles, purlins", Routes.design("roof_truss")),
        Tool("Self-supported corrugated roof", "custom profile · arch · buckling", Routes.design("arch_roof")),
    )
    Phase.WALL -> listOf(
        Tool("Retaining wall", "cantilever RCC · stability · stem / heel / toe", Routes.design("retaining_wall")),
        Tool("Counterfort wall", "tall walls · continuous stem / heel · T-beam counterfort", Routes.design("counterfort_wall")),
        Tool("Load-bearing masonry wall", "IS 1905 slenderness, stress", Routes.design("wall_masonry")),
        Tool("RCC wall", "IS 456 Cl. 32", Routes.design("wall_rcc")),
        Tool("Compound wall", "wind, overturning, footing", Routes.design("wall_compound")),
    )
    Phase.STAAD -> listOf(
        Tool("Benchmarks and truss wizards", "B1–B4 · Fink · Pratt", Routes.STUDIO, 1),
        Tool("Translational repeat", "storeys · bays · verandas", Routes.STUDIO, 2),
        Tool("Lateral loads", "IS 1893 static · IS 875-3 wind", Routes.STUDIO, 3),
    )
}

/** Main-space modes: one canvas, the tools change with the mode. */
private enum class Mode(val label: String) { MODEL("Model"), EDIT("Edit"), LOADS("Loads"), ANALYSE("Analyse"), DESIGN("Design") }

/**
 * Workbench — the whole structure in one black-and-white main space. Model (inspect), Edit (draw, select, move,
 * copy, mirror, rotate, properties), Loads (cases, nodal loads, UDLs, self-weight), Analyse (live, animated
 * deflected shape and force diagrams per combination) and Design (every member designed to IS 456 / IS 800 /
 * IS 13920 with clause-wise checks, plus a validation list). Tapping a member or node opens its inspector.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkbenchHome(onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sample = remember { Benchmarks.building().copy(title = "Sample: 3-storey RCC frame") }
    val model: FrameModel = DesignSession.currentModel ?: sample
    LaunchedEffect(Unit) { if (DesignSession.currentModel == null) DesignSession.currentModel = sample }
    val camera = remember { Camera() }
    var mode by remember { mutableStateOf(Mode.MODEL) }
    var sheet by remember { mutableStateOf<Phase?>(null) }
    var menu by remember { mutableStateOf(false) }
    var godownDlg by remember { mutableStateOf(false) }
    val solidCam = remember { com.structura.app.ui.viz.SceneCamera() }
    var editMem by remember { mutableStateOf<Int?>(null) }
    /** Long-press context menu: what was hit and where. */
    var ctx by remember { mutableStateOf<Pair<TapInfo, androidx.compose.ui.geometry.Offset>?>(null) }
    var findDlg by remember { mutableStateOf(false) }
    var stripH by remember { mutableStateOf(0) }
    /** Drafting aids: ortho (axis-aligned from the start point), grid dialog, direct distance / coordinate entry. */
    var ortho by remember { mutableStateOf(true) }
    var gridDlg by remember { mutableStateOf(false) }
    var directDlg by remember { mutableStateOf(false) }
    /** Selection pick: 0 tap, 1 window / crossing box, 2 lasso; selRemove = drag removes from the selection. */
    var pick by remember { mutableStateOf(1) }
    var selRemove by remember { mutableStateOf(false) }
    var lateralDlg by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("") }
    var hint by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(6000); hint = false }
    val projectKey = com.structura.app.project.ProjectStore.current?.name ?: model.title
    val reveal = remember(projectKey) { Animatable(0f) }
    LaunchedEffect(projectKey) { reveal.animateTo(1f, tween(1300, easing = FastOutSlowInEasing)) }

    // ---- analysis (live) ----
    var results by remember(model) { mutableStateOf<List<Pair<LoadCombination, FrameResults>>?>(null) }
    var analysisError by remember(model) { mutableStateOf<String?>(null) }
    var view by remember { mutableStateOf(ResultView.DEFORMED) }
    var combo by remember(model) { mutableStateOf(0) }
    // ---- design + validation ----
    var rcc by remember(model) { mutableStateOf<List<RccModelDesign.MemberDesign>?>(null) }
    var slabDes by remember(model) { mutableStateOf<List<com.structura.core.fem.SlabSystem.SlabDesign>>(emptyList()) }
    var inspS by remember { mutableStateOf<Int?>(null) }
    var slabDialog by remember { mutableStateOf<Pair<com.structura.core.fem.ModelOps.Sel, com.structura.core.fem.SlabSpec?>?>(null) }
    /** One-window interface: the detail drawing opens over the 3D space instead of a separate screen. */
    var inlineDwg by remember { mutableStateOf<Pair<com.structura.core.drawing.Drawing, () -> com.structura.core.report.ReportDoc>?>(null) }
    var dwgBig by remember { mutableStateOf(false) }
    var dwgFit by remember { mutableStateOf(0) }
    var inspBig by remember { mutableStateOf(false) }
    var footings by remember(model) { mutableStateOf<List<com.structura.core.rcc.FoundationDesign.Result>>(emptyList()) }
    var solid by remember { mutableStateOf(false) }
    var annLevel by remember { mutableStateOf(1) }                 // 0 none · 1 node + member numbers · 2 + sections
    var dims by remember { mutableStateOf(true) }
    var ucs by remember { mutableStateOf(Vec3(0.0, 0.0, 0.0)) }
    var wallMode by remember { mutableStateOf(false) }
    var dimEdit by remember { mutableStateOf<com.structura.app.ui.fem.DimSeg?>(null) }
    var lenEdit by remember { mutableStateOf<Int?>(null) }
    var coordEdit by remember { mutableStateOf<Int?>(null) }
    var lpDoc by remember { mutableStateOf<com.structura.core.plan.LaserPlanImport.Doc?>(null) }
    var showCad by remember { mutableStateOf(true) }
    /** Snap a picked point to the nearest CAD vertex / midpoint / centre within 0.35 m (object snap). */
    fun cadSnap(p0: Vec3): Vec3 {
        val p = model.grids?.let { com.structura.core.fem.Grids.snap(it, p0) } ?: p0          // structural grid snap (0.4 m)
        if (!showCad || model.cad.isEmpty()) return p
        val c = com.structura.app.ui.fem.cadSnapPoints(model).minByOrNull { (it - p).length } ?: return p
        return if ((c - p).length <= 0.35) c else p
    }
    var wallT by remember { mutableStateOf("230") }
    var wallH by remember { mutableStateOf("3.0") }
    var steel by remember(model) { mutableStateOf<List<SteelModelCheck.MemberCheck>>(emptyList()) }
    var archRes by remember(model) { mutableStateOf<com.structura.core.roof.ArchRoof.Result?>(null) }
    var gutterRes by remember(model) { mutableStateOf<Pair<com.structura.core.rcc.Gutter.Result, Double>?>(null) }
    var steelDet by remember(model) { mutableStateOf<com.structura.core.steel.SteelDetailing.ModelDetail?>(null) }
    var validation by remember(model) { mutableStateOf<Validation.Report?>(null) }
    var showValidation by remember { mutableStateOf(false) }
    // ---- edit ----
    var tool by remember { mutableStateOf(DrawTool.SELECT) }
    var sel by remember { mutableStateOf(ModelOps.Sel()) }
    var op by remember { mutableStateOf<EditOp?>(null) }
    var opSel by remember { mutableStateOf(ModelOps.Sel()) }
    var pending by remember { mutableStateOf<Int?>(null) }
    /** Element palette: the template being placed, its dialog, and the first point of a two-point element (retaining wall). */
    var tpl by remember { mutableStateOf(ElemTpl(Elem.SIMPLE_BEAM)) }
    var elemDlg by remember { mutableStateOf<Elem?>(null) }
    var pendingPt by remember { mutableStateOf<Vec3?>(null) }
    var plane by remember { mutableStateOf(Plane.XZ) }
    var snap by remember { mutableStateOf(1.0) }
    var undo by remember { mutableStateOf(listOf<FrameModel>()) }
    var redo by remember { mutableStateOf(listOf<FrameModel>()) }
    // ---- loads ----
    var loadCase by remember { mutableStateOf(LoadCase.DL) }
    var loadVal by remember { mutableStateOf("-10") }
    var onMembers by remember { mutableStateOf(true) }
    // ---- inspector ----
    var inspM by remember { mutableStateOf<Int?>(null) }
    var inspN by remember { mutableStateOf<Int?>(null) }
    var inspTab by remember { mutableStateOf(0) }
    if (inspM != null && model.members.none { it.id == inspM }) inspM = null
    if (inspN != null && model.nodes.none { it.id == inspN }) inspN = null

    fun commit(m: FrameModel, msg: String) {
        undo = (undo + model).takeLast(80); redo = emptyList()
        DesignSession.currentModel = m
        com.structura.app.project.ProjectStore.save(context)
        status = msg
        sel = ModelOps.Sel(sel.nodes.filter { id -> m.nodes.any { it.id == id } }.toSet(), sel.members.filter { id -> m.members.any { it.id == id } }.toSet())
    }
    fun setModel(m: FrameModel, msg: String) { DesignSession.currentModel = m; com.structura.app.project.ProjectStore.save(context); status = msg }

    // live analysis: every change is re-analysed in the background
    LaunchedEffect(model) {
        if (model.supports.isEmpty() || model.members.isEmpty()) { analysisError = if (model.members.isEmpty()) null else "Add supports to analyse"; return@LaunchedEffect }
        delay(450)
        try {
            val res = withContext(Dispatchers.Default) { val lm = com.structura.core.fem.SlabSystem.withSlabLoads(model); FrameSolver.analyseAll(lm, LoadCombination.forModel(lm.loadCases)) }
            results = res
            combo = res.indices.maxByOrNull { res[it].second.maxDisplacement().second } ?: 0
        } catch (e: Exception) { analysisError = e.message ?: "analysis failed" }
    }
    // design + validation whenever the design mode is open (or asked for)
    fun runDesign() {
        val res = results ?: run { status = analysisError ?: "Analysing…"; return }
        busy = true
        scope.launch {
            try {
                val (r, s) = withContext(Dispatchers.Default) { RccModelDesign.design(model, res) to SteelModelCheck.check(model, res) }
                val f = withContext(Dispatchers.Default) { RccModelDesign.designFootings(model, res) }
                slabDes = withContext(Dispatchers.Default) { com.structura.core.fem.SlabSystem.design(model) }
                steelDet = withContext(Dispatchers.Default) { runCatching { com.structura.core.steel.SteelDetailing.forModel(model, s) }.getOrNull() }
                model.arch.let { a ->
                    archRes = a?.let { withContext(Dispatchers.Default) { runCatching { com.structura.core.fem.ArchRoofLoads.sheet(it) }.getOrNull() } }
                    gutterRes = a?.let { aa ->
                        val eb = com.structura.core.fem.ArchRoofLoads.eaves(model, aa).firstOrNull()?.first
                        runCatching { com.structura.core.rcc.Gutter.forArch(aa, (eb?.section?.b ?: 0.45) * 1000, eb?.let { RccModelDesign.fck(it.material) } ?: 25.0) to ((eb?.section?.h ?: 0.6) * 1000) }.getOrNull()
                    }
                }
                rcc = r; steel = s; footings = f
                validation = withContext(Dispatchers.Default) { Validation.run(com.structura.core.fem.SlabSystem.withSlabLoads(model), res, r, s, f, slabDes) }
                val bad = r.count { !it.ok } + s.count { !it.ok } + f.count { !it.ok }
                status = "Designed ${r.count { it.kind != "Column" && it.kind != "Raking" }} beams, ${r.count { it.kind == "Column" || it.kind == "Raking" }} columns, ${s.size} steel, ${f.size} footings — " + if (bad == 0) "all ✔" else "$bad ✘"
            } catch (e: Exception) { status = "Design: ${e.message}" } finally { busy = false }
        }
    }
    LaunchedEffect(mode, results) { if (mode == Mode.DESIGN && results != null && rcc == null) runDesign() }

    fun report() {
        val res = results ?: run { status = "Analysis not ready"; return }
        busy = true
        scope.launch {
            try {
                status = "Preparing the full report…"
                val doc = withContext(Dispatchers.Default) {
                    val r = rcc ?: RccModelDesign.design(model, res)
                    val st = SteelModelCheck.check(model, res)
                    val f = RccModelDesign.designFootings(model, res)
                    val sd = com.structura.core.fem.SlabSystem.design(model)
                    val lm = com.structura.core.fem.SlabSystem.withSlabLoads(model)
                    val v = Validation.run(lm, res, r, st, f, sd)
                    val det = steelDet ?: runCatching { com.structura.core.steel.SteelDetailing.forModel(model, st) }.getOrNull()
                    val ar = archRes ?: model.arch?.let { runCatching { com.structura.core.fem.ArchRoofLoads.sheet(it) }.getOrNull() }
                    com.structura.core.fem.ProjectReport.build(lm, res, r, st, f, v,
                        com.structura.app.project.ProjectStore.current?.name ?: model.title, com.structura.app.project.ProjectStore.current?.engineer ?: "", sd,
                        steelDet = det, arch = ar, gutter = gutterRes?.first)
                }
                com.structura.app.report.PdfExport.share(context, doc)
                status = "Report ready — ${doc.blocks.size} sections"
            } catch (e: Exception) { status = "Report: ${e.message}" } finally { busy = false }
        }
    }

    /** Re-designs a main-space member with the single-member designer and opens its detail drawing / PDF. */
    fun openDetail(rd: RccModelDesign.MemberDesign, mem: com.structura.core.fem.Member) {
        runCatching {
            val fc = RccModelDesign.fck(mem.material) ?: 25.0
            if (rd.kind == "Column" || rd.kind == "Raking") {
                if (rd.circular) {
                    val top = if (model.node(mem.i).z > model.node(mem.j).z) mem.i else mem.j
                    val bd = model.members.filter { (it.i == top || it.j == top) && it.id != mem.id }.maxOfOrNull { it.section.h * 1000 } ?: 450.0
                    com.structura.core.fem.MemberDrawings.column(rd, mem, bd)?.let { d ->
                        inlineDwg = d to { com.structura.core.report.ReportDoc(d.title, "IS 456 Cl. 26.5.3, 39 · IS 13920 · SP 34",
                            listOf(com.structura.core.report.ReportDoc.Block.Checks(rd.checks)) + com.structura.core.report.DrawingFigure.all(d) +
                                listOf(com.structura.core.report.ReportDoc.Block.Steps(com.structura.core.report.DrawingFigure.notes(d)))) }; dwgFit++ }
                    return
                }
                val inp = com.structura.core.rcc.ColumnInput(rd.b, rd.d, 40.0, rd.colDia, rd.nb, rd.nd, 8.0, fc, 500.0, max(rd.pu, 1.0), rd.mux, rd.muy, rd.span * 1000)
                DesignSession.columnInput = inp; DesignSession.columnResult = com.structura.core.rcc.ColumnDesigner.design(inp); DesignSession.drawingKind = "column"
            } else {
                val sup = com.structura.core.codes.IS456.Support.entries.firstOrNull { it.label == rd.support } ?: com.structura.core.codes.IS456.Support.SIMPLY_SUPPORTED
                val inp = com.structura.core.rcc.BeamInput(widthB = rd.b, overallDepthD = rd.d, effectiveSpan = rd.span * 1000, support = sup, fck = fc, fy = 500.0,
                    factoredMoment = max(max(rd.mu, rd.muHog), 0.5), factoredShear = max(rd.vu, 0.5))
                val (eA, eB, w) = com.structura.core.viz.ModelScenes.beamJoints(model, mem)
                DesignSession.beamOptions = com.structura.core.drawing.BeamDetailer.Options(
                    supportWidth = w.takeIf { it > 50 } ?: 230.0, ductile = true, endA = eA, endB = eB,
                    topAtSupport = if (rd.nTop > 0 && rd.dTop > 0) com.structura.core.rcc.BarArrangement(rd.nTop, rd.dTop) else null)
                DesignSession.beamDetailFor = inp
                DesignSession.beamInput = inp; DesignSession.beamResult = com.structura.core.rcc.BeamDesigner.design(inp); DesignSession.drawingKind = "beam"
            }
            inlineDwg = com.structura.app.ui.drawing.drawingFor(DesignSession.drawingKind); dwgFit++
        }.onFailure { status = "Detail: ${it.message}" }
    }
    fun openFootingDetail(fd: com.structura.core.rcc.FoundationDesign.Result) {
        if (fd.type != com.structura.core.fem.FootingType.PAD) {
            runCatching {
                val d = com.structura.core.fem.MemberDrawings.footing(model, fd)
                inlineDwg = d to { com.structura.core.report.ReportDoc(d.title, "IS 456 Cl. 34 · SP 34",
                    listOf(com.structura.core.report.ReportDoc.Block.Steps(fd.steps), com.structura.core.report.ReportDoc.Block.Checks(fd.checks)) +
                        com.structura.core.report.DrawingFigure.all(d)) }; dwgFit++
            }.onFailure { status = "Footing detail: ${it.message}" }
            return
        }
        runCatching {
            val col = model.members.firstOrNull { (it.i == fd.node || it.j == fd.node) }
            val inp = com.structura.core.rcc.FootingInput(fd.pu / 1.5, fd.pu, (col?.section?.b ?: 0.3) * 1000, (col?.section?.h ?: 0.45) * 1000,
                model.footings[fd.node]?.sbc ?: 200.0, col?.let { RccModelDesign.fck(it.material) } ?: 25.0, 500.0, fd.dia)
            DesignSession.footingInput = inp; DesignSession.footingResult = com.structura.core.rcc.FootingDesigner.design(inp); DesignSession.drawingKind = "footing"
            if (fd.type != com.structura.core.fem.FootingType.PAD) status = "${fd.type.label}: the drawing shows the equivalent pad"
            inlineDwg = com.structura.app.ui.drawing.drawingFor("footing"); dwgFit++
        }.onFailure { status = "Footing detail: ${it.message}" }
    }

    /** Ortho: from the pending start node keep only the dominant axis of the move (horizontal / vertical lines). */
    fun orthoFrom(p: Vec3): Vec3 {
        val s = pending?.let { id -> model.nodes.firstOrNull { it.id == id }?.pos } ?: return p
        if (!ortho) return p
        val d = p - s
        val ax = kotlin.math.abs(d.x); val ay = kotlin.math.abs(d.y); val az = kotlin.math.abs(d.z)
        return when { ax >= ay && ax >= az -> Vec3(p.x, s.y, s.z); ay >= az -> Vec3(s.x, p.y, s.z); else -> Vec3(s.x, s.y, p.z) }
    }

    /** Places the element template [tpl] from a tap in the Edit space. */
    fun placeElement(t: TapInfo) {
        val E = ModelEditor
        val k = tpl.kind
        val point = t.node?.let { model.node(it).pos } ?: t.planePoint?.let { if (k.place == Place.LINE || k.place == Place.CHAIN) orthoFrom(cadSnap(it)) else cadSnap(it) }
        when (k.place) {
            Place.LINE, Place.CHAIN -> {
                var m = model
                val target = t.node ?: point?.let { p -> E.addNode(m, p).also { m = it.first }.second }
                if (target == null) { status = "Tap a node or the grid"; return }
                val p0 = pending
                when {
                    p0 == null -> { if (m !== model) commit(m, "Start N$target"); pending = target; status = "${k.label}: start N$target — tap the end" }
                    p0 == target -> { pending = null; status = "${k.label} finished" }
                    else -> {
                        val (m2, mid) = E.addMember(m, p0, target, tpl.material(), tpl.section())
                        if (mid == null) { status = "Member already exists"; pending = if (k.place == Place.CHAIN) target else null; return }
                        var m3 = k.role?.let { ModelOps.setRole(m2, setOf(mid), it) } ?: m2
                        if (k == Elem.SIMPLE_BEAM) m3 = m3.copy(members = m3.members.map { if (it.id == mid) it.copy(hingeI = true, hingeJ = true) else it })
                        if (k == Elem.LINTEL && tpl.proj > 0) m3 = ModelOps.setSunshade(m3, setOf(mid), tpl.proj)
                        commit(m3, "${k.label} M$mid: N$p0 → N$target · ${tpl.describe()}")
                        pending = if (k.place == Place.CHAIN) target else null
                    }
                }
            }
            Place.COLUMN -> {
                val p = point ?: run { status = "Tap a node or the grid"; return }
                val up = p.z - tpl.height < (model.nodes.minOfOrNull { it.z } ?: 0.0) - 1e-6 || model.nodes.isEmpty()
                val other = Vec3(p.x, p.y, if (up) p.z + tpl.height else p.z - tpl.height)
                var (m, a) = E.addNode(model, p)
                val r = E.addNode(m, other); m = r.first; val bnode = r.second
                val (m2, mid) = E.addMember(m, if (up) a else bnode, if (up) bnode else a, tpl.material(), tpl.section())
                var m3 = mid?.let { ModelOps.setRole(m2, setOf(it), com.structura.core.fem.MemberRole.COLUMN) } ?: m2
                val bottom = if (up) a else bnode
                if (m3.node(bottom).z <= (m3.nodes.minOf { it.z }) + 1e-6 && m3.supports.none { it.node == bottom })
                    m3 = ModelOps.setFootings(E.setSupport(m3, bottom, ModelEditor.SupportType.FIXED), setOf(bottom), com.structura.core.fem.FootingSpec(tpl.footing, tpl.sbc, depthBelow = tpl.df))
                commit(m3, if (mid != null) "${k.label} M$mid ${tpl.describe()}, ${fmt2(tpl.height)} m ${if (up) "up" else "down"}" else "Column already exists")
            }
            Place.NODE -> {
                val id = t.node ?: run { status = "Tap a column base node"; return }
                var m = model
                if (m.supports.none { it.node == id }) m = E.setSupport(m, id, ModelEditor.SupportType.FIXED)
                commit(ModelOps.setFootings(m, setOf(id), com.structura.core.fem.FootingSpec(tpl.footing, tpl.sbc, depthBelow = tpl.df)), "N$id: ${tpl.describe()}")
            }
            Place.MEMBER -> {
                val id = t.member ?: run { status = "Tap a beam"; return }
                commit(ModelOps.setSunshade(model, setOf(id), tpl.proj), "M$id: lintel + sunshade ${fmt0(tpl.proj * 1000)} mm")
            }
            Place.BAY -> {
                val S = com.structura.core.fem.SlabSystem
                // level from the tapped beam / node (works in any view), else from the plane point
                val mem = t.member?.let { id -> model.members.firstOrNull { it.id == id } }
                val z = mem?.let { model.node(it.i).z } ?: t.node?.let { model.node(it).z } ?: point?.z ?: run { status = "Tap a beam or node at the floor level"; return }
                val levels = model.nodes.map { it.z }.distinct()
                val zl = levels.minByOrNull { kotlin.math.abs(it - z) } ?: z
                val bays = S.bays(model, zl)
                if (bays.isEmpty()) { status = "No closed bays of beams at level ${fmt2(zl)} m"; return }
                val pick = when {
                    tpl.slabAll -> bays
                    point != null && mem == null && t.node == null -> bays.filter { b -> point.x in b.x0..b.x1 && point.y in b.y0..b.y1 }.take(1)
                    mem != null -> {
                        val a = model.node(mem.i).pos; val b2 = model.node(mem.j).pos
                        val mx = (a.x + b2.x) / 2; val my = (a.y + b2.y) / 2
                        val onEdge = bays.filter { b -> mx in b.x0 - 0.01..b.x1 + 0.01 && my in b.y0 - 0.01..b.y1 + 0.01 }
                        val taken = model.slabs.mapNotNull { S.bayOf(model, it) }
                        (onEdge.firstOrNull { b -> taken.none { e -> kotlin.math.abs(e.x0 - b.x0) < 0.01 && kotlin.math.abs(e.y0 - b.y0) < 0.01 && kotlin.math.abs(e.z - b.z) < 0.01 } } ?: onEdge.firstOrNull())?.let { listOf(it) } ?: emptyList()
                    }
                    else -> emptyList()
                }
                if (pick.isEmpty()) { status = "No closed bay there — tap inside four beams in plan, tap one of its beams, or choose Place: whole level"; return }
                val before = model.slabs.size
                val m2 = S.addSlabs(model, pick, tpl.slabT, tpl.ll, tpl.ff, tpl.fck, tpl.slabAction)
                val added = m2.slabs.size - before
                commit(m2, if (added == 0) "Those bays already have slabs" else "$added slab(s) ${fmt0(tpl.slabT * 1000)} mm ${listOf("auto", "one-way", "two-way")[tpl.slabAction]} at level ${fmt2(zl)} m" +
                    if (added > 1) " — continuous: edge cases from neighbours (Table 26)" else "")
            }
            Place.STAIR -> {
                val p = point ?: run { status = "Tap the foot of the stair"; return }
                val st = com.structura.core.fem.StairSpec(com.structura.core.rcc.Staircase.nextId(model), p.x, p.y, p.z, tpl.height, tpl.stairType, tpl.stairW,
                    tpl.riser, tpl.tread, tpl.alongX, if (tpl.ll < 3.0) 3.0 else tpl.ll, 1.0, tpl.fck)
                val r = runCatching { com.structura.core.rcc.Staircase.design(st) }.getOrNull()
                val m2 = model.copy(stairs = model.stairs + st)
                val sup = com.structura.core.fem.StairLoads.supports(m2, st)
                commit(m2, (r?.summary ?: "Staircase S${st.id} added") + " · loads to " +
                    sup.joinToString(", ") { x -> "${x.label}: ${x.member?.let { "M$it" } ?: "no beam"}" })
            }
            Place.TWO_POINT -> {
                val p = point ?: run { status = "Tap the grid"; return }
                val p0 = pendingPt
                if (p0 == null) { pendingPt = p; status = "${k.label}: tap the end of the wall (retained earth on the left)"; return }
                val w = com.structura.core.fem.RetainingWallSpec(com.structura.core.fem.RetainingWalls.nextId(model), p0.x, p0.y, p.x, p.y, p0.z,
                    if (k == Elem.RW_COUNTERFORT) com.structura.core.fem.WallType.COUNTERFORT else com.structura.core.fem.WallType.CANTILEVER,
                    tpl.wallH, tpl.gamma, tpl.phi, tpl.q, tpl.sbc, 0.5, tpl.fck, tpl.spacing)
                pendingPt = null
                val d = runCatching { com.structura.core.fem.RetainingWalls.design(w) }.getOrNull()
                commit(model.copy(walls = model.walls + w), d?.summary ?: "Wall W${w.id} added")
            }
        }
    }

    fun onEditTap(t: TapInfo) {
        val E = ModelEditor
        val proto = model.members.lastOrNull()
        when (tool) {
            DrawTool.SELECT -> {
                sel = when {
                    t.node != null -> sel.copy(nodes = if (t.node in sel.nodes) sel.nodes - t.node else sel.nodes + t.node)
                    t.member != null -> sel.copy(members = if (t.member in sel.members) sel.members - t.member else sel.members + t.member)
                    else -> sel
                }
                status = "${sel.members.size} members, ${sel.nodes.size} nodes selected"
            }
            DrawTool.NODE -> t.planePoint?.let { cadSnap(it) }?.let { p -> val (m, id) = E.addNode(model, p); if (m !== model) commit(m, "Node N$id") } ?: run { status = "Turn the view — the work plane is edge-on" }
            DrawTool.MEMBER -> {
                var m = model
                val target = t.node ?: t.planePoint?.let { orthoFrom(cadSnap(it)) }?.let { p -> E.addNode(m, p).also { m = it.first }.second }
                if (target == null) { status = "Tap a node or the grid"; return }
                val p0 = pending
                when {
                    p0 == null -> { if (m !== model) commit(m, "Start N$target"); pending = target; status = "Start N$target — tap the end point" }
                    p0 == target -> { pending = null; status = "Chain finished" }
                    else -> {
                        val mat = proto?.material ?: com.structura.app.ui.studio.SectionSpec().material()
                        val sec = proto?.section ?: com.structura.app.ui.studio.SectionSpec().section()
                        val (m2, mid) = E.addMember(m, p0, target, mat, sec)
                        commit(m2, if (mid != null) "Member M$mid: N$p0 → N$target" else "Member already exists"); pending = target
                    }
                }
            }
            DrawTool.ELEMENT -> placeElement(t)
            DrawTool.SPLIT -> t.member?.let { id -> val (m, nid) = E.splitMember(model, id); commit(m, "M$id split at N$nid") }
            DrawTool.FIX, DrawTool.PIN -> t.node?.let { id ->
                val want = if (tool == DrawTool.FIX) ModelEditor.SupportType.FIXED else ModelEditor.SupportType.PINNED
                val now = E.supportType(model, id)
                commit(E.setSupport(model, id, if (now == want) ModelEditor.SupportType.NONE else want), if (now == want) "Support removed at N$id" else "${want.name.lowercase()} support at N$id")
            }
            DrawTool.LOAD -> t.node?.let { id -> val v = num(loadVal); commit(E.addNodalLoad(model, id, Vec3(0.0, 0.0, v * Units.force), loadCase), "$loadCase ${fmt1(v)} at N$id") }
            DrawTool.UDL -> t.member?.let { id -> val v = num(loadVal); commit(E.addMemberUdl(model, id, LoadDir.GLOBAL_Z, v * Units.udl, loadCase), "$loadCase UDL ${fmt1(v)} on M$id") }
            DrawTool.DELETE -> when {
                t.node != null -> commit(E.deleteNode(model, t.node), "N${t.node} deleted")
                t.member != null -> commit(E.deleteMember(model, t.member), "M${t.member} deleted")
                else -> {}
            }
        }
    }

    fun onTap(t: TapInfo) {
        if (t.dim != null) { if (mode != Mode.ANALYSE) dimEdit = t.dim; return }
        when (mode) {
            Mode.EDIT -> onEditTap(t)
            Mode.LOADS -> {
                val v = num(loadVal)
                if (wallMode) t.member?.let { id -> commit(ModelOps.addWallLoad(model, setOf(id), num(wallT) / 1000, num(wallH)),
                    "Wall ${wallT} mm × ${wallH} m on M$id" + if (model.roles[id] == com.structura.core.fem.MemberRole.LINTEL) " (lintel: 60° triangle)" else "") }
                    ?: run { status = "Tap a beam to put the wall on it" }
                else if (onMembers) t.member?.let { id -> commit(ModelEditor.addMemberUdl(model, id, LoadDir.GLOBAL_Z, v * Units.udl, loadCase), "$loadCase UDL ${fmt1(v)} on M$id") }
                    ?: run { status = "Tap a member to add the UDL" }
                else t.node?.let { id -> commit(ModelEditor.addNodalLoad(model, id, Vec3(0.0, 0.0, v * Units.force), loadCase), "$loadCase ${fmt1(v)} at N$id") }
                    ?: run { status = "Tap a node to add the load" }
            }
            else -> {
                inspN = t.node; inspM = if (t.node == null) t.member else null
                inspS = if (t.node == null && t.member == null) t.slab else null
                if (inspS != null && rcc == null && mode == Mode.DESIGN) runDesign()
                if (inspM != null || inspN != null) inspTab = when (mode) { Mode.DESIGN -> 2; Mode.ANALYSE -> 1; else -> 0 }
            }
        }
    }

    val shown = results?.getOrNull(combo)
    val util: Map<Int, Double>? = if (mode == Mode.DESIGN && rcc != null) (rcc!!.associate { it.member to it.utilisation } + steel.associate { it.member to it.utilisation }) else null

    val importer = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) runCatching {
            val text = context.contentResolver.openInputStream(uri)!!.bufferedReader().readText()
            if (com.structura.core.plan.LaserPlanImport.isLaserPlan(text)) { lpDoc = com.structura.core.plan.LaserPlanImport.read(text); return@runCatching }
            if (text.contains("ENTITIES") && text.contains("SECTION")) {
                val plan = com.structura.core.plan.DxfReader.read(text)
                val cad = com.structura.core.plan.LaserPlanImport.cadFromDxf(plan, ucs.z)
                commit(model.copy(cad = model.cad + cad), "DXF: ${cad.size} entities on the CAD layer (${plan.unitName}) at z = ${fmtL(ucs.z)} — trace members over it in Edit (object snap 0.35 m)")
                showCad = true; mode = Mode.EDIT; camera.top(); plane = Plane.XY; return@runCatching
            }
            val (m, note) = when {
                text.trimStart().startsWith("{") -> com.structura.app.ui.studio.ProjectJson.read(text) to "Structura project"
                text.uppercase().contains("JOINT COORD") -> com.structura.core.fem.StaadImport.read(text).let { it.model to it.notes.joinToString("; ") }
                else -> error("Not a STAAD .std or Structura .json file — DXF plans: menu → Drawing → Structure")
            }
            commit(m, "Imported: $note"); mode = Mode.MODEL; camera.iso(); inspM = null; inspN = null
        }.onFailure { status = "Import failed: ${it.message}" }
    }
    Column(Modifier.fillMaxSize().background(Paper).statusBarsPadding().navigationBarsPadding()) {
        // ---------------- top bar
        Row(Modifier.fillMaxWidth().height(54.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(com.structura.app.R.drawable.structura_logo), "Structura AI", Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f).clickable(role = Role.Button, onClickLabel = "Projects") { onOpen(Routes.PROJECTS) }) {
                Text((com.structura.app.project.ProjectStore.current?.name ?: model.title) + "  ▾", color = InkB, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                Text("${model.members.size} members · ${model.nodes.size} nodes · ${model.supports.size} supports · ${model.loadCases.joinToString(" ")}", color = Grey, fontSize = 11.sp, maxLines = 1)
            }
            Pill("↶", false) { undo.lastOrNull()?.let { prev -> redo = redo + model; undo = undo.dropLast(1); setModel(prev, "Undo") } ?: run { status = "Nothing to undo" } }
            Spacer(Modifier.width(4.dp))
            Pill("↷", false) { redo.lastOrNull()?.let { nx -> undo = undo + model; redo = redo.dropLast(1); setModel(nx, "Redo") } ?: run { status = "Nothing to redo" } }
            Spacer(Modifier.width(4.dp))
            Pill(if (busy) "…" else "Report", true) { if (!busy) report() }
            Spacer(Modifier.width(6.dp))
            Pill(if (Units.imperial) "ft·kip" else "m·kN", false) { Units.set(context, !Units.imperial) }
            Spacer(Modifier.width(6.dp))
            Box {
                Pill("⋯", false) { menu = true }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Find member / node…") }, { menu = false; findDlg = true })
                    DropdownMenuItem({ Text("Projects") }, { menu = false; onOpen(Routes.PROJECTS) })
                    DropdownMenuItem({ Text("Full report — analysis, all members, footings (PDF)") }, { menu = false; report() })
                    DropdownMenuItem({ Text("Import LaserPlan survey / STAAD .std / DXF / .json") }, { menu = false; importer.launch("*/*") })
                    if (model.cad.isNotEmpty()) DropdownMenuItem({ Text("Clear the CAD layer (${model.cad.size} entities)") }, { menu = false; commit(model.copy(cad = emptyList()), "CAD layer cleared") })
                    DropdownMenuItem({ Text("Import DXF / PDF / photo plan → structure") }, { menu = false; onOpen(Routes.PLAN) })
                    DropdownMenuItem({ Text("New godown — arch roof on RCC columns with gutters…") }, { menu = false; godownDlg = true })
                    if (model.arch == null) DropdownMenuItem({ Text("Add self-supporting arch roof over this model (top beams = gutters)") }, { menu = false
                        com.structura.core.fem.Godown.archOver(model)?.let { a -> commit(model.copy(arch = a), "Arch roof ${fmt2(a.span)} m span, rise ${fmt2(a.rise)} m on the top beams — loads go to the gutter beams") } ?: run { status = "Need a top level with beams in both directions" } })
                    else DropdownMenuItem({ Text("Remove the arch roof") }, { menu = false; commit(model.copy(arch = null), "Arch roof removed") })
                    DropdownMenuItem({ Text("Validation list") }, { menu = false; if (validation == null) { mode = Mode.DESIGN }; showValidation = true })
                    DropdownMenuItem({ Text("3D Studio (panels, floor loads, modal, buckling)") }, { menu = false; onOpen(Routes.STUDIO) })
                    DropdownMenuItem({ Text("Frame wizard / templates") }, { menu = false; onOpen(Routes.FEM) })
                    Phase.entries.forEach { p -> DropdownMenuItem({ Text("${p.no}  ${p.title}") }, { menu = false; sheet = p }) }
                    DropdownMenuItem({ Text("Indian Standards") }, { menu = false; onOpen(Routes.STANDARDS) })
                }
            }
        }
        // ---------------- mode tabs
        Row(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp)).border(BorderStroke(1.dp, InkB), RoundedCornerShape(10.dp))) {
            Mode.entries.forEachIndexed { k, md ->
                val on = md == mode
                Box(Modifier.weight(1f).height(38.dp).background(if (on) InkB else Paper)
                    .clickable(role = Role.Tab) { mode = md; pending = null; hint = false; if (md != Mode.EDIT) sel = ModelOps.Sel()
                        if (md == Mode.EDIT) { camera.front(); plane = Plane.XZ } },
                    contentAlignment = Alignment.Center) {
                    val done = when (md) {
                        Mode.MODEL -> model.members.isNotEmpty(); Mode.EDIT -> false
                        Mode.LOADS -> model.memberLoads.isNotEmpty() || model.nodalLoads.isNotEmpty() || model.slabs.isNotEmpty()
                        Mode.ANALYSE -> results != null; Mode.DESIGN -> rcc != null
                    }
                    Text(md.label + if (done) " ✓" else "", color = if (on) Paper else InkB, fontSize = 13.sp, fontWeight = if (on) FontWeight.SemiBold else FontWeight.Normal)
                }
                if (k < Mode.entries.size - 1) Box(Modifier.width(1.dp).height(38.dp).background(InkB))
            }
        }

        // ---------------- canvas
        Box(Modifier.weight(1f).fillMaxWidth()) {
            val analyse = mode == Mode.ANALYSE
            val wpOff = when (plane) { Plane.XY -> ucs.z; Plane.XZ -> ucs.y; Plane.YZ -> ucs.x }
            if (solid) {
                val scene = remember(model, rcc, footings, slabDes, steelDet) { ModelScenes.build(model, rcc, footings, slabs = slabDes, steelDet = steelDet) }
                com.structura.app.ui.viz.SceneView(scene, Modifier.fillMaxSize().padding(top = 0.dp, end = 52.dp), mono = true, camera = solidCam)
            } else FrameView3D(
                model, if (analyse) shown?.second else null, if (analyse) view else ResultView.MODEL, Modifier.fillMaxSize(), animate = true, camera = camera,
                memberUtil = util, dark = false, mono = true, resultColors = mode == Mode.ANALYSE || mode == Mode.DESIGN,
                legendAt = androidx.compose.ui.unit.DpOffset(16.dp, 56.dp), selectedSlab = inspS,
                loadCase = if (mode == Mode.LOADS) loadCase else "", reveal = reveal.value,
                doubleTapFit = mode != Mode.EDIT && mode != Mode.LOADS, onTouch = { hint = false },
                workPlane = if (mode == Mode.EDIT) WorkPlane(plane, wpOff, snap, visible = true) else null,
                onTap = { onTap(it) },
                onLongPress = { t, p -> ctx = t to p },
                selectedNode = inspN, selectedMember = inspM, pendingNode = pending,
                selectedNodes = sel.nodes, selectedMembers = sel.members,
                dragSelect = if (mode == Mode.EDIT && tool == DrawTool.SELECT) pick else 0,
                onDragSelect = { ns, ms, crossing ->
                    sel = if (selRemove) ModelOps.Sel(sel.nodes - ns, sel.members - ms) else ModelOps.Sel(sel.nodes + ns, sel.members + ms)
                    status = "${if (crossing) "Crossing" else if (pick == 2) "Lasso" else "Window"}: ${if (selRemove) "removed" else "added"} ${ms.size} members, ${ns.size} nodes · selection ${sel.members.size}M ${sel.nodes.size}N"
                },
                annotations = com.structura.app.ui.fem.Annotations(nodeIds = annLevel >= 1, memberIds = annLevel >= 1, sections = annLevel >= 2,
                    dimensions = dims, ucs = true, ucsOrigin = ucs, cad = showCad),
            )
            // caption
            val caption = when (mode) {
                Mode.MODEL -> if (dims) "Tap a member or node to inspect · tap a dimension value to change it" else "Tap a member or node to inspect"
                Mode.EDIT -> if (tool == DrawTool.SELECT && pick > 0) (if (pick == 1) "Drag → window (fully inside) · drag ← crossing (touching) · two fingers pan / zoom · drag the cube to orbit" else "Draw a lasso round the members · two fingers pan / zoom · drag the cube to orbit") else tool.hint
                Mode.LOADS -> if (wallMode) "Tap beams to place a ${wallT} mm wall, ${wallH} m high (DL)" else "Case $loadCase · tap ${if (onMembers) "members for a UDL" else "nodes for a load"}"
                Mode.ANALYSE -> analysisError ?: shown?.let { (c, r) -> "${view.label} · ${c.name}" + if (view == ResultView.DEFORMED) " · δmax ${fmt1(max(r.maxDisplacement().second, r.maxMemberDeflection()) * 1000)} mm" else "" } ?: "Analysing…"
                Mode.DESIGN -> if (busy) "Designing…" else rcc?.let { "Line weight = utilisation η · ✘ = fails · tap a member" } ?: (analysisError ?: "Analysing…")
            }
            if (!solid) Text(caption, color = InkB, fontSize = 12.sp, maxLines = 2, modifier = Modifier.align(Alignment.TopStart).padding(start = if (mode == Mode.MODEL) 64.dp else 12.dp, top = 8.dp, end = 64.dp)
                .background(Paper.copy(alpha = 0.85f)).padding(horizontal = 4.dp, vertical = 2.dp))
            // view buttons
            Column(Modifier.align(Alignment.TopEnd).padding(4.dp), verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.End) {
                run {
                    val cubeCam: com.structura.app.ui.fem.OrbitCam = if (solid) solidCam else camera
                    // interactive UCS / view cube: tap a face for the plan or an elevation, an edge or corner for that view, drag to orbit
                    com.structura.app.ui.fem.ViewCube(cubeCam, mono = true) { v ->
                        if (mode == Mode.EDIT) when (v) { "TOP", "BOTTOM" -> plane = Plane.XY; "FRONT", "BACK" -> plane = Plane.XZ; "RIGHT", "LEFT" -> plane = Plane.YZ }
                        status = if (v == "ISO") "3D view" else "$v view" + if (mode == Mode.EDIT && v != "ISO") " · work plane ${plane.name}" else ""
                    }
                    Text(com.structura.app.ui.fem.viewName(cubeCam), color = InkB, fontSize = 10.sp, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.background(Paper.copy(alpha = 0.85f)).padding(horizontal = 4.dp))
                }
                Square("⤢") { camera.fit(); solidCam.zoom = 1f; solidCam.panX = 0f; solidCam.panY = 0f }
                SquareDrop("Show", listOfNotNull("Node / member numbers" to (annLevel >= 1), "Section names" to (annLevel >= 2), "Dimension lines" to dims,
                    "CAD layer" to showCad)) { k ->
                    when (k) {
                        0 -> annLevel = if (annLevel >= 1) 0 else 1
                        1 -> annLevel = if (annLevel >= 2) 1 else 2
                        2 -> dims = !dims
                        else -> showCad = !showCad
                    }
                }
                Square(if (solid) "Solid✓" else "Solid") { solid = !solid; if (solid && rcc == null && results != null) runDesign() }
            }
            // phase rail (model mode)
            if (mode == Mode.MODEL && !solid) Column(Modifier.align(Alignment.CenterStart).padding(start = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Phase.entries.forEach { p -> RailButton(p, sheet == p) { sheet = p } }
            }
            androidx.compose.animation.AnimatedVisibility(hint && mode == Mode.MODEL, Modifier.align(Alignment.Center).padding(horizontal = 70.dp),
                enter = androidx.compose.animation.fadeIn(), exit = androidx.compose.animation.fadeOut()) {
                Text("Drag to rotate · two fingers pan & zoom · double-tap to fit", color = Paper, fontSize = 12.sp, textAlign = TextAlign.Center,
                    modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(InkB.copy(alpha = 0.85f)).padding(horizontal = 12.dp, vertical = 6.dp))
            }
            // contextual tool strip
            if (!solid) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(8.dp).onSizeChanged { stripH = it.height }.clip(RoundedCornerShape(12.dp))
                .background(Paper.copy(alpha = 0.96f)).border(BorderStroke(1.dp, Hair), RoundedCornerShape(12.dp)).padding(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                when (mode) {
                    Mode.MODEL -> Strip {
                        Pill("✎ Edit", false) { mode = Mode.EDIT; camera.front(); plane = Plane.XZ }
                        Pill("↓ Loads", false) { mode = Mode.LOADS }
                        Pill("▶ Results", false) { mode = Mode.ANALYSE }
                        Pill("✔ Design", false) { mode = Mode.DESIGN }
                        Pill("PDF", false) { report() }
                    }
                    Mode.EDIT -> {
                        Strip {
                            Drop("Element", Elem.entries.map { it.label }, if (tool == DrawTool.ELEMENT) Elem.entries.indexOf(tpl.kind) else null) { k -> elemDlg = Elem.entries[k] }
                            if (tool == DrawTool.ELEMENT) Pill("✎ ${tpl.describe()}", true) { elemDlg = tpl.kind }
                            Drop("Draft", listOf("Grid & levels / generate frame…", "Type a point: length, @dx,dy,dz or x,y,z…", if (ortho) "Ortho: on → turn off" else "Ortho: off → turn on",
                                if (model.grids != null) "Remove the grid" else "—")) { k ->
                                when (k) {
                                    0 -> gridDlg = true; 1 -> directDlg = true
                                    2 -> { ortho = !ortho; status = "Ortho ${if (ortho) "on — lines stay along X, Y or Z from the start point" else "off"}" }
                                    else -> if (model.grids != null) commit(model.copy(grids = null), "Grid removed")
                                }
                            }
                            if ((tool == DrawTool.MEMBER || tool == DrawTool.ELEMENT) && pending != null) Pill("⌨ length / xyz", true) { directDlg = true }
                            DrawTool.entries.filter { it != DrawTool.LOAD && it != DrawTool.UDL && it != DrawTool.ELEMENT }.forEach { t -> Pill(t.label, tool == t) { tool = t; pending = null; pendingPt = null } }
                        }
                        if (tool == DrawTool.SELECT) {
                            Strip {
                                Text("${sel.members.size}M ${sel.nodes.size}N", color = InkB, fontFamily = FontFamily.Monospace, fontSize = 11.sp)
                                Drop("Pick", listOf("Tap", "Box: drag → window, ← crossing", "Lasso"), pick) { pick = it }
                                Drop("Drag", listOf("Adds", "Removes"), if (selRemove) 1 else 0) { selRemove = it == 1 }
                                Drop("Select", listOf("All", "None", "Invert", "+ Columns", "+ Beams", "+ Braces", "+ Supports", "+ Same level", "+ Similar members")) { k ->
                                    when (k) {
                                        0 -> sel = ModelOps.all(model); 1 -> sel = ModelOps.Sel(); 2 -> sel = ModelOps.invert(model, sel)
                                        3 -> sel = sel.copy(members = sel.members + ModelOps.columns(model)); 4 -> sel = sel.copy(members = sel.members + ModelOps.beams(model))
                                        5 -> sel = sel.copy(members = sel.members + ModelOps.braces(model)); 6 -> sel = sel.copy(nodes = sel.nodes + model.supports.map { it.node })
                                        7 -> {
                                            val z = (sel.nodes.firstOrNull() ?: sel.members.firstOrNull()?.let { id -> model.members.first { it.id == id }.i })?.let { model.node(it).z }
                                            if (z == null) status = "Select a node or beam first" else { val l = ModelOps.atLevel(model, z); sel = ModelOps.Sel(sel.nodes + l.nodes, sel.members + l.members) }
                                        }
                                        else -> sel.members.firstOrNull()?.let { sel = sel.copy(members = sel.members + ModelOps.similar(model, it)) } ?: run { status = "Select a member first" }
                                    }
                                }
                            }
                            if (!sel.isEmpty) Strip {
                                Drop("Apply to selection", EditOp.entries.map { it.label }) { k ->
                                    when (val o = EditOp.entries[k]) {
                                        EditOp.DELETE -> { commit(ModelOps.delete(model, sel), "${sel.count} item(s) deleted"); sel = ModelOps.Sel() }
                                        EditOp.DESIGN -> { mode = Mode.DESIGN; if (rcc == null) runDesign() }
                                        EditOp.SLAB -> slabDialog = sel to null
                                        else -> { opSel = sel; op = o }
                                    }
                                }
                                Drop("Sunshade on lintels", listOf("None", "450 mm", "600 mm", "750 mm", "900 mm", "1200 mm")) { k ->
                                    val pj = listOf(0.0, 0.45, 0.6, 0.75, 0.9, 1.2)[k]
                                    commit(ModelOps.setSunshade(model, sel.members.intersect(ModelOps.beams(model).toSet()), pj),
                                        if (pj == 0.0) "Sunshades removed" else "Lintel + sunshade ${fmt0(pj * 1000)} mm on ${sel.members.size} beam(s)")
                                }
                            }
                        }
                        Strip {
                            Pill("↶", false) { undo.lastOrNull()?.let { prev -> redo = redo + model; undo = undo.dropLast(1); setModel(prev, "Undo") } }
                            Pill("↷", false) { redo.lastOrNull()?.let { nxt -> undo = undo + model; redo = redo.dropLast(1); setModel(nxt, "Redo") } }
                            Drop("Plane", Plane.entries.map { it.name }, Plane.entries.indexOf(plane)) { k ->
                                val pl = Plane.entries[k]; plane = pl; when (pl) { Plane.XY -> camera.top(); Plane.XZ -> camera.front(); Plane.YZ -> camera.right() } }
                            val snaps = listOf(0.25, 0.5, 1.0, 1.5, 3.0)
                            Drop("Snap", snaps.map { "$it m" }, snaps.indexOf(snap).takeIf { it >= 0 }) { snap = snaps[it] }
                            Pill("UCS @ node", false) {
                                val n = sel.nodes.firstOrNull() ?: pending ?: inspN
                                if (n == null) status = "Select a node first (Select tool)" else { ucs = model.node(n).pos; status = "UCS origin at N$n — the work plane passes through it" }
                            }
                            Pill("UCS world", ucs == Vec3(0.0, 0.0, 0.0)) { ucs = Vec3(0.0, 0.0, 0.0); status = "UCS = world origin" }
                        }
                    }
                    Mode.LOADS -> {
                        Strip {
                            Drop("Tap to add", listOf("UDL on members", "Load at nodes", "Wall on beams"), if (wallMode) 2 else if (onMembers) 0 else 1) { k ->
                                onMembers = k != 1; wallMode = k == 2 }
                            val cases = listOf(LoadCase.DL, LoadCase.LL, LoadCase.WL)
                            Drop("Case", listOf("DL dead", "LL live", "WL wind"), cases.indexOf(loadCase).takeIf { it >= 0 }) { loadCase = cases[it] }
                            Drop("Lateral", listOf("Seismic EX + EY (IS 1893)…", "Wind along X (IS 875-3)…", "Wind along Y (IS 875-3)…", "Remove seismic / storey wind")) { k ->
                                if (k == 3) commit(com.structura.core.fem.LateralApply.remove(model), "Seismic and storey wind loads removed") else lateralDlg = k }
                            NumberBox(loadVal) { loadVal = it }
                            Text(if (onMembers) (if (Units.imperial) "kip/ft" else "kN/m") else (if (Units.imperial) "kip" else "kN"), color = Grey, fontSize = 11.sp)
                        }
                        if (wallMode) Strip {
                            Text("t (mm)", color = Grey, fontSize = 11.sp); NumberBox(wallT) { wallT = it }
                            Text("h (m)", color = Grey, fontSize = 11.sp); NumberBox(wallH) { wallH = it }
                            Text("γ 20 kN/m³ brick · lintels get the 60° triangle", color = Grey, fontSize = 11.sp)
                        }
                        Strip {
                            Pill(if (model.selfWeight) "Self-weight ✓" else "Self-weight ✗", model.selfWeight) { commit(model.copy(selfWeight = !model.selfWeight), "Self-weight ${if (!model.selfWeight) "on" else "off"} (IS 875-1)") }
                            Pill("Clear $loadCase", false) { commit(model.copy(nodalLoads = model.nodalLoads.filter { it.case != loadCase }, memberLoads = model.memberLoads.filter { it.case != loadCase },
                                pointLoads = model.pointLoads.filter { it.case != loadCase }), "$loadCase loads cleared") }
                            Pill("▦ Slabs on bays…", false) { slabDialog = com.structura.core.fem.ModelOps.Sel() to null }
                            Pill("Floor / wind / seismic ›", false) { DesignSession.studioPanel = 3; onOpen(Routes.STUDIO) }
                            Text("− = downward (global Z)", color = Grey, fontSize = 11.sp)
                        }
                    }
                    Mode.ANALYSE -> {
                        val views = listOf(ResultView.DEFORMED, ResultView.N, ResultView.VZ, ResultView.MY, ResultView.MZ)
                        Strip {
                            Drop("Result", views.map { it.label }, views.indexOf(view).takeIf { it >= 0 }) { view = views[it] }
                            results?.let { rs -> if (rs.isNotEmpty()) {
                                Drop("Combination", rs.map { it.first.name }, combo.coerceIn(0, rs.size - 1)) { combo = it }
                                Pill("◂", false) { combo = (combo - 1 + rs.size) % rs.size }
                                Pill("▸", false) { combo = (combo + 1) % rs.size }
                            } }
                        }
                    }
                    Mode.DESIGN -> Strip {
                        Pill(if (busy) "Designing…" else "↻ Re-design", false) { if (!busy) { rcc = null; runDesign() } }
                        validation?.let { v -> Pill("Validation ✘${v.errors} ⚠${v.warnings}", v.errors > 0) { showValidation = true } }
                        rcc?.let { r -> Text("RCC ${r.size} · steel ${steel.size} · ✘ ${r.count { !it.ok } + steel.count { !it.ok }}", color = InkB, fontSize = 12.sp) }
                        Pill("PDF", false) { report() }
                        if (model.walls.isNotEmpty()) Drop("Retaining walls", model.walls.map { w -> "W${w.id} ${w.type.label.lowercase()} H ${fmt2(w.height)} m" }) { k ->
                            runCatching { com.structura.core.fem.RetainingWalls.design(model.walls[k]) }.onSuccess { d ->
                                status = d.summary
                                inlineDwg = com.structura.core.drawing.RetainingWallDetailer.detail(d) to { d.report }; dwgFit++
                            }.onFailure { status = "Wall: ${it.message}" }
                        }
                        if (model.stairs.isNotEmpty()) Drop("Staircases", model.stairs.map { st -> "S${st.id} ${st.type.label.substringBefore(" (").lowercase()}" }) { k ->
                            runCatching { com.structura.core.rcc.Staircase.design(model.stairs[k]) }.onSuccess { r ->
                                status = r.summary
                                val dw = com.structura.core.drawing.StairDetailer.detail(r)
                                inlineDwg = dw to { com.structura.core.report.ReportDoc(dw.title, "IS 456 Cl. 33 · SP 34", listOf(com.structura.core.report.ReportDoc.Block.Steps(r.steps),
                                    com.structura.core.report.ReportDoc.Block.Checks(r.checks)) + com.structura.core.report.DrawingFigure.all(dw)) }; dwgFit++
                            }.onFailure { status = "Stair: ${it.message}" }
                        }
                        rcc?.let { r -> Drop("Junction details", listOf("Exterior joint", "Interior joint", "Roof joint", "Column splice", "Footing–column")) { k ->
                            runCatching {
                                val js = com.structura.core.fem.MemberDrawings.junctions(model, r, footings)
                                js.getOrNull(k)?.let { d -> inlineDwg = d to { com.structura.core.report.ReportDoc(d.title, "SP 34 / IS 13920",
                                    com.structura.core.report.DrawingFigure.all(d) + listOf(com.structura.core.report.ReportDoc.Block.Steps(com.structura.core.report.DrawingFigure.notes(d)))) }; dwgFit++ }
                                    ?: run { status = "Junction details need a designed beam and column" }
                            }.onFailure { status = "Junction: ${it.message}" }
                        } }
                        archRes?.let { ar -> Pill("Arch sheet η ${fmt2(ar.maxUtil)} λcr ${fmt2(ar.lambdaCr)} ${if (ar.maxUtil <= 1 && ar.lambdaCr > 1) "✔" else "✘"}", false) {
                            runCatching { com.structura.app.report.PdfExport.share(context, ar.report) }.onFailure { status = "Arch report: ${it.message}" } } }
                        gutterRes?.let { (g, bd) -> Pill("Gutter ${if (g.ok) "✔" else "✘"} ›", false) {
                            inlineDwg = com.structura.core.drawing.GutterDetailer.detail(g, bd) to { com.structura.core.rcc.MemberReports.gutter(g, bd) }; dwgFit++ } }
                    }
                }
            }
            // ---------------- long-press context menu
            ctx?.let { (t, p) ->
                Box(Modifier.offset { androidx.compose.ui.unit.IntOffset(p.x.toInt(), p.y.toInt()) }) {
                    DropdownMenu(true, { ctx = null }) {
                        val mid = t.member; val nid = t.node; val sid = t.slab
                        fun go(f: () -> Unit) = { ctx = null; f() }
                        when {
                            mid != null -> {
                                val mem = model.members.firstOrNull { it.id == mid }
                                Text("  M$mid · ${mem?.section?.name ?: ""} · ${(model.roles[mid] ?: com.structura.core.fem.MemberRole.AUTO).label}", color = Grey, fontSize = 12.sp)
                                DropdownMenuItem({ Text("✎ Edit size, grade, role, releases") }, go { editMem = mid })
                                DropdownMenuItem({ Text("Inspect (forces, design, 3D)") }, go { inspM = mid; inspN = null; inspTab = if (rcc != null) 2 else 0 })
                                DropdownMenuItem({ Text("Detail drawing (SP 34)") }, go {
                                    val rd = rcc?.firstOrNull { it.member == mid }
                                    if (rd != null && mem != null) openDetail(rd, mem) else { status = "Designing…"; runDesign() } })
                                DropdownMenuItem({ Text("Select") }, go { mode = Mode.EDIT; tool = DrawTool.SELECT; sel = sel.copy(members = sel.members + mid) })
                                DropdownMenuItem({ Text("Select all similar") }, go { mode = Mode.EDIT; tool = DrawTool.SELECT; sel = sel.copy(members = sel.members + mid + ModelOps.similar(model, mid)) })
                                DropdownMenuItem({ Text("Add UDL here (${loadCase})") }, go { mode = Mode.LOADS; onMembers = true; wallMode = false; status = "Tap M$mid again to add ${fmt1(num(loadVal))} kN/m" })
                                DropdownMenuItem({ Text("Split at mid-point") }, go { val (m2, n2) = ModelEditor.splitMember(model, mid); commit(m2, "M$mid split at N$n2") })
                                DropdownMenuItem({ Text("Delete") }, go { commit(ModelOps.delete(model, ModelOps.Sel(members = setOf(mid))), "M$mid deleted") })
                            }
                            nid != null -> {
                                Text("  N$nid · ${model.supports.firstOrNull { it.node == nid }?.let { "support" } ?: "free node"}", color = Grey, fontSize = 12.sp)
                                DropdownMenuItem({ Text("Inspect (support, footing)") }, go { inspN = nid; inspM = null; inspTab = 0 })
                                ModelEditor.SupportType.entries.forEach { st -> DropdownMenuItem({ Text("Support: ${st.name.lowercase().replace('_', ' ')}") }, go {
                                    commit(ModelEditor.setSupport(model, nid, st), "N$nid: ${st.name.lowercase()}") }) }
                                footings.firstOrNull { it.node == nid || it.partner == nid }?.let { fd -> DropdownMenuItem({ Text("Footing detail drawing") }, go { openFootingDetail(fd) }) }
                                DropdownMenuItem({ Text("Select") }, go { mode = Mode.EDIT; tool = DrawTool.SELECT; sel = sel.copy(nodes = sel.nodes + nid) })
                                DropdownMenuItem({ Text("Delete node and its members") }, go { commit(ModelOps.delete(model, ModelOps.Sel(nodes = setOf(nid))), "N$nid deleted") })
                            }
                            sid != null -> {
                                DropdownMenuItem({ Text("Inspect slab S$sid") }, go { inspS = sid; inspM = null; inspN = null; if (rcc == null) runDesign() })
                            }
                            else -> {
                                DropdownMenuItem({ Text("Fit view") }, go { camera.fit() })
                                DropdownMenuItem({ Text("Plan (top)") }, go { camera.top() })
                                DropdownMenuItem({ Text("Front elevation") }, go { camera.front() })
                                DropdownMenuItem({ Text("Place an element…") }, go { elemDlg = tpl.kind })
                                DropdownMenuItem({ Text("Find member / node…") }, go { findDlg = true })
                            }
                        }
                    }
                }
            }
            // ---------------- next-step guide
            if (inlineDwg == null && !solid) {
                val next: Pair<String, () -> Unit>? = when {
                    model.members.isEmpty() -> "Start: place an element ▸" to { mode = Mode.EDIT; elemDlg = Elem.COLUMN_RECT }
                    model.memberLoads.isEmpty() && model.nodalLoads.isEmpty() && model.slabs.isEmpty() && model.arch == null -> "Next: add loads ▸" to { mode = Mode.LOADS }
                    results == null -> "Next: analyse ▸" to { mode = Mode.ANALYSE }
                    rcc == null -> "Next: design all members ▸" to { mode = Mode.DESIGN; runDesign() }
                    (validation?.errors ?: 0) > 0 -> "Fix ${validation?.errors} failure(s) — validation list ▸" to { showValidation = true }
                    else -> "Done ✔ — full report ▸" to { report() }
                }
                next?.let { (label, act) ->
                    Box(Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = with(androidx.compose.ui.platform.LocalDensity.current) { stripH.toDp() } + 14.dp)
                        .clip(RoundedCornerShape(16.dp)).background(InkB).clickable(role = Role.Button) { act() }
                        .padding(horizontal = 12.dp, vertical = 7.dp)) { Text(label, color = Paper, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) }
                }
            }
            // ---------------- detail drawing in the same window (over the 3D space)
            inlineDwg?.let { (dwg, rep) ->
                Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(if (dwgBig) 1f else 0.62f)
                    .border(BorderStroke(1.dp, InkB)).background(Paper)) {
                    Row(Modifier.fillMaxWidth().padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(dwg.title, color = InkB, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                        Pill("PDF", false) { runCatching { com.structura.app.report.PdfExport.share(context, rep()) }.onFailure { status = "PDF: ${it.message}" } }
                        Pill("DXF", false) { shareTextFile(context, dwg.title.replace(Regex("[^A-Za-z0-9]+"), "_") + ".dxf", "application/dxf",
                            com.structura.core.drawing.DxfWriter.write(dwg), "Structura AI — ${dwg.title} (DXF R12)") }
                        Pill("Fit", false) { dwgFit++ }
                        Pill(if (dwgBig) "▾" else "▴", false) { dwgBig = !dwgBig }
                        Pill("✕", false) { inlineDwg = null }
                    }
                    Text("SP 34 detailing · pinch to zoom, drag to pan · notes at the bottom", color = Grey, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 10.dp))
                    com.structura.app.ui.drawing.DrawingCanvas(dwg, dwgFit, Modifier.fillMaxWidth().weight(1f))
                }
            }
        }

        // ---------------- inspector
        val islab = inspS?.let { id -> model.slabs.firstOrNull { it.id == id } }
        if (islab != null && inspM == null && inspN == null) Column(Modifier.fillMaxWidth().heightIn(max = if (inspBig) 620.dp else 330.dp).border(BorderStroke(1.dp, InkB)).background(Paper)) {
            val bay = com.structura.core.fem.SlabSystem.bayOf(model, islab)
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("S${islab.id} · slab D ${fmt0(islab.t * 1000)} · " + (bay?.let { "${fmt2(it.lx)} × ${fmt2(it.ly)} m at z ${fmt2(it.z)}" } ?: "not a rectangular bay"),
                    color = InkB, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Pill(if (inspBig) "▾" else "▴", false) { inspBig = !inspBig }
                Pill("✕", false) { inspS = null }
            }
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Kv("Loads", "self-weight ${fmt2(25 * islab.t)} + finishes ${fmt2(islab.finishes)} kN/m² (DL), live ${fmt2(islab.live)} kN/m² (LL), M${fmt0(islab.fck)}")
                bay?.let { b -> Kv("To the beams (Cl. 24.5)", if (b.ly / b.lx > 2) "one-way: w·lx/2 on each long beam" else
                    "short beams w·lx/3 = ${fmt2((25 * islab.t + islab.finishes + islab.live) * b.lx / 3)} kN/m, long beams w·lx/6·(3 − (lx/ly)²) = ${fmt2((25 * islab.t + islab.finishes + islab.live) * com.structura.core.fem.SlabSystem.edgeCoefficient(b.ly, b.lx, b.ly))} kN/m (characteristic)") }
                val cont = com.structura.core.fem.SlabSystem.continuity(model, islab)
                Kv("Edges", cont.joinToString(" · ") { if (it) "continuous" else "discontinuous" })
                val sd = slabDes.firstOrNull { it.slab.id == islab.id }
                if (sd != null) {
                    Text(sd.summary, color = InkB, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    sd.result.top?.let { tp -> if (tp.spacingXNeg > 0 || tp.spacingYNeg > 0) Kv("Top steel", "φ${sd.input.barDia.toInt()} @ ${tp.spacingXNeg.toInt().takeIf { it > 0 } ?: "—"} / ${tp.spacingYNeg.toInt().takeIf { it > 0 } ?: "—"} over continuous edges") }
                    sd.result.checks.forEach { CheckRow(it) }
                } else Text(if (busy) "Designing…" else "Open the Design tab to design the slab", color = Grey, fontSize = 12.sp)
                Strip(pad = false) {
                    Pill("✎ Edit slab", false) { slabDialog = com.structura.core.fem.ModelOps.Sel() to islab }
                    if (sd != null) Pill("Detail drawing ›", true) {
                        DesignSession.slabInput = sd.input; DesignSession.slabResult = sd.result; DesignSession.slabContinuity = sd.continuous; DesignSession.drawingKind = "slab"
                        inlineDwg = com.structura.app.ui.drawing.drawingFor("slab"); dwgFit++
                    }
                    Pill("🗑 Delete slab", false) { commit(model.copy(slabs = model.slabs.filter { it.id != islab.id }), "S${islab.id} deleted"); inspS = null }
                }
            }
        }
        val im = inspM?.let { id -> model.members.firstOrNull { it.id == id } }
        val inode = inspN?.let { id -> model.nodes.firstOrNull { it.id == id } }
        if (im != null || inode != null) Column(Modifier.fillMaxWidth().heightIn(max = if (inspBig) 620.dp else 330.dp).border(BorderStroke(1.dp, InkB)).background(Paper)) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                val title = if (im != null) {
                    val len = (model.node(im.j).pos - model.node(im.i).pos).length
                    val kind = rcc?.firstOrNull { it.member == im.id }?.kind ?: if (im.id in ModelOps.columns(model)) "Column" else if (im.id in ModelOps.beams(model)) "Beam" else "Member"
                    "M${im.id} · $kind · ${im.section.name} · ${im.material.name} · ${fmt2(len)} m"
                } else "N${inode!!.id} · (${fmt2(inode.x)}, ${fmt2(inode.y)}, ${fmt2(inode.z)}) m"
                Text(title, color = InkB, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, modifier = Modifier.weight(1f), maxLines = 1)
                Pill(if (inspBig) "▾" else "▴", false) { inspBig = !inspBig }
                Pill("✕", false) { inspM = null; inspN = null }
            }
            if (im != null) {
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Properties", "Forces", "Design", "3D", "Drawing").forEachIndexed { k, t -> Pill(t, inspTab == k) { inspTab = k; if (k >= 2 && rcc == null) runDesign()
                        if (k == 4) rcc?.firstOrNull { it.member == im.id }?.let { openDetail(it, im) } ?: run {
                            val sec = steelDet?.sections?.get(im.id)
                            val c = steelDet?.cleats?.firstOrNull { it.member == im.id }; val b = steelDet?.bases?.firstOrNull { it.member == im.id }
                            when {
                                sec != null && b != null -> { inlineDwg = com.structura.core.drawing.SteelDetailer.basePlate(b, sec) to { com.structura.core.rcc.MemberReports.steelBasePlate(b, sec) }; dwgFit++ }
                                sec != null && c != null -> { inlineDwg = com.structura.core.drawing.SteelDetailer.cleat(c, sec) to { com.structura.core.rcc.MemberReports.steelCleat(c, sec) }; dwgFit++ }
                                else -> { status = "Design the member first — Design tab" }
                            }
                            Unit
                        } } }
                }
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    when (inspTab) {
                        0 -> {
                            Strip(pad = false) {
                                val roles = com.structura.core.fem.MemberRole.entries
                                Drop("Role", roles.map { it.label }, roles.indexOf(model.roles[im.id] ?: com.structura.core.fem.MemberRole.AUTO)) { k ->
                                    commit(ModelOps.setRole(model, setOf(im.id), roles[k]).let { if (roles[k] != com.structura.core.fem.MemberRole.LINTEL) it.copy(sunshades = it.sunshades - im.id) else it }, "M${im.id}: ${roles[k].label}") }
                                val betas = listOf(0.0, 90.0)
                                Drop("Section β", listOf("0°", "90° (rotate)"), betas.indexOf(im.betaDeg).takeIf { it >= 0 }) { k ->
                                    commit(model.copy(members = model.members.map { if (it.id == im.id) it.copy(betaDeg = betas[k]) else it }), "M${im.id}: section rotated to β = ${betas[k].toInt()}°") }
                                if (im.id in ModelOps.beams(model)) {
                                    val pjs = listOf(0.0, 0.45, 0.6, 0.75, 0.9, 1.2)
                                    val cur = model.sunshades[im.id] ?: 0.0
                                    Drop("Sunshade", listOf("None", "450 mm", "600 mm", "750 mm", "900 mm", "1200 mm"), pjs.indexOfFirst { kotlin.math.abs(it - cur) < 1e-6 }.takeIf { it >= 0 }) { k ->
                                        commit(ModelOps.setSunshade(model, setOf(im.id), pjs[k]), if (k == 0) "M${im.id}: sunshade removed" else "M${im.id}: lintel + sunshade ${fmt0(pjs[k] * 1000)} mm") }
                                }
                            }
                            model.sunshades[im.id]?.let { pj ->
                                val ss = remember(pj, im.section) { com.structura.core.rcc.Sunshade.design(pj * 1000, im.section.b * 1000, RccModelDesign.fck(im.material) ?: 25.0) }
                                Kv("Sunshade", ss.summary)
                                Pill("Sunshade detail ›", true) {
                                    inlineDwg = com.structura.core.drawing.SunshadeDetailer.detail(ss, im.section.b * 1000, im.section.h * 1000) to {
                                        com.structura.core.rcc.MemberReports.sunshade(ss, im.section.b * 1000, im.section.h * 1000, "M${im.id}") }; dwgFit++ }
                            }
                            Kv("Nodes", "N${im.i} → N${im.j}")
                            Strip(pad = false) {
                                Text("Length ${fmtL((model.node(im.j).pos - model.node(im.i).pos).length)}", color = InkB, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                Pill("✎ Edit length", false) { lenEdit = im.id }
                            }
                            Kv("Section", "${im.section.name} (b ${fmt0(im.section.b * 1000)}, h ${fmt0(im.section.h * 1000)} mm, A ${fmt0(im.section.a * 1e6)} mm²)")
                            Pill("✎ Edit size, grade, role, releases", true) { editMem = im.id }
                            Kv("Material", "${im.material.name} · E ${fmt0(im.material.e / 1000)} MPa · γ ${fmt1(im.material.gamma)} kN/m³")
                            Strip(pad = false) {
                                Pill("▭ Change section", false) { opSel = ModelOps.Sel(members = setOf(im.id)); op = EditOp.SECTION }
                                Pill("Hinge i", im.hingeI) { commit(ModelEditor.updateMember(model, im.id) { it.copy(hingeI = !it.hingeI) }, "M${im.id} hinge at i") }
                                Pill("Hinge j", im.hingeJ) { commit(ModelEditor.updateMember(model, im.id) { it.copy(hingeJ = !it.hingeJ) }, "M${im.id} hinge at j") }
                                Pill("Truss", im.truss) { commit(ModelEditor.updateMember(model, im.id) { it.copy(truss = !it.truss) }, "M${im.id} truss toggled") }
                            }
                            val ml = model.memberLoads.filter { it.member == im.id } + emptyList()
                            Kv("Loads", if (ml.isEmpty()) "none" else ml.joinToString { "${it.case} ${fmt1(it.w)} kN/m" })
                            Strip(pad = false) {
                                Pill("⧉ Copy", false) { opSel = ModelOps.Sel(members = setOf(im.id)); op = EditOp.COPY }
                                Pill("⇄ Move", false) { opSel = ModelOps.Sel(members = setOf(im.id)); op = EditOp.MOVE }
                                Pill("⫶ Divide", false) { opSel = ModelOps.Sel(members = setOf(im.id)); op = EditOp.SPLIT }
                                if (ml.isNotEmpty()) Pill("Clear loads", false) { commit(ModelEditor.clearLoadsOnMember(model, im.id), "Loads on M${im.id} cleared") }
                                Pill("🗑 Delete", false) { commit(ModelEditor.deleteMember(model, im.id), "M${im.id} deleted"); inspM = null }
                            }
                        }
                        1 -> {
                            val rs = results
                            if (rs == null) Text(analysisError ?: "Analysing…", color = Grey, fontSize = 12.sp) else {
                                val e = remember(im.id, rs) { RccModelDesign.envelope(im.id, rs) }
                                Text("Envelope over ${rs.size} combinations (IS 456 Table 18 / IS 875-5)", color = Grey, fontSize = 11.sp)
                                Kv("Axial compression", "${fmt1(e.comp)} kN  (${e.govN})")
                                Kv("Axial tension", "${fmt1(e.tens)} kN")
                                Kv("Shear Vz / Vy", "${fmt1(e.vz)} / ${fmt1(e.vy)} kN  (${e.govV})")
                                Kv("Moment My +sagging", "${fmt1(e.myPos)} kN·m")
                                Kv("Moment My −hogging", "${fmt1(e.myNeg)} kN·m  (${e.govMy})")
                                Kv("Moment Mz (minor)", "${fmt1(e.mz)} kN·m")
                                Kv("Torsion", "${fmt1(e.mt)} kN·m")
                                shown?.let { (c, r) -> val d = r.deformedShape(im.id, 1.0, 12); val z = r.deformedShape(im.id, 0.0, 12)
                                    Kv("Max displacement (${c.name})", "${fmt1(d.indices.maxOf { (d[it] - z[it]).length } * 1000)} mm") }
                            }
                        }
                        3 -> {
                            if (rcc == null) Text(if (busy) "Designing…" else "Design not ready", color = Grey, fontSize = 12.sp)
                            else {
                                val scene = remember(model, rcc, footings, steelDet, im.id) { ModelScenes.build(model, rcc, footings, setOf(im.id), steelDet = steelDet) }
                                com.structura.app.ui.viz.SceneView(scene, Modifier.fillMaxWidth().height(300.dp), mono = true)
                            }
                        }
                        else -> {
                            val rd = rcc?.firstOrNull { it.member == im.id }
                            val sd = steel.firstOrNull { it.member == im.id }
                            when {
                                rcc == null -> Text(if (busy) "Designing…" else "Tap ↻ to design", color = Grey, fontSize = 12.sp)
                                rd != null -> {
                                    Text(rd.summary, color = InkB, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    if (rd.kind == "Beam") { Kv("Bottom (sagging)", rd.bottom); Kv("Top (hogging)", rd.top); Kv("Stirrups", rd.stirrups); Kv("l/d basis", rd.support) }
                                    rd.checks.forEach { CheckRow(it) }
                                    Strip(pad = false) {
                                        Pill("Detail drawing ›", true) { openDetail(rd, im) }
                                        if (rd.kind != "Column" && rd.kind != "Raking") Pill("Full beam design ›", false) { DesignSession.prefill = DesignSession.Prefill(rd.b, rd.d, rd.span, max(rd.mu, rd.muHog), rd.vu); onOpen(Routes.RCC_BEAM) }
                                        else Pill("Column designer ›", false) { onOpen(Routes.RCC_COLUMN) }
                                    }
                                }
                                sd != null -> {
                                    Text("Steel ${sd.section} ${sd.grade} · η ${fmt2(sd.utilisation)} (${sd.combination}) ${if (sd.ok) "✔" else "✘"}", color = InkB, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                    val sec = steelDet?.sections?.get(im.id)
                                    val conns = steelDet?.cleats?.filter { it.member == im.id }.orEmpty()
                                    val bases = steelDet?.bases?.filter { it.member == im.id }.orEmpty()
                                    if (sec != null && (conns.isNotEmpty() || bases.isNotEmpty())) {
                                        Text("Connections — IS 800 / SP 6(1)", color = InkB, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                        conns.forEach { c -> Kv("End N${c.node}", c.summary); Pill("Cleat detail N${c.node} ›", true) {
                                            inlineDwg = com.structura.core.drawing.SteelDetailer.cleat(c, sec) to { com.structura.core.rcc.MemberReports.steelCleat(c, sec) }; dwgFit++ } }
                                        bases.forEach { b -> Kv("Base N${b.node}", b.summary); Pill("Base plate detail ›", true) {
                                            inlineDwg = com.structura.core.drawing.SteelDetailer.basePlate(b, sec) to { com.structura.core.rcc.MemberReports.steelBasePlate(b, sec) }; dwgFit++ } }
                                    }
                                    sd.result.checks.forEach { CheckRow(it) }
                                    (conns.flatMap { it.checks } + bases.flatMap { it.checks }).forEach { CheckRow(it) }
                                    Pill("Steel designer ›", false) { onOpen(Routes.STEEL) }
                                }
                                else -> Text("Not designed: use a rectangular RCC section (M-grade) or an IS 808 / hollow steel section.", color = Grey, fontSize = 12.sp)
                            }
                        }
                    }
                }
            } else if (inode != null) {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val now = ModelEditor.supportType(model, inode.id)
                    Strip(pad = false) {
                        val st = ModelEditor.SupportType.entries
                        Drop("Support", st.map { it.name.lowercase().replace('_', ' ') }, st.indexOf(now)) { k -> commit(ModelEditor.setSupport(model, inode.id, st[k]), "N${inode.id}: ${st[k].name.lowercase()}") }
                    }
                    if (model.supports.any { it.node == inode.id }) {
                        val spec = model.footings[inode.id] ?: com.structura.core.fem.FootingSpec()
                        Strip(pad = false) {
                            val ft = com.structura.core.fem.FootingType.entries.filter { it != com.structura.core.fem.FootingType.COMBINED }
                            Drop("Footing", ft.map { it.label }, ft.indexOf(spec.type).takeIf { it >= 0 }) { k -> commit(ModelOps.setFootings(model, setOf(inode.id), spec.copy(type = ft[k])), "N${inode.id}: ${ft[k].label}") }
                            val sbcs = listOf(100.0, 150.0, 200.0, 250.0, 300.0, 400.0)
                            Drop("SBC", sbcs.map { "${fmt0(it)} kN/m²" }, sbcs.indexOf(spec.sbc).takeIf { it >= 0 }) { k -> commit(ModelOps.setFootings(model, setOf(inode.id), spec.copy(sbc = sbcs[k])), "N${inode.id}: SBC ${fmt0(sbcs[k])}") }
                            val dfs = listOf(1.0, 1.2, 1.5, 1.8, 2.0, 2.5, 3.0)
                            Drop("Founding depth", dfs.map { "$it m" }, dfs.indexOf(spec.depthBelow).takeIf { it >= 0 }) { k -> commit(ModelOps.setFootings(model, setOf(inode.id), spec.copy(depthBelow = dfs[k])), "N${inode.id}: founded ${dfs[k]} m below") }
                            Pill("All supports…", false) { opSel = ModelOps.Sel(nodes = setOf(inode.id)); op = EditOp.FOOTING }
                        }
                        val fd = footings.firstOrNull { it.node == inode.id || it.partner == inode.id }
                        if (fd != null) {
                            Text(fd.summary, color = InkB, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Pill("Footing detail drawing ›", true) { openFootingDetail(fd) }
                            fd.checks.forEach { CheckRow(it) }
                        } else Text(if (rcc == null) "Open Design to size the footing" else "—", color = Grey, fontSize = 12.sp)
                        if (spec.type == com.structura.core.fem.FootingType.COMBINED) Kv("Combined with", "N${spec.partner}")
                        Text("Combined footing: Edit → Select two support nodes → ▦ Footing → Combined", color = Grey, fontSize = 11.sp)
                    }
                    val nl = model.nodalLoads.filter { it.node == inode.id }
                    Kv("Loads", if (nl.isEmpty()) "none" else nl.joinToString { "${it.case} (${fmt1(it.values[0])}, ${fmt1(it.values[1])}, ${fmt1(it.values[2])}) kN" })
                    shown?.let { (c, r) ->
                        r.nodeDisplacements[inode.id]?.let { d -> Kv("Displacement (${c.name})", "ux ${fmt2(d[0] * 1000)}, uy ${fmt2(d[1] * 1000)}, uz ${fmt2(d[2] * 1000)} mm") }
                        r.reactions[inode.id]?.let { f -> Kv("Reaction", "Fx ${fmt1(f[0])}, Fy ${fmt1(f[1])}, Fz ${fmt1(f[2])} kN; Mx ${fmt1(f[3])}, My ${fmt1(f[4])}, Mz ${fmt1(f[5])} kN·m") }
                    }
                    Strip(pad = false) {
                        Pill("✎ Coordinates", false) { coordEdit = inode.id }
                        Pill("⇄ Move", false) { opSel = ModelOps.Sel(nodes = setOf(inode.id)); op = EditOp.MOVE }
                        if (nl.isNotEmpty()) Pill("Clear loads", false) { commit(ModelEditor.clearLoadsAtNode(model, inode.id), "Loads at N${inode.id} cleared") }
                        Pill("🗑 Delete", false) { commit(ModelEditor.deleteNode(model, inode.id), "N${inode.id} deleted"); inspN = null }
                    }
                }
            }
        }

        // ---------------- status line
        Row(Modifier.fillMaxWidth().border(BorderStroke(1.dp, Hair)).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            val base = when {
                busy -> "Working…"
                status.isNotEmpty() -> status
                analysisError != null -> analysisError!!
                results != null -> "Analysed: ${results!!.size} combinations · ΣF residual ${"%.0e".format(results!!.maxOf { (_, r) -> r.equilibriumError.maxOf { abs(it) } })} kN"
                else -> "Analysing…"
            }
            Text(base, color = InkB, fontFamily = FontFamily.Monospace, fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
            validation?.let { v -> Text("✘${v.errors} ⚠${v.warnings}", color = InkB, fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { showValidation = true }.padding(start = 8.dp)) }
        }
    }

    if (gridDlg) GridDialog(onDismiss = { gridDlg = false }) { g, gen, spec ->
        gridDlg = false
        if (gen) {
            commit(com.structura.core.fem.Grids.frame(g, spec, plinth = g.levels.size > 2 && g.levels[1] < 1.2, model.title.ifBlank { "Grid frame" }),
                "Frame from grid: ${g.xs.size} × ${g.ys.size} lines, ${g.levels.size - 1} storey(s) — columns, beams, plinth beams, supports and footings")
            mode = Mode.MODEL; camera.iso(); camera.fit()
        } else {
            commit(model.copy(grids = g), "Grid ${g.xs.size} × ${g.ys.size}, ${g.levels.size} levels — taps snap to grid lines within 0.4 m")
            mode = Mode.EDIT; camera.top(); plane = Plane.XY
        }
    }
    if (directDlg) DirectDialog(pending?.let { id -> model.nodes.firstOrNull { it.id == id }?.pos }, plane, onDismiss = { directDlg = false }) { target ->
        directDlg = false
        if (tool != DrawTool.MEMBER && tool != DrawTool.ELEMENT) tool = DrawTool.MEMBER
        val keep = ortho; ortho = false
        onEditTap(TapInfo(null, null, target))
        ortho = keep
    }
    if (findDlg) FindDialog(onDismiss = { findDlg = false }) { q ->
        findDlg = false
        val k = q.trim().uppercase()
        val n = k.drop(1).toIntOrNull()
        when {
            k.startsWith("M") && n != null && model.members.any { it.id == n } -> { inspM = n; inspN = null; inspTab = if (rcc != null) 2 else 0; sel = ModelOps.Sel(members = setOf(n)); status = "M$n" }
            k.startsWith("N") && n != null && model.nodes.any { it.id == n } -> { inspN = n; inspM = null; sel = ModelOps.Sel(nodes = setOf(n)); status = "N$n" }
            else -> {
                val hits = model.members.filter { it.section.name.uppercase().contains(k) || (model.roles[it.id]?.label?.uppercase()?.contains(k) == true) }.map { it.id }.toSet()
                if (hits.isNotEmpty()) { mode = Mode.EDIT; tool = DrawTool.SELECT; sel = ModelOps.Sel(members = hits); status = "${hits.size} member(s) match \"$q\" — selected" }
                else status = "Nothing matches \"$q\" (try M12, N5, ISMB 300, 300x450, Lintel)"
            }
        }
    }
    editMem?.let { id -> model.members.firstOrNull { it.id == id }?.let { mem ->
        MemberEditDialog(mem, model.roles[id] ?: com.structura.core.fem.MemberRole.AUTO, onDismiss = { editMem = null }) { m2, role ->
            commit(ModelOps.setRole(model.copy(members = model.members.map { if (it.id == id) m2 else it }), setOf(id), role), "M$id: ${m2.section.name}, ${role.label}")
            editMem = null
        }
    } }
    elemDlg?.let { kind -> ElementDialog(if (tpl.kind == kind) tpl else ElemTpl(kind), onDismiss = { elemDlg = null }) { t2 ->
        tpl = t2; elemDlg = null; tool = DrawTool.ELEMENT; pending = null; pendingPt = null; mode = Mode.EDIT
        status = "${t2.kind.label}: ${t2.kind.hint}"
        if (t2.kind.place == Place.BAY || t2.kind.place == Place.STAIR || t2.kind == Elem.COLUMN_RECT || t2.kind == Elem.COLUMN_CIRC || t2.kind == Elem.STEEL_COLUMN || t2.kind.place == Place.TWO_POINT) { camera.top(); plane = Plane.XY }
    } }
    lateralDlg?.let { kind -> LateralDialog(kind, onDismiss = { lateralDlg = null }) { fn ->
        runCatching { fn(model) }.onSuccess { a -> commit(a.model, a.message) }.onFailure { status = "Lateral: ${it.message}" }
        lateralDlg = null
    } }
    if (godownDlg) GodownDialog(onDismiss = { godownDlg = false }) { inp ->
        runCatching { commit(com.structura.core.fem.Godown.build(inp), "Godown ${fmt1(inp.span)} × ${fmt1(inp.bays * inp.bay)} m: ${inp.bays + 1} frames, arch roof rise ${fmt2(inp.span / inp.riseRatio)} m on gutter beams") }
            .onFailure { status = "Godown: ${it.message}" }
        godownDlg = false; mode = Mode.MODEL; solid = true; camera.iso()
    }
    slabDialog?.let { (sSel, editing) ->
        SlabDialog(model, sSel, editing, ucs.z, onDismiss = { slabDialog = null }) { m2, msg -> commit(m2, msg); slabDialog = null }
    }
    lpDoc?.let { doc ->
        LaserPlanDialog(doc, onDismiss = { lpDoc = null }) { o, how ->
            runCatching {
                when (how) {
                    2 -> { commit(model.copy(cad = model.cad + doc.cad), "LaserPlan drawing: ${doc.cad.size} entities on the CAD layer"); showCad = true }
                    else -> {
                        val fr = com.structura.core.plan.LaserPlanImport.toFrame(doc, o)
                        val m2 = if (how == 1 && model.nodes.isNotEmpty()) ModelOps.append(model, fr.model, Vec3(model.nodes.maxOf { it.x } + 5.0, 0.0, 0.0)).first else fr.model
                        commit(m2, "LaserPlan → frame: " + fr.notes.joinToString(" · "))
                        mode = Mode.MODEL; camera.iso(); showCad = true; dims = true
                    }
                }
            }.onFailure { status = "LaserPlan: ${it.message}" }
            lpDoc = null
        }
    }
    dimEdit?.let { d ->
        DimensionDialog(d, model, onDismiss = { dimEdit = null }) { m2, msg -> commit(m2, msg); dimEdit = null }
    }
    lenEdit?.let { id ->
        model.members.firstOrNull { it.id == id }?.let { mem -> LengthDialog(mem, model, onDismiss = { lenEdit = null }) { m2, msg -> commit(m2, msg); lenEdit = null } } ?: run { lenEdit = null }
    }
    coordEdit?.let { id ->
        model.nodes.firstOrNull { it.id == id }?.let { n -> CoordDialog(n, onDismiss = { coordEdit = null }) { p ->
            commit(ModelOps.merge(ModelEditor.moveNode(model, id, p)), "N$id moved to (${fmtL(p.x)}, ${fmtL(p.y)}, ${fmtL(p.z)})"); coordEdit = null } } ?: run { coordEdit = null }
    }

    op?.let { o ->
        EditOpDialog(o, model, opSel, onDismiss = { op = null }) { m2, newSel, msg -> commit(m2, msg); if (mode == Mode.EDIT) newSel?.let { sel = it }; op = null }
    }

    sheet?.let { p ->
        ModalBottomSheet(onDismissRequest = { sheet = null }, containerColor = Paper) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.Bottom) {
                    Text("${p.no}  ", color = Grey, fontFamily = FontFamily.Monospace, fontSize = 14.sp)
                    Text(p.title, color = InkB, fontWeight = FontWeight.SemiBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                    Text(p.codes, color = Grey, fontSize = 11.sp)
                }
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Phase.entries.forEach { q -> Pill("${q.no} ${q.label}", q == p) { sheet = q } }
                }
                tools(p).forEach { t ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button) { sheet = null; if (t.panel != 0) DesignSession.studioPanel = t.panel; onOpen(t.route) }
                        .border(BorderStroke(1.dp, Hair), RoundedCornerShape(10.dp)).padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) { Text(t.label, color = InkB, fontSize = 15.sp); Text(t.note, color = Grey, fontSize = 11.sp) }
                        Text("›", color = InkB, fontSize = 20.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }

    if (showValidation) ModalBottomSheet(onDismissRequest = { showValidation = false }, containerColor = Paper) {
        Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Validation — model, analysis and member design", color = InkB, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
            val v = validation
            if (v == null) Text(if (busy) "Designing…" else "Open the Design tab to run the design and validation.", color = Grey, fontSize = 13.sp)
            else {
                Text("${v.errors} error(s) · ${v.warnings} warning(s) · tap an item to show the member", color = Grey, fontSize = 12.sp)
                v.items.forEach { it2 ->
                    val mark = when (it2.level) { Validation.Level.ERROR -> "✘"; Validation.Level.WARN -> "⚠"; Validation.Level.INFO -> "ℹ"; Validation.Level.OK -> "✔" }
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).border(BorderStroke(1.dp, if (it2.level == Validation.Level.ERROR) InkB else Hair), RoundedCornerShape(8.dp))
                        .clickable { it2.member?.let { m -> inspM = m; inspN = null; inspTab = 2; showValidation = false } }.padding(10.dp)) {
                        Text(mark, color = InkB, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                        Column(Modifier.weight(1f)) {
                            Text(it2.topic, color = InkB, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                            Text(it2.message, color = InkB, fontSize = 12.sp)
                            if (it2.clause.isNotEmpty()) Text(it2.clause, color = Grey, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

private fun num(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0

/** Length in the display unit (m or ft) with the unit. */
private fun fmtL(m: Double) = String.format(java.util.Locale.US, "%.3f %s", m / Units.len, if (Units.imperial) "ft" else "m")
private fun showL(m: Double) = String.format(java.util.Locale.US, "%.3f", m / Units.len)

@Composable
private fun SlabDialog(model: FrameModel, sel: ModelOps.Sel, editing: com.structura.core.fem.SlabSpec?, levelZ: Double, onDismiss: () -> Unit, onApply: (FrameModel, String) -> Unit) {
    val S = com.structura.core.fem.SlabSystem
    var t by remember { mutableStateOf(fmt0((editing?.t ?: 0.15) * 1000)) }
    var ll by remember { mutableStateOf((editing?.live ?: 2.0).toString()) }
    var ff by remember { mutableStateOf((editing?.finishes ?: 1.0).toString()) }
    var fck by remember { mutableStateOf(fmt0(editing?.fck ?: 25.0)) }
    var scope by remember { mutableStateOf(if (!sel.isEmpty) 0 else 2) }
    val levels = remember(model) { model.nodes.map { it.z }.sorted().fold(ArrayList<Double>()) { a, z -> if (a.isEmpty() || z - a.last() > 0.01) a += z; a } }
    var lvl by remember { mutableStateOf(levels.lastOrNull() ?: 0.0) }
    val bays = remember(model, scope, lvl, sel) {
        when (scope) { 0 -> S.baysInSelection(model, sel); 1 -> S.bays(model, lvl); else -> S.bays(model) }.filter { it.z > levels.first() + 0.01 || levels.size == 1 }
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing != null) "Slab S${editing.id}" else "Slabs on beam bays") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (editing == null) {
                    listOf("Bays enclosed by the selection", "All bays at one level", "All bays above the lowest level").forEachIndexed { k, l ->
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.RadioButton(scope == k, { scope = k }); Text(l, fontSize = 13.sp) } }
                    if (scope == 1) Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        levels.forEach { z -> androidx.compose.material3.FilterChip(kotlin.math.abs(z - lvl) < 0.01, { lvl = z }, { Text("z ${fmt2(z)}") }) } }
                    Text("${bays.size} rectangular bay(s) found (four beams, corner nodes, horizontal).", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    if (bays.isNotEmpty()) {
                        val sug = remember(bays, ll, ff, fck) { S.suggestThickness(bays, num(ll), num(ff), num(fck).takeIf { it > 0 } ?: 25.0) }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Least D passing deflection and strength for the largest bay (all edges discontinuous): ${fmt0(sug)} mm  ", fontSize = 12.sp, modifier = Modifier.weight(1f))
                            androidx.compose.material3.TextButton(onClick = { t = fmt0(sug) }) { Text("Use") }
                        }
                    }
                }
                @Composable fun f(l: String, v: String, set: (String) -> Unit) = androidx.compose.material3.OutlinedTextField(v, set, label = { Text(l) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                f("Thickness D (mm) — l/d per Cl. 24.1 (two-way ≈ lx/35 … lx/40)", t) { t = it }
                f("Live load (kN/m²) — IS 875-2 Table 1: residential 2.0, office 2.5–4.0, roof 1.5", ll) { ll = it }
                f("Finishes (kN/m²) — floor finish ≈ 1.0", ff) { ff = it }
                f("Concrete grade fck (MPa)", fck) { fck = it }
                Text("Slab self-weight 25·D + finishes go to the beams as DL and the live load as LL by the 45° rule (IS 456 Cl. 24.5). Each slab is designed to Annex D with its edge condition from the neighbouring slabs.", color = Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val tt = num(t).coerceAtLeast(75.0) / 1000; val l = num(ll); val fi = num(ff); val fc = num(fck).takeIf { it > 0 } ?: 25.0
            if (editing != null) onApply(model.copy(slabs = model.slabs.map { if (it.id == editing.id) it.copy(t = tt, live = l, finishes = fi, fck = fc) else it }), "S${editing.id} updated")
            else if (bays.isEmpty()) onDismiss()
            else onApply(S.addSlabs(model, bays, tt, l, fi, fc), "${bays.size} slab(s) added, D ${fmt0(tt * 1000)} mm, LL ${fmt2(l)} kN/m²")
        }) { Text(if (editing != null) "Apply" else "Add slabs") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Seismic (kind 0) or wind along X / Y (kind 1 / 2) parameters as drop-downs. */
@Composable
private fun LateralDialog(kind: Int, onDismiss: () -> Unit, onApply: ((com.structura.core.fem.FrameModel) -> com.structura.core.fem.LateralApply.Applied) -> Unit) {
    val zones = listOf("II (0.10)" to 0.10, "III (0.16)" to 0.16, "IV (0.24)" to 0.24, "V (0.36)" to 0.36); var zone by remember { mutableStateOf(1) }
    val soils = com.structura.core.fem.Seismic.Soil.entries; var soil by remember { mutableStateOf(1) }
    val imps = listOf(1.0, 1.2, 1.5); var imp by remember { mutableStateOf(0) }
    val rs = listOf("3 — OMRF" to 3.0, "4 — masonry infilled / IMRF" to 4.0, "5 — SMRF" to 5.0); var r by remember { mutableStateOf(2) }
    val eccs = listOf(0.0, 0.05, -0.05); var ecc by remember { mutableStateOf(1) }
    val vbs = listOf(33.0, 39.0, 44.0, 47.0, 50.0, 55.0); var vb by remember { mutableStateOf(2) }
    var terrain by remember { mutableStateOf(1) }
    val cfs = listOf(1.0, 1.2, 1.3, 1.4); var cf by remember { mutableStateOf(1) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (kind == 0) "Seismic — IS 1893 (Part 1) static" else "Wind along ${if (kind == 1) "X" else "Y"} — IS 875 (Part 3)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (kind == 0) {
                    Drop("Zone", zones.map { it.first }, zone) { zone = it }
                    Drop("Soil", soils.map { it.label }, soil) { soil = it }
                    Drop("Importance I", imps.map { "$it" }, imp) { imp = it }
                    Drop("Response reduction R", rs.map { it.first }, r) { r = it }
                    Drop("Accidental eccentricity", listOf("none", "+5 %", "−5 %"), ecc) { ecc = it }
                    Text("VB = Ah·W with W = DL + 0.25 LL (Table 10), Ta = 0.075 h^0.75; EX and EY combined 100 % + 30 % (Cl. 6.3.4.1). Junagadh is zone III.", color = Grey, fontSize = 12.sp)
                } else {
                    Drop("Basic wind speed Vb", vbs.map { "${it.toInt()} m/s" }, vb) { vb = it }
                    Drop("Terrain category", (1..4).map { "$it" }, terrain) { terrain = it }
                    Drop("Force coefficient Cf", cfs.map { "$it" }, cf) { cf = it }
                    Text("Storey forces F = Cf·pd·B·h with pd = max(Kd·Ka·Kc, 0.7)·0.6Vz² (Cl. 7.2, 7.4.2), reversed ± in the combinations. Junagadh Vb = 44 m/s (Annex A).", color = Grey, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            if (kind == 0) onApply { m -> com.structura.core.fem.LateralApply.seismic(m, zones[zone].second, soils[soil], imps[imp], rs[r].second, eccs[ecc]) }
            else onApply { m -> com.structura.core.fem.LateralApply.wind(m, vbs[vb], terrain + 1, cfs[cf], kind - 1) }
        }) { Text("Apply") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun GodownDialog(onDismiss: () -> Unit, onApply: (com.structura.core.fem.Godown.Input) -> Unit) {
    val spans = listOf(9.0, 12.0, 15.0, 18.0, 21.0, 24.0); var span by remember { mutableStateOf(1) }
    val bayN = listOf(3, 4, 5, 6, 8, 10, 12); var nb by remember { mutableStateOf(3) }
    val bays = listOf(4.0, 4.5, 5.0, 6.0); var bay by remember { mutableStateOf(2) }
    val eaves = listOf(4.5, 5.0, 6.0, 7.0, 8.0); var ev by remember { mutableStateOf(2) }
    val rises = listOf(4.0, 5.0, 6.0, 8.0); var rr by remember { mutableStateOf(1) }
    val cols = listOf(0.23 to 0.45, 0.3 to 0.45, 0.3 to 0.6, 0.4 to 0.6); var cs by remember { mutableStateOf(1) }
    val sbcs = listOf(100.0, 150.0, 200.0, 250.0, 300.0); var sb by remember { mutableStateOf(2) }
    var tied by remember { mutableStateOf(false) }
    var walls by remember { mutableStateOf(true) }
    var posts by remember { mutableStateOf(true) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Godown — self-supporting arch roof") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Drop("Span", spans.map { "${fmt1(it)} m" }, span) { span = it }
                Drop("Bays", bayN.map { "$it" }, nb) { nb = it }
                Drop("Bay spacing", bays.map { "${fmt1(it)} m" }, bay) { bay = it }
                Drop("Eaves height", eaves.map { "${fmt1(it)} m" }, ev) { ev = it }
                Drop("Arch rise", rises.map { "span / ${it.toInt()}" }, rr) { rr = it }
                Drop("Columns", cols.map { "${fmt0(it.first * 1000)} × ${fmt0(it.second * 1000)}" }, cs) { cs = it }
                Drop("SBC", sbcs.map { "${fmt0(it)} kN/m²" }, sb) { sb = it }
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(tied, { tied = it }); Text("  tie rods at the springing (no thrust on the gutters)", fontSize = 13.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(walls, { walls = it }); Text("  230 mm masonry walls on plinth beams", fontSize = 13.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(posts, { posts = it }); Text("  RCC wind posts in the gables (≤ 3.5 m, gable wind IS 875-3)", fontSize = 13.sp) }
                Text("RCC columns on both long sides, 450 × 600 gutter beams at the eaves with a 300 × 250 gutter channel, gable tie beams, plinth beams, isolated footings 1.5 m deep. " +
                    "The arch (IS 875-2 curved-roof live load, two-hinged thrust wL²/8h) rests on the gutters; check the sheet itself in Roof ▸ Arch roof.", color = Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            onApply(com.structura.core.fem.Godown.Input(span = spans[span], bays = bayN[nb], bay = bays[bay], eaves = eaves[ev], riseRatio = rises[rr], tied = tied, walls = walls,
                column = cols[cs], sbc = sbcs[sb], gablePosts = posts))
        }) { Text("Build godown") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LaserPlanDialog(doc: com.structura.core.plan.LaserPlanImport.Doc, onDismiss: () -> Unit, onApply: (com.structura.core.plan.LaserPlanImport.Options, Int) -> Unit) {
    val f = remember { mutableStateMapOf("colB" to "230", "colD" to "450", "beamB" to "230", "beamD" to "450", "plB" to "230", "plD" to "300",
        "span" to "5.0", "llF" to "2.0", "llR" to "1.5", "sbc" to "200", "fck" to "25", "depth" to "1.5") }
    var how by remember { mutableStateOf(0) }
    var plinth by remember { mutableStateOf(true) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("LaserPlan survey → structure") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("${doc.name}: ${doc.rooms.size} rooms on ${doc.floors.joinToString()} · ${doc.rooms.sumOf { it.walls.size }} measured walls · ${doc.cad.size} CAD entities · slab ${fmt0(doc.slabT * 1000)} mm", fontSize = 13.sp)
                listOf("Frame from the survey (replace the model)", "Frame from the survey (add beside the model)", "Drawing only (CAD layer to trace over)").forEachIndexed { k, t ->
                    Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.RadioButton(how == k, { how = k }); Text(t, fontSize = 13.sp) } }
                if (how != 2) {
                    @Composable fun pair(l: String, a: String, b: String) = Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        androidx.compose.material3.OutlinedTextField(f[a]!!, { f[a] = it }, label = { Text("$l b (mm)") }, singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                        androidx.compose.material3.OutlinedTextField(f[b]!!, { f[b] = it }, label = { Text("D (mm)") }, singleLine = true, modifier = Modifier.weight(1f),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                    }
                    @Composable fun one(l: String, k: String) = androidx.compose.material3.OutlinedTextField(f[k]!!, { f[k] = it }, label = { Text(l) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number))
                    pair("Column", "colB", "colD"); pair("Beam", "beamB", "beamD")
                    Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(plinth, { plinth = it }); Text("  plinth beams under ground-floor walls", fontSize = 13.sp) }
                    if (plinth) pair("Plinth beam", "plB", "plD")
                    one("Largest beam span (m) — extra columns on longer walls", "span")
                    one("Live load on floors (kN/m²) — IS 875-2 Table 1: residential 2.0, office 2.5–4.0", "llF")
                    one("Live load on the roof (kN/m²) — IS 875-2 Table 2: accessible 1.5", "llR")
                    one("Concrete grade fck (MPa)", "fck"); one("Founding depth below plinth (m)", "depth"); one("SBC (kN/m²)", "sbc")
                    Text("Columns at main-wall corners, beams on every main wall at each floor, wall loads from the measured walls less openings (20 kN/m³), slab DL 25·t + 1.0 and LL distributed to the beams by the 45° rule (IS 456 Cl. 24.5), pad footings. Check the column grid before designing.", color = Grey, fontSize = 12.sp)
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            fun v(k: String, d: Double) = num(f[k] ?: "").takeIf { it > 0 } ?: d
            onApply(com.structura.core.plan.LaserPlanImport.Options(
                colB = v("colB", 230.0) / 1000, colD = v("colD", 450.0) / 1000, beamB = v("beamB", 230.0) / 1000, beamD = v("beamD", 450.0) / 1000,
                plinthB = v("plB", 230.0) / 1000, plinthD = v("plD", 300.0) / 1000, fck = v("fck", 25.0), maxSpan = v("span", 5.0),
                depthBelow = v("depth", 1.5), liveFloor = v("llF", 2.0), liveRoof = v("llR", 1.5), sbc = v("sbc", 200.0), plinth = plinth), how)
        }) { Text(if (how == 2) "Add drawing" else "Build structure") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun DimensionDialog(d: com.structura.app.ui.fem.DimSeg, model: FrameModel, onDismiss: () -> Unit, onApply: (FrameModel, String) -> Unit) {
    var v by remember(d) { mutableStateOf(showL(d.to - d.from)) }
    var beyond by remember(d) { mutableStateOf(true) }
    var err by remember(d) { mutableStateOf<String?>(null) }
    val axisName = when (d.axis) { 'X' -> "X (bay)"; 'Y' -> "Y (bay)"; else -> "Z (storey height)" }
    fun c(n: com.structura.core.fem.Node) = when (d.axis) { 'X' -> n.x; 'Y' -> n.y; else -> n.z }
    val moving = if (beyond) model.nodes.count { c(it) >= d.to - 0.005 } else model.nodes.count { c(it) <= d.from + 0.005 }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Dimension along $axisName") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Between grid lines ${fmtL(d.from)} and ${fmtL(d.to)} — now ${fmtL(d.to - d.from)}", fontSize = 13.sp)
                androidx.compose.material3.OutlinedTextField(v, { v = it; err = null }, label = { Text("New length (${if (Units.imperial) "ft" else "m"})") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.RadioButton(beyond, { beyond = true }); Text("Shift everything beyond (${if (d.axis == 'Z') "storeys above" else "bays after"})", fontSize = 13.sp) }
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.RadioButton(!beyond, { beyond = false }); Text("Shift everything before (${if (d.axis == 'Z') "levels below" else "bays before"})", fontSize = 13.sp) }
                Text("$moving node(s) move; members, supports and loads attached to them follow, so the members across this bay stretch.", color = Grey, fontSize = 12.sp)
                err?.let { Text(it, color = InkB, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val nl = num(v) * Units.len
            runCatching { com.structura.core.fem.ModelOps.setSpan(model, d.axis, d.from, d.to, nl, beyond) }
                .onSuccess { onApply(it, "${d.axis} dimension ${fmtL(d.to - d.from)} → ${fmtL(nl)}") }.onFailure { err = it.message }
        }) { Text("Apply") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun LengthDialog(mem: com.structura.core.fem.Member, model: FrameModel, onDismiss: () -> Unit, onApply: (FrameModel, String) -> Unit) {
    val len = (model.node(mem.j).pos - model.node(mem.i).pos).length
    var v by remember(mem.id) { mutableStateOf(showL(len)) }
    var mode by remember(mem.id) { mutableStateOf(com.structura.core.fem.ModelOps.LengthMode.STRETCH) }
    var err by remember(mem.id) { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Length of M${mem.id}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("N${mem.i} → N${mem.j}, now ${fmtL(len)}", fontSize = 13.sp)
                androidx.compose.material3.OutlinedTextField(v, { v = it; err = null }, label = { Text("New length (${if (Units.imperial) "ft" else "m"})") }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                com.structura.core.fem.ModelOps.LengthMode.entries.forEach { lm -> Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.RadioButton(mode == lm, { mode = lm }); Text(lm.label, fontSize = 13.sp) } }
                Text("Stretch keeps the frame regular (all members on the grid line move together); it applies to members along X, Y or Z — inclined members move an end node.", color = Grey, fontSize = 12.sp)
                err?.let { Text(it, color = InkB, fontWeight = FontWeight.Bold, fontSize = 12.sp) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val nl = num(v) * Units.len
            runCatching { com.structura.core.fem.ModelOps.setMemberLength(model, mem.id, nl, mode) }
                .onSuccess { onApply(it, "M${mem.id} length ${fmtL(len)} → ${fmtL(nl)}") }.onFailure { err = it.message }
        }) { Text("Apply") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CoordDialog(n: com.structura.core.fem.Node, onDismiss: () -> Unit, onApply: (Vec3) -> Unit) {
    var x by remember(n.id) { mutableStateOf(showL(n.x)) }; var y by remember(n.id) { mutableStateOf(showL(n.y)) }; var z by remember(n.id) { mutableStateOf(showL(n.z)) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Coordinates of N${n.id}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Triple("X", x) { s: String -> x = s }, Triple("Y", y) { s: String -> y = s }, Triple("Z", z) { s: String -> z = s }).forEach { (lab, value, set) ->
                    androidx.compose.material3.OutlinedTextField(value, set, label = { Text("$lab (${if (Units.imperial) "ft" else "m"})") }, singleLine = true,
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                }
                Text("Only this node moves; its members follow. To move a whole grid line, tap its dimension value instead.", color = Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onApply(Vec3(num(x) * Units.len, num(y) * Units.len, num(z) * Units.len)) }) { Text("Apply") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
private fun fmt0(v: Double) = String.format(java.util.Locale.US, "%.0f", v)
private fun fmt1(v: Double) = String.format(java.util.Locale.US, "%.1f", v)
private fun fmt2(v: Double) = String.format(java.util.Locale.US, "%.2f", v)

@Composable
private fun Strip(pad: Boolean = true, content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = if (pad) 8.dp else 0.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun Square(text: String, onClick: () -> Unit) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(Paper).border(BorderStroke(1.dp, InkB), RoundedCornerShape(8.dp))
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { Text(text, color = InkB, fontSize = 12.sp) }
}

@Composable
private fun Kv(k: String, v: String) {
    Row(Modifier.fillMaxWidth()) {
        Text(k, color = Grey, fontSize = 12.sp, modifier = Modifier.width(150.dp))
        Text(v, color = InkB, fontSize = 12.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun CheckRow(c: com.structura.core.rcc.DesignCheck) {
    val mark = when (c.status) { com.structura.core.rcc.Status.PASS -> "✔"; com.structura.core.rcc.Status.FAIL -> "✘"; com.structura.core.rcc.Status.INFO -> "ℹ" }
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(mark, color = InkB, fontSize = 13.sp, fontWeight = if (c.status == com.structura.core.rcc.Status.FAIL) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.width(20.dp))
        Column(Modifier.weight(1f)) {
            Text("${c.item}: ${c.value}", color = InkB, fontSize = 12.sp, fontWeight = if (c.status == com.structura.core.rcc.Status.FAIL) FontWeight.Bold else FontWeight.Normal)
            Text("${c.requirement} · ${c.clause}", color = Grey, fontSize = 11.sp)
        }
    }
}

@Composable
private fun NumberBox(value: String, onChange: (String) -> Unit) {
    androidx.compose.foundation.text.BasicTextField(value, onChange, singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = InkB, fontSize = 13.sp, fontFamily = FontFamily.Monospace),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(InkB),
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
        modifier = Modifier.width(68.dp).border(BorderStroke(1.dp, InkB), RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 7.dp))
}

/** Compact drop-down: shows "label: value ▾", lists the options with a tick on the selected one. */
@Composable
private fun Drop(label: String, options: List<String>, selected: Int? = null, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Row(Modifier.height(32.dp).clip(RoundedCornerShape(16.dp)).background(Paper).border(BorderStroke(1.dp, InkB), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button) { open = true }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label + (selected?.let { k -> options.getOrNull(k)?.let { ": $it" } } ?: ""), color = InkB, fontSize = 12.sp, maxLines = 1)
            Text("  ▾", color = InkB, fontSize = 11.sp)
        }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { k, o -> DropdownMenuItem({ Text((if (k == selected) "✓  " else "    ") + o, fontSize = 14.sp) }, { open = false; onSelect(k) }) }
        }
    }
}

/** Square view button that opens a menu of choices (with optional ticks). */
@Composable
private fun SquareDrop(text: String, options: List<Pair<String, Boolean>>, onSelect: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        Square(text) { open = true }
        DropdownMenu(open, { open = false }) {
            options.forEachIndexed { k, (o, on) -> DropdownMenuItem({ Text((if (on) "✓  " else "    ") + o, fontSize = 14.sp) }, { open = false; onSelect(k) }) }
        }
    }
}

@Composable
private fun Pill(text: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.height(32.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) InkB else Paper)
            .border(BorderStroke(1.dp, InkB), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, color = if (selected) Paper else InkB, fontSize = 12.sp, maxLines = 1) }
}

@Composable
private fun RailButton(p: Phase, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.size(48.dp, 50.dp).clip(RoundedCornerShape(10.dp))
            .background(if (selected) InkB else Paper.copy(alpha = 0.94f))
            .border(BorderStroke(1.dp, InkB), RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClickLabel = p.title, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        PhaseIcon(p, if (selected) Paper else InkB)
        Text(p.label, color = if (selected) Paper else InkB, fontSize = 9.sp)
    }
}

// ---- stroke icons (drawn, no image assets) ----
@Composable
private fun PhaseIcon(p: Phase, c: Color) = Canvas(Modifier.size(22.dp)) {
    val s = size.width / 24f
    val st = Stroke(1.7f * s * 1.2f)
    fun l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(c, androidx.compose.ui.geometry.Offset(x1 * s, y1 * s), androidx.compose.ui.geometry.Offset(x2 * s, y2 * s), st.width)
    when (p) {
        Phase.RCC -> { drawRect(c, androidx.compose.ui.geometry.Offset(3 * s, 7 * s), androidx.compose.ui.geometry.Size(18 * s, 10 * s), style = st)
            for (x in listOf(7f, 12f, 17f)) drawCircle(c, 1.2f * s, androidx.compose.ui.geometry.Offset(x * s, 14 * s)) }
        Phase.STEEL -> { l(5f, 4f, 19f, 4f); l(5f, 20f, 19f, 20f); l(12f, 4f, 12f, 20f) }
        Phase.FEM -> { for ((x, y) in listOf(5f to 6f, 19f to 6f, 5f to 18f, 19f to 18f)) drawCircle(c, 2f * s, androidx.compose.ui.geometry.Offset(x * s, y * s), style = st)
            l(5f, 8f, 5f, 16f); l(19f, 8f, 19f, 16f); l(7f, 6f, 17f, 6f); l(7f, 7f, 17f, 17f) }
        Phase.PLAN -> { drawRect(c, androidx.compose.ui.geometry.Offset(3 * s, 3 * s), androidx.compose.ui.geometry.Size(18 * s, 18 * s), style = st)
            l(9f, 3f, 9f, 21f); l(15f, 3f, 15f, 21f); l(3f, 9f, 21f, 9f); l(3f, 15f, 21f, 15f) }
        Phase.ROOF -> { l(2f, 14f, 12f, 4f); l(12f, 4f, 22f, 14f); l(5f, 11f, 5f, 20f); l(19f, 11f, 19f, 20f); l(5f, 20f, 19f, 20f) }
        Phase.WALL -> { l(4f, 4f, 4f, 20f); l(10f, 4f, 10f, 14f); l(10f, 14f, 20f, 14f); l(20f, 14f, 20f, 20f); l(4f, 20f, 20f, 20f); l(4f, 4f, 10f, 4f) }
        Phase.STAAD -> { l(2f, 18f, 22f, 18f); l(2f, 18f, 7f, 10f); l(7f, 10f, 17f, 10f); l(17f, 10f, 22f, 18f); l(7f, 10f, 10f, 18f); l(17f, 10f, 14f, 18f); l(12f, 10f, 12f, 18f) }
    }
}


/** Drawing tools available directly in the Workbench space. */
enum class DrawTool(val label: String, val hint: String) {
    ELEMENT("Element", "place the chosen element"),
    SELECT("Select", "tap nodes / members to select; then Move, Copy, Mirror …"),
    NODE("Node", "tap the grid to place a node"),
    MEMBER("Member", "tap start, then end; tap the last node again to stop"),
    SPLIT("½ Split", "tap a member to split it"),
    FIX("Fix", "tap a node: fixed support"),
    PIN("Pin", "tap a node: pinned support"),
    LOAD("Load", "tap a node: vertical load (− = down)"),
    UDL("UDL", "tap a member: uniform load (− = down)"),
    DELETE("Delete", "tap a node or member to delete"),
}


/** Operations on the Workbench selection. */
enum class EditOp(val label: String) {
    MOVE("⇄ Move"), COPY("⧉ Copy"), MIRROR("⇋ Mirror"), ROTATE("⟲ Rotate"), DELETE("🗑 Delete"), SECTION("▭ Section"),
    SLAB("▦ Slab"), ROLE("◫ Role"), RELEASE("◦ Releases"), SUPPORT("▲ Support"), FOOTING("▦ Footing"), LOAD("↓ Load"), WALL("🧱 Wall load"),
    SPLIT("⫶ Divide"), DESIGN("Design ✔")
}

@Composable
private fun EditOpDialog(
    o: EditOp, model: FrameModel, sel: com.structura.core.fem.ModelOps.Sel, onDismiss: () -> Unit,
    onApply: (FrameModel, com.structura.core.fem.ModelOps.Sel?, String) -> Unit,
) {
    val O = com.structura.core.fem.ModelOps
    val E = com.structura.core.fem.ModelEditor
    val u = com.structura.app.Units
    val c = remember(sel) { O.centroid(model, sel) }
    var a by remember { mutableStateOf("0") }; var b by remember { mutableStateOf("0") }; var cc by remember { mutableStateOf("0") }
    var n by remember { mutableStateOf("1") }
    var axis by remember { mutableStateOf('X') }
    var keep by remember { mutableStateOf(true) }
    var at by remember(o) { mutableStateOf("%.3f".format(c.x / u.len)) }
    var cx by remember(o) { mutableStateOf("%.3f".format(c.x / u.len)) }; var cy by remember(o) { mutableStateOf("%.3f".format(c.y / u.len)) }
    var hI by remember { mutableStateOf(false) }; var hJ by remember { mutableStateOf(false) }; var truss by remember { mutableStateOf(false) }
    var sup by remember { mutableStateOf(com.structura.core.fem.ModelEditor.SupportType.FIXED) }
    var loadCase by remember { mutableStateOf("DL") }
    val spec = remember { com.structura.app.ui.studio.SectionSpec() }
    var role by remember { mutableStateOf(com.structura.core.fem.MemberRole.PLINTH_BEAM) }
    var fType by remember { mutableStateOf(sel.nodes.firstOrNull()?.let { model.footings[it]?.type } ?: com.structura.core.fem.FootingType.PAD) }
    var sbc by remember { mutableStateOf(fmt0(sel.nodes.firstOrNull()?.let { model.footings[it]?.sbc } ?: 200.0)) }
    var wt by remember { mutableStateOf("230") }; var wh by remember { mutableStateOf("3.0") }; var wg by remember { mutableStateOf("20") }; var wo by remember { mutableStateOf("0") }
    fun d(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0
    val lu = if (u.imperial) "ft" else "m"
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${o.label} — ${sel.members.size} members, ${sel.nodes.size} nodes") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                @Composable fun num(label: String, v: String, set: (String) -> Unit) = androidx.compose.material3.OutlinedTextField(v, set, label = { Text(label) }, singleLine = true,
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number), modifier = Modifier.fillMaxWidth())
                when (o) {
                    EditOp.MOVE, EditOp.COPY -> {
                        num("ΔX ($lu)", a) { a = it }; num("ΔY ($lu)", b) { b = it }; num("ΔZ ($lu)", cc) { cc = it }
                        if (o == EditOp.COPY) { num("Number of copies", n) { n = it }; Text("Each copy is offset by Δ from the previous one (translational repeat); loads and supports are copied and coincident nodes merged.", fontSize = 12.sp) }
                    }
                    EditOp.MIRROR -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf('X', 'Y', 'Z').forEach { ax -> androidx.compose.material3.FilterChip(axis == ax, { axis = ax; at = "%.3f".format((when (ax) { 'X' -> c.x; 'Y' -> c.y; else -> c.z }) / u.len) }, { Text("about $ax =") }) } }
                        num("Plane position ($lu)", at) { at = it }
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(keep, { keep = it }); Text("  keep original (copy)") }
                    }
                    EditOp.ROTATE -> {
                        num("Angle (°, anticlockwise from above)", a) { a = it }; num("Centre X ($lu)", cx) { cx = it }; num("Centre Y ($lu)", cy) { cy = it }
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(keep, { keep = it }); Text("  copy (polar repeat)") }
                        if (keep) num("Number of copies", n) { n = it }
                    }
                    EditOp.SECTION -> { com.structura.app.ui.studio.SectionPicker(spec); Text("Applied to the ${sel.members.size} selected members.", fontSize = 12.sp) }
                    EditOp.RELEASE -> {
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(hI, { hI = it }); Text("  moment hinge at i") }
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(hJ, { hJ = it }); Text("  moment hinge at j") }
                        Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(truss, { truss = it }); Text("  truss member (axial only)") }
                    }
                    EditOp.SUPPORT -> Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        com.structura.core.fem.ModelEditor.SupportType.entries.forEach { t -> androidx.compose.material3.FilterChip(sup == t, { sup = t }, { Text(t.name.lowercase().replace('_', ' ')) }) }
                    }
                    EditOp.LOAD -> {
                        Text(if (sel.members.isNotEmpty()) "UDL on members, kN/m (global Z, − = down)" else "Nodal load, kN (global axes)", fontSize = 12.sp)
                        if (sel.members.isNotEmpty()) num("w", cc) { cc = it } else { num("Fx", a) { a = it }; num("Fy", b) { b = it }; num("Fz", cc) { cc = it } }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) { listOf("DL", "LL", "WL").forEach { k -> androidx.compose.material3.FilterChip(loadCase == k, { loadCase = k }, { Text(k) }) } }
                    }
                    EditOp.SPLIT -> num("Divide each member into n parts", n) { n = it }
                    EditOp.ROLE -> {
                        com.structura.core.fem.MemberRole.entries.forEach { r -> Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(role == r, { role = r }); Text(r.label) } }
                        Text("Plinth / ground (tie) beams and lintels are designed as beams with their extra checks (tie force IS 1893-1 Cl. 7.12.1, lintel bearing and 60° masonry load).", fontSize = 12.sp)
                    }
                    EditOp.FOOTING -> {
                        com.structura.core.fem.FootingType.entries.forEach { t -> Row(verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(fType == t, { fType = t }); Text(t.label) } }
                        num("Safe bearing capacity SBC (kN/m²)", sbc) { sbc = it }
                        Text(if (fType == com.structura.core.fem.FootingType.COMBINED) "Combined: the first two selected support nodes share one rectangular footing (resultant at its centroid)."
                            else "Applied to the selected support nodes; designed from the factored reactions (IS 456 Cl. 34).", fontSize = 12.sp)
                    }
                    EditOp.WALL -> {
                        num("Wall thickness t (mm)", wt) { wt = it }; num("Wall height h (m)", wh) { wh = it }
                        num("Unit weight γ (kN/m³) — brick 20, AAC 7, stone 24", wg) { wg = it }; num("Openings (%)", wo) { wo = it }
                        Text("UDL = γ·t·h·(1 − openings) as DL on each selected beam; lintels get the triangular load inside 60°.", fontSize = 12.sp)
                    }
                    else -> {}
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = {
                runCatching {
                    val L = u.len
                    when (o) {
                        EditOp.MOVE -> onApply(O.move(model, sel, com.structura.core.fem.Vec3(d(a) * L, d(b) * L, d(cc) * L)), null, "Moved ${sel.count} item(s)")
                        EditOp.COPY -> { val (m, s) = O.copy(model, sel, com.structura.core.fem.Vec3(d(a) * L, d(b) * L, d(cc) * L), d(n).toInt().coerceAtLeast(1)); onApply(m, s, "${d(n).toInt()} cop(ies) made") }
                        EditOp.MIRROR -> { val (m, s) = O.mirror(model, sel, axis, d(at) * L, keep); onApply(m, s, "Mirrored about $axis = ${at}") }
                        EditOp.ROTATE -> { val (m, s) = O.rotate(model, sel, d(a), d(cx) * L, d(cy) * L, keep, d(n).toInt().coerceAtLeast(1)); onApply(m, s, "Rotated ${a}°") }
                        EditOp.SECTION -> onApply(O.setSection(model, sel.members, spec.section(), spec.material()), null, "Section ${spec.section().name} on ${sel.members.size} members")
                        EditOp.RELEASE -> onApply(O.setReleases(model, sel.members, hI, hJ, truss), null, "Releases set on ${sel.members.size} members")
                        EditOp.SUPPORT -> onApply(O.setSupports(model, sel.nodes, sup), null, "${sup.name.lowercase()} supports at ${sel.nodes.size} nodes")
                        EditOp.LOAD -> if (sel.members.isNotEmpty()) onApply(O.addUdls(model, sel.members, d(cc) * u.udl, loadCase), null, "$loadCase UDL on ${sel.members.size} members")
                            else onApply(O.addNodalLoads(model, sel.nodes, com.structura.core.fem.Vec3(d(a) * u.force, d(b) * u.force, d(cc) * u.force), loadCase), null, "$loadCase load at ${sel.nodes.size} nodes")
                        EditOp.ROLE -> onApply(O.setRole(model, sel.members, role), null, "${sel.members.size} member(s): ${role.label}")
                        EditOp.FOOTING -> onApply(O.setFootings(model, sel.nodes, com.structura.core.fem.FootingSpec(fType, d(sbc).coerceAtLeast(20.0))), null,
                            "${fType.label} at ${sel.nodes.count { n -> model.supports.any { it.node == n } }} support(s)")
                        EditOp.WALL -> onApply(O.addWallLoad(model, sel.members, d(wt) / 1000, d(wh), d(wg), d(wo) / 100), null, "Wall load on ${sel.members.size} member(s)")
                        EditOp.SPLIT -> onApply(O.subdivide(model, sel.members, d(n).toInt().coerceIn(2, 20)), com.structura.core.fem.ModelOps.Sel(), "Divided into ${d(n).toInt()} parts")
                        else -> onDismiss()
                    }
                }.onFailure { onApply(model, null, "Not applied: ${it.message}") }
            }) { Text("Apply") }
        },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** How an element is placed. */
enum class Place { LINE, CHAIN, COLUMN, NODE, MEMBER, BAY, TWO_POINT, STAIR }

/** Element palette of the Edit space. */
enum class Elem(val label: String, val place: Place, val role: com.structura.core.fem.MemberRole?, val hint: String) {
    SIMPLE_BEAM("Simply supported beam", Place.LINE, com.structura.core.fem.MemberRole.SIMPLE_BEAM, "tap the two supports (ends released, IS 456 Cl. 22.2(a))"),
    CONTINUOUS_BEAM("Continuous beam", Place.CHAIN, com.structura.core.fem.MemberRole.CONTINUOUS_BEAM, "tap the supports one after another; tap the last again to stop"),
    CANTILEVER("Cantilever beam", Place.LINE, com.structura.core.fem.MemberRole.CANTILEVER, "tap the fixed end (column / beam), then the free end"),
    T_BEAM("T-beam (slab flange)", Place.CHAIN, com.structura.core.fem.MemberRole.T_BEAM, "tap the supports; flange from the slab, bf = l0/6 + bw + 6Df"),
    LINTEL("Lintel (+ sunshade)", Place.LINE, com.structura.core.fem.MemberRole.LINTEL, "tap the two bearings over the opening"),
    PLINTH_BEAM("Plinth beam", Place.CHAIN, com.structura.core.fem.MemberRole.PLINTH_BEAM, "tap column bases one after another"),
    GROUND_BEAM("Ground / tie beam", Place.CHAIN, com.structura.core.fem.MemberRole.GROUND_BEAM, "tap the footing nodes to tie (IS 1893 Cl. 7.12.1)"),
    COLUMN_RECT("Column — rectangular", Place.COLUMN, com.structura.core.fem.MemberRole.COLUMN, "tap a point in plan: the column goes down to the level below (or up from the ground)"),
    COLUMN_CIRC("Column — circular", Place.COLUMN, com.structura.core.fem.MemberRole.COLUMN, "tap a point in plan"),
    FOOTING("Footing", Place.NODE, null, "tap a column base node"),
    SLAB("Slab", Place.BAY, null, "tap inside a bay of beams (plan view)"),
    SUNSHADE("Sunshade on lintel", Place.MEMBER, null, "tap the lintel / beam"),
    STAIR("Staircase", Place.STAIR, null, "tap the foot of the stair in plan (it climbs along +X or +Y)"),
    RW_CANTILEVER("Retaining wall — cantilever", Place.TWO_POINT, null, "tap the start and end of the wall; earth on the left"),
    RW_COUNTERFORT("Retaining wall — counterfort", Place.TWO_POINT, null, "tap the start and end of the wall; earth on the left"),
    STEEL_BEAM("Steel beam (ISMB)", Place.CHAIN, com.structura.core.fem.MemberRole.BEAM, "tap the supports"),
    STEEL_COLUMN("Steel column (ISHB)", Place.COLUMN, com.structura.core.fem.MemberRole.COLUMN, "tap a point in plan"),
    BRACE("Steel brace (tube)", Place.LINE, null, "tap the two ends of the brace"),
}

/** Dimensions and properties of the element being placed (m, kN, MPa). */
data class ElemTpl(
    val kind: Elem, val b: Double = defB(kind), val d: Double = defD(kind), val fck: Double = 25.0, val height: Double = 3.0,
    val steel: String = defSteel(kind), val footing: com.structura.core.fem.FootingType = com.structura.core.fem.FootingType.PAD,
    val sbc: Double = 200.0, val df: Double = 1.5, val slabT: Double = 0.15, val ll: Double = 2.0, val ff: Double = 1.0,
    val proj: Double = if (kind == Elem.SUNSHADE) 0.6 else 0.0, val wallH: Double = 4.0, val phi: Double = 30.0, val gamma: Double = 18.0,
    val q: Double = 10.0, val spacing: Double = 3.0,
    val stairType: com.structura.core.fem.StairType = com.structura.core.fem.StairType.DOG_LEGGED, val stairW: Double = 1.2, val riser: Double = 150.0,
    val tread: Double = 300.0, val alongX: Boolean = true,
    /** Slab: 0 auto / 1 one-way / 2 two-way; [slabAll] = every open bay at the tapped level. */ val slabAction: Int = 0, val slabAll: Boolean = false,
) {
    val isSteel get() = kind == Elem.STEEL_BEAM || kind == Elem.STEEL_COLUMN || kind == Elem.BRACE
    fun material(): com.structura.core.fem.Material = if (isSteel) com.structura.core.fem.Material.steel(250.0) else com.structura.core.fem.Material.concrete(fck)
    fun section(): com.structura.core.fem.Section = when {
        isSteel -> com.structura.core.steel.SteelSection.library.firstOrNull { it.name == steel }?.let { com.structura.core.steel.SteelModelCheck.femSection(it) }
            ?: com.structura.core.fem.Section.rect(0.1, 0.1)
        kind == Elem.COLUMN_CIRC -> com.structura.core.fem.Section.circle(d)
        else -> com.structura.core.fem.Section.rect(b, d)
    }
    fun describe(): String = when (kind.place) {
        Place.NODE -> "${footing.label}, SBC ${fmtN(sbc)}, founded ${fmtN(df)} m"
        Place.BAY -> "slab ${fmtN(slabT * 1000)} mm ${listOf("auto", "one-way", "two-way")[slabAction]}${if (slabAll) ", whole level" else ""}, LL ${fmtN(ll)}, FF ${fmtN(ff)}, M${fmtN(fck)}"
        Place.MEMBER -> "sunshade ${fmtN(proj * 1000)} mm"
        Place.STAIR -> "${stairType.label.substringBefore(" (")}, ${fmtN(height)} m, ${fmtN(stairW)} m wide, R ${fmtN(riser)} / T ${fmtN(tread)}, along ${if (alongX) "X" else "Y"}"
        Place.TWO_POINT -> "H ${fmtN(wallH)} m, φ ${fmtN(phi)}°, γ ${fmtN(gamma)}, q ${fmtN(q)}, SBC ${fmtN(sbc)}" + if (kind == Elem.RW_COUNTERFORT) ", cf @ ${fmtN(spacing)} m" else ""
        else -> if (isSteel) steel else if (kind == Elem.COLUMN_CIRC) "Ø${fmtN(d * 1000)} M${fmtN(fck)}" else "${fmtN(b * 1000)}×${fmtN(d * 1000)} M${fmtN(fck)}" +
            (if (kind == Elem.LINTEL && proj > 0) " + sunshade ${fmtN(proj * 1000)}" else "")
    }
}

private fun fmtN(v: Double) = if (kotlin.math.abs(v - Math.round(v)) < 1e-9) Math.round(v).toString() else String.format(java.util.Locale.US, "%.2f", v)
private fun defB(k: Elem) = when (k) { Elem.LINTEL, Elem.PLINTH_BEAM -> 0.23; Elem.COLUMN_RECT -> 0.3; else -> 0.3 }
private fun defD(k: Elem) = when (k) { Elem.LINTEL -> 0.15; Elem.PLINTH_BEAM -> 0.45; Elem.GROUND_BEAM -> 0.45; Elem.COLUMN_RECT -> 0.45; Elem.COLUMN_CIRC -> 0.45; Elem.CANTILEVER -> 0.45; else -> 0.45 }
private fun defSteel(k: Elem) = when (k) {
    Elem.STEEL_COLUMN -> "ISHB 200"
    Elem.BRACE -> com.structura.core.steel.SteelSection.library.firstOrNull { it.name.startsWith("CHS") }?.name ?: "ISMB 300"
    else -> "ISMB 300"
}

/** Pop-up to assign the dimensions and properties of an element before placing it. */
@Composable
private fun ElementDialog(t0: ElemTpl, onDismiss: () -> Unit, onApply: (ElemTpl) -> Unit) {
    var t by remember(t0) { mutableStateOf(t0) }
    val k = t.kind
    @Composable fun num(label: String, v: Double, scale: Double = 1.0, set: (Double) -> Unit) {
        var txt by remember(label) { mutableStateOf(fmtN(v * scale)) }
        androidx.compose.material3.OutlinedTextField(txt, { s -> txt = s; s.toDoubleOrNull()?.let { set(it / scale) } }, label = { Text(label) }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth())
    }
    val grades = listOf(20.0, 25.0, 30.0, 35.0, 40.0)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(k.label) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(k.hint, color = Grey, fontSize = 12.sp)
                when {
                    t.isSteel -> {
                        val fam = when (k) { Elem.STEEL_COLUMN -> listOf("ISHB", "ISMB", "SHS", "CHS"); Elem.BRACE -> listOf("CHS", "SHS", "RHS"); else -> listOf("ISMB", "ISMC", "RHS") }
                        val secs = com.structura.core.steel.SteelSection.library.filter { s -> fam.any { s.name.startsWith(it) } }.map { it.name }
                        Drop("Section", secs, secs.indexOf(t.steel).takeIf { it >= 0 }) { t = t.copy(steel = secs[it]) }
                        if (k == Elem.STEEL_COLUMN) num("Height (m)", t.height) { t = t.copy(height = it) }
                        Text("Steel E250 (IS 2062); member checks to IS 800, connections to IS 800 / SP 6(1).", color = Grey, fontSize = 12.sp)
                    }
                    k.place == Place.NODE -> {
                        val ft = com.structura.core.fem.FootingType.entries.filter { it != com.structura.core.fem.FootingType.COMBINED }
                        Drop("Type", ft.map { it.label }, ft.indexOf(t.footing)) { t = t.copy(footing = ft[it]) }
                        num("SBC (kN/m²)", t.sbc) { t = t.copy(sbc = it) }
                        num("Founding depth below the support (m)", t.df) { t = t.copy(df = it) }
                    }
                    k.place == Place.BAY -> {
                        num("Thickness (mm)", t.slabT, 1000.0) { t = t.copy(slabT = it) }
                        num("Live load (kN/m²)", t.ll) { t = t.copy(ll = it) }
                        num("Floor finish (kN/m²)", t.ff) { t = t.copy(ff = it) }
                        Drop("Action", listOf("Auto — one-way if ly/lx > 2 (Cl. 24.4)", "One-way (spans the short direction)", "Two-way (Annex D)"), t.slabAction) { t = t.copy(slabAction = it) }
                        Drop("Place", listOf("One bay — tap inside it or on one of its beams", "Whole level — every open bay (continuous slabs)"), if (t.slabAll) 1 else 0) { t = t.copy(slabAll = it == 1) }
                        Drop("Concrete", grades.map { "M${it.toInt()}" }, grades.indexOf(t.fck)) { t = t.copy(fck = grades[it]) }
                    }
                    k.place == Place.MEMBER -> num("Projection (mm)", t.proj, 1000.0) { t = t.copy(proj = it) }
                    k.place == Place.STAIR -> {
                        val sts = com.structura.core.fem.StairType.entries
                        Drop("Type", sts.map { it.label }, sts.indexOf(t.stairType)) { t = t.copy(stairType = sts[it]) }
                        num("Floor-to-floor height (m)", t.height) { t = t.copy(height = it) }
                        num("Flight width (m)", t.stairW) { t = t.copy(stairW = it) }
                        num("Riser (mm)", t.riser) { t = t.copy(riser = it) }
                        num("Tread (mm)", t.tread) { t = t.copy(tread = it) }
                        Drop("Climbs along", listOf("+X", "+Y"), if (t.alongX) 0 else 1) { t = t.copy(alongX = it == 0) }
                        val lls = listOf(3.0, 4.0, 5.0)
                        Drop("Imposed load", listOf("3.0 kN/m² residential", "4.0 kN/m² office / public", "5.0 kN/m² assembly"), lls.indexOf(t.ll).takeIf { it >= 0 }) { t = t.copy(ll = lls[it]) }
                        Drop("Concrete", grades.map { "M${it.toInt()}" }, grades.indexOf(t.fck)) { t = t.copy(fck = grades[it]) }
                    }
                    k.place == Place.TWO_POINT -> {
                        num("Height H, top of stem to underside of base (m)", t.wallH) { t = t.copy(wallH = it) }
                        num("Soil angle φ (°)", t.phi) { t = t.copy(phi = it) }
                        num("Soil unit weight γ (kN/m³)", t.gamma) { t = t.copy(gamma = it) }
                        num("Surcharge q (kN/m²)", t.q) { t = t.copy(q = it) }
                        num("SBC (kN/m²)", t.sbc) { t = t.copy(sbc = it) }
                        if (k == Elem.RW_COUNTERFORT) num("Counterfort spacing (m)", t.spacing) { t = t.copy(spacing = it) }
                        Drop("Concrete", grades.map { "M${it.toInt()}" }, grades.indexOf(t.fck)) { t = t.copy(fck = grades[it]) }
                    }
                    else -> {
                        if (k == Elem.COLUMN_CIRC) num("Diameter (mm)", t.d, 1000.0) { t = t.copy(d = it) }
                        else { num("Width b (mm)", t.b, 1000.0) { t = t.copy(b = it) }; num("Depth D (mm)", t.d, 1000.0) { t = t.copy(d = it) } }
                        Drop("Concrete", grades.map { "M${it.toInt()}" }, grades.indexOf(t.fck)) { t = t.copy(fck = grades[it]) }
                        if (k.place == Place.COLUMN) {
                            num("Height (m)", t.height) { t = t.copy(height = it) }
                            val ft = com.structura.core.fem.FootingType.entries.filter { it != com.structura.core.fem.FootingType.COMBINED }
                            Drop("Footing at a ground base", ft.map { it.label }, ft.indexOf(t.footing)) { t = t.copy(footing = ft[it]) }
                            num("SBC (kN/m²)", t.sbc) { t = t.copy(sbc = it) }
                        }
                        if (k == Elem.LINTEL) num("Sunshade projection (mm, 0 = none)", t.proj, 1000.0) { t = t.copy(proj = it) }
                        if (k == Elem.T_BEAM) Text("Flange from the slab at this level (Df = slab thickness, else 120 mm); hogging designed as rectangular.", color = Grey, fontSize = 12.sp)
                        if (k == Elem.SIMPLE_BEAM) Text("Both ends released (moment-free) in the analysis.", color = Grey, fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onApply(t) }) { Text("Place") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** Pop-up to edit an existing member: size (or steel section), concrete grade, role, section rotation β and end releases. */
@Composable
private fun MemberEditDialog(m0: com.structura.core.fem.Member, role0: com.structura.core.fem.MemberRole, onDismiss: () -> Unit,
                             onApply: (com.structura.core.fem.Member, com.structura.core.fem.MemberRole) -> Unit) {
    val steel = RccModelDesign.fck(m0.material) == null
    val circle = m0.section.shape == "CIRCLE"
    var b by remember { mutableStateOf(fmtN(m0.section.b * 1000)) }
    var d by remember { mutableStateOf(fmtN(m0.section.h * 1000)) }
    val grades = listOf(20.0, 25.0, 30.0, 35.0, 40.0)
    var g by remember { mutableStateOf(grades.indexOf(RccModelDesign.fck(m0.material) ?: 25.0).coerceAtLeast(0)) }
    val roles = com.structura.core.fem.MemberRole.entries
    var role by remember { mutableStateOf(role0) }
    var beta by remember { mutableStateOf(m0.betaDeg) }
    var rel by remember { mutableStateOf((if (m0.hingeI) 1 else 0) + (if (m0.hingeJ) 2 else 0)) }
    val lib = com.structura.core.steel.SteelSection.library.map { it.name }
    var sec by remember { mutableStateOf(m0.section.name) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Member M${m0.id}") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (steel) Drop("Steel section", lib, lib.indexOf(sec).takeIf { it >= 0 }) { sec = lib[it] }
                else {
                    val kb = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                    if (!circle) androidx.compose.material3.OutlinedTextField(b, { b = it }, label = { Text("Width b (mm)") }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
                    androidx.compose.material3.OutlinedTextField(d, { d = it }, label = { Text(if (circle) "Diameter (mm)" else "Depth D (mm)") }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
                    Drop("Concrete", grades.map { "M${it.toInt()}" }, g) { g = it }
                }
                Drop("Role", roles.map { it.label }, roles.indexOf(role)) { role = roles[it] }
                Drop("Section β", listOf("0°", "90°"), if (beta == 90.0) 1 else 0) { beta = if (it == 1) 90.0 else 0.0 }
                Drop("End releases", listOf("none (rigid)", "start pinned", "end pinned", "both pinned"), rel) { rel = it }
                Text("Change applies to the analysis at once; run Design again for the new size.", color = Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val section = if (steel) com.structura.core.steel.SteelSection.library.firstOrNull { it.name == sec }?.let { com.structura.core.steel.SteelModelCheck.femSection(it) } ?: m0.section
                else if (circle) com.structura.core.fem.Section.circle((d.toDoubleOrNull() ?: m0.section.h * 1000) / 1000)
                else com.structura.core.fem.Section.rect((b.toDoubleOrNull() ?: m0.section.b * 1000) / 1000, (d.toDoubleOrNull() ?: m0.section.h * 1000) / 1000)
            val mat = if (steel) m0.material else com.structura.core.fem.Material.concrete(grades[g])
            onApply(m0.copy(section = section, material = mat, betaDeg = beta, hingeI = rel and 1 != 0, hingeJ = rel and 2 != 0), role)
        }) { Text("Apply") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** Quick find: M12 / N5 opens the inspector, any other text selects members by section name or role. */
@Composable
private fun FindDialog(onDismiss: () -> Unit, onFind: (String) -> Unit) {
    var q by remember { mutableStateOf("") }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Find") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedTextField(q, { q = it }, label = { Text("M12, N5, ISMB 300, 300x450, Lintel …") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Text("A member or node number opens its inspector; other text selects all members whose section or role matches.", color = Grey, fontSize = 12.sp)
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = { onFind(q) }, enabled = q.isNotBlank()) { Text("Find") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}


/** Grid & levels (ETABS-style): spacings like "3@5, 4.5"; optionally generate the frame on it. */
@Composable
private fun GridDialog(onDismiss: () -> Unit, onApply: (com.structura.core.fem.GridSystem, Boolean, com.structura.core.fem.Grids.FrameSpec) -> Unit) {
    var xs by remember { mutableStateOf("3@5") }
    var ys by remember { mutableStateOf("2@4") }
    var hs by remember { mutableStateOf("3@3.2") }
    var plinth by remember { mutableStateOf("0.45") }
    var gen by remember { mutableStateOf(true) }
    val cols = listOf(0.23 to 0.45, 0.3 to 0.45, 0.3 to 0.6, 0.45 to 0.45); var cs by remember { mutableStateOf(1) }
    val bms = listOf(0.23 to 0.38, 0.23 to 0.45, 0.3 to 0.45, 0.3 to 0.6); var bs by remember { mutableStateOf(1) }
    val grades = listOf(20.0, 25.0, 30.0); var g by remember { mutableStateOf(1) }
    val sbcs = listOf(100.0, 150.0, 200.0, 250.0, 300.0); var sb by remember { mutableStateOf(2) }
    var err by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Grid & levels") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                @Composable fun f(label: String, v: String, set: (String) -> Unit) = androidx.compose.material3.OutlinedTextField(v, set, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                f("X spacings, m (grid 1, 2, 3 …) e.g. 3@5, 4.5", xs) { xs = it }
                f("Y spacings, m (grid A, B, C …) e.g. 4, 4, 1.5", ys) { ys = it }
                f("Storey heights, m e.g. 3@3.2", hs) { hs = it }
                f("Plinth height above the base, m (0 = none)", plinth) { plinth = it }
                Row(verticalAlignment = Alignment.CenterVertically) { androidx.compose.material3.Switch(gen, { gen = it }); Text("  generate columns, beams, plinth beams, supports and footings", fontSize = 13.sp) }
                if (gen) {
                    Drop("Columns", cols.map { "${fmtN(it.first * 1000)} × ${fmtN(it.second * 1000)}" }, cs) { cs = it }
                    Drop("Beams", bms.map { "${fmtN(it.first * 1000)} × ${fmtN(it.second * 1000)}" }, bs) { bs = it }
                    Drop("Concrete", grades.map { "M${it.toInt()}" }, g) { g = it }
                    Drop("SBC", sbcs.map { "${fmtN(it)} kN/m²" }, sb) { sb = it }
                } else Text("Only the grid is placed: taps snap to grid lines and levels within 0.4 m; draw with Element ▾ or Member.", color = Grey, fontSize = 12.sp)
                err?.let { Text(it, color = InkB, fontSize = 12.sp) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            runCatching { com.structura.core.fem.Grids.build(xs, ys, hs, plinth.toDoubleOrNull() ?: 0.0) }
                .onSuccess { grid -> onApply(grid, gen, com.structura.core.fem.Grids.FrameSpec(com.structura.core.fem.Section.rect(cols[cs].first, cols[cs].second),
                    com.structura.core.fem.Section.rect(bms[bs].first, bms[bs].second), com.structura.core.fem.Section.rect(0.23, 0.38), grades[g], sbcs[sb])) }
                .onFailure { err = it.message ?: "Check the spacings" }
        }) { Text(if (gen) "Generate" else "Place grid") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/**
 * Direct entry (AutoCAD-style) of the next point: length + direction from the start point, relative @dx,dy,dz,
 * or absolute x,y,z.
 */
@Composable
private fun DirectDialog(from: Vec3?, plane: Plane, onDismiss: () -> Unit, onPoint: (Vec3) -> Unit) {
    var mode by remember { mutableStateOf(if (from != null) 0 else 2) }
    var len by remember { mutableStateOf("5") }
    val dirs = listOf("+X →", "−X ←", "+Y ↗", "−Y ↙", "Up +Z", "Down −Z", "Angle in plan (°)")
    var dir by remember { mutableStateOf(0) }
    var ang by remember { mutableStateOf("45") }
    var txt by remember { mutableStateOf(if (from != null) "@5,0,0" else "0,0,0") }
    var err by remember { mutableStateOf<String?>(null) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (from != null) "Next point from (${fmtN(from.x)}, ${fmtN(from.y)}, ${fmtN(from.z)})" else "Start point") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Drop("Entry", listOf("Length + direction", "Relative @dx,dy,dz", "Absolute x,y,z"), mode) { mode = it }
                val kb = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal)
                when (mode) {
                    0 -> {
                        androidx.compose.material3.OutlinedTextField(len, { len = it }, label = { Text("Length (m)") }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
                        Drop("Direction", dirs, dir) { dir = it }
                        if (dir == 6) androidx.compose.material3.OutlinedTextField(ang, { ang = it }, label = { Text("Angle from +X, anticlockwise (°)") }, singleLine = true, keyboardOptions = kb, modifier = Modifier.fillMaxWidth())
                    }
                    else -> androidx.compose.material3.OutlinedTextField(txt, { txt = it }, label = { Text(if (mode == 1) "@dx,dy,dz (m)" else "x,y,z (m)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                Text("Lengths in metres; the point is added and the member drawn from the start point (chains continue).", color = Grey, fontSize = 12.sp)
                err?.let { Text(it, color = InkB, fontSize = 12.sp) }
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = {
            val base = from ?: Vec3(0.0, 0.0, 0.0)
            val p: Vec3? = when (mode) {
                0 -> len.toDoubleOrNull()?.let { l ->
                    when (dir) {
                        0 -> base + Vec3(l, 0.0, 0.0); 1 -> base + Vec3(-l, 0.0, 0.0); 2 -> base + Vec3(0.0, l, 0.0); 3 -> base + Vec3(0.0, -l, 0.0)
                        4 -> base + Vec3(0.0, 0.0, l); 5 -> base + Vec3(0.0, 0.0, -l)
                        else -> ang.toDoubleOrNull()?.let { a -> val r = Math.toRadians(a); base + Vec3(l * kotlin.math.cos(r), l * kotlin.math.sin(r), 0.0) }
                    }
                }
                else -> {
                    val parts = txt.trim().removePrefix("@").split(',', ' ').filter { it.isNotBlank() }.mapNotNull { it.toDoubleOrNull() }
                    if (parts.size < 2) null else {
                        val v = Vec3(parts[0], parts[1], parts.getOrElse(2) { 0.0 })
                        if (mode == 1 || txt.trim().startsWith("@")) base + v else v
                    }
                }
            }
            if (p == null) err = "Enter numbers, e.g. 5 or @5,0,0 or 10,4,3.2" else onPoint(p)
        }) { Text("Place") } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
