package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Gamepad
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.components.CelebrationConfetti
import com.example.ui.components.CubeViewport3D
import com.example.ui.components.HelpAndSettingsSheet
import com.example.ui.components.MovePadBar
import com.example.ui.components.ResetConfirmDialog
import com.example.ui.components.SolvedResultDialog
import com.example.ui.theme.AccentAmber
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.AccentEmerald
import com.example.ui.theme.StudioBgBottom
import com.example.ui.theme.StudioBgTop
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSpotlight
import com.example.ui.theme.StudioSurfaceCard
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun CubeGameScreen(viewModel: CubeViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    var cameraResetSignal by remember { mutableIntStateOf(0) }

    LaunchedEffect(viewModel) {
        viewModel.haptics.collect { event ->
            when (event) {
                CubeHapticEvent.SnapTurn -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                CubeHapticEvent.ScrambleTick -> haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                CubeHapticEvent.HintPulse -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                CubeHapticEvent.SolvedCelebration -> haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        }
    }

    val isBusy = uiState.phase == CubeGamePhase.SCRAMBLING || uiState.phase == CubeGamePhase.SOLVING

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = StudioBgBottom,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.0f to StudioBgTop,
                            0.45f to Color(0xFF141B2B),
                            1.0f to StudioBgBottom
                        )
                    )
                )
        ) {
            val isWideScreen = maxWidth >= 700.dp

            // Subtle radial spotlight centered behind the floating 3D cube.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                StudioSpotlight.copy(alpha = 0.58f),
                                Color.Transparent
                            ),
                            center = Offset.Unspecified,
                            radius = if (isWideScreen) 760f else 620f
                        )
                    )
            )

            // Full-bleed interactive 3D Rubik's Cube viewport.
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(
                        top = if (isWideScreen) 16.dp else 176.dp,
                        bottom = if (isWideScreen) 16.dp else if (uiState.isMovePadOpen) 268.dp else 156.dp,
                        end = if (isWideScreen) 336.dp else 0.dp
                    )
            ) {
                CubeViewport3D(
                    cubeState = uiState.cubeState,
                    activeSlice = uiState.activeSlice,
                    highlightMove = uiState.highlightMove,
                    canInteractSlices = !isBusy,
                    cameraResetSignal = cameraResetSignal,
                    onCommitSliceMove = { move, angle ->
                        viewModel.completeUserDragMove(move, angle)
                    },
                    onAnyUserInteraction = {
                        viewModel.dismissGestureHint()
                    }
                )
            }

            if (isWideScreen) {
                // Wide tablet / foldable supporting-pane layout.
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(WindowInsets.safeDrawing.asPaddingValuesSafe()),
                    horizontalArrangement = Arrangement.End
                ) {
                    Column(
                        modifier = Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            TopHeaderRow(
                                uiState = uiState,
                                onSelectSize = viewModel::selectCubeSize,
                                onResetView = { cameraResetSignal++ },
                                onOpenHelp = { viewModel.setHelpSheetVisible(true) }
                            )
                            HudStatsBar(uiState = uiState)
                        }
                        BottomControlDock(
                            uiState = uiState,
                            isBusy = isBusy,
                            onScramble = viewModel::scramble,
                            onUndo = viewModel::undo,
                            onRedo = viewModel::redo,
                            onHint = viewModel::triggerHint,
                            onToggleSolve = viewModel::toggleAutoSolve,
                            onTogglePad = viewModel::toggleMovePad,
                            onReset = viewModel::requestReset,
                            onDirectionChange = viewModel::setCcwSelected,
                            onMoveClick = viewModel::performNotationMove
                        )
                    }
                }
            } else {
                // Phone portrait layout: crisp top HUD and floating bottom control deck.
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TopHeaderRow(
                            uiState = uiState,
                            onSelectSize = viewModel::selectCubeSize,
                            onResetView = { cameraResetSignal++ },
                            onOpenHelp = { viewModel.setHelpSheetVisible(true) }
                        )
                        HudStatsBar(uiState = uiState)
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(bottom = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AnimatedVisibility(
                            visible = uiState.showGestureHint && !uiState.isMovePadOpen && !isBusy,
                            enter = fadeIn(),
                            exit = fadeOut()
                        ) {
                            Surface(
                                shape = RoundedCornerShape(50.dp),
                                color = StudioSurfaceCard,
                                border = BorderStroke(1.dp, StudioOutline)
                            ) {
                                Text(
                                    text = stringResource(R.string.gesture_hint_inline),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = TextSecondary,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }

                        BottomControlDock(
                            uiState = uiState,
                            isBusy = isBusy,
                            onScramble = viewModel::scramble,
                            onUndo = viewModel::undo,
                            onRedo = viewModel::redo,
                            onHint = viewModel::triggerHint,
                            onToggleSolve = viewModel::toggleAutoSolve,
                            onTogglePad = viewModel::toggleMovePad,
                            onReset = viewModel::requestReset,
                            onDirectionChange = viewModel::setCcwSelected,
                            onMoveClick = viewModel::performNotationMove,
                            modifier = Modifier.widthIn(max = 560.dp)
                        )
                    }
                }
            }

            // Celebratory confetti particles over the entire viewport when solved.
            if (uiState.confettiBurstKey > 0) {
                CelebrationConfetti(burstKey = uiState.confettiBurstKey)
            }
        }
    }

    // Overlays
    uiState.solvedSummary?.let { summary ->
        SolvedResultDialog(
            summary = summary,
            onPlayAgain = {
                viewModel.dismissSolvedSummary()
                viewModel.scramble()
            },
            onDismiss = viewModel::dismissSolvedSummary
        )
    }

    if (uiState.showResetConfirm) {
        ResetConfirmDialog(
            onConfirm = viewModel::confirmReset,
            onDismiss = viewModel::dismissResetConfirm
        )
    }

    if (uiState.showHelpSheet) {
        HelpAndSettingsSheet(
            hapticsEnabled = uiState.hapticsEnabled,
            onToggleHaptics = viewModel::toggleHaptics,
            onDismiss = { viewModel.setHelpSheetVisible(false) }
        )
    }
}

