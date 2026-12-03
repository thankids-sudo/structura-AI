package com.structura.app.ui.fem

import android.graphics.Paint
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.zIndex
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import com.structura.core.fem.BucklingResult
import com.structura.core.fem.FrameModel
import com.structura.core.fem.Node
import com.structura.core.fem.FrameResults
import com.structura.core.fem.LoadDir
import com.structura.core.fem.Station
import com.structura.core.fem.Vec3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class ResultView(val label: String) {
    MODEL("Model"), DEFORMED("Deformed"), N("N"), VZ("Vz"), MY("My"), VY("Vy"), MZ("Mz"), BUCKLING("Buckling mode"), MODAL("Mode shape")
}

private fun value(st: Station, v: ResultView): Double = when (v) {
    ResultView.N -> st.n
    ResultView.VZ -> st.vz
    ResultView.MY -> st.my
    ResultView.VY -> st.vy
    ResultView.MZ -> st.mz
    else -> 0.0
}

/** Orthographic orbit projection shared by drawing and hit-testing. */
class Projector(
    model: FrameModel, yawDeg: Float, pitchDeg: Float, zoom: Float,
    private val w: Float, private val h: Float, extra: List<Vec3> = emptyList(),
    private val panX: Float = 0f, private val panY: Float = 0f,
) {
    private val cy = cos(Math.toRadians(yawDeg.toDouble()))
    private val sy = sin(Math.toRadians(yawDeg.toDouble()))
    private val cp = cos(Math.toRadians(pitchDeg.toDouble()))
    private val sp = sin(Math.toRadians(pitchDeg.toDouble()))
    private val cx: Double
    private val cyy: Double
    private val scale: Double
    val modelSize: Double

    fun proj(p: Vec3): Pair<Double, Double> {
        val sx = p.x * cy + p.y * sy
        val depth = -p.x * sy + p.y * cy
        return sx to (p.z * cp + depth * sp)
    }

    init {
        val all = model.nodes.map { it.pos } + extra
        val src = all.ifEmpty { listOf(Vec3.ZERO, Vec3(6.0, 6.0, 3.0)) }
        val pts = src.map { proj(it) }
        val minX = pts.minOf { it.first }; val maxX = pts.maxOf { it.first }
        val minY = pts.minOf { it.second }; val maxY = pts.maxOf { it.second }
        val span = max(maxX - minX, maxY - minY).coerceAtLeast(1.0)
        scale = min(w, h) * 0.62 / span * zoom
        cx = (minX + maxX) / 2; cyy = (minY + maxY) / 2
        val xs = src.map { it.x }; val ys = src.map { it.y }; val zs = src.map { it.z }
        modelSize = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), zs.max() - zs.min()).coerceAtLeast(1.0)
    }

    /** Screen point → world point on a work plane (null if the plane is seen edge-on). */
    fun onPlane(s: Offset, plane: Plane, offset: Double): Vec3? {
        val sx = (s.x - panX - w / 2) / scale + cx
        val up = -(s.y - panY - h / 2) / scale + cyy
        return when (plane) {
            Plane.XY -> {
                if (abs(sp) < 0.08) return null
                val depth = (up - offset * cp) / sp
                Vec3(sx * cy - depth * sy, sx * sy + depth * cy, offset)
            }
            Plane.XZ -> {
                if (abs(cy) < 0.08 || abs(cp) < 0.08) return null
                val x = (sx - offset * sy) / cy
                val depth = -x * sy + offset * cy
                Vec3(x, offset, (up - depth * sp) / cp)
            }
            Plane.YZ -> {
                if (abs(sy) < 0.08 || abs(cp) < 0.08) return null
                val y = (sx - offset * cy) / sy
                val depth = -offset * sy + y * cy
                Vec3(offset, y, (up - depth * sp) / cp)
            }
        }
    }

    fun screen(p: Vec3): Offset {
        val (x, y) = proj(p)
        return Offset((w / 2 + (x - cx) * scale).toFloat() + panX, (h / 2 - (y - cyy) * scale).toFloat() + panY)
    }

    /** Screen-space direction of a world-space vector. */
    fun pixelDir(v: Vec3): Offset {
        val (x, y) = proj(v)
        return Offset((x * scale).toFloat(), (-y * scale).toFloat())
    }
}

enum class Plane(val label: String) { XY("XY (plan)"), XZ("XZ (front)"), YZ("YZ (side)") }

/** Work plane for placing nodes: plane, offset along its normal, snap spacing (m). */
data class WorkPlane(val plane: Plane = Plane.XY, val offset: Double = 0.0, val snap: Double = 1.0, val visible: Boolean = true)

/** What a tap hit: nearest node / member within reach, and the snapped point on the work plane. */
data class TapInfo(val node: Int?, val member: Int?, val planePoint: Vec3?, val panel: Int? = null, val dim: DimSeg? = null, val slab: Int? = null)

/** One segment of a grid dimension chain: the bay between grid lines [from] and [to] along [axis], drawn from [a] to [b]. */
data class DimSeg(val axis: Char, val from: Double, val to: Double, val a: Vec3, val b: Vec3)

/** Dimension chains of the model: X along the front, Y along the right, Z (storeys) on the left. */
fun dimSegments(model: FrameModel): List<DimSeg> {
    if (model.nodes.isEmpty()) return emptyList()
    val xs = model.nodes.map { it.x }; val ys = model.nodes.map { it.y }; val zs = model.nodes.map { it.z }
    val size = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), zs.max() - zs.min(), 1.0)
    val off = 0.10 * size; val z0 = zs.min()
    fun uniq(v: List<Double>) = v.sorted().fold(ArrayList<Double>()) { acc, x -> if (acc.isEmpty() || x - acc.last() > 0.01) acc += x; acc }
    val out = ArrayList<DimSeg>()
    uniq(xs).zipWithNext { a, b -> out += DimSeg('X', a, b, Vec3(a, ys.min() - off, z0), Vec3(b, ys.min() - off, z0)) }
    uniq(ys).zipWithNext { a, b -> out += DimSeg('Y', a, b, Vec3(xs.max() + off, a, z0), Vec3(xs.max() + off, b, z0)) }
    uniq(zs).zipWithNext { a, b -> out += DimSeg('Z', a, b, Vec3(xs.min() - off, ys.min() - off, a), Vec3(xs.min() - off, ys.min() - off, b)) }
    return out
}

/** Orbit camera, hoistable so screens can set Top / Front / Right presets. */
/** Any orbit camera the view cube can drive (line view [Camera], solid view SceneCamera). */
interface OrbitCam { var yaw: Float; var pitch: Float; var zoom: Float; var panX: Float; var panY: Float }

class Camera(yaw: Float = -35f, pitch: Float = 25f) : OrbitCam {
    override var yaw by mutableFloatStateOf(yaw)
    override var pitch by mutableFloatStateOf(pitch)
    override var zoom by mutableFloatStateOf(1f)
    override var panX by mutableFloatStateOf(0f)
    override var panY by mutableFloatStateOf(0f)

