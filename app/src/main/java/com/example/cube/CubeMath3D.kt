package com.example.cube

import androidx.compose.ui.graphics.Color
import com.example.ui.theme.StickerBlue
import com.example.ui.theme.StickerGreen
import com.example.ui.theme.StickerOrange
import com.example.ui.theme.StickerRed
import com.example.ui.theme.StickerWhite
import com.example.ui.theme.StickerYellow
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Right-handed 3D floating point vector for rendering and camera math. */
data class Vec3(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: Vec3) = Vec3(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: Vec3) = Vec3(x - o.x, y - o.y, z - o.z)
    operator fun times(s: Float) = Vec3(x * s, y * s, z * s)
    fun dot(o: Vec3): Float = x * o.x + y * o.y + z * o.z
    fun cross(o: Vec3): Vec3 = Vec3(
        y * o.z - z * o.y,
        z * o.x - x * o.z,
        x * o.y - y * o.x
    )
    fun length(): Float = sqrt(x * x + y * y + z * z)
    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else Vec3(0f, 0f, 1f)
    }
}

/** Exact integer direction/normal vector for discrete cube face orientation. */
data class IntVec3(val x: Int, val y: Int, val z: Int) {
    fun toVec3() = Vec3(x.toFloat(), y.toFloat(), z.toFloat())

    fun rotate90(axis: CubeAxis, direction: Int): IntVec3 {
        // Right-hand rotation around +axis by direction * 90 degrees (direction = +1 or -1)
        return when (axis) {
            CubeAxis.X -> IntVec3(x, -direction * z, direction * y)
            CubeAxis.Y -> IntVec3(direction * z, y, -direction * x)
            CubeAxis.Z -> IntVec3(-direction * y, direction * x, z)
        }
    }

    companion object {
        val POS_X = IntVec3(1, 0, 0)
        val NEG_X = IntVec3(-1, 0, 0)
        val POS_Y = IntVec3(0, 1, 0)
        val NEG_Y = IntVec3(0, -1, 0)
        val POS_Z = IntVec3(0, 0, 1)
        val NEG_Z = IntVec3(0, 0, -1)

        val ALL_FACES = listOf(POS_X, NEG_X, POS_Y, NEG_Y, POS_Z, NEG_Z)
    }
}

/** Unit quaternion for gimbal-lock-free camera orbiting and slice rotation. */
data class Quat(val w: Float, val x: Float, val y: Float, val z: Float) {
    operator fun times(o: Quat): Quat = Quat(
        w = w * o.w - x * o.x - y * o.y - z * o.z,
        x = w * o.x + x * o.w + y * o.z - z * o.y,
        y = w * o.y - x * o.z + y * o.w + z * o.x,
        z = w * o.z + x * o.y - y * o.x + z * o.w
    )

    fun normalized(): Quat {
        val len = sqrt(w * w + x * x + y * y + z * z)
        return if (len > 1e-6f) Quat(w / len, x / len, y / len, z / len) else IDENTITY
    }

    fun rotate(v: Vec3): Vec3 {
        val qv = Vec3(x, y, z)
        val t = qv.cross(v) * 2f
        return v + t * w + qv.cross(t)
    }

    companion object {
        val IDENTITY = Quat(1f, 0f, 0f, 0f)

        fun fromAxisAngle(axis: Vec3, angleRad: Float): Quat {
            val n = axis.normalized()
            val half = angleRad * 0.5f
            val s = sin(half)
            return Quat(cos(half), n.x * s, n.y * s, n.z * s).normalized()
        }

        fun slerp(a: Quat, b: Quat, t: Float): Quat {
            var dot = a.w * b.w + a.x * b.x + a.y * b.y + a.z * b.z
            val target = if (dot < 0f) {
                dot = -dot
                Quat(-b.w, -b.x, -b.y, -b.z)
            } else b
            if (dot > 0.9995f) {
                return Quat(
                    a.w + (target.w - a.w) * t,
                    a.x + (target.x - a.x) * t,
                    a.y + (target.y - a.y) * t,
                    a.z + (target.z - a.z) * t
                ).normalized()
            }
            val theta0 = kotlin.math.acos(dot.coerceIn(-1f, 1f))
            val sinTheta0 = sin(theta0)
            val theta = theta0 * t
            val s0 = cos(theta) - dot * sin(theta) / sinTheta0
            val s1 = sin(theta) / sinTheta0
            return Quat(
                a.w * s0 + target.w * s1,
                a.x * s0 + target.x * s1,
                a.y * s0 + target.y * s1,
                a.z * s0 + target.z * s1
            ).normalized()
        }

        /** Hero isometric camera viewing Front (+Z Blue), Right (+X Red), and Up (+Y White). */
        val HERO_DEFAULT: Quat =
            (fromAxisAngle(Vec3(1f, 0f, 0f), Math.toRadians(28.0).toFloat()) *
                fromAxisAngle(Vec3(0f, 1f, 0f), Math.toRadians(-34.0).toFloat())).normalized()
    }
}