@Composable
private fun WindowInsets.asPaddingValuesSafe() = androidx.compose.foundation.layout.PaddingValues(
    start = 0.dp,
    top = 12.dp,
    end = 12.dp,
    bottom = 12.dp
)

@Composable
private fun TopHeaderRow(
    uiState: CubeUiState,
    onSelectSize: (Int) -> Unit,
    onResetView: () -> Unit,
    onOpenHelp: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onResetView,
                    modifier = Modifier.testTag("reset_view_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CenterFocusStrong,
                        contentDescription = stringResource(R.string.cd_reset_view),
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                IconButton(
                    onClick = onOpenHelp,
                    modifier = Modifier.testTag("help_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = stringResource(R.string.cd_help),
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        // Cube size selector (2×2 / 3×3 / 4×4) on its own clean row for generous 48dp touch targets.
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = StudioSurfaceCard,
            border = BorderStroke(1.dp, StudioOutline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                listOf(
                    2 to R.string.size_2x2,
                    3 to R.string.size_3x3,
                    4 to R.string.size_4x4
                ).forEach { (size, labelRes) ->
                    val selected = uiState.cubeSize == size
                    Surface(
                        onClick = { onSelectSize(size) },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) AccentCyan.copy(alpha = 0.22f) else Color.Transparent,
                        border = if (selected) BorderStroke(1.dp, AccentCyan.copy(alpha = 0.55f)) else null,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("size_chip_$size")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 7.dp)
                        ) {
                            Text(
                                text = stringResource(labelRes),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) AccentCyan else TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HudStatsBar(uiState: CubeUiState) {
    val statusText = when (uiState.phase) {
        CubeGamePhase.SOLVED -> stringResource(R.string.status_solved)
        CubeGamePhase.READY -> stringResource(R.string.status_ready)
        CubeGamePhase.PLAYING -> stringResource(R.string.status_playing)
        CubeGamePhase.SCRAMBLING -> stringResource(R.string.status_scrambling)
        CubeGamePhase.SOLVING -> stringResource(R.string.status_solving)
    }
    val statusColor = when (uiState.phase) {
        CubeGamePhase.SOLVED -> AccentEmerald
        CubeGamePhase.READY -> AccentAmber
        CubeGamePhase.PLAYING -> AccentCyan
        CubeGamePhase.SCRAMBLING -> AccentAmber
        CubeGamePhase.SOLVING -> Color(0xFFB388FF)
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = StudioSurfaceCard,
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Precision Timer
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor
                    )
                }
                Text(
                    text = formatCubeTime(uiState.elapsedMs),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = MaterialTheme.typography.headlineSmall.fontSize
                    ),
                    color = TextPrimary,
                    modifier = Modifier.testTag("timer_text")
                )
            }

            // Moves + Last Notation Badge
            Row(
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                uiState.lastNotation?.let { notation ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, AccentCyan.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = notation,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = AccentCyan,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                        )
                    }
                }
                HudCounterCell(
                    label = stringResource(R.string.label_moves),
                    value = uiState.moveCount.toString(),
                    valueColor = TextPrimary
                )
                HudCounterCell(
                    label = stringResource(R.string.label_best),
                    value = uiState.bestTimeMs?.let { formatCubeTime(it) }
                        ?: stringResource(R.string.label_best_empty),
                    valueColor = if (uiState.bestTimeMs != null) AccentAmber else TextMuted
                )
            }
        }
    }
}

@Composable
private fun HudCounterCell(
    label: String,
    value: String,
    valueColor: Color
) {
    Column(horizontalAlignment = Alignment.End) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = valueColor
        )
    }
}