    fun set(y: Float, p: Float) { yaw = y; pitch = p; zoom = 1f; panX = 0f; panY = 0f }
    /** Re-centre and reset zoom, keeping the viewing direction. */
    fun fit() { zoom = 1f; panX = 0f; panY = 0f }
    fun iso() = set(-35f, 25f)
    fun top() = set(0f, 90f)
    fun front() = set(0f, 0f)
    fun right() = set(90f, 0f)
}

/** Grid extents on the work plane: model bounds plus a margin, at least 6 m × 6 m. */
fun gridCorners(model: FrameModel, wp: WorkPlane): Pair<Vec3, Vec3> {
    val ns = model.nodes
    fun range(sel: (Node) -> Double): Pair<Double, Double> {
        if (ns.isEmpty()) return 0.0 to 6.0
        val lo = ns.minOf(sel) - 2 * wp.snap
        val hi = ns.maxOf(sel) + 2 * wp.snap
        val c = (lo + hi) / 2
        val half = max((hi - lo) / 2, 3.0)
        return ModelEditorSnap.floor(c - half, wp.snap) to ModelEditorSnap.ceil(c + half, wp.snap)
    }
    val (x0, x1) = range { it.x }; val (y0, y1) = range { it.y }; val (z0, z1) = range { it.z }
    return when (wp.plane) {
        Plane.XY -> Vec3(x0, y0, wp.offset) to Vec3(x1, y1, wp.offset)
        Plane.XZ -> Vec3(x0, wp.offset, minOf(z0, 0.0)) to Vec3(x1, wp.offset, z1)
        Plane.YZ -> Vec3(wp.offset, y0, minOf(z0, 0.0)) to Vec3(wp.offset, y1, z1)
    }
}

private object ModelEditorSnap {
    fun floor(v: Double, s: Double) = if (s > 0) kotlin.math.floor(v / s) * s else v
    fun ceil(v: Double, s: Double) = if (s > 0) kotlin.math.ceil(v / s) * s else v
}

/** Colour scale: the RFEM-like heat map, or light grey → black in the black-and-white (paper) look. */
fun shade(t: Float): Color = if (viewMono) lerp(Color(0xFFBDBDBD), Color(0xFF000000), t.coerceIn(0f, 1f)) else heat(t)

/** Blue → cyan → green → yellow → red, as RFEM's deformation colour scale. */
fun heat(t: Float): Color {
    val stops = listOf(Color(0xFF1565C0), Color(0xFF00ACC1), Color(0xFF43A047), Color(0xFFFDD835), Color(0xFFE53935))
    val x = t.coerceIn(0f, 1f) * (stops.size - 1)
    val i = x.toInt().coerceAtMost(stops.size - 2)
    return lerp(stops[i], stops[i + 1], x - i)
}

/**
 * Orbit view of a frame model: drag to rotate, pinch to zoom, tap a node to select it.
 * DEFORMED view: the shape grows in whenever results change and can keep oscillating,
 * coloured by total displacement. [deformScale] > 0 fixes the magnification so that
 * live load changes show the real growth of deflection.
 */
