package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.cube.ActiveSliceRotation
import com.example.cube.CubeAxis
import com.example.cube.CubeMove
import com.example.cube.CubeRenderer3D
import com.example.cube.CubeState
import com.example.cube.ProjectionParams
import com.example.cube.Quat
import com.example.cube.StickerHitTarget
import com.example.cube.Vec3
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sign

private enum class DragMode {
    NONE,
    PENDING_SLICE,
    SLICE_DRAG,
    CAMERA_ORBIT,
    PINCH_ZOOM
}

/**
 * Interactive full-bleed 3D Rubik's Cube canvas supporting direct face-slice dragging,
 * free gimbal-lock-free trackball orbiting with inertia, pinch-to-zoom, and double-tap reset.
 */
@Composable
fun CubeViewport3D(
    cubeState: CubeState,
    activeSlice: ActiveSliceRotation?,
    highlightMove: CubeMove?,
    canInteractSlices: Boolean,
    cameraResetSignal: Int,
    onCommitSliceMove: (CubeMove, Float) -> Unit,
    onAnyUserInteraction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dragSlopPx = with(density) { 10.dp.toPx() }
    val doubleTapDistPx = with(density) { 40.dp.toPx() }
    val viewportDescription = stringResource(R.string.cd_cube_canvas)

    var cameraRot by remember { mutableStateOf(Quat.HERO_DEFAULT) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var dragSlice by remember { mutableStateOf<ActiveSliceRotation?>(null) }
    var hitTargets by remember { mutableStateOf<List<StickerHitTarget>>(emptyList()) }
    var lastBgTapMs by remember { mutableLongStateOf(0L) }
    var lastBgTapPos by remember { mutableStateOf(Offset.Zero) }
    var canvasWidth by remember { mutableFloatStateOf(1f) }
    var canvasHeight by remember { mutableFloatStateOf(1f) }

    var cameraAnimJob by remember { mutableStateOf<Job?>(null) }
    var inertiaJob by remember { mutableStateOf<Job?>(null) }
    var snapBackJob by remember { mutableStateOf<Job?>(null) }

    val latestCanInteract by rememberUpdatedState(canInteractSlices)
    val latestActiveSlice by rememberUpdatedState(activeSlice)
    val latestCubeSize by rememberUpdatedState(cubeState.size)
    val latestOnCommit by rememberUpdatedState(onCommitSliceMove)
    val latestOnInteraction by rememberUpdatedState(onAnyUserInteraction)

    // Subtle floating idle animation gives the cube physical studio presence.
    val infiniteTransition = rememberInfiniteTransition(label = "cube_float")
    val idleFloatPhase by infiniteTransition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float_y"
    )
    val idleFloatPx = with(density) { (idleFloatPhase * 4.dp.toPx()) }

    fun resetCameraSmoothly() {
        inertiaJob?.cancel()
        cameraAnimJob?.cancel()
        val startRot = cameraRot
        val startZoom = zoom
        cameraAnimJob = scope.launch {
            val anim = Animatable(0f)
            anim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing)
            ) {
                cameraRot = Quat.slerp(startRot, Quat.HERO_DEFAULT, value)
                zoom = startZoom + (1f - startZoom) * value
            }
        }
    }

    LaunchedEffect(cameraResetSignal) {
        if (cameraResetSignal > 0) {
            resetCameraSmoothly()
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .testTag("cube_viewport_3d")
            .semantics { contentDescription = viewportDescription }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val firstDown = awaitFirstDown(requireUnconsumed = false)
                    firstDown.consume()
                    inertiaJob?.cancel()
                    cameraAnimJob?.cancel()
                    snapBackJob?.cancel()

                    val downPos = firstDown.position
                    val picked = if (latestCanInteract && latestActiveSlice == null) {
                        hitTargets.firstOrNull { it.contains(downPos) }
                    } else null

                    var mode = if (picked != null) DragMode.PENDING_SLICE else DragMode.CAMERA_ORBIT
                    var totalDelta = Offset.Zero
                    var prevPos = downPos
                    var prevPinchSpan = 0f

                    // Locked slice drag state
                    var lockedAxis: CubeAxis? = null
                    var lockedLayer = 0
                    var lockedDir2D = Offset.Zero
                    var pixelsPerQuarter = canvasWidth.coerceAtMost(canvasHeight) * 0.25f
                    var lastAngleRad = 0f
                    var angleVelocity = 0f

                    // Camera orbit inertia state
                    var orbitVelX = 0f
                    var orbitVelY = 0f
                    var lastMoveMs = System.currentTimeMillis()
                    var movedSignificantly = false

                    val downMs = System.currentTimeMillis()

                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.isEmpty()) break

                        if (pressed.size >= 2) {
                            // Switch smoothly into pinch-to-zoom whenever two fingers touch.
                            if (mode == DragMode.SLICE_DRAG) {
                                dragSlice = null
                            }
                            mode = DragMode.PINCH_ZOOM
                            val p0 = pressed[0].position
                            val p1 = pressed[1].position
                            val span = hypot(p1.x - p0.x, p1.y - p0.y)
                            if (prevPinchSpan > 1f && span > 1f) {
                                val ratio = span / prevPinchSpan
                                zoom = (zoom * ratio).coerceIn(0.72f, 1.42f)
                            }
                            prevPinchSpan = span
                            pressed.forEach { it.consume() }
                            continue
                        } else if (mode == DragMode.PINCH_ZOOM) {
                            // Wait for finger release after pinch so the cube doesn't jump.
                            pressed.forEach { it.consume() }
                            continue
                        }

                        val change = pressed.first()
                        if (!change.positionChanged()) continue
                        val curPos = change.position
                        val delta = curPos - prevPos
                        val nowMs = System.currentTimeMillis()
                        val dtSec = ((nowMs - lastMoveMs).coerceAtLeast(1L)) / 1000f
                        lastMoveMs = nowMs
                        prevPos = curPos
                        totalDelta += delta
                        if (totalDelta.getDistance() > dragSlopPx * 0.7f) {
                            movedSignificantly = true
                        }
                        change.consume()

                        when (mode) {
                            DragMode.PENDING_SLICE -> {
                                if (picked != null && totalDelta.getDistance() >= dragSlopPx) {
                                    latestOnInteraction()
                                    val proj = ProjectionParams.compute(
                                        canvasWidth, canvasHeight, latestCubeSize, zoom
                                    )
                                    val normal = picked.faceNormal
                                    val candidates = CubeAxis.entries.filter { axis ->
                                        when (axis) {
                                            CubeAxis.X -> normal.x == 0
                                            CubeAxis.Y -> normal.y == 0
                                            CubeAxis.Z -> normal.z == 0
                                        }
                                    }

                                    var bestAxis: CubeAxis? = null
                                    var bestDir2D = Offset.Zero
                                    var bestScore = -1f

                                    val pStart = proj.project(cameraRot.rotate(picked.worldCenter))
                                    for (axis in candidates) {
                                        val tangent3D = axis.unit.toVec3().cross(normal.toVec3())
                                        val pEnd = proj.project(
                                            cameraRot.rotate(picked.worldCenter + tangent3D * 0.14f)
                                        )
                                        val vx = pEnd.x - pStart.x
                                        val vy = pEnd.y - pStart.y
                                        val len = hypot(vx, vy)
                                        if (len < 1e-4f) continue
                                        val ux = vx / len
                                        val uy = vy / len
                                        val projScore = abs(totalDelta.x * ux + totalDelta.y * uy)
                                        if (projScore > bestScore) {
                                            bestScore = projScore
                                            bestAxis = axis
                                            bestDir2D = Offset(ux, uy)
                                        }
                                    }

                                    if (bestAxis != null) {
                                        lockedAxis = bestAxis
                                        lockedLayer = picked.cubie.layerOf(bestAxis)
                                        lockedDir2D = bestDir2D
                                        pixelsPerQuarter = (canvasWidth.coerceAtMost(canvasHeight) * 0.24f).coerceAtLeast(120f)
                                        mode = DragMode.SLICE_DRAG
                                    } else {
                                        mode = DragMode.CAMERA_ORBIT
                                    }
                                }
                            }

                            DragMode.SLICE_DRAG -> {
                                val axis = lockedAxis ?: continue
                                val projectedPx = totalDelta.x * lockedDir2D.x + totalDelta.y * lockedDir2D.y
                                val targetRad = ((projectedPx / pixelsPerQuarter) * (PI.toFloat() * 0.5f))
                                    .coerceIn(-PI.toFloat() * 0.62f, PI.toFloat() * 0.62f)
                                angleVelocity = (targetRad - lastAngleRad) / dtSec
                                lastAngleRad = targetRad
                                dragSlice = ActiveSliceRotation(axis, lockedLayer, targetRad)
                            }

                            DragMode.CAMERA_ORBIT -> {
                                if (movedSignificantly) latestOnInteraction()
                                val sensitivity = 0.0085f
                                val yaw = delta.x * sensitivity
                                val pitch = delta.y * sensitivity
                                val qYaw = Quat.fromAxisAngle(Vec3(0f, 1f, 0f), yaw)
                                val qPitch = Quat.fromAxisAngle(Vec3(1f, 0f, 0f), pitch)
                                cameraRot = (qYaw * qPitch * cameraRot).normalized()
                                orbitVelX = yaw / dtSec
                                orbitVelY = pitch / dtSec
                            }

                            else -> Unit
                        }
                    }

                    // Pointer lifted: finalize slice snap, camera coast, or double-tap reset.
                    when (mode) {
                        DragMode.SLICE_DRAG -> {
                            val axis = lockedAxis
                            val angle = lastAngleRad
                            if (axis != null) {
                                val flickCommit = abs(angleVelocity) > 2.2f && abs(angle) > 0.14f
                                val shouldCommit = abs(angle) > 0.34f || flickCommit
                                if (shouldCommit) {
                                    val dir = if (abs(angle) > 0.05f) sign(angle).toInt() else sign(angleVelocity).toInt()
                                    if (dir != 0) {
                                        dragSlice = null
                                        latestOnCommit(CubeMove(axis, lockedLayer, dir), angle)
                                    } else {
                                        dragSlice = null
                                    }
                                } else {
                                    // Smoothly spring slice back to 0 degrees if released early.
                                    snapBackJob = scope.launch {
                                        val anim = Animatable(angle)
                                        anim.animateTo(
                                            targetValue = 0f,
                                            animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
                                        ) {
                                            dragSlice = ActiveSliceRotation(axis, lockedLayer, value)
                                        }
                                        dragSlice = null
                                    }
                                }
                            } else {
                                dragSlice = null
                            }
                        }

                        DragMode.CAMERA_ORBIT -> {
                            if (!movedSignificantly && picked == null) {
                                // Double-tap background resets camera smoothly.
                                val dist = (downPos - lastBgTapPos).getDistance()
                                if (downMs - lastBgTapMs < 320L && dist < doubleTapDistPx) {
                                    resetCameraSmoothly()
                                    lastBgTapMs = 0L
                                } else {
                                    lastBgTapMs = downMs
                                    lastBgTapPos = downPos
                                }
                            } else if (hypot(orbitVelX, orbitVelY) > 0.25f) {
                                var vx = orbitVelX.coerceIn(-7f, 7f)
                                var vy = orbitVelY.coerceIn(-7f, 7f)
                                inertiaJob = scope.launch {
                                    var prevNanos = 0L
                                    while (hypot(vx, vy) > 0.04f) {
                                        withFrameNanos { now ->
                                            if (prevNanos == 0L) {
                                                prevNanos = now
                                                return@withFrameNanos
                                            }
                                            val dt = ((now - prevNanos) / 1_000_000_000f).coerceIn(0.001f, 0.04f)
                                            prevNanos = now
                                            val qYaw = Quat.fromAxisAngle(Vec3(0f, 1f, 0f), vx * dt)
                                            val qPitch = Quat.fromAxisAngle(Vec3(1f, 0f, 0f), vy * dt)
                                            cameraRot = (qYaw * qPitch * cameraRot).normalized()
                                            val damping = 0.88f
                                            vx *= damping
                                            vy *= damping
                                        }
                                    }
                                }
                            }
                        }

                        else -> Unit
                    }
                }
            }
    ) {
        canvasWidth = size.width
        canvasHeight = size.height

        // Soft layered floating shadow beneath the cube for studio depth.
        val shadowCenterY = size.height * 0.785f
        val shadowRadiusX = size.width.coerceAtMost(size.height) * 0.28f * zoom * (1f - idleFloatPhase * 0.04f)
        val shadowRadiusY = shadowRadiusX * 0.23f
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x88000000),
                    Color(0x33000000),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, shadowCenterY),
                radius = shadowRadiusX
            ),
            topLeft = Offset(size.width * 0.5f - shadowRadiusX, shadowCenterY - shadowRadiusY),
            size = Size(shadowRadiusX * 2f, shadowRadiusY * 2f)
        )

        val currentSlice = dragSlice ?: activeSlice
        val nextTargets = CubeRenderer3D.drawCube(
            drawScope = this,
            cubeState = cubeState,
            cameraRot = cameraRot,
            zoom = zoom,
            activeSlice = currentSlice,
            highlightMove = highlightMove,
            idleFloatY = idleFloatPx
        )
        hitTargets = nextTargets
    }
}
