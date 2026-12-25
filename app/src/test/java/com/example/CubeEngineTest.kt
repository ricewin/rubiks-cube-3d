package com.example

import com.example.cube.CubeAxis
import com.example.cube.CubeMove
import com.example.cube.CubeState
import com.example.cube.MoveSimplifier
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class CubeEngineTest {

    @Test
    fun solvedCubeReportsSolvedForAllSizes() {
        for (size in listOf(2, 3, 4)) {
            assertTrue("Cube size $size should start solved", CubeState.solved(size).isSolved())
        }
    }

    @Test
    fun fourIdenticalTurnsRestoreSolvedState() {
        for (size in listOf(2, 3, 4)) {
            val start = CubeState.solved(size)
            for (axis in CubeAxis.entries) {
                for (layer in 0 until size) {
                    val move = CubeMove(axis, layer, 1)
                    var state = start
                    repeat(4) { state = state.applyMove(move) }
                    assertTrue("4x $move on size $size should solve", state.isSolved())
                }
            }
        }
    }

    @Test
    fun sexyMoveSixTimesReturnsSolvedOn3x3() {
        val seq = listOf("R", "U", "R'", "U'").map { CubeMove.fromNotation(it, 3) }
        var state = CubeState.solved(3)
        repeat(6) {
            for (m in seq) state = state.applyMove(m)
        }
        assertTrue(state.isSolved())
    }

    @Test
    fun scrambleAndReverseSimplifiedHistorySolvesCube() {
        val rng = Random(2026)
        for (size in listOf(2, 3, 4)) {
            var state = CubeState.solved(size)
            var history = listOf<CubeMove>()
            val scramble = CubeState.generateScramble(size, 20, rng)
            for (m in scramble) {
                state = state.applyMove(m)
                history = MoveSimplifier.appendAndSimplify(history, m)
            }
            assertFalse("Scrambled $size cube should not be solved", state.isSolved())

            // Unwind using simplified reverse history (same algorithm as Hint / Auto-Solve).
            for (m in history.reversed()) {
                state = state.applyMove(m.inverse())
            }
            assertTrue("Reversed history must solve $size cube", state.isSolved())
        }
    }

    @Test
    fun moveSimplifierCancelsOppositeAndCollapsesTriple() {
        val r = CubeMove.fromNotation("R", 3)
        val rPrime = CubeMove.fromNotation("R'", 3)
        var h = listOf<CubeMove>()
        h = MoveSimplifier.appendAndSimplify(h, r)
        h = MoveSimplifier.appendAndSimplify(h, rPrime)
        assertTrue(h.isEmpty())

        h = MoveSimplifier.appendAndSimplify(h, r)
        h = MoveSimplifier.appendAndSimplify(h, r)
        h = MoveSimplifier.appendAndSimplify(h, r)
        assertEquals(listOf(rPrime), h)
    }
}