@Composable
fun FrameView3D(
    model: FrameModel,
    results: FrameResults?,
    view: ResultView,
    modifier: Modifier = Modifier,
    deformScale: Double = 0.0,
    animate: Boolean = true,
    selectedNode: Int? = null,
    onNodeTap: ((Int?) -> Unit)? = null,
    camera: Camera = remember { Camera() },
    workPlane: WorkPlane? = null,
    selectedMember: Int? = null,
    pendingNode: Int? = null,
    buckling: BucklingResult? = null,
    onTap: ((TapInfo) -> Unit)? = null,
    modeShape: Map<Int, List<Pair<Vec3, Vec3>>>? = null,
    modeLabel: String = "",
    selectedPanel: Int? = null,
    pendingNodes: List<Int> = emptyList(),
    /** Member id → design utilisation (IS 800); colours members in the MODEL view when not null. */
    memberUtil: Map<Int, Double>? = null,
    /** Dark "UCS space" look for the Workbench home (navy ground, light members, brand axis colours). */
    dark: Boolean = false,
    /** Show loads of this case only (null = all cases, "" = no loads). */
    loadCase: String? = null,
    /** 0…1: members appear bottom-up (build-in animation); loads and supports appear at 1. */
    reveal: Float = 1f,
    /** Double-tap re-centres the view (adds the double-tap delay to single taps, so off in editors). */
    doubleTapFit: Boolean = false,
    /** Called when the user touches the view (e.g. to stop an idle spin). */
    onTouch: (() -> Unit)? = null,
    /** Two-finger gestures pan as well as zoom; one finger always rotates. */
    twoFingerPan: Boolean = true,
    /** Multi-selection (Workbench edit mode). */
    selectedNodes: Set<Int> = emptySet(),
    selectedMembers: Set<Int> = emptySet(),
    /** Black-and-white paper look (white ground, black ink, grey scales). */
    mono: Boolean = false,
    /** Annotations: node numbers, member numbers, section names; grid dimension chains; UCS icon at the origin. */
    annotations: Annotations = Annotations(),
    /** Results in colour (deformation heat map, red / blue force diagrams, utilisation green → red) even in the B&W look. */
    resultColors: Boolean = false,
    /** Where the colour legend goes (top-left offset); null = top-right corner. */
    legendAt: androidx.compose.ui.unit.DpOffset? = null,
    /** Slab ids to highlight. */
    selectedSlab: Int? = null,
    /** One-finger drag selects instead of orbiting: 1 = window (drag →) / crossing (drag ←) box, 2 = lasso. */
    dragSelect: Int = 0,
    /** Result of a drag selection: nodes and members picked, and whether it was a crossing (touching) selection. */
    onDragSelect: ((Set<Int>, Set<Int>, Boolean) -> Unit)? = null,
    /** Long press: what was hit and where (screen px), for a context menu. */
    onLongPress: ((TapInfo, Offset) -> Unit)? = null,
) {
    val longCb by rememberUpdatedState(onLongPress)
    var selPath by remember { mutableStateOf<List<Offset>>(emptyList()) }
    val dragSelState by rememberUpdatedState(dragSelect)
    val dragCb by rememberUpdatedState(onDragSelect)
    val legendPx = legendAt?.let { with(androidx.compose.ui.platform.LocalDensity.current) { Offset(it.x.toPx(), it.y.toPx()) } }
    legendPos = legendPx
    viewDark = dark && !mono
    val annState by rememberUpdatedState(annotations)
    viewMono = mono && !resultColors
    val touchCallback by rememberUpdatedState(onTouch)
    var canvasSize by remember { mutableStateOf(Size(1f, 1f)) }
    val tapCallback by rememberUpdatedState(onNodeTap)
    val tapInfoCallback by rememberUpdatedState(onTap)
    val wpState by rememberUpdatedState(workPlane)
    val modelState by rememberUpdatedState(model)
    fun extras(m: FrameModel): List<Vec3> = (workPlane?.let { wp -> gridCorners(m, wp).toList() } ?: emptyList()) +
        (if (annotations.cad) cadExtent(m) else emptyList())

    val grow = remember { Animatable(1f) }
    LaunchedEffect(results) {
        if (results != null) { grow.snapTo(0f); grow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
    }
    val osc by rememberInfiniteTransition(label = "osc").animateFloat(
        initialValue = 0f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "phase",
    )
    val phase = grow.value * (if (animate && (view == ResultView.DEFORMED || view == ResultView.BUCKLING || view == ResultView.MODAL)) osc else 1f)

    val ink = if (mono) Color(0xFF111111) else if (dark) Color(0xFFBFD7EA) else Color(0xFF1B2A41)
    val pos = if (mono && !resultColors) Color(0xFF111111) else Color(0xFFC62828)
    val neg = if (mono && !resultColors) Color(0xFF7A7A7A) else Color(0xFF1565C0)
    val loadColor = if (mono) Color(0xFF3A3A3A) else Color(0xFFEF6C00)
    val selColor = if (mono) Color(0xFF000000) else Color(0xFFFFA000)

    Box(
        modifier
            .background(if (mono) Color.White else if (dark) Color(0xFF0E1726) else Color.White)
            .onSizeChanged { canvasSize = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(camera, twoFingerPan) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    touchCallback?.invoke()
                    val path = arrayListOf(down.position)
                    var multi = false
                    do {
                        val ev = awaitPointerEvent()
                        val fingers = ev.changes.count { it.pressed }
                        if (fingers >= 2) multi = true
                        val pan = ev.calculatePan(); val z = ev.calculateZoom()
                        if (dragSelState > 0 && fingers == 1 && !multi) {
                            ev.changes.firstOrNull { it.pressed }?.let { c -> if ((c.position - path.last()).getDistance() > 4f) { path += c.position; selPath = path.toList() } }
                            if (path.size > 2) ev.changes.forEach { if (it.positionChanged()) it.consume() }
                        } else if (fingers >= 2 && twoFingerPan) {
                            camera.panX += pan.x; camera.panY += pan.y
                        } else if (fingers == 1 || !twoFingerPan) {
                            camera.yaw += pan.x * 0.4f
                            camera.pitch = (camera.pitch + pan.y * 0.4f).coerceIn(-90f, 90f)
                        }
                        if (z != 1f) camera.zoom = (camera.zoom * z).coerceIn(0.3f, 12f)
                        if (dragSelState == 0 || multi) if (pan != Offset.Zero || z != 1f) ev.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (ev.changes.any { it.pressed })
                    if (dragSelState > 0 && !multi && path.size > 3 && (path.last() - path.first()).getDistance() > 24f) {
                        val m = modelState; val wp = wpState
                        val pj = Projector(m, camera.yaw, camera.pitch, camera.zoom, canvasSize.width, canvasSize.height,
                            (wp?.let { gridCorners(m, it).toList() } ?: emptyList()) + (if (annState.cad) cadExtent(m) else emptyList()), camera.panX, camera.panY)
                        val (ns, ms, crossing) = dragPick(m, pj, path, dragSelState)
                        dragCb?.invoke(ns, ms, crossing)
                    }
                    selPath = emptyList()
                }
            }
            .pointerInput(camera, doubleTapFit) {
                detectTapGestures(onDoubleTap = if (doubleTapFit) ({ camera.fit() }) else null, onLongPress = lp@{ pos ->
                    val cb = longCb ?: return@lp
                    val m = modelState; val wp = wpState
                    val pj = Projector(m, camera.yaw, camera.pitch, camera.zoom, canvasSize.width, canvasSize.height,
                        (wp?.let { gridCorners(m, it).toList() } ?: emptyList()) + (if (annState.cad) cadExtent(m) else emptyList()), camera.panX, camera.panY)
                    val hit = m.nodes.minByOrNull { (pj.screen(it.pos) - pos).getDistance() }?.takeIf { (pj.screen(it.pos) - pos).getDistance() < 48f }?.id
                    val mh = if (hit != null) null else m.members.map { mem -> mem.id to segmentDistance(pos, pj.screen(m.node(mem.i).pos), pj.screen(m.node(mem.j).pos)) }
                        .filter { it.second < 34f }.minByOrNull { it.second }?.first
                    val sh = if (hit != null || mh != null) null else m.slabs.firstOrNull { sl -> sl.nodes.all { id -> m.nodes.any { it.id == id } } &&
                        pointInPolygon(pos, sl.nodes.map { pj.screen(m.node(it).pos) }) }?.id
                    cb(TapInfo(hit, mh, null, null, slab = sh), pos)
                }) { tap ->
                    val m = modelState
                    val wp = wpState
                    val pj = Projector(m, camera.yaw, camera.pitch, camera.zoom, canvasSize.width, canvasSize.height,
                        (wp?.let { gridCorners(m, it).toList() } ?: emptyList()) + (if (annState.cad) cadExtent(m) else emptyList()), camera.panX, camera.panY)
                    // a tap on a dimension value (when dimensions are shown) edits that dimension
                    if (annState.dimensions && tapInfoCallback != null) {
                        val dh = dimSegments(m).map { d -> d to (((pj.screen(d.a) + pj.screen(d.b)) / 2f) - tap).getDistance() }.filter { it.second < 46f }.minByOrNull { it.second }
                        if (dh != null) { tapInfoCallback?.invoke(TapInfo(null, null, null, null, dh.first)); return@detectTapGestures }
                    }
                    val hit = m.nodes.minByOrNull { (pj.screen(it.pos) - tap).getDistance() }
                    val nodeHit = if (hit != null && (pj.screen(hit.pos) - tap).getDistance() < 48f) hit.id else null
                    tapCallback?.invoke(nodeHit)
                    val info = tapInfoCallback ?: return@detectTapGestures
                    val memberHit = if (nodeHit != null) null else m.members.map { mem ->
                        mem.id to segmentDistance(tap, pj.screen(m.node(mem.i).pos), pj.screen(m.node(mem.j).pos))
                    }.filter { it.second < 30f }.minByOrNull { it.second }?.first
                    val panelHit = if (nodeHit != null || memberHit != null) null else m.panels.firstOrNull { p ->
                        pointInPolygon(tap, p.nodes.map { pj.screen(m.node(it).pos) })
                    }?.id
                    val slabHit = if (nodeHit != null || memberHit != null) null else m.slabs.firstOrNull { sl ->
                        sl.nodes.all { id -> m.nodes.any { it.id == id } } && pointInPolygon(tap, sl.nodes.map { pj.screen(m.node(it).pos) })
                    }?.id
                    val pp = wp?.let { w ->
                        pj.onPlane(tap, w.plane, w.offset)?.let { p ->
                            Vec3(snap(p.x, w.snap), snap(p.y, w.snap), snap(p.z, w.snap))
                        }
                    }
                    info(TapInfo(nodeHit, memberHit, pp, panelHit, slab = slabHit))
                }
            },
    ) {
        if (selPath.size > 1) Canvas(Modifier.fillMaxSize().zIndex(3f)) {
            val a = selPath.first(); val b = selPath.last()
            if (dragSelect == 2) {
                val path = Path().apply { moveTo(a.x, a.y); selPath.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                drawPath(path, Color(0x22000000)); drawPath(path, Color.Black, style = Stroke(2.5f))
            } else {
                val crossing = b.x < a.x
                val tl = Offset(minOf(a.x, b.x), minOf(a.y, b.y)); val sz = androidx.compose.ui.geometry.Size(abs(b.x - a.x), abs(b.y - a.y))
                drawRect(if (crossing) Color(0x2243A047) else Color(0x221565C0), tl, sz)
                drawRect(if (mono) Color.Black else if (crossing) Color(0xFF2E7D32) else Color(0xFF1565C0), tl, sz,
                    style = Stroke(2.5f, pathEffect = if (crossing) androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(14f, 9f)) else null))
            }
        }
        Canvas(Modifier.fillMaxSize()) {
            val pj = Projector(model, camera.yaw, camera.pitch, camera.zoom, size.width, size.height, extras(model), camera.panX, camera.panY)
            val modelSize = pj.modelSize
            workPlane?.takeIf { it.visible }?.let { grid(pj, model, it) }
            model.grids?.let { structGrid(pj, it, workPlane) }
            if (annotations.cad && model.cad.isNotEmpty()) drawCad(pj, model)
            // floor slabs: light fill, outline, label
            for (sl in model.slabs) {
                if (sl.nodes.any { id -> model.nodes.none { it.id == id } }) continue
                val pts = sl.nodes.map { pj.screen(model.node(it).pos) }
                val path = androidx.compose.ui.graphics.Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) }; close() }
                val sel = sl.id == selectedSlab
                drawPath(path, Color(0xFF9E9E9E).copy(alpha = if (sel) 0.45f else 0.16f))
                if (sel) drawPath(path, Color.Black, style = Stroke(3f))
                val c = pts.reduce { a, b -> a + b } / pts.size.toFloat()
                drawIntoCanvas { it.nativeCanvas.drawText("S${sl.id} · ${(sl.t * 1000).toInt()}", c.x - 30f, c.y, Paint().apply { textSize = 20f; isAntiAlias = true; color = android.graphics.Color.DKGRAY }) }
            }
            axesTriad(pj)

            val faded = view != ResultView.MODEL
            for (p in model.panels) {
                val poly = p.nodes.map { pj.screen(model.node(it).pos) }
                val path = Path().apply { moveTo(poly[0].x, poly[0].y); for (q in 1 until 4) lineTo(poly[q].x, poly[q].y); close() }
                val sel = p.id == selectedPanel
                drawPath(path, if (sel) Color(0x55FFA000) else Color(0x332196F3))
                drawPath(path, if (sel) Color(0xFFFFA000) else Color(0xFF90A4AE), style = Stroke(if (sel) 3f else 1.2f))
                if (p.pressure != 0.0 && view == ResultView.MODEL) {
                    val c = p.nodes.map { model.node(it).pos }.reduce { a, b -> a + b } * 0.25
                    val nrm = ((model.node(p.nodes[2]).pos - model.node(p.nodes[0]).pos) cross (model.node(p.nodes[3]).pos - model.node(p.nodes[1]).pos)).unit()
                    val dir = pj.pixelDir(nrm * (if (p.pressure > 0) 1.0 else -1.0))
                    val dl = dir.getDistance().coerceAtLeast(1e-3f)
                    val tip = pj.screen(c)
                    drawArrow(tip - Offset(dir.x / dl, dir.y / dl) * 34f, tip, loadColor.copy(alpha = 0.8f), 2f)
                }
            }
            val order = if (reveal >= 1f) null else model.members.sortedWith(compareBy({ minOf(model.node(it.i).z, model.node(it.j).z) }, { model.node(it.i).x }))
            val shownIds = order?.take(kotlin.math.ceil(reveal * order.size).toInt())?.map { it.id }?.toHashSet()
            for (m in model.members) {
                if (shownIds != null && m.id !in shownIds) continue
                val sel = m.id == selectedMember || m.id in selectedMembers
                val u = if (!faded) memberUtil?.get(m.id) else null
                val pa = pj.screen(model.node(m.i).pos); val pb = pj.screen(model.node(m.j).pos)
                if (sel && mono) drawLine(Color(0x33000000), pa, pb, 16f)
                drawLine(
                    if (sel) selColor else if (u != null) (if (u > 1.0) (if (mono && !resultColors) Color.Black else Color(0xFFD50000)) else shade(u.toFloat())) else if (faded) ink.copy(alpha = 0.25f) else ink,
                    pa, pb, if (sel) 6f else if (u != null) (if (mono) 2.5f + 4.5f * u.toFloat().coerceAtMost(1.3f) else 7f) else if (faded) 2f else if (mono) 3f else 4f,
                )
                if (u != null && mono && u > 1.0) drawLine(Color.White, pa, pb, 2f, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                if (u != null && (u > 0.9 || model.members.size <= 30)) {
                    val mid = (pa + pb) / 2f
                    drawIntoCanvas { it.nativeCanvas.drawText((if (u > 1.0) "✘ " else "") + "%.2f".format(u), mid.x + 5, mid.y - 5,
                        Paint().apply { textSize = 21f; isAntiAlias = true; color = if (viewDark) android.graphics.Color.WHITE else android.graphics.Color.BLACK
                            if (u > 1.0) typeface = android.graphics.Typeface.DEFAULT_BOLD }) }
                }
                if (m.hingeI || m.hingeJ) {
                    val a = model.node(m.i).pos; val b = model.node(m.j).pos
                    if (m.hingeI) drawCircle(Color.White, 6f, pj.screen(a + (b - a) * 0.06), style = androidx.compose.ui.graphics.drawscope.Fill)
                    if (m.hingeI) drawCircle(ink, 6f, pj.screen(a + (b - a) * 0.06), style = Stroke(2f))
                    if (m.hingeJ) drawCircle(Color.White, 6f, pj.screen(a + (b - a) * 0.94), style = androidx.compose.ui.graphics.drawscope.Fill)
                    if (m.hingeJ) drawCircle(ink, 6f, pj.screen(a + (b - a) * 0.94), style = Stroke(2f))
                }
            }
            if (reveal >= 1f) supports(pj, model)
            if (!faded && memberUtil != null) utilLegend()
            for (n in model.nodes) {
                if (shownIds != null && model.members.none { (it.i == n.id || it.j == n.id) && it.id in shownIds }) continue
                val p = pj.screen(n.pos)
                if (n.id == selectedNode || n.id == pendingNode || n.id in pendingNodes || n.id in selectedNodes) drawCircle(selColor, 16f, p, style = Stroke(4f))
                drawCircle(ink, 4.5f, p)
            }
            if (reveal >= 1f && loadCase != "" && view == ResultView.MODEL) loads(pj, model, loadColor, loadCase)
            if (reveal >= 1f) annotate(pj, model, annotations, ink)

            if (view == ResultView.BUCKLING || view == ResultView.MODAL) {
                val shape = (if (view == ResultView.MODAL) modeShape else buckling?.modeShape) ?: return@Canvas
                val label = if (view == ResultView.MODAL) modeLabel else buckling?.let { "λcr = ${"%.3f".format(it.lambda)}  (${it.combination})" } ?: ""
                val k = 0.12 * modelSize * (if (view == ResultView.MODAL && animate) (2 * osc - 1) * grow.value else phase)
                for ((_, pts) in shape) {
                    val poly = pts.map { (p, d) -> pj.screen(p + d * k) }
                    for (a in 1 until poly.size) {
                        val t = ((pts[a].second.length + pts[a - 1].second.length) / 2).toFloat()
                        drawLine(shade(t), poly[a - 1], poly[a], 5f)
                    }
                }
                drawIntoCanvas {
                    it.nativeCanvas.drawText(
                        label, 16f, 36f,
                        Paint().apply { textSize = 30f; isAntiAlias = true; color = if (viewDark) android.graphics.Color.WHITE else android.graphics.Color.BLACK },
                    )
                }
                return@Canvas
            }

            if (results == null) return@Canvas

            when (view) {
                ResultView.MODEL, ResultView.BUCKLING, ResultView.MODAL -> {}
                ResultView.DEFORMED -> {
                    val maxD = max(results.maxDisplacement().second, results.maxMemberDeflection())
                    val k = if (deformScale > 0) deformScale else if (maxD > 1e-12) 0.08 * modelSize / maxD else 1.0
                    val kk = k * phase
                    val colourMax = maxD.coerceAtLeast(1e-12)
                    for (p in model.panels) {
                        val disp = p.nodes.map { id -> results.nodeDisplacements[id]!!.let { d -> Vec3(d[0], d[1], d[2]) } }
                        val poly = p.nodes.mapIndexed { q, id -> pj.screen(model.node(id).pos + disp[q] * kk) }
                        val mean = disp.sumOf { it.length } / 4
                        val path = Path().apply { moveTo(poly[0].x, poly[0].y); for (q in 1 until 4) lineTo(poly[q].x, poly[q].y); close() }
                        drawPath(path, shade((mean / colourMax).toFloat()).copy(alpha = 0.55f))
                        drawPath(path, Color(0x66000000), style = Stroke(1f))
                    }
                    for (m in model.members) {
                        val real = results.deformedShape(m.id, 1.0, 16)
                        val zero = results.deformedShape(m.id, 0.0, 16)
                        val shown = results.deformedShape(m.id, kk, 16)
                        for (a in 1 until shown.size) {
                            val d = (real[a] - zero[a]).length
                            drawLine(shade((d / colourMax).toFloat()), pj.screen(shown[a - 1]), pj.screen(shown[a]), 5f)
                        }
                    }
                    legend(maxD)
                }
                else -> {
                    val stations = model.members.associate { it.id to results.internalForces(it.id, 20) }
                    val maxV = stations.values.flatten().maxOfOrNull { abs(value(it, view)) } ?: 0.0
                    if (maxV < 1e-9) return@Canvas
                    val k = 0.12 * modelSize / maxV * grow.value
                    val paint = Paint().apply { textSize = 26f; isAntiAlias = true }
                    for (m in model.members) {
                        val ax = results.memberAxes[m.id]!!
                        val p0 = model.node(m.i).pos
                        val dir = if (view == ResultView.VY || view == ResultView.MZ) ax.y else ax.z
                        val st = stations[m.id]!!
                        val base = st.map { p0 + ax.x * it.s }
                        val tip = st.map { p0 + ax.x * it.s + dir * (value(it, view) * k) }
                        for (a in 1 until st.size) {
                            val c = if (value(st[a], view) >= 0) pos else neg
                            drawLine(c, pj.screen(tip[a - 1]), pj.screen(tip[a]), 2.5f)
                            drawLine(c.copy(alpha = 0.35f), pj.screen(base[a]), pj.screen(tip[a]), 1.2f)
                        }
                        val ext = st.indices.maxByOrNull { abs(value(st[it], view)) }!!
                        val ev = value(st[ext], view)
                        if (abs(ev) > 0.05 * maxV) {
                            val sp0 = pj.screen(tip[ext])
                            paint.color = (if (ev >= 0) pos else neg).toArgb()
                            drawIntoCanvas { it.nativeCanvas.drawText("%.1f".format(ev), sp0.x + 4, sp0.y - 4, paint) }
                        }
                    }
                }
            }
        }
    }
}

