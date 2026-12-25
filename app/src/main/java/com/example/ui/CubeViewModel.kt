package com.example.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.cube.ActiveSliceRotation
import com.example.cube.CubeMove
import com.example.cube.CubeState
import com.example.cube.MoveSimplifier
import com.example.data.CubeRecordsStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs

enum class CubeGamePhase {
    SOLVED,
    SCRAMBLING,
    READY,
    PLAYING,
    SOLVING
}

sealed interface CubeHapticEvent {
    data object SnapTurn : CubeHapticEvent
    data object ScrambleTick : CubeHapticEvent
    data object SolvedCelebration : CubeHapticEvent
    data object HintPulse : CubeHapticEvent
}

data class SolvedSummary(
    val cubeSize: Int,
    val timeMs: Long,
    val moves: Int,
    val isNewBest: Boolean,
    val wasAutoSolved: Boolean
)

data class CubeUiState(
    val cubeSize: Int = 3,
    val cubeState: CubeState = CubeState.solved(3),
    val phase: CubeGamePhase = CubeGamePhase.SOLVED,
    val activeSlice: ActiveSliceRotation? = null,
    val highlightMove: CubeMove? = null,
    val moveCount: Int = 0,
    val elapsedMs: Long = 0L,
    val bestTimeMs: Long? = null,
    val bestMoves: Int? = null,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val canSolveOrHint: Boolean = false,
    val isMovePadOpen: Boolean = false,
    val isCcwSelected: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val showGestureHint: Boolean = true,
    val lastNotation: String? = null,
    val confettiBurstKey: Int = 0,
    val solvedSummary: SolvedSummary? = null,
    val showResetConfirm: Boolean = false,
    val showHelpSheet: Boolean = false
)

class CubeViewModel(application: Application) : AndroidViewModel(application) {
    private val store = CubeRecordsStore(application.applicationContext)

    private val _uiState = MutableStateFlow(
        CubeUiState(
            cubeSize = 3,
            cubeState = CubeState.solved(3),
            bestTimeMs = store.getBestTimeMs(3),
            bestMoves = store.getBestMoves(3),
            hapticsEnabled = store.isHapticsEnabled()
        )
    )
    val uiState: StateFlow<CubeUiState> = _uiState.asStateFlow()

    private val _haptics = MutableSharedFlow<CubeHapticEvent>(extraBufferCapacity = 16)
    val haptics: SharedFlow<CubeHapticEvent> = _haptics.asSharedFlow()

    private var undoStack = mutableListOf<CubeMove>()
    private var redoStack = mutableListOf<CubeMove>()
    private var movesFromSolved = listOf<CubeMove>()
    private var wasScrambledRun = false

    private var animJob: Job? = null
    private var timerJob: Job? = null
    private var timerStartElapsed = 0L

    fun selectCubeSize(size: Int) {
        if (size == _uiState.value.cubeSize) return
        stopAllJobs()
        clearHistories()
        wasScrambledRun = false
        _uiState.update {
            it.copy(
                cubeSize = size,
                cubeState = CubeState.solved(size),
                phase = CubeGamePhase.SOLVED,
                activeSlice = null,
                highlightMove = null,
                moveCount = 0,
                elapsedMs = 0L,
                bestTimeMs = store.getBestTimeMs(size),
                bestMoves = store.getBestMoves(size),
                canUndo = false,
                canRedo = false,
                canSolveOrHint = false,
                lastNotation = null,
                solvedSummary = null
            )
        }
    }

    fun scramble() {
        val current = _uiState.value
        if (current.phase == CubeGamePhase.SCRAMBLING) return
        stopAllJobs()
        clearHistories()

        val scrambleCount = when (current.cubeSize) {
            2 -> 10
            3 -> 16
            else -> 22
        }
        val moves = CubeState.generateScramble(current.cubeSize, scrambleCount)
        wasScrambledRun = true

        _uiState.update {
            it.copy(
                cubeState = CubeState.solved(current.cubeSize),
                phase = CubeGamePhase.SCRAMBLING,
                activeSlice = null,
                highlightMove = null,
                moveCount = 0,
                elapsedMs = 0L,
                canUndo = false,
                canRedo = false,
                canSolveOrHint = false,
                lastNotation = null,
                solvedSummary = null,
                showGestureHint = false
            )
        }

        animJob = viewModelScope.launch {
            for (move in moves) {
                animateSlice(move, startAngleRad = 0f, durationMs = 78L)
                val updated = _uiState.value.cubeState.applyMove(move)
                movesFromSolved = MoveSimplifier.appendAndSimplify(movesFromSolved, move)
                _uiState.update {
                    it.copy(
                        cubeState = updated,
                        activeSlice = null,
                        lastNotation = move.notation(it.cubeSize)
                    )
                }
                emitHaptic(CubeHapticEvent.ScrambleTick)
                delay(18L)
            }

            // Guarantee scrambled cube is not accidentally already solved.
            if (_uiState.value.cubeState.isSolved()) {
                val extra = CubeMove.fromNotation("R", _uiState.value.cubeSize)
                animateSlice(extra, 0f, 90L)
                val updated = _uiState.value.cubeState.applyMove(extra)
                movesFromSolved = MoveSimplifier.appendAndSimplify(movesFromSolved, extra)
                _uiState.update { it.copy(cubeState = updated, activeSlice = null) }
            }

            _uiState.update {
                it.copy(
                    phase = CubeGamePhase.READY,
                    canSolveOrHint = movesFromSolved.isNotEmpty()
                )
            }
        }
    }

