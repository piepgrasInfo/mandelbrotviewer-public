package info.piepgras.mandelbrotviewer.ui

import info.piepgras.mandelbrotviewer.nowMillis
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import info.piepgras.mandelbrotviewer.Frame
import info.piepgras.mandelbrotviewer.fractal.Viewport
import kotlin.math.abs

/**
 * Draws the rendered frame, transformed to wherever the current viewport puts it.
 *
 * The frame on screen is almost never a picture of the *current* viewport: a pinch
 * moves the viewport every few milliseconds and a deep frame takes seconds to
 * compute. So instead of waiting, the last finished frame is scaled and shifted to
 * match — the picture goes soft while the fingers move and snaps back to sharp when
 * the new render lands. Both viewports know exactly where they are in the plane, so
 * that transform is exact rather than an approximation that drifts.
 */
@Composable
fun FractalCanvas(
    frame: Frame?,
    viewport: Viewport,
    background: Color,
    onSizeChanged: (Int, Int) -> Unit,
    onInteractionStart: () -> Unit,
    onTransform: (pan: Offset, zoom: Float, centroid: Offset) -> Unit,
    onInteractionEnd: () -> Unit,
    onDoubleTap: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    Canvas(
        modifier = modifier
            .onSizeChanged { onSizeChanged(it.width, it.height) }
            .pointerInput(Unit) {
                detectFractalGestures(
                    onStart = onInteractionStart,
                    onTransform = onTransform,
                    onEnd = onInteractionEnd,
                    onDoubleTap = onDoubleTap,
                )
            }
    ) {
        // Painted first so the edges revealed by a pan are the palette's own background
        // rather than a hole.
        drawRect(background)
        if (frame == null) return@Canvas
        val width = size.width.toInt()
        val height = size.height.toInt()
        if (width <= 0 || height <= 0) return@Canvas

        val scale = (frame.viewport.pixelSpan(width, height) / viewport.pixelSpan(width, height)).toFloat()
        if (!scale.isFinite() || scale <= 0f) return@Canvas
        val (dx, dy) = viewport.offsetOfCenterOf(frame.viewport, width, height)
        if (!dx.isFinite() || !dy.isFinite()) return@Canvas

        withTransform({
            translate(dx.toFloat(), dy.toFloat())
            scale(scale, scale, pivot = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f))
        }) {
            drawImage(frame.image)
        }
    }
}

/**
 * Drag and pinch to move, double tap to zoom in.
 *
 * Written out rather than assembled from `detectTransformGestures` and
 * `detectTapGestures` because the viewer needs both the centroid of a pinch (to
 * anchor the zoom under the fingers) and the start and end of the gesture (to stop
 * rendering frames nobody will see while the fingers are down), and no single
 * built-in detector reports all three.
 */
private suspend fun PointerInputScope.detectFractalGestures(
    onStart: () -> Unit,
    onTransform: (pan: Offset, zoom: Float, centroid: Offset) -> Unit,
    onEnd: () -> Unit,
    onDoubleTap: (Offset) -> Unit,
) {
    var previousTapAt = 0L
    var previousTapPosition = Offset.Zero
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val slop = viewConfiguration.touchSlop
        var transforming = false
        var travelled = 0f
        var everMultiTouch = false

        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Main)
            val pressed = event.changes.count { it.pressed }
            if (pressed > 1) everMultiTouch = true

            val zoom = event.calculateZoom()
            val pan = event.calculatePan()
            if (!transforming) {
                // A pinch counts towards the slop as well as a drag, or a zoom that
                // starts without either finger moving far would never begin.
                travelled += pan.getDistance() + abs(1f - zoom) * size.width
                if (travelled > slop) {
                    transforming = true
                    onStart()
                }
            }
            if (transforming) {
                if (zoom != 1f || pan != Offset.Zero) {
                    onTransform(pan, zoom, event.calculateCentroid(useCurrent = true))
                }
                event.changes.forEach { if (it.positionChanged()) it.consume() }
            }
            if (event.changes.none { it.pressed }) break
        }

        if (transforming) {
            onEnd()
        } else if (!everMultiTouch) {
            val now = nowMillis()
            val soonEnough = now - previousTapAt < viewConfiguration.doubleTapTimeoutMillis
            val closeEnough = (down.position - previousTapPosition).getDistance() < slop * 4
            if (soonEnough && closeEnough) {
                onDoubleTap(down.position)
                previousTapAt = 0L
            } else {
                previousTapAt = now
                previousTapPosition = down.position
            }
        }
    }
}