private fun pointInPolygon(p: Offset, poly: List<Offset>): Boolean {
    var inside = false
    var j = poly.size - 1
    for (i in poly.indices) {
        val a = poly[i]; val b = poly[j]
        if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y + 1e-9f) + a.x) inside = !inside
        j = i
    }
    return inside
}

private fun snap(v: Double, s: Double) = if (s > 0) Math.round(v / s) * s else v

private fun segmentDistance(p: Offset, a: Offset, b: Offset): Float {
    val ab = b - a
    val l2 = ab.x * ab.x + ab.y * ab.y
    if (l2 < 1e-6f) return (p - a).getDistance()
    val t = (((p - a).x * ab.x + (p - a).y * ab.y) / l2).coerceIn(0f, 1f)
    return (p - (a + ab * t)).getDistance()
}

/** Set by FrameView3D for its draw helpers (UI thread only). */
private var viewDark = false
private var viewMono = false

private fun DrawScope.grid(pj: Projector, model: FrameModel, wp: WorkPlane) {
    val (lo, hi) = gridCorners(model, wp)
    val c = if (viewMono) Color(0xFFE0E0E0) else if (viewDark) Color(0xFF24364F) else Color(0xFFB0BEC5)
    val s = wp.snap.coerceAtLeast(0.1)
    fun lines(u0: Double, u1: Double, v0: Double, v1: Double, pt: (Double, Double) -> Vec3) {
        var u = u0
        var guard = 0
        while (u <= u1 + 1e-9 && guard++ < 200) { drawLine(c, pj.screen(pt(u, v0)), pj.screen(pt(u, v1)), 1f); u += s }
        var v = v0
        guard = 0
        while (v <= v1 + 1e-9 && guard++ < 200) { drawLine(c, pj.screen(pt(u0, v)), pj.screen(pt(u1, v)), 1f); v += s }
    }
    when (wp.plane) {
        Plane.XY -> lines(lo.x, hi.x, lo.y, hi.y) { u, v -> Vec3(u, v, wp.offset) }
        Plane.XZ -> lines(lo.x, hi.x, lo.z, hi.z) { u, v -> Vec3(u, wp.offset, v) }
        Plane.YZ -> lines(lo.y, hi.y, lo.z, hi.z) { u, v -> Vec3(wp.offset, u, v) }
    }
}