enum class CubeAxis(val unit: IntVec3) {
    X(IntVec3.POS_X),
    Y(IntVec3.POS_Y),
    Z(IntVec3.POS_Z)
}

enum class StickerColor(val color: Color, val labelJa: String) {
    WHITE(StickerWhite, "白"),
    YELLOW(StickerYellow, "黄"),
    RED(StickerRed, "赤"),
    ORANGE(StickerOrange, "橙"),
    BLUE(StickerBlue, "青"),
    GREEN(StickerGreen, "緑")
}

/** Represents a single discrete 90-degree slice turn on any n x n x n cube. */
data class CubeMove(
    val axis: CubeAxis,
    val layerIndex: Int,
    /** +1 = CCW around +axis (right-hand rule), -1 = CW around +axis. */
    val direction: Int
) {
    fun inverse(): CubeMove = copy(direction = -direction)

    fun isOpposite(other: CubeMove): Boolean =
        axis == other.axis && layerIndex == other.layerIndex && direction == -other.direction

    fun notation(size: Int): String {
        val last = size - 1
        return when (axis) {
            CubeAxis.Y -> when (layerIndex) {
                last -> if (direction == -1) "U" else "U'"
                0 -> if (direction == 1) "D" else "D'"
                else -> if (direction == -1) "y${layerIndex}" else "y${layerIndex}'"
            }
            CubeAxis.X -> when (layerIndex) {
                last -> if (direction == -1) "R" else "R'"
                0 -> if (direction == 1) "L" else "L'"
                else -> if (direction == -1) "x${layerIndex}" else "x${layerIndex}'"
            }
            CubeAxis.Z -> when (layerIndex) {
                last -> if (direction == -1) "F" else "F'"
                0 -> if (direction == 1) "B" else "B'"
                else -> if (direction == -1) "z${layerIndex}" else "z${layerIndex}'"
            }
        }
    }

    companion object {
        fun fromNotation(code: String, size: Int): CubeMove {
            val last = size - 1
            return when (code) {
                "U" -> CubeMove(CubeAxis.Y, last, -1)
                "U'" -> CubeMove(CubeAxis.Y, last, 1)
                "D" -> CubeMove(CubeAxis.Y, 0, 1)
                "D'" -> CubeMove(CubeAxis.Y, 0, -1)
                "R" -> CubeMove(CubeAxis.X, last, -1)
                "R'" -> CubeMove(CubeAxis.X, last, 1)
                "L" -> CubeMove(CubeAxis.X, 0, 1)
                "L'" -> CubeMove(CubeAxis.X, 0, -1)
                "F" -> CubeMove(CubeAxis.Z, last, -1)
                "F'" -> CubeMove(CubeAxis.Z, last, 1)
                "B" -> CubeMove(CubeAxis.Z, 0, 1)
                "B'" -> CubeMove(CubeAxis.Z, 0, -1)
                else -> CubeMove(CubeAxis.Y, last, -1)
            }
        }
    }
}

/** One physical piece inside the n x n x n Rubik's cube. */
data class Cubie(
    val id: Int,
    val x: Int,
    val y: Int,
    val z: Int,
    val stickers: Map<IntVec3, StickerColor>
) {
    fun layerOf(axis: CubeAxis): Int = when (axis) {
        CubeAxis.X -> x
        CubeAxis.Y -> y
        CubeAxis.Z -> z
    }
}
