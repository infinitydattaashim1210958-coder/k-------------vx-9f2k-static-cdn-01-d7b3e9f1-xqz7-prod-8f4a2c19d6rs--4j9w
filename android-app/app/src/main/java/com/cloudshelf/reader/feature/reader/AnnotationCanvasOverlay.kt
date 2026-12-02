package com.cloudshelf.reader.feature.reader

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.cloudshelf.reader.domain.model.AnnotationPayload
import com.cloudshelf.reader.domain.model.AnnotationTool
import com.cloudshelf.reader.domain.model.NormalizedPoint
import com.cloudshelf.reader.domain.model.RenderedAnnotation
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** A geometric shape recognized from a freehand stroke in normalized [0..1] page coordinates. */
sealed class SnappedShape {
    data class Line(val from: NormalizedPoint, val to: NormalizedPoint) : SnappedShape()
    data class Rectangle(val left: Float, val top: Float, val right: Float, val bottom: Float) : SnappedShape()
    data class Oval(val left: Float, val top: Float, val right: Float, val bottom: Float) : SnappedShape()
    data class Polygon(val vertices: List<NormalizedPoint>) : SnappedShape()

    fun outline(): List<NormalizedPoint> = when (this) {
        is Line -> densify(listOf(from, to))
        is Rectangle -> densify(
            listOf(
                NormalizedPoint(left, top),
                NormalizedPoint(right, top),
                NormalizedPoint(right, bottom),
                NormalizedPoint(left, bottom),
                NormalizedPoint(left, top)
            )
        )
        is Oval -> (0..48).map { i ->
            val a = i / 48.0 * 2.0 * Math.PI
            NormalizedPoint(
                x = ((left + right) / 2f + (right - left) / 2f * cos(a).toFloat()).coerceIn(0f, 1f),
                y = ((top + bottom) / 2f + (bottom - top) / 2f * sin(a).toFloat()).coerceIn(0f, 1f)
            )
        }
        is Polygon -> densify(vertices + vertices.first())
    }

    private fun densify(corners: List<NormalizedPoint>): List<NormalizedPoint> {
        val out = mutableListOf(corners.first())
        val step = 0.008f
        for (i in 1 until corners.size) {
            val a = corners[i - 1]
            val b = corners[i]
            val dist = hypot(b.x - a.x, b.y - a.y)
            val n = (dist / step).toInt().coerceIn(1, 200)
            for (k in 1..n) {
                out.add(
                    NormalizedPoint(
                        x = (a.x + (b.x - a.x) * k / n).coerceIn(0f, 1f),
                        y = (a.y + (b.y - a.y) * k / n).coerceIn(0f, 1f)
                    )
                )
            }
        }
        return out
    }
}

/**
 * Pure-Kotlin freehand-to-shape recognizer adapted from Artefact's ShapeSnap: turns rough strokes
 * into straight lines, rectangles, ellipses, or 3-6 sided polygons when [ShapeSnapHelper.recognise]
 * detects high geometric confidence.
 */
object ShapeSnapHelper {
    fun recognise(points: List<NormalizedPoint>, pageAspect: Float = 0.77f): SnappedShape? {
        if (points.size < 2) return null
        val scaleX = pageAspect.coerceAtLeast(0.25f) * 1000f
        val scaleY = 1000f
        val scaled = points.map { Offset(it.x * scaleX, it.y * scaleY) }
        val minX = scaled.minOf { it.x }
        val maxX = scaled.maxOf { it.x }
        val minY = scaled.minOf { it.y }
        val maxY = scaled.maxOf { it.y }
        val diag = hypot(maxX - minX, maxY - minY)
        if (diag < 18f) return null

        val length = pathLength(scaled)
        val first = scaled.first()
        val last = scaled.last()
        val chord = (last - first).getDistance()
        if (chord > 0.85f * length) {
            val dev = scaled.maxOf { distanceToSegment(it, first, last) }
            return if (dev <= max(6f, 0.06f * chord)) {
                SnappedShape.Line(points.first(), points.last())
            } else {
                null
            }
        }

        if ((last - first).getDistance() > 0.2f * length || length < 3f * diag * 0.5f) return null
        val pts = resample(scaled, 64)
        val w = maxX - minX
        val h = maxY - minY
        if (w < 10f || h < 10f) return null

        val simplified = simplify(pts + pts.first(), 0.08f * diag).dropLast(1)
        val corners = mergeClose(simplified, 0.12f * diag)
        val ovalErr = ovalError(pts, minX, minY, maxX, maxY)
        val rectErr = rectError(pts, minX, minY, maxX, maxY)

        fun toNorm(o: Offset) = NormalizedPoint((o.x / scaleX).coerceIn(0f, 1f), (o.y / scaleY).coerceIn(0f, 1f))
        return when {
            corners.size == 4 && rectErr < 0.055f && rectErr < ovalErr ->
                SnappedShape.Rectangle(minX / scaleX, minY / scaleY, maxX / scaleX, maxY / scaleY)
            ovalErr < 0.095f && (corners.size > 4 || corners.size < 3 || ovalErr < rectErr * 0.7f) ->
                SnappedShape.Oval(minX / scaleX, minY / scaleY, maxX / scaleX, maxY / scaleY)
            corners.size in 3..6 && polygonError(pts, corners) < 0.05f * diag ->
                SnappedShape.Polygon(corners.map(::toNorm))
            else -> null
        }
    }