/** Structural grid lines (dash-dot) with bubbles: plan grid at the work-plane level, or the elevation grid (columns × levels). */
private fun DrawScope.structGrid(pj: Projector, g: com.structura.core.fem.GridSystem, wp: WorkPlane?) {
    val ink = if (viewDark) Color(0xFFB0BEC5) else Color(0xFF555555)
    val dash = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(22f, 7f, 4f, 7f))
    val paint = Paint().apply { textSize = 28f; isAntiAlias = true; textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.BOLD) }
    val ext = 1.2
    fun bubble(p: Vec3, label: String) {
        val c = pj.screen(p)
        drawCircle(Color.White, 20f, c); drawCircle(ink, 20f, c, style = Stroke(2f))
        drawIntoCanvas { it.nativeCanvas.drawText(label, c.x, c.y + 10f, paint) }
    }
    fun line(a: Vec3, b: Vec3) = drawLine(ink, pj.screen(a), pj.screen(b), 1.6f, pathEffect = dash)
    val x0 = g.xs.first() - ext; val x1 = g.xs.last() + ext; val y0 = g.ys.first() - ext; val y1 = g.ys.last() + ext
    when (wp?.plane) {
        Plane.XZ -> {
            val z0 = g.levels.first() - 0.6; val z1 = g.levels.last() + 0.8; val y = wp?.offset ?: 0.0
            g.xs.forEachIndexed { i, x -> line(Vec3(x, y, z0), Vec3(x, y, z1)); bubble(Vec3(x, y, z1 + 0.3), g.xLabel(i)) }
            g.levels.forEachIndexed { k, z -> line(Vec3(x0, y, z), Vec3(x1, y, z)); bubble(Vec3(x0 - 0.5, y, z), g.levelLabel(k)) }
        }
        Plane.YZ -> {
            val z0 = g.levels.first() - 0.6; val z1 = g.levels.last() + 0.8; val x = wp?.offset ?: 0.0
            g.ys.forEachIndexed { j, y -> line(Vec3(x, y, z0), Vec3(x, y, z1)); bubble(Vec3(x, y, z1 + 0.3), g.yLabel(j)) }
            g.levels.forEachIndexed { k, z -> line(Vec3(x, y0, z), Vec3(x, y1, z)); bubble(Vec3(x, y0 - 0.5, z), g.levelLabel(k)) }
        }
        else -> {
            val z = wp?.offset ?: g.levels.first()
            g.xs.forEachIndexed { i, x -> line(Vec3(x, y0, z), Vec3(x, y1, z)); bubble(Vec3(x, y0 - 0.4, z), g.xLabel(i)) }
            g.ys.forEachIndexed { j, y -> line(Vec3(x0, y, z), Vec3(x1, y, z)); bubble(Vec3(x0 - 0.4, y, z), g.yLabel(j)) }
        }
    }
}

