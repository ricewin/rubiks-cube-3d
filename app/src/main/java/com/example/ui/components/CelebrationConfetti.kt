package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.StickerBlue
import com.example.ui.theme.StickerGreen
import com.example.ui.theme.StickerOrange
import com.example.ui.theme.StickerRed
import com.example.ui.theme.StickerWhite
import com.example.ui.theme.StickerYellow
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class ConfettiPiece(
    val angle: Float,
    val speed: Float,
    val spinSpeed: Float,
    val sizeW: Float,
    val sizeH: Float,
    val color: Color,
    val gravity: Float,
    val initialRot: Float
)

/** Vibrant celebratory confetti burst drawn around the cube on puzzle completion. */
@Composable
fun CelebrationConfetti(
    burstKey: Int,
    modifier: Modifier = Modifier
) {
    val palette = remember {
        listOf(StickerRed, StickerOrange, StickerYellow, StickerGreen, StickerBlue, StickerWhite, AccentCyan)
    }
    val pieces = remember(burstKey) {
        val rng = Random(burstKey * 1337 + 42)
        List(72) {
            ConfettiPiece(
                angle = rng.nextFloat() * Math.PI.toFloat() * 2f,
                speed = 260f + rng.nextFloat() * 580f,
                spinSpeed = (rng.nextFloat() - 0.5f) * 720f,
                sizeW = 10f + rng.nextFloat() * 14f,
                sizeH = 6f + rng.nextFloat() * 8f,
                color = palette[rng.nextInt(palette.size)],
                gravity = 380f + rng.nextFloat() * 220f,
                initialRot = rng.nextFloat() * 360f
            )
        }
    }

    var startNanos by remember(burstKey) { mutableLongStateOf(0L) }
    var progress by remember(burstKey) { androidx.compose.runtime.mutableFloatStateOf(0f) }

    LaunchedEffect(burstKey) {
        startNanos = 0L
        while (progress < 1f) {
            withFrameNanos { now ->
                if (startNanos == 0L) startNanos = now
                val dt = (now - startNanos) / 1_000_000_000f
                progress = (dt / 2.4f).coerceIn(0f, 1f)
            }
        }
    }

    if (progress >= 1f) return

    Canvas(modifier = modifier.fillMaxSize()) {
        val t = progress * 2.4f
        val originX = size.width * 0.5f
        val originY = size.height * 0.44f
        val fade = (1f - ((progress - 0.55f) / 0.45f).coerceIn(0f, 1f))

        for (p in pieces) {
            val drag = 1f - 0.18f * t
            val x = originX + cos(p.angle) * p.speed * t * drag
            val y = originY + sin(p.angle) * p.speed * t * drag + 0.5f * p.gravity * t * t
            val rot = p.initialRot + p.spinSpeed * t
            rotate(degrees = rot, pivot = Offset(x, y)) {
                drawRoundRect(
                    color = p.color.copy(alpha = fade),
                    topLeft = Offset(x - p.sizeW * 0.5f, y - p.sizeH * 0.5f),
                    size = Size(p.sizeW, p.sizeH),
                    cornerRadius = CornerRadius(2f, 2f)
                )
            }
        }
    }
}
