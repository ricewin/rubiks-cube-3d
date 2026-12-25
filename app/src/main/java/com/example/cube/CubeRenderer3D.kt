package com.example.cube

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import com.example.ui.theme.CubePlasticDark
import com.example.ui.theme.CubePlasticEdge
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.pow

/**
 * Snapshot of an active slice rotation (either animated or interactively dragged).
 */
data class ActiveSliceRotation(
    val axis: CubeAxis,
    val layerIndex: Int,
    /** Signed rotation angle in radians around +axis (right-hand rule). */
    val angleRad: Float
)

/**
 * Projected 2D sticker hit target for accurate ray-free touch-to-slice picking.
 */
data class StickerHitTarget(
    val cubie: Cubie,
    val faceNormal: IntVec3,
    val worldCenter: Vec3,
    val corners2D: Array<Offset>
) {
    fun contains(point: Offset): Boolean {
        // Convex quad test using consistent cross-product sign.
        var hasPos = false
        var hasNeg = false
        for (i in 0 until 4) {
            val a = corners2D[i]
            val b = corners2D[(i + 1) % 4]
            val cross = (b.x - a.x) * (point.y - a.y) - (b.y - a.y) * (point.x - a.x)
            if (cross > 0.01f) hasPos = true
            if (cross < -0.01f) hasNeg = true
            if (hasPos && hasNeg) return false
        }
        return true
    }
}

private data class RenderFaceQuad(
    val p0: Offset,
    val p1: Offset,
    val p2: Offset,
    val p3: Offset,
    val fillColor: Color,
    val strokeColor: Color,
    val strokeWidth: Float,
    val specularColor: Color?,
    val cornerFrac: Float,
    val depthKey: Float,
    val groupOrder: Int,
    val isSticker: Boolean,
    val hitTarget: StickerHitTarget? = null
)

/** Projection parameters reused by both renderer and touch-drag tangent computation. */
data class ProjectionParams(
    val centerX: Float,
    val centerY: Float,
    val cameraDist: Float,
    val focalLength: Float,
    val cubiePitch: Float
) {
    fun project(camSpace: Vec3): Offset {
        val zDenom = max(0.5f, cameraDist - camSpace.z)
        val scale = focalLength / zDenom
        return Offset(
            x = centerX + camSpace.x * scale,
            y = centerY - camSpace.y * scale
        )
    }

    companion object {
        fun compute(
            width: Float,
            height: Float,
            cubeSize: Int,
            zoom: Float
        ): ProjectionParams {
            val minDim = width.coerceAtMost(height)
            // Keep cube occupying a balanced, bold portion of the studio stage across all sizes.
            val totalExtent = 2.0f
            val pitch = totalExtent / cubeSize.toFloat()
            val cameraDist = 6.2f
            val focalLength = minDim * 1.48f * zoom.coerceIn(0.72f, 1.42f)
            return ProjectionParams(
                centerX = width * 0.5f,
                centerY = height * 0.49f,
                cameraDist = cameraDist,
                focalLength = focalLength,
                cubiePitch = pitch
            )
        }
    }
}

object CubeRenderer3D {
    private val keyLightDir = Vec3(0.45f, 0.72f, 0.85f).normalized()
    private val rimLightDir = Vec3(-0.75f, -0.35f, 0.45f).normalized()
    private val camPos = Vec3(0f, 0f, 6.2f)

    // Precomputed local unit quad corners (CCW when viewed from outside normal).
    private val faceLocalCorners: Map<IntVec3, Array<Vec3>> = mapOf(
        IntVec3.POS_Z to arrayOf(Vec3(-1f, -1f, 1f), Vec3(1f, -1f, 1f), Vec3(1f, 1f, 1f), Vec3(-1f, 1f, 1f)),
        IntVec3.NEG_Z to arrayOf(Vec3(1f, -1f, -1f), Vec3(-1f, -1f, -1f), Vec3(-1f, 1f, -1f), Vec3(1f, 1f, -1f)),
        IntVec3.POS_X to arrayOf(Vec3(1f, -1f, 1f), Vec3(1f, -1f, -1f), Vec3(1f, 1f, -1f), Vec3(1f, 1f, 1f)),
        IntVec3.NEG_X to arrayOf(Vec3(-1f, -1f, -1f), Vec3(-1f, -1f, 1f), Vec3(-1f, 1f, 1f), Vec3(-1f, 1f, -1f)),
        IntVec3.POS_Y to arrayOf(Vec3(-1f, 1f, 1f), Vec3(1f, 1f, 1f), Vec3(1f, 1f, -1f), Vec3(-1f, 1f, -1f)),
        IntVec3.NEG_Y to arrayOf(Vec3(-1f, -1f, -1f), Vec3(1f, -1f, -1f), Vec3(1f, -1f, 1f), Vec3(-1f, -1f, 1f))
    )