private fun DrawScope.axesTriad(pj: Projector) {
    val o = Offset(44f, size.height - 44f)
    val paint = Paint().apply { textSize = 26f; isAntiAlias = true }
    val axes = if (viewMono) listOf(Triple(Vec3.X, Color.Black, "X"), Triple(Vec3.Y, Color(0xFF555555), "Y"), Triple(Vec3.Z, Color.Black, "Z"))
    else if (viewDark) listOf(Triple(Vec3.X, Color(0xFFF5A524), "X"), Triple(Vec3.Y, Color(0xFF3DD6F5), "Y"), Triple(Vec3.Z, Color(0xFF4ADE80), "Z"))
    else listOf(Triple(Vec3.X, Color.Red, "X"), Triple(Vec3.Y, Color(0xFF2E7D32), "Y"), Triple(Vec3.Z, Color.Blue, "Z"))
    for ((v, c, l) in axes) {
        val (x, y) = pj.proj(v)
        val e = Offset(o.x + (x * 30).toFloat(), o.y - (y * 30).toFloat())
        drawLine(c, o, e, 3f)
        paint.color = c.toArgb()
        drawIntoCanvas { it.nativeCanvas.drawText(l, e.x + 3, e.y, paint) }
    }
}

private fun DrawScope.supports(pj: Projector, model: FrameModel) {
    val g = Color(0xFF2E7D32)
    for (s in model.supports) {
        val p = pj.screen(model.node(s.node).pos)
        if (s.restraints.all { it }) {
            drawRect(g, Offset(p.x - 13f, p.y), Size(26f, 12f))
        } else {
            val path = Path().apply { moveTo(p.x, p.y); lineTo(p.x - 14f, p.y + 22f); lineTo(p.x + 14f, p.y + 22f); close() }
            drawPath(path, g, style = Stroke(3f))
        }
    }
}

/** Load arrows: nodal forces scaled to the largest one, gravity UDLs as rows of small arrows. */
/** Load value with sensible precision: 0.42 · 4.2 · 42 kN. */
internal fun kn(v: Double): String = when {
    kotlin.math.abs(v) >= 10 -> "%.0f kN".format(v)
    kotlin.math.abs(v) >= 1 -> "%.1f kN".format(v)
    else -> "%.2f kN".format(v)
}

private fun DrawScope.loads(pj: Projector, model: FrameModel, c: Color, case: String? = null) {
    // one resultant per node and case shown, so overlapping arrows from many small loads do not pile up
    val byNode = model.nodalLoads.filter { case == null || it.case == case }.groupBy { it.node }.mapValues { (_, ls) ->
        Vec3(ls.sumOf { it.values[0] }, ls.sumOf { it.values[1] }, ls.sumOf { it.values[2] })
    }.filterValues { it.length > 1e-9 }
    val maxF = byNode.values.maxOfOrNull { it.length } ?: 0.0
    val paint = Paint().apply { textSize = 24f; isAntiAlias = true; color = c.toArgb() }
    // labels only where they stay readable: all when few, else the largest few
    val labelled = byNode.entries.sortedByDescending { it.value.length }.take(if (byNode.size <= 10) byNode.size else 4).map { it.key }.toHashSet()
    for ((node, f) in byNode) {
        val tip = pj.screen(model.node(node).pos)
        val len = 30f + 60f * (f.length / maxF).toFloat()
        val d = pj.pixelDir(f.unit())
        val dl = d.getDistance().coerceAtLeast(1e-3f)
        val u = Offset(d.x / dl, d.y / dl)
        val tail = tip - u * len
        drawArrow(tail, tip, c, 3f)
        if (node in labelled) drawIntoCanvas { it.nativeCanvas.drawText(kn(f.length), tail.x + 4, tail.y - 4, paint) }
    }
    val mls = model.memberLoads.filter { case == null || it.case == case }
    val maxQ = mls.maxOfOrNull { maxOf(kotlin.math.abs(it.w), kotlin.math.abs(it.w2 ?: it.w)) } ?: 0.0
    for (ml in mls) {
        if (ml.dir != LoadDir.GLOBAL_Z || maxQ == 0.0) continue
        val m = model.members.firstOrNull { it.id == ml.member } ?: continue
        val a = model.node(m.i).pos
        val b = model.node(m.j).pos
        val len = (b - a).length
        val s0 = (ml.a ?: 0.0).coerceIn(0.0, len); val s1 = (ml.b ?: len).coerceIn(s0, len)
        for (k in 0..5) {
            val s = s0 + (s1 - s0) * (k + 0.5) / 6
            val q = ml.w + ((ml.w2 ?: ml.w) - ml.w) * (k + 0.5) / 6
            if (kotlin.math.abs(q) < 1e-9) continue
            val p = pj.screen(a + (b - a) * (s / len))
            val h = (10f + 26f * (kotlin.math.abs(q) / maxQ).toFloat()) * (if (q < 0) 1f else -1f)
            drawArrow(Offset(p.x, p.y - h), p, c.copy(alpha = 0.7f), 1.6f)
        }
    }
}