    private fun pathLength(p: List<Offset>): Float {
        var l = 0f
        for (i in 1 until p.size) l += (p[i] - p[i - 1]).getDistance()
        return l
    }

    private fun distanceToSegment(p: Offset, a: Offset, b: Offset): Float {
        val ab = b - a
        val len2 = ab.x * ab.x + ab.y * ab.y
        if (len2 == 0f) return (p - a).getDistance()
        val t = (((p.x - a.x) * ab.x + (p.y - a.y) * ab.y) / len2).coerceIn(0f, 1f)
        return (p - Offset(a.x + t * ab.x, a.y + t * ab.y)).getDistance()
    }

    private fun resample(p: List<Offset>, n: Int): List<Offset> {
        val total = pathLength(p)
        if (total == 0f) return listOf(p.first())
        val step = total / (n - 1)
        val out = mutableListOf(p.first())
        var acc = 0f
        var prev = p.first()
        var i = 1
        while (i < p.size && out.size < n) {
            val cur = p[i]
            val d = (cur - prev).getDistance()
            if (acc + d >= step && d > 0f) {
                val t = (step - acc) / d
                val nx = Offset(prev.x + t * (cur.x - prev.x), prev.y + t * (cur.y - prev.y))
                out.add(nx)
                prev = nx
                acc = 0f
            } else {
                acc += d
                prev = cur
                i++
            }
        }
        while (out.size < n) out.add(p.last())
        return out
    }

    private fun simplify(p: List<Offset>, tol: Float): List<Offset> {
        if (p.size < 3) return p
        var maxD = 0f
        var at = 0
        for (i in 1 until p.size - 1) {
            val d = distanceToSegment(p[i], p.first(), p.last())
            if (d > maxD) {
                maxD = d
                at = i
            }
        }
        if (p.first() == p.last() || (p.first() - p.last()).getDistance() < 1e-3f) {
            var far = 0f
            for (i in 1 until p.size - 1) {
                val d = (p[i] - p.first()).getDistance()
                if (d > far) {
                    far = d
                    at = i
                }
            }
            maxD = Float.MAX_VALUE
        }
        if (maxD <= tol || at == 0) return listOf(p.first(), p.last())
        val a = simplify(p.subList(0, at + 1), tol)
        val b = simplify(p.subList(at, p.size), tol)
        return a.dropLast(1) + b
    }

    private fun mergeClose(p: List<Offset>, d: Float): List<Offset> {
        val out = mutableListOf<Offset>()
        for (q in p) if (out.isEmpty() || (q - out.last()).getDistance() >= d) out.add(q)
        while (out.size > 2 && (out.first() - out.last()).getDistance() < d) out.removeAt(out.lastIndex)
        return out
    }

    private fun rectError(p: List<Offset>, l: Float, t: Float, r: Float, b: Float): Float {
        val size = max(r - l, b - t).coerceAtLeast(1f)
        return p.map { minOf(abs(it.x - l), abs(it.x - r), abs(it.y - t), abs(it.y - b)) }.average().toFloat() / size
    }