    private val scratchPath = Path()

    /**
     * Renders the 3D Rubik's Cube onto this DrawScope and returns projected exterior
     * sticker hit targets sorted front-to-back for instant touch picking.
     */
    fun drawCube(
        drawScope: DrawScope,
        cubeState: CubeState,
        cameraRot: Quat,
        zoom: Float,
        activeSlice: ActiveSliceRotation?,
        highlightMove: CubeMove?,
        idleFloatY: Float
    ): List<StickerHitTarget> {
        val width = drawScope.size.width
        val height = drawScope.size.height
        val baseProj = ProjectionParams.compute(width, height, cubeState.size, zoom)
        val proj = baseProj.copy(centerY = baseProj.centerY + idleFloatY)
        val n = cubeState.size
        val halfOffset = (n - 1) * 0.5f
        val pitch = proj.cubiePitch
        val bodyHalf = pitch * 0.478f
        val stickerHalf = pitch * 0.398f
        val stickerLift = bodyHalf + pitch * 0.011f

        val sliceQuat = activeSlice?.let {
            Quat.fromAxisAngle(it.axis.unit.toVec3(), it.angleRad)
        }

        // Compute deterministic 3-layer separation order when a slice is rotating to prevent clipping.
        val sliceOrderFarToNear: IntArray? = if (activeSlice != null) {
            val axisInCam = cameraRot.rotate(activeSlice.axis.unit.toVec3())
            // If +axis points toward camera, lower layer indices are farther away.
            if (axisInCam.z >= 0f) intArrayOf(0, 1, 2) else intArrayOf(2, 1, 0)
        } else null

        val quads = ArrayList<RenderFaceQuad>(cubeState.cubies.size * 10)
        val activeCameraPos = Vec3(0f, 0f, proj.cameraDist)

        for (cubie in cubeState.cubies) {
            val isInActiveSlice = activeSlice != null && cubie.layerOf(activeSlice.axis) == activeSlice.layerIndex
            val groupOrder = if (activeSlice == null || sliceOrderFarToNear == null) {
                0
            } else {
                val layer = cubie.layerOf(activeSlice.axis)
                val rawGroup = when {
                    layer < activeSlice.layerIndex -> 0
                    layer == activeSlice.layerIndex -> 1
                    else -> 2
                }
                sliceOrderFarToNear.indexOf(rawGroup)
            }

            val isHintHighlight = highlightMove != null &&
                cubie.layerOf(highlightMove.axis) == highlightMove.layerIndex

            val baseCenter = Vec3(
                (cubie.x - halfOffset) * pitch,
                (cubie.y - halfOffset) * pitch,
                (cubie.z - halfOffset) * pitch
            )

            val combinedRot = if (isInActiveSlice && sliceQuat != null) {
                (cameraRot * sliceQuat).normalized()
            } else {
                cameraRot
            }

            val camCenter = if (isInActiveSlice && sliceQuat != null) {
                cameraRot.rotate(sliceQuat.rotate(baseCenter))
            } else {
                cameraRot.rotate(baseCenter)
            }

            val worldCenter = if (isInActiveSlice && sliceQuat != null) {
                sliceQuat.rotate(baseCenter)
            } else {
                baseCenter
            }

            // Render plastic body faces and any attached exterior stickers.
            for (normal in IntVec3.ALL_FACES) {
                val stickerColor = cubie.stickers[normal]
                // Skip strictly hidden interior plastic faces when no slice is turning near them.
                val onBoundary = isInteriorExposed(cubie, normal, n, activeSlice)
                if (stickerColor == null && !onBoundary) continue

                val nVec = normal.toVec3()
                val camNormal = combinedRot.rotate(nVec).normalized()
                val localCorners = faceLocalCorners.getValue(normal)

                // Backface culling in camera space using perspective view ray.
                val faceCamCenter = camCenter + camNormal * bodyHalf
                val viewDir = (activeCameraPos - faceCamCenter).normalized()
                if (camNormal.dot(viewDir) <= -0.02f) continue

                val distSq = (activeCameraPos - faceCamCenter).let { it.x * it.x + it.y * it.y + it.z * it.z }

                // Lighting terms (diffuse key + rim fill + glossy specular).
                val keyDiff = max(0f, camNormal.dot(keyLightDir))
                val rimDiff = max(0f, camNormal.dot(rimLightDir))
                val halfVec = (keyLightDir + viewDir).normalized()
                val specAngle = max(0f, camNormal.dot(halfVec))

                // 1) Dark matte plastic cubie face
                val bodyShade = (0.36f + keyDiff * 0.56f + rimDiff * 0.22f).coerceIn(0.28f, 1.15f)
                val bodyColor = shadeColor(CubePlasticDark, bodyShade)
                val bodyEdgeColor = if (isHintHighlight) {
                    Color(0xFF4FC3F7).copy(alpha = 0.65f)
                } else {
                    shadeColor(CubePlasticEdge, (bodyShade * 0.95f).coerceIn(0.3f, 1.1f))
                }

                val b0 = proj.project(camCenter + combinedRot.rotate(localCorners[0] * bodyHalf))
                val b1 = proj.project(camCenter + combinedRot.rotate(localCorners[1] * bodyHalf))
                val b2 = proj.project(camCenter + combinedRot.rotate(localCorners[2] * bodyHalf))
                val b3 = proj.project(camCenter + combinedRot.rotate(localCorners[3] * bodyHalf))

                quads.add(
                    RenderFaceQuad(
                        p0 = b0, p1 = b1, p2 = b2, p3 = b3,
                        fillColor = bodyColor,
                        strokeColor = bodyEdgeColor,
                        strokeWidth = if (isHintHighlight) 2.2f else 1.0f,
                        specularColor = null,
                        cornerFrac = 0.14f,
                        depthKey = distSq,
                        groupOrder = groupOrder,
                        isSticker = false
                    )
                )

                // 2) Raised glossy bevelled sticker on exterior faces
                if (stickerColor != null) {
                    val s0 = proj.project(camCenter + combinedRot.rotate(cornerStickerVec(localCorners[0], normal, stickerHalf, stickerLift)))
                    val s1 = proj.project(camCenter + combinedRot.rotate(cornerStickerVec(localCorners[1], normal, stickerHalf, stickerLift)))
                    val s2 = proj.project(camCenter + combinedRot.rotate(cornerStickerVec(localCorners[2], normal, stickerHalf, stickerLift)))
                    val s3 = proj.project(camCenter + combinedRot.rotate(cornerStickerVec(localCorners[3], normal, stickerHalf, stickerLift)))

                    val stickerShade = (0.58f + keyDiff * 0.42f + rimDiff * 0.12f).coerceIn(0.52f, 1.12f)
                    var tintedSticker = shadeColor(stickerColor.color, stickerShade)
                    if (isHintHighlight) {
                        tintedSticker = lerp(tintedSticker, Color.White, 0.14f)
                    }

                    val specular = specAngle.pow(24f)
                    val specularColor = if (specular > 0.08f) {
                        Color.White.copy(alpha = (specular * 0.44f).coerceIn(0f, 0.42f))
                    } else null

                    val stickerBorder = if (isHintHighlight) {
                        Color.White.copy(alpha = 0.85f)
                    } else {
                        lerp(tintedSticker, Color.White, 0.25f).copy(alpha = 0.42f)
                    }

                    val hitTarget = if (activeSlice == null) {
                        StickerHitTarget(
                            cubie = cubie,
                            faceNormal = normal,
                            worldCenter = worldCenter + nVec * stickerLift,
                            corners2D = arrayOf(b0, b1, b2, b3)
                        )
                    } else null

                    quads.add(
                        RenderFaceQuad(
                            p0 = s0, p1 = s1, p2 = s2, p3 = s3,
                            fillColor = tintedSticker,
                            strokeColor = stickerBorder,
                            strokeWidth = if (isHintHighlight) 2.6f else 1.2f,
                            specularColor = specularColor,
                            cornerFrac = 0.22f,
                            depthKey = distSq - 0.008f,
                            groupOrder = groupOrder,
                            isSticker = true,
                            hitTarget = hitTarget
                        )
                    )
                }
            }
        }

        // Painter's sort: far group first, then far distance first, stickers strictly over their own plastic body.
        quads.sortWith { a, b ->
            val grp = a.groupOrder.compareTo(b.groupOrder)
            if (grp != 0) grp
            else {
                val depth = b.depthKey.compareTo(a.depthKey)
                if (depth != 0) depth
                else a.isSticker.compareTo(b.isSticker)
            }
        }

        // Draw rounded bevelled quads onto Compose Canvas.
        for (q in quads) {
            buildRoundedQuadPath(scratchPath, q.p0, q.p1, q.p2, q.p3, q.cornerFrac)
            drawScope.drawPath(path = scratchPath, color = q.fillColor)
            if (q.specularColor != null) {
                drawScope.drawPath(path = scratchPath, color = q.specularColor)
            }
            if (q.strokeWidth > 0f) {
                drawScope.drawPath(
                    path = scratchPath,
                    color = q.strokeColor,
                    style = Stroke(width = q.strokeWidth)
                )
            }
        }

        // Return front-to-back hit targets so ray-free picking picks the closest face first.
        val targets = ArrayList<StickerHitTarget>(cubeState.size * cubeState.size * 3)
        for (i in quads.lastIndex downTo 0) {
            val t = quads[i].hitTarget
            if (t != null) targets.add(t)
        }
        return targets
    }