private fun DrawScope.drawArrow(from: Offset, to: Offset, c: Color, w: Float) {
    drawLine(c, from, to, w)
    val d = to - from
    val l = d.getDistance().coerceAtLeast(1e-3f)
    val u = Offset(d.x / l, d.y / l)
    val n = Offset(-u.y, u.x)
    val h = 7f + w * 2
    drawLine(c, to, to - u * h + n * (h * 0.5f), w)
    drawLine(c, to, to - u * h - n * (h * 0.5f), w)
}

private var legendPos: Offset? = null

private fun DrawScope.utilLegend() {
    val x0 = legendPos?.x ?: (size.width - 150f)
    val y0 = legendPos?.y ?: 16f
    for (k in 0 until 20) drawRect(shade(k / 19f), Offset(x0 + k * 6f, y0), Size(6f, 14f))
    drawRect(Color(0xFFD50000), Offset(x0 + 124f, y0), Size(14f, 14f))
    val paint = Paint().apply { textSize = 22f; isAntiAlias = true; color = if (viewDark) android.graphics.Color.LTGRAY else android.graphics.Color.DKGRAY }
    drawIntoCanvas {
        it.nativeCanvas.drawText("η 0", x0, y0 + 36f, paint)
        it.nativeCanvas.drawText("1.0  >1", x0 + 72f, y0 + 36f, paint)
    }
}

private fun DrawScope.legend(maxD: Double) {
    val x0 = legendPos?.x ?: (size.width - 150f)
    val y0 = legendPos?.y ?: 16f
    for (k in 0 until 20) drawRect(shade(k / 19f), Offset(x0 + k * 6f, y0), Size(6f, 14f))
    val paint = Paint().apply { textSize = 22f; isAntiAlias = true; color = if (viewDark) android.graphics.Color.LTGRAY else android.graphics.Color.DKGRAY }
    drawIntoCanvas {
        it.nativeCanvas.drawText("0", x0, y0 + 36f, paint)
        it.nativeCanvas.drawText("%.2f mm".format(maxD * 1000), x0 + 58f, y0 + 36f, paint)
    }
}


/** What the main space writes on the model. [ucsOrigin] = origin of the user coordinate system (work plane). */
data class Annotations(
    val nodeIds: Boolean = false, val memberIds: Boolean = false, val sections: Boolean = false,
    val dimensions: Boolean = false, val ucs: Boolean = true, val ucsOrigin: Vec3 = Vec3(0.0, 0.0, 0.0),
    /** Draw the CAD layer (survey / DXF) under the frame. */
    val cad: Boolean = true,
)

/** Corners of the CAD layer's extent (so the view fits the drawing too). */
fun cadExtent(m: FrameModel): List<Vec3> {
    if (m.cad.isEmpty()) return emptyList()
    val ps = m.cad.flatMap { e -> if (e.kind == com.structura.core.fem.CadKind.CIRCLE || e.kind == com.structura.core.fem.CadKind.ARC) e.pts.take(1).flatMap { c -> listOf(c + Vec3(e.r, e.r, 0.0), c - Vec3(e.r, e.r, 0.0)) } else e.pts }
    val xs = listOf(ps.minOf { it.x }, ps.maxOf { it.x }); val ys = listOf(ps.minOf { it.y }, ps.maxOf { it.y }); val zs = listOf(ps.minOf { it.z }, ps.maxOf { it.z })
    return xs.flatMap { x -> ys.flatMap { y -> zs.map { z -> Vec3(x, y, z) } } }
}

/** Snap points of the CAD layer: line / polyline vertices and midpoints, circle centres. */
fun cadSnapPoints(m: FrameModel): List<Vec3> = m.cad.flatMap { e ->
    when (e.kind) {
        com.structura.core.fem.CadKind.LINE, com.structura.core.fem.CadKind.PLINE -> {
            val segs = e.pts.zipWithNext() + (if (e.closed && e.pts.size > 2) listOf(e.pts.last() to e.pts.first()) else emptyList())
            e.pts + segs.map { (a, b) -> (a + b) * 0.5 }
        }
        com.structura.core.fem.CadKind.CIRCLE, com.structura.core.fem.CadKind.ARC -> e.pts.take(1)
        else -> emptyList()
    }
}

private fun DrawScope.drawCad(pj: Projector, model: FrameModel) {
    val col = if (viewMono) Color(0xFF9A9A9A) else Color(0xFF6B8CA8)
    val paint = Paint().apply { textSize = 18f; isAntiAlias = true; color = col.toArgb() }
    for (e in model.cad) when (e.kind) {
        com.structura.core.fem.CadKind.LINE, com.structura.core.fem.CadKind.PLINE -> {
            for ((a, b) in e.pts.zipWithNext()) drawLine(col, pj.screen(a), pj.screen(b), if (e.layer == "WALLS") 2.2f else 1.2f)
            if (e.closed && e.pts.size > 2) drawLine(col, pj.screen(e.pts.last()), pj.screen(e.pts.first()), if (e.layer == "WALLS") 2.2f else 1.2f)
        }
        com.structura.core.fem.CadKind.CIRCLE, com.structura.core.fem.CadKind.ARC -> {
            val c = e.pts.firstOrNull() ?: continue
            val a0 = if (e.kind == com.structura.core.fem.CadKind.ARC) e.a0 else 0.0
            var a1 = if (e.kind == com.structura.core.fem.CadKind.ARC) e.a1 else 2 * Math.PI
            if (a1 < a0) a1 += 2 * Math.PI
            val n = 28
            val pts = (0..n).map { k -> val t = a0 + (a1 - a0) * k / n; pj.screen(c + Vec3(e.r * kotlin.math.cos(t), e.r * kotlin.math.sin(t), 0.0)) }
            for ((p, q) in pts.zipWithNext()) drawLine(col, p, q, 1.2f)
        }
        com.structura.core.fem.CadKind.TEXT -> e.pts.firstOrNull()?.let { p -> val s = pj.screen(p); drawIntoCanvas { it.nativeCanvas.drawText(e.text, s.x, s.y, paint) } }
        com.structura.core.fem.CadKind.DIM -> if (e.pts.size >= 2) {
            val a = pj.screen(e.pts[0]); val b = pj.screen(e.pts[1])
            drawLine(col, a, b, 1f)
            val mid = (a + b) / 2f
            drawIntoCanvas { it.nativeCanvas.drawText(String.format(java.util.Locale.US, "%.0f", (e.pts[1] - e.pts[0]).length * 1000), mid.x, mid.y - 4, paint) }
        }
    }
}

