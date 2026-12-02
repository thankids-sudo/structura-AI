package com.structura.app.ui.fem

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interactive view cube / UCS cube (AutoCAD-style) for the main space:
 *  • tap a face → that plan / elevation (TOP, FRONT, RIGHT, BACK, LEFT, BOTTOM),
 *  • tap near an edge → the edge view, near a corner → the isometric from that corner,
 *  • drag on the cube → orbit; the camera turns smoothly to the chosen view.
 * The cube follows the main camera, with the X / Y / Z axes of the UCS drawn from its rear corner.
 * [onView] reports the named view ("TOP", "FRONT", "RIGHT"… or "ISO") so editors can switch their work plane.
 */
@Composable
fun ViewCube(camera: OrbitCam, modifier: Modifier = Modifier, cubeSize: Dp = 92.dp, mono: Boolean = true, onView: (String) -> Unit = {}) {
    val scope = rememberCoroutineScope()
    val onViewState by rememberUpdatedState(onView)
    var hover by remember { mutableStateOf<String?>(null) }

    // screen basis of the main Projector: right r, up u, toward-viewer n
    fun basis(yaw: Float, pitch: Float): Triple<DoubleArray, DoubleArray, DoubleArray> {
        val cy = cos(Math.toRadians(yaw.toDouble())); val sy = sin(Math.toRadians(yaw.toDouble()))
        val cp = cos(Math.toRadians(pitch.toDouble())); val sp = sin(Math.toRadians(pitch.toDouble()))
        return Triple(doubleArrayOf(cy, sy, 0.0), doubleArrayOf(-sy * sp, cy * sp, cp), doubleArrayOf(sy * cp, -cy * cp, sp))
    }
    fun dot(a: DoubleArray, b: DoubleArray) = a[0] * b[0] + a[1] * b[1] + a[2] * b[2]

    class Face(val name: String, val n: DoubleArray, val su: DoubleArray, val sv: DoubleArray)
    val faces = remember {
        listOf(
            Face("TOP", doubleArrayOf(0.0, 0.0, 1.0), doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0)),
            Face("BOTTOM", doubleArrayOf(0.0, 0.0, -1.0), doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0)),
            Face("FRONT", doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
            Face("BACK", doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(-1.0, 0.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
            Face("RIGHT", doubleArrayOf(1.0, 0.0, 0.0), doubleArrayOf(0.0, 1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
            Face("LEFT", doubleArrayOf(-1.0, 0.0, 0.0), doubleArrayOf(0.0, -1.0, 0.0), doubleArrayOf(0.0, 0.0, 1.0)),
        )
    }

    /** Turn the camera smoothly so that the viewer looks from direction [d] (world vector toward the viewer). */
    fun lookFrom(d: DoubleArray, label: String) {
        val l = sqrt(dot(d, d)); val n = doubleArrayOf(d[0] / l, d[1] / l, d[2] / l)
        val pitch = Math.toDegrees(asin(n[2].coerceIn(-1.0, 1.0))).toFloat()
        val cp = cos(Math.toRadians(pitch.toDouble()))
        val yaw = if (abs(cp) < 1e-6) 0f else Math.toDegrees(atan2(n[0], -n[1])).toFloat()
        val y0 = camera.yaw; val p0 = camera.pitch
        var dy = (yaw - y0) % 360f; if (dy > 180f) dy -= 360f; if (dy < -180f) dy += 360f
        scope.launch {
            val a = Animatable(0f)
            a.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) {
                camera.yaw = y0 + dy * value; camera.pitch = p0 + (pitch - p0) * value
            }
            camera.panX = 0f; camera.panY = 0f; camera.zoom = 1f
        }
        onViewState(label)
    }

    Canvas(
        modifier.size(cubeSize)
            .pointerInput(camera) {
                detectDragGestures { ch, drag -> ch.consume(); camera.yaw += drag.x * 0.6f; camera.pitch = (camera.pitch + drag.y * 0.6f).coerceIn(-90f, 90f) }
            }
            .pointerInput(camera) {
                detectTapGestures(onDoubleTap = { lookFrom(doubleArrayOf(-1.0, -1.0, 1.0), "ISO") }) { tap ->
                    val w = this.size.width.toFloat(); val h = this.size.height.toFloat()
                    val s = minOf(w, h) * 0.27f
                    val (r, u, n) = basis(camera.yaw, camera.pitch)
                    fun scr(p: DoubleArray) = Offset(w / 2 + s * dot(p, r).toFloat(), h / 2 - s * dot(p, u).toFloat())
                    // front-most visible face containing the tap
                    val hit = faces.filter { dot(it.n, n) > 0.05 }.sortedByDescending { dot(it.n, n) }.firstNotNullOfOrNull { f ->
                        // solve tap = c + a·U + b·V on the face (2×2)
                        val c = scr(f.n); val pu = scr(doubleArrayOf(f.n[0] + f.su[0], f.n[1] + f.su[1], f.n[2] + f.su[2])) - c
                        val pv = scr(doubleArrayOf(f.n[0] + f.sv[0], f.n[1] + f.sv[1], f.n[2] + f.sv[2])) - c
                        val det = pu.x * pv.y - pu.y * pv.x
                        if (abs(det) < 1e-3) null else {
                            val q = tap - c
                            val a = (q.x * pv.y - q.y * pv.x) / det; val b = (pu.x * q.y - pu.y * q.x) / det
                            if (abs(a) <= 1.08f && abs(b) <= 1.08f) Triple(f, a, b) else null
                        }
                    }
                    if (hit == null) { lookFrom(doubleArrayOf(-1.0, -1.0, 1.0), "ISO"); return@detectTapGestures }
                    val (f, a, b) = hit
                    val d = f.n.copyOf()
                    val ea = if (abs(a) > 0.55f) Math.signum(a.toDouble()) else 0.0
                    val eb = if (abs(b) > 0.55f) Math.signum(b.toDouble()) else 0.0
                    for (k in 0..2) d[k] += ea * f.su[k] + eb * f.sv[k]
                    hover = f.name
                    lookFrom(d, if (ea == 0.0 && eb == 0.0) f.name else "ISO")
                }
            },
    ) {
        val w = size.width; val h = size.height
        val s = minOf(w, h) * 0.27f
        val (r, u, n) = basis(camera.yaw, camera.pitch)
        fun scr(p: DoubleArray) = Offset(w / 2 + s * dot(p, r).toFloat(), h / 2 - s * dot(p, u).toFloat())
        val ink = if (mono) Color(0xFF111111) else Color(0xFF1B2A41)
        // compass ring on the ground plane with N (+Y)
        val ring = (0..48).map { k -> val t = 2 * Math.PI * k / 48; scr(doubleArrayOf(1.65 * cos(t), 1.65 * sin(t), -1.0)) }
        for (k in 0 until ring.size - 1) drawLine(Color(0xFFBDBDBD), ring[k], ring[k + 1], 2f)
        val paint = Paint().apply { isAntiAlias = true; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) }
        // faces, back to front
        for (f in faces.sortedBy { dot(it.n, n) }) {
            val vis = dot(f.n, n)
            if (vis <= 0.0) continue
            val corners = listOf(-1.0 to -1.0, 1.0 to -1.0, 1.0 to 1.0, -1.0 to 1.0).map { (a, b) ->
                scr(doubleArrayOf(f.n[0] + a * f.su[0] + b * f.sv[0], f.n[1] + a * f.su[1] + b * f.sv[1], f.n[2] + a * f.su[2] + b * f.sv[2]))
            }
            val path = Path().apply { moveTo(corners[0].x, corners[0].y); corners.drop(1).forEach { lineTo(it.x, it.y) }; close() }
            val shadeV = (0.97f - 0.18f * (1f - vis.toFloat()))
            drawPath(path, Color(shadeV, shadeV, shadeV, 0.96f))
            drawPath(path, ink, style = Stroke(if (f.name == hover) 3f else 1.6f))
            if (vis > 0.25) {
                val c = scr(f.n)
                paint.textSize = s * 0.36f * vis.toFloat().coerceIn(0.6f, 1f)
                paint.color = android.graphics.Color.rgb(17, 17, 17)
                drawIntoCanvas { it.nativeCanvas.drawText(f.name, c.x, c.y + paint.textSize * 0.35f, paint) }
            }
        }
        // UCS axes from the rear-bottom-left corner
        val o = doubleArrayOf(-1.0, -1.0, -1.0)
        val axes = listOf(Triple("X", doubleArrayOf(1.0, -1.0, -1.0), Color(0xFFC62828)), Triple("Y", doubleArrayOf(-1.0, 1.0, -1.0), Color(0xFF2E7D32)), Triple("Z", doubleArrayOf(-1.0, -1.0, 1.0), Color(0xFF1565C0)))
        val po = scr(o)
        for ((lab, end, col) in axes) {
            val e = doubleArrayOf(o[0] + (end[0] - o[0]) * 1.35, o[1] + (end[1] - o[1]) * 1.35, o[2] + (end[2] - o[2]) * 1.35)
            val pe = scr(e)
            drawLine(if (mono) ink else col, po, pe, 3f)
            paint.textSize = s * 0.32f; paint.color = if (mono) android.graphics.Color.BLACK else col.toArgb()
            drawIntoCanvas { it.nativeCanvas.drawText(lab, pe.x, pe.y, paint) }
        }
    }
}

/** Name of the current view for a camera (for captions): TOP, FRONT … or 3D. */
fun viewName(camera: OrbitCam): String {
    val y = ((camera.yaw % 360f) + 360f) % 360f
    return when {
        camera.pitch > 85f -> "PLAN (TOP)"
        camera.pitch < -85f -> "BOTTOM"
        abs(camera.pitch) < 3f && (y < 3f || y > 357f) -> "FRONT ELEVATION"
        abs(camera.pitch) < 3f && abs(y - 90f) < 3f -> "RIGHT ELEVATION"
        abs(camera.pitch) < 3f && abs(y - 180f) < 3f -> "BACK ELEVATION"
        abs(camera.pitch) < 3f && abs(y - 270f) < 3f -> "LEFT ELEVATION"
        else -> "3D"
    }
}