    /** Called by drag gesture when user finishes dragging a slice and releases past threshold. */
    fun completeUserDragMove(move: CubeMove, currentAngleRad: Float) {
        val state = _uiState.value
        if (state.phase == CubeGamePhase.SCRAMBLING || state.phase == CubeGamePhase.SOLVING) return
        if (animJob?.isActive == true) return

        val remainingFraction = (1f - (abs(currentAngleRad) / (PI.toFloat() * 0.5f))).coerceIn(0.08f, 1f)
        val duration = (155f * remainingFraction).toLong().coerceIn(55L, 165L)

        animJob = viewModelScope.launch {
            animateSlice(move, startAngleRad = currentAngleRad, durationMs = duration)
            applyCommittedUserMove(move, recordUndo = true)
        }
    }

    /** Trigger a discrete move from the on-screen notation pad (or keyboard shortcuts). */
    fun performNotationMove(baseNotation: String) {
        val state = _uiState.value
        if (state.phase == CubeGamePhase.SCRAMBLING || state.phase == CubeGamePhase.SOLVING) return
        if (animJob?.isActive == true) return

        val code = if (state.isCcwSelected) "$baseNotation'" else baseNotation
        val move = CubeMove.fromNotation(code, state.cubeSize)
        animJob = viewModelScope.launch {
            animateSlice(move, startAngleRad = 0f, durationMs = 150L)
            applyCommittedUserMove(move, recordUndo = true)
        }
    }

    fun undo() {
        val state = _uiState.value
        if (undoStack.isEmpty() || state.phase == CubeGamePhase.SCRAMBLING || state.phase == CubeGamePhase.SOLVING) return
        if (animJob?.isActive == true) return

        val lastMove = undoStack.removeAt(undoStack.lastIndex)
        redoStack.add(lastMove)
        val inverse = lastMove.inverse()

        animJob = viewModelScope.launch {
            animateSlice(inverse, startAngleRad = 0f, durationMs = 135L)
            val nextCube = _uiState.value.cubeState.applyMove(inverse)
            movesFromSolved = MoveSimplifier.appendAndSimplify(movesFromSolved, inverse)
            val solved = nextCube.isSolved()
            if (solved) stopTimer()
            _uiState.update {
                it.copy(
                    cubeState = nextCube,
                    activeSlice = null,
                    highlightMove = null,
                    moveCount = (it.moveCount - 1).coerceAtLeast(0),
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    canSolveOrHint = !solved && movesFromSolved.isNotEmpty(),
                    phase = if (solved) CubeGamePhase.SOLVED else it.phase,
                    lastNotation = inverse.notation(it.cubeSize)
                )
            }
            emitHaptic(CubeHapticEvent.SnapTurn)
        }
    }

    fun redo() {
        val state = _uiState.value
        if (redoStack.isEmpty() || state.phase == CubeGamePhase.SCRAMBLING || state.phase == CubeGamePhase.SOLVING) return
        if (animJob?.isActive == true) return

        val move = redoStack.removeAt(redoStack.lastIndex)
        undoStack.add(move)

        animJob = viewModelScope.launch {
            animateSlice(move, startAngleRad = 0f, durationMs = 135L)
            applyCommittedUserMove(move, recordUndo = false)
        }
    }