private fun DrawScope.annotate(pj: Projector, model: FrameModel, an: Annotations, ink: Color) {
    if (model.nodes.isEmpty()) return
    val paint = Paint().apply { textSize = 20f; isAntiAlias = true; color = ink.toArgb() }
    val bold = Paint().apply { textSize = 21f; isAntiAlias = true; color = ink.toArgb(); typeface = android.graphics.Typeface.DEFAULT_BOLD }
    val halo = Paint().apply { textSize = 20f; isAntiAlias = true; color = android.graphics.Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 4f }
    fun text(t: String, at: Offset, p: Paint = paint) = drawIntoCanvas { c ->
        halo.textSize = p.textSize; c.nativeCanvas.drawText(t, at.x, at.y, halo); c.nativeCanvas.drawText(t, at.x, at.y, p)
    }
    val xs = model.nodes.map { it.x }; val ys = model.nodes.map { it.y }; val zs = model.nodes.map { it.z }
    val size = maxOf(xs.max() - xs.min(), ys.max() - ys.min(), zs.max() - zs.min(), 1.0)
    // UCS icon (AutoCAD style): X, Y, Z arrows from the UCS origin with a small square at the origin
    if (an.ucs) {
        val o = an.ucsOrigin; val l = 0.12 * size
        val po = pj.screen(o)
        for ((d, name) in listOf(Vec3.X to "X", Vec3.Y to "Y", Vec3.Z to "Z")) {
            val tip = pj.screen(o + d * l)
            drawArrow(po, tip, ink, 2.2f)
            text(name, tip + Offset(4f, -4f), bold)
        }
        drawRect(ink, po - Offset(5f, 5f), androidx.compose.ui.geometry.Size(10f, 10f), style = Stroke(1.6f))
        text("UCS", po + Offset(8f, 18f))
    }
    if (an.nodeIds) for (n in model.nodes) text("N${n.id}", pj.screen(n.pos) + Offset(6f, -6f))
    if (an.memberIds || an.sections) for (m in model.members) {
        val a = pj.screen(model.node(m.i).pos); val b = pj.screen(model.node(m.j).pos)
        val mid = (a + b) / 2f
        val t = listOfNotNull(if (an.memberIds) "M${m.id}" else null, if (an.sections) m.section.name else null).joinToString(" ")
        text(t, mid + Offset(5f, 16f))
    }
    if (an.dimensions) {
        // grid dimension chains (tap a value to edit it)
        val off = 0.10 * size
        val z0 = zs.min()
        fun uniq(v: List<Double>) = v.sorted().fold(ArrayList<Double>()) { acc, x -> if (acc.isEmpty() || x - acc.last() > 0.01) acc += x; acc }
        val ux = uniq(xs); val uy = uniq(ys); val uz = uniq(zs)
        for (d in dimSegments(model)) {
            val sa = pj.screen(d.a); val sb = pj.screen(d.b)
            val normal = when (d.axis) { 'X' -> Vec3(0.0, -1.0, 0.0); 'Y' -> Vec3(1.0, 0.0, 0.0); else -> Vec3(-1.0, -1.0, 0.0).unit() }
            drawLine(ink, sa, sb, 1.3f)
            for (q in listOf(d.a, d.b)) {
                val sq = pj.screen(q)
                drawLine(ink, sq + Offset(-5f, 5f), sq + Offset(5f, -5f), 1.6f)
                drawLine(ink.copy(alpha = 0.45f), sq, pj.screen(q - normal * (off * 0.6)), 0.8f)
            }
            val mid = (sa + sb) / 2f
            val t = String.format(java.util.Locale.US, "%.2f", d.to - d.from)
            // value in a small box so it reads as editable
            val w = paint.measureText(t) + 10f
            drawRect(Color.White, mid + Offset(-w / 2, -16f), androidx.compose.ui.geometry.Size(w, 22f))
            drawRect(ink.copy(alpha = 0.6f), mid + Offset(-w / 2, -16f), androidx.compose.ui.geometry.Size(w, 22f), style = Stroke(1f))
            drawIntoCanvas { it.nativeCanvas.drawText(t, mid.x - w / 2 + 5f, mid.y + 1f, paint) }
        }
        // overall lengths outside the chains
        if (ux.size > 2) text("ΣX ${String.format(java.util.Locale.US, "%.2f", ux.last() - ux.first())} m", pj.screen(Vec3(ux.last(), ys.min() - 1.8 * off, z0)), bold)
        if (uy.size > 2) text("ΣY ${String.format(java.util.Locale.US, "%.2f", uy.last() - uy.first())} m", pj.screen(Vec3(xs.max() + 1.8 * off, uy.last(), z0)), bold)
        if (uz.size > 2) text("ΣH ${String.format(java.util.Locale.US, "%.2f", uz.last() - uz.first())} m", pj.screen(Vec3(xs.min() - 1.6 * off, ys.min() - off, uz.last())), bold)
    }
}


/**
 * Nodes / members picked by a drag: [mode] 1 = box — dragged left→right a WINDOW (members fully inside), right→left a
 * CROSSING (members touching the box); 2 = lasso (window rule inside the drawn outline).
 */
fun dragPick(m: FrameModel, pj: Projector, path: List<Offset>, mode: Int): Triple<Set<Int>, Set<Int>, Boolean> {
    val a = path.first(); val b = path.last()
    val crossing = mode == 1 && b.x < a.x
    val x0 = minOf(a.x, b.x); val x1 = maxOf(a.x, b.x); val y0 = minOf(a.y, b.y); val y1 = maxOf(a.y, b.y)
    fun inside(p: Offset) = if (mode == 2) pointInPolygon(p, path) else p.x in x0..x1 && p.y in y0..y1
    val sp = m.nodes.associate { it.id to pj.screen(it.pos) }
    val nodes = m.nodes.filter { inside(sp.getValue(it.id)) }.map { it.id }.toSet()
    fun cross(p: Offset, q: Offset, r: Offset, s: Offset): Boolean {
        fun o(a: Offset, b: Offset, c: Offset) = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
        return o(p, q, r) * o(p, q, s) < 0 && o(r, s, p) * o(r, s, q) < 0
    }
    val edges = listOf(Offset(x0, y0) to Offset(x1, y0), Offset(x1, y0) to Offset(x1, y1), Offset(x1, y1) to Offset(x0, y1), Offset(x0, y1) to Offset(x0, y0))
    val members = m.members.filter { mem ->
        val p = sp[mem.i] ?: return@filter false; val q = sp[mem.j] ?: return@filter false
        if (crossing) inside(p) || inside(q) || edges.any { (r, s) -> cross(p, q, r, s) } else inside(p) && inside(q)
    }.map { it.id }.toSet()
    return Triple(nodes, members, crossing)
}