    private fun ovalError(p: List<Offset>, l: Float, t: Float, r: Float, b: Float): Float {
        val cx = (l + r) / 2f
        val cy = (t + b) / 2f
        val rx = ((r - l) / 2f).coerceAtLeast(1f)
        val ry = ((b - t) / 2f).coerceAtLeast(1f)
        return p.map {
            val dx = (it.x - cx) / rx
            val dy = (it.y - cy) / ry
            abs(sqrt(dx * dx + dy * dy) - 1f)
        }.average().toFloat()
    }

    private fun polygonError(p: List<Offset>, v: List<Offset>): Float = p.map { q ->
        var d = Float.MAX_VALUE
        for (i in v.indices) d = min(d, distanceToSegment(q, v[i], v[(i + 1) % v.size]))
        d
    }.average().toFloat()
}

/**
 * Full-featured Compose annotation overlay integrated into normalized [0..1] PDF page space.
 * Supports freehand strokes, shapes, text boxes (with native StaticLayout rendering), popup notes,
 * stamps, hit-test selection/move, and eraser deletion.
 */
@Composable
fun AnnotationCanvasOverlay(
    annotations: List<RenderedAnnotation>,
    activeTool: AnnotationTool,
    activeColorArgb: Long,
    activeStrokeWidth: Float,
    activeAlpha: Float,
    selectedAnnotationId: String?,
    onSelectAnnotation: (String?) -> Unit,
    onCreateAnnotation: (AnnotationPayload) -> Unit,
    onMoveAnnotation: (id: String, dxNorm: Float, dyNorm: Float) -> Unit,
    onEraseAt: (NormalizedPoint) -> Unit,
    onRequestTextInput: (NormalizedPoint, isPopupNote: Boolean) -> Unit,
    onRequestImageInput: ((NormalizedPoint) -> Unit)? = null,
    shapeSnapEnabled: Boolean = false,
    modifier: Modifier = Modifier
) {
    var activeStrokePoints by remember { mutableStateOf<List<NormalizedPoint>>(emptyList()) }
    var shapeStart by remember { mutableStateOf<NormalizedPoint?>(null) }
    var shapeEnd by remember { mutableStateOf<NormalizedPoint?>(null) }

    val imagePaths = remember(annotations) {
        annotations.mapNotNull { (it.payload as? AnnotationPayload.ImageStampItem)?.imagePath }.distinct()
    }
    val decodedImages = remember(imagePaths) {
        buildMap<String, Bitmap> {
            imagePaths.forEach { path ->
                runCatching { BitmapFactory.decodeFile(path) }.getOrNull()?.let { put(path, it) }
            }
        }
    }

    val overlayModifier = modifier
        .fillMaxSize()
        .semantics {
            contentDescription = "Page annotation canvas with ${annotations.size} annotations"
        }
        .pointerInput(activeTool, annotations, selectedAnnotationId) {
            if (activeTool == AnnotationTool.NONE) return@pointerInput

            detectTapGestures { offset ->
                val norm = NormalizedPoint(
                    x = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                    y = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                )
                when (activeTool) {
                    AnnotationTool.SELECT -> {
                        val hit = annotations.lastOrNull { AnnotationEngine.hitTest(it.payload, norm) }
                        onSelectAnnotation(hit?.id)
                    }
                    AnnotationTool.ERASER -> onEraseAt(norm)
                    AnnotationTool.TEXT_BOX -> onRequestTextInput(norm, false)
                    AnnotationTool.POPUP_NOTE -> onRequestTextInput(norm, true)
                    AnnotationTool.IMAGE_STAMP -> onRequestImageInput?.invoke(norm)
                    AnnotationTool.STAMP -> onCreateAnnotation(
                        AnnotationPayload.StampItem(
                            anchor = norm,
                            label = "APPROVED",
                            color = activeColorArgb
                        )
                    )
                    else -> Unit
                }
            }
        }
        .pointerInput(activeTool, activeColorArgb, activeStrokeWidth, activeAlpha, selectedAnnotationId, shapeSnapEnabled) {
            if (activeTool == AnnotationTool.NONE ||
                activeTool == AnnotationTool.TEXT_BOX ||
                activeTool == AnnotationTool.POPUP_NOTE ||
                activeTool == AnnotationTool.STAMP ||
                activeTool == AnnotationTool.IMAGE_STAMP
            ) return@pointerInput

            detectDragGestures(
                onDragStart = { offset ->
                    val norm = NormalizedPoint(
                        x = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        y = (offset.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    )
                    when (activeTool) {
                        AnnotationTool.PEN,
                        AnnotationTool.PENCIL,
                        AnnotationTool.HIGHLIGHTER_STROKE -> {
                            activeStrokePoints = listOf(norm)
                        }
                        AnnotationTool.RECTANGLE,
                        AnnotationTool.ELLIPSE,
                        AnnotationTool.LINE,
                        AnnotationTool.ARROW,
                        AnnotationTool.HIGHLIGHT_AREA,
                        AnnotationTool.UNDERLINE,
                        AnnotationTool.STRIKEOUT,
                        AnnotationTool.SQUIGGLY -> {
                            shapeStart = norm
                            shapeEnd = norm
                        }
                        AnnotationTool.ERASER -> onEraseAt(norm)
                        AnnotationTool.SELECT -> {
                            if (selectedAnnotationId == null) {
                                val hit = annotations.lastOrNull { AnnotationEngine.hitTest(it.payload, norm) }
                                onSelectAnnotation(hit?.id)
                            }
                        }
                        else -> Unit
                    }
                },
                onDrag = { change, dragAmount ->
                    change.consume()
                    val pos = change.position
                    val norm = NormalizedPoint(
                        x = (pos.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f),
                        y = (pos.y / size.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                    )
                    when (activeTool) {
                        AnnotationTool.PEN,
                        AnnotationTool.PENCIL,
                        AnnotationTool.HIGHLIGHTER_STROKE -> {
                            activeStrokePoints = activeStrokePoints + norm
                        }
                        AnnotationTool.RECTANGLE,
                        AnnotationTool.ELLIPSE,
                        AnnotationTool.LINE,
                        AnnotationTool.ARROW,
                        AnnotationTool.HIGHLIGHT_AREA,
                        AnnotationTool.UNDERLINE,
                        AnnotationTool.STRIKEOUT,
                        AnnotationTool.SQUIGGLY -> {
                            shapeEnd = norm
                        }
                        AnnotationTool.ERASER -> onEraseAt(norm)
                        AnnotationTool.SELECT -> {
                            selectedAnnotationId?.let { selId ->
                                onMoveAnnotation(
                                    selId,
                                    dragAmount.x / size.width.coerceAtLeast(1),
                                    dragAmount.y / size.height.coerceAtLeast(1)
                                )
                            }
                        }
                        else -> Unit
                    }
                },
                onDragEnd = {
                    when (activeTool) {
                        AnnotationTool.PEN,
                        AnnotationTool.PENCIL,
                        AnnotationTool.HIGHLIGHTER_STROKE -> {
                            if (activeStrokePoints.size >= 2) {
                                val effectiveAlpha =
                                    if (activeTool == AnnotationTool.HIGHLIGHTER_STROKE) min(0.4f, activeAlpha) else activeAlpha
                                val effectiveWidth =
                                    if (activeTool == AnnotationTool.HIGHLIGHTER_STROKE) activeStrokeWidth * 3.5f else activeStrokeWidth
                                val snapped = if (shapeSnapEnabled && (activeTool == AnnotationTool.PEN || activeTool == AnnotationTool.PENCIL)) {
                                    val aspect = if (size.height > 0) size.width.toFloat() / size.height.toFloat() else 0.77f
                                    ShapeSnapHelper.recognise(activeStrokePoints, aspect)
                                } else {
                                    null
                                }
                                val payload: AnnotationPayload = when (snapped) {
                                    is SnappedShape.Line -> AnnotationPayload.ShapeItem(
                                        shapeType = AnnotationTool.LINE,
                                        start = snapped.from,
                                        end = snapped.to,
                                        strokeColor = activeColorArgb,
                                        strokeWidth = effectiveWidth,
                                        alpha = effectiveAlpha
                                    )
                                    is SnappedShape.Rectangle -> AnnotationPayload.ShapeItem(
                                        shapeType = AnnotationTool.RECTANGLE,
                                        start = NormalizedPoint(snapped.left, snapped.top),
                                        end = NormalizedPoint(snapped.right, snapped.bottom),
                                        strokeColor = activeColorArgb,
                                        strokeWidth = effectiveWidth,
                                        alpha = effectiveAlpha
                                    )
                                    is SnappedShape.Oval -> AnnotationPayload.ShapeItem(
                                        shapeType = AnnotationTool.ELLIPSE,
                                        start = NormalizedPoint(snapped.left, snapped.top),
                                        end = NormalizedPoint(snapped.right, snapped.bottom),
                                        strokeColor = activeColorArgb,
                                        strokeWidth = effectiveWidth,
                                        alpha = effectiveAlpha
                                    )
                                    is SnappedShape.Polygon -> AnnotationPayload.FreehandStroke(
                                        points = snapped.outline(),
                                        color = activeColorArgb,
                                        strokeWidth = effectiveWidth,
                                        alpha = effectiveAlpha,
                                        tool = activeTool
                                    )
                                    null -> AnnotationPayload.FreehandStroke(
                                        points = activeStrokePoints,
                                        color = activeColorArgb,
                                        strokeWidth = effectiveWidth,
                                        alpha = effectiveAlpha,
                                        tool = activeTool
                                    )
                                }
                                onCreateAnnotation(payload)
                            }
                            activeStrokePoints = emptyList()
                        }
                        AnnotationTool.RECTANGLE,
                        AnnotationTool.ELLIPSE,
                        AnnotationTool.LINE,
                        AnnotationTool.ARROW,
                        AnnotationTool.HIGHLIGHT_AREA,
                        AnnotationTool.UNDERLINE,
                        AnnotationTool.STRIKEOUT,
                        AnnotationTool.SQUIGGLY -> {
                            val s = shapeStart
                            val e = shapeEnd
                            if (s != null && e != null) {
                                val isHighlight = activeTool == AnnotationTool.HIGHLIGHT_AREA
                                onCreateAnnotation(
                                    AnnotationPayload.ShapeItem(
                                        shapeType = activeTool,
                                        start = s,
                                        end = e,
                                        strokeColor = activeColorArgb,
                                        fillColor = if (isHighlight) activeColorArgb else null,
                                        strokeWidth = activeStrokeWidth,
                                        alpha = if (isHighlight) 0.35f else activeAlpha
                                    )
                                )
                            }
                            shapeStart = null
                            shapeEnd = null
                        }
                        else -> Unit
                    }
                },
                onDragCancel = {
                    activeStrokePoints = emptyList()
                    shapeStart = null
                    shapeEnd = null
                }
            )
        }

    Canvas(modifier = overlayModifier) {
        annotations.forEach { item ->
            drawAnnotationPayload(
                payload = item.payload,
                isSelected = item.id == selectedAnnotationId,
                decodedImages = decodedImages
            )
        }

        if (activeStrokePoints.size >= 2) {
            val effectiveAlpha =
                if (activeTool == AnnotationTool.HIGHLIGHTER_STROKE) min(0.4f, activeAlpha) else activeAlpha
            val effectiveWidth =
                if (activeTool == AnnotationTool.HIGHLIGHTER_STROKE) activeStrokeWidth * 3.5f else activeStrokeWidth
            drawAnnotationPayload(
                AnnotationPayload.FreehandStroke(
                    points = activeStrokePoints,
                    color = activeColorArgb,
                    strokeWidth = effectiveWidth,
                    alpha = effectiveAlpha,
                    tool = activeTool
                ),
                isSelected = false,
                decodedImages = decodedImages
            )
        }

        val s = shapeStart
        val e = shapeEnd
        if (s != null && e != null) {
            val isHighlight = activeTool == AnnotationTool.HIGHLIGHT_AREA
            drawAnnotationPayload(
                AnnotationPayload.ShapeItem(
                    shapeType = activeTool,
                    start = s,
                    end = e,
                    strokeColor = activeColorArgb,
                    fillColor = if (isHighlight) activeColorArgb else null,
                    strokeWidth = activeStrokeWidth,
                    alpha = if (isHighlight) 0.35f else activeAlpha
                ),
                isSelected = false,
                decodedImages = decodedImages
            )
        }
    }
}

private fun DrawScope.drawAnnotationPayload(
    payload: AnnotationPayload,
    isSelected: Boolean,
    decodedImages: Map<String, Bitmap> = emptyMap(),
) {
    when (payload) {
        is AnnotationPayload.FreehandStroke -> {
            if (payload.points.size < 2) return
            val path = Path().apply {
                val p0 = payload.points.first()
                moveTo(p0.x * size.width, p0.y * size.height)
                for (i in 1 until payload.points.size) {
                    val pt = payload.points[i]
                    lineTo(pt.x * size.width, pt.y * size.height)
                }
            }
            drawPath(
                path = path,
                color = Color(payload.color).copy(alpha = payload.alpha),
                style = Stroke(
                    width = payload.strokeWidth,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        is AnnotationPayload.ShapeItem -> {
            val x0 = payload.start.x * size.width
            val y0 = payload.start.y * size.height
            val x1 = payload.end.x * size.width
            val y1 = payload.end.y * size.height
            val left = min(x0, x1)
            val top = min(y0, y1)
            val w = max(2f, kotlin.math.abs(x1 - x0))
            val h = max(2f, kotlin.math.abs(y1 - y0))
            val strokeColor = Color(payload.strokeColor).copy(alpha = payload.alpha)
            val fillColor = payload.fillColor?.let { Color(it).copy(alpha = payload.alpha) }

            when (payload.shapeType) {
                AnnotationTool.RECTANGLE,
                AnnotationTool.HIGHLIGHT_AREA -> {
                    if (fillColor != null) {
                        drawRect(color = fillColor, topLeft = Offset(left, top), size = Size(w, h))
                    }
                    if (payload.shapeType == AnnotationTool.RECTANGLE) {
                        drawRect(
                            color = strokeColor,
                            topLeft = Offset(left, top),
                            size = Size(w, h),
                            style = Stroke(width = payload.strokeWidth)
                        )
                    }
                }

                AnnotationTool.ELLIPSE -> {
                    if (fillColor != null) {
                        drawOval(color = fillColor, topLeft = Offset(left, top), size = Size(w, h))
                    }
                    drawOval(
                        color = strokeColor,
                        topLeft = Offset(left, top),
                        size = Size(w, h),
                        style = Stroke(width = payload.strokeWidth)
                    )
                }

                AnnotationTool.LINE,
                AnnotationTool.UNDERLINE,
                AnnotationTool.STRIKEOUT -> {
                    val lineY = if (payload.shapeType == AnnotationTool.UNDERLINE) y1 else y0
                    val endY = if (payload.shapeType == AnnotationTool.UNDERLINE) y1 else y1
                    drawLine(
                        color = strokeColor,
                        start = Offset(x0, lineY),
                        end = Offset(x1, endY),
                        strokeWidth = payload.strokeWidth,
                        cap = StrokeCap.Round
                    )
                }

                AnnotationTool.SQUIGGLY -> {
                    val path = Path().apply {
                        moveTo(left, y1)
                        var cx = left
                        var up = true
                        val step = 10f
                        while (cx < left + w) {
                            val nx = min(cx + step, left + w)
                            val ny = y1 + if (up) -4f else 4f
                            lineTo(nx, ny)
                            cx = nx
                            up = !up
                        }
                    }
                    drawPath(
                        path = path,
                        color = strokeColor,
                        style = Stroke(width = payload.strokeWidth, cap = StrokeCap.Round)
                    )
                }

                AnnotationTool.ARROW -> {
                    drawLine(
                        color = strokeColor,
                        start = Offset(x0, y0),
                        end = Offset(x1, y1),
                        strokeWidth = payload.strokeWidth,
                        cap = StrokeCap.Round
                    )
                    val angle = atan2(y1 - y0, x1 - x0)
                    val arrowLen = 18f
                    val a1 = angle + Math.PI * 0.85
                    val a2 = angle - Math.PI * 0.85
                    drawLine(
                        color = strokeColor,
                        start = Offset(x1, y1),
                        end = Offset(
                            x1 + (arrowLen * cos(a1)).toFloat(),
                            y1 + (arrowLen * sin(a1)).toFloat()
                        ),
                        strokeWidth = payload.strokeWidth,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = strokeColor,
                        start = Offset(x1, y1),
                        end = Offset(
                            x1 + (arrowLen * cos(a2)).toFloat(),
                            y1 + (arrowLen * sin(a2)).toFloat()
                        ),
                        strokeWidth = payload.strokeWidth,
                        cap = StrokeCap.Round
                    )
                }

                else -> Unit
            }
        }

        is AnnotationPayload.TextItem -> {
            val left = payload.topLeft.x * size.width
            val top = payload.topLeft.y * size.height
            val boxWidth = (payload.widthNorm * size.width).coerceAtLeast(120f)
            val boxHeight = (payload.heightNorm * size.height).coerceAtLeast(44f)

            payload.backgroundColor?.let { bg ->
                drawRoundRect(
                    color = Color(bg),
                    topLeft = Offset(left, top),
                    size = Size(boxWidth, boxHeight),
                    cornerRadius = CornerRadius(8f, 8f)
                )
            }
            drawRoundRect(
                color = Color(payload.color).copy(alpha = 0.6f),
                topLeft = Offset(left, top),
                size = Size(boxWidth, boxHeight),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 2f)
            )
            val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = payload.color.toInt()
                textSize = payload.fontSizeSp * 2.2f
            }
            val layout = StaticLayout.Builder.obtain(
                payload.text,
                0,
                payload.text.length,
                textPaint,
                (boxWidth - 16f).toInt().coerceAtLeast(40)
            ).setAlignment(Layout.Alignment.ALIGN_NORMAL).build()
            drawContext.canvas.nativeCanvas.save()
            drawContext.canvas.nativeCanvas.translate(left + 8f, top + 8f)
            layout.draw(drawContext.canvas.nativeCanvas)
            drawContext.canvas.nativeCanvas.restore()
        }

        is AnnotationPayload.PopupNoteItem -> {
            val cx = payload.anchor.x * size.width
            val cy = payload.anchor.y * size.height
            drawRoundRect(
                color = Color(payload.color),
                topLeft = Offset(cx - 14f, cy - 14f),
                size = Size(28f, 28f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(cx - 8f, cy - 5f),
                size = Size(16f, 2.5f),
                cornerRadius = CornerRadius(1f, 1f)
            )
            drawRoundRect(
                color = Color.White,
                topLeft = Offset(cx - 8f, cy + 1f),
                size = Size(12f, 2.5f),
                cornerRadius = CornerRadius(1f, 1f)
            )
        }

        is AnnotationPayload.StampItem -> {
            val left = payload.anchor.x * size.width
            val top = payload.anchor.y * size.height
            val w = 0.18f * size.width
            val h = 0.055f * size.height
            val stampColor = Color(payload.color)
            drawRoundRect(
                color = stampColor.copy(alpha = 0.12f),
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(8f, 8f)
            )
            drawRoundRect(
                color = stampColor,
                topLeft = Offset(left, top),
                size = Size(w, h),
                cornerRadius = CornerRadius(8f, 8f),
                style = Stroke(width = 3f)
            )
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = payload.color.toInt()
                textSize = (h * 0.45f).coerceIn(16f, 36f)
                isFakeBoldText = true
            }
            drawContext.canvas.nativeCanvas.drawText(
                payload.label,
                left + 12f,
                top + h * 0.68f,
                paint
            )
        }

        is AnnotationPayload.ImageStampItem -> {
            val left = (payload.topLeft.x * size.width).roundToInt()
            val top = (payload.topLeft.y * size.height).roundToInt()
            val w = (payload.widthNorm * size.width).roundToInt().coerceAtLeast(24)
            val h = (payload.heightNorm * size.height).roundToInt().coerceAtLeast(24)
            val bmp = decodedImages[payload.imagePath]
            if (bmp != null) {
                drawImage(
                    image = bmp.asImageBitmap(),
                    dstOffset = IntOffset(left, top),
                    dstSize = IntSize(w, h)
                )
            } else {
                drawRect(
                    color = Color(0xFF64748B).copy(alpha = 0.25f),
                    topLeft = Offset(left.toFloat(), top.toFloat()),
                    size = Size(w.toFloat(), h.toFloat())
                )
            }
        }
    }

    if (isSelected) {
        val bounds = AnnotationEngine.boundsOf(payload)
        drawRect(
            color = Color(0xFF1B6EF3),
            topLeft = Offset(bounds.left * size.width - 4f, bounds.top * size.height - 4f),
            size = Size(
                max(16f, (bounds.right - bounds.left) * size.width + 8f),
                max(16f, (bounds.bottom - bounds.top) * size.height + 8f)
            ),
            style = Stroke(
                width = 2.5f,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f), 0f)
            )
        )
    }
}