@Composable
private fun BottomControlDock(
    uiState: CubeUiState,
    isBusy: Boolean,
    onScramble: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onHint: () -> Unit,
    onToggleSolve: () -> Unit,
    onTogglePad: () -> Unit,
    onReset: () -> Unit,
    onDirectionChange: (Boolean) -> Unit,
    onMoveClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AnimatedVisibility(
            visible = uiState.isMovePadOpen,
            enter = slideInVertically { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut()
        ) {
            MovePadBar(
                isCcwSelected = uiState.isCcwSelected,
                enabled = !isBusy,
                onDirectionChange = onDirectionChange,
                onMoveClick = onMoveClick
            )
        }

        // Secondary utility icon row (Undo, Redo, Hint, Move Pad, Reset)
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = StudioSurfaceCard,
            border = BorderStroke(1.dp, StudioOutline)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onUndo,
                    enabled = uiState.canUndo && !isBusy,
                    modifier = Modifier.testTag("undo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Undo,
                        contentDescription = stringResource(R.string.cd_undo),
                        tint = if (uiState.canUndo && !isBusy) TextPrimary else TextMuted
                    )
                }
                IconButton(
                    onClick = onRedo,
                    enabled = uiState.canRedo && !isBusy,
                    modifier = Modifier.testTag("redo_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Redo,
                        contentDescription = stringResource(R.string.cd_redo),
                        tint = if (uiState.canRedo && !isBusy) TextPrimary else TextMuted
                    )
                }
                IconButton(
                    onClick = onHint,
                    enabled = uiState.canSolveOrHint && !isBusy,
                    modifier = Modifier.testTag("hint_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Lightbulb,
                        contentDescription = stringResource(R.string.cd_hint),
                        tint = if (uiState.canSolveOrHint && !isBusy) AccentAmber else TextMuted
                    )
                }
                FilledTonalIconButton(
                    onClick = onTogglePad,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = if (uiState.isMovePadOpen) AccentCyan.copy(alpha = 0.24f) else Color.Transparent,
                        contentColor = if (uiState.isMovePadOpen) AccentCyan else TextSecondary
                    ),
                    modifier = Modifier.testTag("toggle_pad_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Gamepad,
                        contentDescription = stringResource(R.string.cd_toggle_pad)
                    )
                }
                IconButton(
                    onClick = onReset,
                    enabled = !isBusy && (uiState.phase != CubeGamePhase.SOLVED || uiState.moveCount > 0),
                    modifier = Modifier.testTag("reset_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = stringResource(R.string.cd_reset_confirm),
                        tint = if (!isBusy && (uiState.phase != CubeGamePhase.SOLVED || uiState.moveCount > 0)) TextPrimary else TextMuted
                    )
                }
            }
        }

        // Primary action row: Scramble + Auto-Solve / Stop
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onScramble,
                enabled = uiState.phase != CubeGamePhase.SCRAMBLING,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = AccentCyan,
                    contentColor = StudioBgBottom,
                    disabledContainerColor = AccentCyan.copy(alpha = 0.35f),
                    disabledContentColor = StudioBgBottom.copy(alpha = 0.7f)
                ),
                modifier = Modifier
                    .weight(1f)
                    .height(52.dp)
                    .testTag("scramble_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Shuffle,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.action_scramble),
                    style = MaterialTheme.typography.labelLarge
                )
            }

            val isSolving = uiState.phase == CubeGamePhase.SOLVING
            Surface(
                onClick = onToggleSolve,
                enabled = isSolving || (uiState.canSolveOrHint && uiState.phase != CubeGamePhase.SCRAMBLING),
                shape = RoundedCornerShape(16.dp),
                color = if (isSolving) Color(0xFF42283A) else StudioSurfaceElevated,
                border = BorderStroke(
                    width = 1.dp,
                    color = when {
                        isSolving -> Color(0xFFFF6E7A)
                        uiState.canSolveOrHint && uiState.phase != CubeGamePhase.SCRAMBLING -> Color(0xFFB388FF).copy(alpha = 0.7f)
                        else -> StudioOutline
                    }
                ),
                modifier = Modifier
                    .weight(0.85f)
                    .height(52.dp)
                    .testTag("auto_solve_button")
            ) {
                Row(
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = if (isSolving) Icons.Rounded.Stop else Icons.Rounded.AutoFixHigh,
                        contentDescription = null,
                        tint = when {
                            isSolving -> Color(0xFFFF6E7A)
                            uiState.canSolveOrHint && uiState.phase != CubeGamePhase.SCRAMBLING -> Color(0xFFD1B3FF)
                            else -> TextMuted
                        },
                        modifier = Modifier.size(19.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(if (isSolving) R.string.action_stop else R.string.action_solve),
                        style = MaterialTheme.typography.labelLarge,
                        color = when {
                            isSolving -> Color(0xFFFF8F99)
                            uiState.canSolveOrHint && uiState.phase != CubeGamePhase.SCRAMBLING -> TextPrimary
                            else -> TextMuted
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