    /** Highlights the next reverse-solution move briefly, then executes it smoothly. */
    fun triggerHint() {
        val state = _uiState.value
        if (state.phase == CubeGamePhase.SCRAMBLING || state.phase == CubeGamePhase.SOLVING) return
        if (animJob?.isActive == true || movesFromSolved.isEmpty()) return

        val hintMove = movesFromSolved.last().inverse()
        emitHaptic(CubeHapticEvent.HintPulse)
        animJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    highlightMove = hintMove,
                    lastNotation = hintMove.notation(it.cubeSize),
                    showGestureHint = false
                )
            }
            delay(280L)
            animateSlice(hintMove, startAngleRad = 0f, durationMs = 210L)
            applyCommittedUserMove(hintMove, recordUndo = true, usedAutoAssist = true)
        }
    }

    /** Smoothly animates the cube all the way back to solved using the simplified reverse history. */
    fun toggleAutoSolve() {
        val state = _uiState.value
        if (state.phase == CubeGamePhase.SOLVING) {
            stopAutoSolve()
            return
        }
        if (state.phase == CubeGamePhase.SCRAMBLING || movesFromSolved.isEmpty()) return

        stopTimer()
        animJob?.cancel()
        _uiState.update {
            it.copy(
                phase = CubeGamePhase.SOLVING,
                highlightMove = null,
                solvedSummary = null,
                showGestureHint = false
            )
        }

        val plan = movesFromSolved.reversed().map { it.inverse() }
        animJob = viewModelScope.launch {
            for (move in plan) {
                _uiState.update {
                    it.copy(
                        highlightMove = move,
                        lastNotation = move.notation(it.cubeSize)
                    )
                }
                animateSlice(move, startAngleRad = 0f, durationMs = 145L)
                val updated = _uiState.value.cubeState.applyMove(move)
                movesFromSolved = MoveSimplifier.appendAndSimplify(movesFromSolved, move)
                _uiState.update {
                    it.copy(
                        cubeState = updated,
                        activeSlice = null,
                        highlightMove = null
                    )
                }
                emitHaptic(CubeHapticEvent.SnapTurn)
                delay(28L)
            }

            clearHistories()
            wasScrambledRun = false
            _uiState.update {
                it.copy(
                    phase = CubeGamePhase.SOLVED,
                    canUndo = false,
                    canRedo = false,
                    canSolveOrHint = false,
                    confettiBurstKey = it.confettiBurstKey + 1,
                    solvedSummary = SolvedSummary(
                        cubeSize = it.cubeSize,
                        timeMs = it.elapsedMs,
                        moves = it.moveCount,
                        isNewBest = false,
                        wasAutoSolved = true
                    )
                )
            }
            emitHaptic(CubeHapticEvent.SolvedCelebration)
        }
    }

    private fun stopAutoSolve() {
        animJob?.cancel()
        val solved = _uiState.value.cubeState.isSolved()
        _uiState.update {
            it.copy(
                phase = if (solved) CubeGamePhase.SOLVED else CubeGamePhase.PLAYING,
                activeSlice = null,
                highlightMove = null,
                canSolveOrHint = !solved && movesFromSolved.isNotEmpty()
            )
        }
    }

    fun requestReset() {
        if (_uiState.value.phase == CubeGamePhase.SOLVED && _uiState.value.moveCount == 0) return
        _uiState.update { it.copy(showResetConfirm = true) }
    }

    fun dismissResetConfirm() {
        _uiState.update { it.copy(showResetConfirm = false) }
    }

    fun confirmReset() {
        stopAllJobs()
        clearHistories()
        wasScrambledRun = false
        _uiState.update {
            it.copy(
                cubeState = CubeState.solved(it.cubeSize),
                phase = CubeGamePhase.SOLVED,
                activeSlice = null,
                highlightMove = null,
                moveCount = 0,
                elapsedMs = 0L,
                canUndo = false,
                canRedo = false,
                canSolveOrHint = false,
                lastNotation = null,
                solvedSummary = null,
                showResetConfirm = false
            )
        }
    }

    fun dismissSolvedSummary() {
        _uiState.update { it.copy(solvedSummary = null) }
    }

    fun dismissGestureHint() {
        if (_uiState.value.showGestureHint) {
            _uiState.update { it.copy(showGestureHint = false) }
        }
    }

    fun toggleMovePad() {
        _uiState.update { it.copy(isMovePadOpen = !it.isMovePadOpen, showGestureHint = false) }
    }

    fun setCcwSelected(ccw: Boolean) {
        _uiState.update { it.copy(isCcwSelected = ccw) }
    }

    fun toggleHaptics() {
        val next = !_uiState.value.hapticsEnabled
        store.setHapticsEnabled(next)
        _uiState.update { it.copy(hapticsEnabled = next) }
    }

    fun setHelpSheetVisible(visible: Boolean) {
        _uiState.update { it.copy(showHelpSheet = visible) }
    }

    private fun applyCommittedUserMove(
        move: CubeMove,
        recordUndo: Boolean,
        usedAutoAssist: Boolean = false
    ) {
        val stateBefore = _uiState.value
        val nextCube = stateBefore.cubeState.applyMove(move)
        if (recordUndo) {
            undoStack.add(move)
            redoStack.clear()
        }
        movesFromSolved = MoveSimplifier.appendAndSimplify(movesFromSolved, move)

        val nextMoves = stateBefore.moveCount + 1
        val solved = nextCube.isSolved()

        // Start timer on first player move after scramble.
        if (stateBefore.phase == CubeGamePhase.READY) {
            startTimer()
        }

        if (solved) {
            stopTimer()
            val finalTime = _uiState.value.elapsedMs
            val isRealWin = wasScrambledRun && !usedAutoAssist && nextMoves > 0
            val isNewBest = if (isRealWin) {
                store.recordSolve(stateBefore.cubeSize, finalTime, nextMoves)
            } else false

            if (isRealWin) {
                clearHistories()
            } else {
                movesFromSolved = emptyList()
            }
            wasScrambledRun = false

            _uiState.update {
                it.copy(
                    cubeState = nextCube,
                    activeSlice = null,
                    highlightMove = null,
                    phase = CubeGamePhase.SOLVED,
                    moveCount = nextMoves,
                    bestTimeMs = store.getBestTimeMs(it.cubeSize),
                    bestMoves = store.getBestMoves(it.cubeSize),
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    canSolveOrHint = false,
                    lastNotation = move.notation(it.cubeSize),
                    showGestureHint = false,
                    confettiBurstKey = if (isRealWin || nextMoves > 2) it.confettiBurstKey + 1 else it.confettiBurstKey,
                    solvedSummary = if (isRealWin) {
                        SolvedSummary(
                            cubeSize = it.cubeSize,
                            timeMs = finalTime,
                            moves = nextMoves,
                            isNewBest = isNewBest,
                            wasAutoSolved = false
                        )
                    } else null
                )
            }
            emitHaptic(if (isRealWin) CubeHapticEvent.SolvedCelebration else CubeHapticEvent.SnapTurn)
        } else {
            val nextPhase = when (stateBefore.phase) {
                CubeGamePhase.READY, CubeGamePhase.SOLVED -> CubeGamePhase.PLAYING
                else -> stateBefore.phase
            }
            _uiState.update {
                it.copy(
                    cubeState = nextCube,
                    activeSlice = null,
                    highlightMove = null,
                    phase = nextPhase,
                    moveCount = nextMoves,
                    canUndo = undoStack.isNotEmpty(),
                    canRedo = redoStack.isNotEmpty(),
                    canSolveOrHint = movesFromSolved.isNotEmpty(),
                    lastNotation = move.notation(it.cubeSize),
                    showGestureHint = false
                )
            }
            emitHaptic(CubeHapticEvent.SnapTurn)
        }
    }

    private suspend fun animateSlice(move: CubeMove, startAngleRad: Float, durationMs: Long) {
        val targetAngleRad = move.direction * (PI.toFloat() * 0.5f)
        val startTime = SystemClock.elapsedRealtime()
        while (true) {
            val elapsed = SystemClock.elapsedRealtime() - startTime
            val t = (elapsed.toFloat() / durationMs.coerceAtLeast(1L)).coerceIn(0f, 1f)
            // Ease-out cubic feels crisp and tactile like a magnetic speedcube snapping home.
            val eased = 1f - (1f - t) * (1f - t) * (1f - t)
            val angle = startAngleRad + (targetAngleRad - startAngleRad) * eased
            _uiState.update {
                it.copy(activeSlice = ActiveSliceRotation(move.axis, move.layerIndex, angle))
            }
            if (t >= 1f) break
            delay(12L)
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerStartElapsed = SystemClock.elapsedRealtime()
        timerJob = viewModelScope.launch {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                _uiState.update { it.copy(elapsedMs = now - timerStartElapsed) }
                delay(33L)
            }
        }
    }

    private fun stopTimer() {
        if (timerJob?.isActive == true) {
            val finalElapsed = SystemClock.elapsedRealtime() - timerStartElapsed
            _uiState.update { it.copy(elapsedMs = finalElapsed) }
        }
        timerJob?.cancel()
        timerJob = null
    }

    private fun stopAllJobs() {
        animJob?.cancel()
        animJob = null
        timerJob?.cancel()
        timerJob = null
    }

    private fun clearHistories() {
        undoStack.clear()
        redoStack.clear()
        movesFromSolved = emptyList()
    }

    private fun emitHaptic(event: CubeHapticEvent) {
        if (_uiState.value.hapticsEnabled) {
            _haptics.tryEmit(event)
        }
    }

    override fun onCleared() {
        super.onCleared()
        stopAllJobs()
    }
}

fun formatCubeTime(millis: Long): String {
    val safeMs = millis.coerceAtLeast(0L)
    val totalCentis = safeMs / 10L
    val centis = totalCentis % 100L
    val totalSeconds = totalCentis / 100L
    val seconds = totalSeconds % 60L
    val minutes = totalSeconds / 60L
    return String.format(java.util.Locale.US, "%02d:%02d.%02d", minutes, seconds, centis)
}