    private fun isInteriorExposed(
        cubie: Cubie,
        normal: IntVec3,
        size: Int,
        activeSlice: ActiveSliceRotation?
    ): Boolean {
        val last = size - 1
        // Always render true outer shell faces.
        if ((normal == IntVec3.POS_X && cubie.x == last) ||
            (normal == IntVec3.NEG_X && cubie.x == 0) ||
            (normal == IntVec3.POS_Y && cubie.y == last) ||
            (normal == IntVec3.NEG_Y && cubie.y == 0) ||
            (normal == IntVec3.POS_Z && cubie.z == last) ||
            (normal == IntVec3.NEG_Z && cubie.z == 0)
        ) return true

        // While a slice rotates, reveal the inner cross-section faces along the cut plane!
        if (activeSlice != null && abs(activeSlice.angleRad) > 0.005f) {
            val axisMatch = when (activeSlice.axis) {
                CubeAxis.X -> normal == IntVec3.POS_X || normal == IntVec3.NEG_X
                CubeAxis.Y -> normal == IntVec3.POS_Y || normal == IntVec3.NEG_Y
                CubeAxis.Z -> normal == IntVec3.POS_Z || normal == IntVec3.NEG_Z
            }
            if (axisMatch) {
                val layer = cubie.layerOf(activeSlice.axis)
                val normDir = normal.x + normal.y + normal.z
                if (layer == activeSlice.layerIndex) return true
                if (layer == activeSlice.layerIndex - 1 && normDir > 0) return true
                if (layer == activeSlice.layerIndex + 1 && normDir < 0) return true
            }
        }
        return false
    }

