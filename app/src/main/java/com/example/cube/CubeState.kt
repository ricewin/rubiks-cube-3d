package com.example.cube

import kotlin.random.Random

/** Immutable n x n x n Rubik's Cube state supporting 2x2, 3x3, and 4x4 cleanly. */
data class CubeState(
    val size: Int,
    val cubies: List<Cubie>
) {
    /** Apply one discrete 90-degree slice turn and return the updated cube state. */
    fun applyMove(move: CubeMove): CubeState {
        val m = size - 1
        val next = cubies.map { c ->
            if (c.layerOf(move.axis) != move.layerIndex) {
                c
            } else {
                val (nx, ny, nz) = when (move.axis) {
                    CubeAxis.X -> Triple(
                        c.x,
                        if (move.direction > 0) m - c.z else c.z,
                        if (move.direction > 0) c.y else m - c.y
                    )
                    CubeAxis.Y -> Triple(
                        if (move.direction > 0) c.z else m - c.z,
                        c.y,
                        if (move.direction > 0) m - c.x else c.x
                    )
                    CubeAxis.Z -> Triple(
                        if (move.direction > 0) m - c.y else c.y,
                        if (move.direction > 0) c.x else m - c.x,
                        c.z
                    )
                }
                val rotatedStickers = HashMap<IntVec3, StickerColor>(c.stickers.size)
                for ((normal, color) in c.stickers) {
                    rotatedStickers[normal.rotate90(move.axis, move.direction)] = color
                }
                c.copy(x = nx, y = ny, z = nz, stickers = rotatedStickers)
            }
        }
        return copy(cubies = next)
    }

    /** True when every exterior face shows a single uniform color. */
    fun isSolved(): Boolean {
        val last = size - 1
        val faceColor = HashMap<IntVec3, StickerColor>(6)
        for (c in cubies) {
            for ((normal, color) in c.stickers) {
                val onBoundary = when (normal) {
                    IntVec3.POS_X -> c.x == last
                    IntVec3.NEG_X -> c.x == 0
                    IntVec3.POS_Y -> c.y == last
                    IntVec3.NEG_Y -> c.y == 0
                    IntVec3.POS_Z -> c.z == last
                    IntVec3.NEG_Z -> c.z == 0
                    else -> false
                }
                if (onBoundary) {
                    val existing = faceColor[normal]
                    if (existing == null) {
                        faceColor[normal] = color
                    } else if (existing != color) {
                        return false
                    }
                }
            }
        }
        return faceColor.size == 6
    }

    companion object {
        fun solved(size: Int = 3): CubeState {
            val last = size - 1
            val list = ArrayList<Cubie>(size * size * size)
            var id = 0
            for (x in 0 until size) {
                for (y in 0 until size) {
                    for (z in 0 until size) {
                        // Skip completely hidden core pieces to keep rendering fast.
                        val isExterior = x == 0 || x == last || y == 0 || y == last || z == 0 || z == last
                        if (!isExterior) continue
                        val stickers = HashMap<IntVec3, StickerColor>(3)
                        if (y == last) stickers[IntVec3.POS_Y] = StickerColor.WHITE
                        if (y == 0) stickers[IntVec3.NEG_Y] = StickerColor.YELLOW
                        if (x == last) stickers[IntVec3.POS_X] = StickerColor.RED
                        if (x == 0) stickers[IntVec3.NEG_X] = StickerColor.ORANGE
                        if (z == last) stickers[IntVec3.POS_Z] = StickerColor.BLUE
                        if (z == 0) stickers[IntVec3.NEG_Z] = StickerColor.GREEN
                        list.add(Cubie(id = id++, x = x, y = y, z = z, stickers = stickers))
                    }
                }
            }
            return CubeState(size = size, cubies = list)
        }

        /** Generate a random non-canceling scramble sequence of length [count]. */
        fun generateScramble(size: Int, count: Int, random: Random = Random.Default): List<CubeMove> {
            val moves = ArrayList<CubeMove>(count)
            val axes = CubeAxis.entries
            var lastAxis: CubeAxis? = null
            var lastLayer = -1
            repeat(count) {
                var axis: CubeAxis
                var layer: Int
                do {
                    axis = axes[random.nextInt(axes.size)]
                    layer = random.nextInt(size)
                } while (axis == lastAxis && layer == lastLayer)
                val direction = if (random.nextBoolean()) 1 else -1
                moves.add(CubeMove(axis = axis, layerIndex = layer, direction = direction))
                lastAxis = axis
                lastLayer = layer
            }
            return moves
        }
    }
}

/**
 * Tracks a simplified, cancel-free move history from the solved state so
 * Hint and Auto-Solve can always reverse efficiently back to solved.
 */
object MoveSimplifier {
    fun appendAndSimplify(history: List<CubeMove>, move: CubeMove): List<CubeMove> {
        if (history.isEmpty()) return listOf(move)
        val result = history.toMutableList()
        val last = result.last()
        if (last.isOpposite(move)) {
            result.removeAt(result.lastIndex)
            return result
        }
        // Collapse 3 identical consecutive turns into 1 opposite turn (e.g. R R R -> R').
        if (result.size >= 2) {
            val prev = result[result.lastIndex - 1]
            if (last == move && prev == move) {
                result.removeAt(result.lastIndex)
                result.removeAt(result.lastIndex)
                result.add(move.inverse())
                return result
            }
        }
        result.add(move)
        return result
    }
}