    private fun cornerStickerVec(corner: Vec3, normal: IntVec3, stickerHalf: Float, stickerLift: Float): Vec3 {
        val x = if (normal.x != 0) normal.x * stickerLift else corner.x * stickerHalf
        val y = if (normal.y != 0) normal.y * stickerLift else corner.y * stickerHalf
        val z = if (normal.z != 0) normal.z * stickerLift else corner.z * stickerHalf
        return Vec3(x, y, z)
    }

    private fun shadeColor(base: Color, factor: Float): Color {
        return if (factor <= 1f) {
            lerp(Color(0xFF0A0D14), base, factor.coerceIn(0f, 1f))
        } else {
            lerp(base, Color.White, ((factor - 1f) * 0.55f).coerceIn(0f, 0.35f))
        }
    }

    private fun buildRoundedQuadPath(
        path: Path,
        p0: Offset,
        p1: Offset,
        p2: Offset,
        p3: Offset,
        cornerFrac: Float
    ) {
        path.reset()
        val f = cornerFrac.coerceIn(0.02f, 0.42f)
        val inv = 1f - f

        // Start along edge p3 -> p0 approaching p0
        path.moveTo(p0.x * inv + p3.x * f, p0.y * inv + p3.y * f)
        path.quadraticTo(p0.x, p0.y, p0.x * inv + p1.x * f, p0.y * inv + p1.y * f)
        path.lineTo(p1.x * inv + p0.x * f, p1.y * inv + p0.y * f)
        path.quadraticTo(p1.x, p1.y, p1.x * inv + p2.x * f, p1.y * inv + p2.y * f)
        path.lineTo(p2.x * inv + p1.x * f, p2.y * inv + p1.y * f)
        path.quadraticTo(p2.x, p2.y, p2.x * inv + p3.x * f, p2.y * inv + p3.y * f)
        path.lineTo(p3.x * inv + p2.x * f, p3.y * inv + p2.y * f)
        path.quadraticTo(p3.x, p3.y, p3.x * inv + p0.x * f, p3.y * inv + p0.y * f)
        path.close()
    }
}
