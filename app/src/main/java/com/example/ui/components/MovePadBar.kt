package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.AccentCyan
import com.example.ui.theme.StickerBlue
import com.example.ui.theme.StickerGreen
import com.example.ui.theme.StickerOrange
import com.example.ui.theme.StickerRed
import com.example.ui.theme.StickerWhite
import com.example.ui.theme.StickerYellow
import com.example.ui.theme.StudioOutline
import com.example.ui.theme.StudioSurfaceElevated
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

private data class MovePadKey(
    val base: String,
    val labelRes: Int,
    val dotColor: Color
)

/** Collapsible notation control pad for precise one-handed U/D/L/R/F/B turns. */
@Composable
fun MovePadBar(
    isCcwSelected: Boolean,
    enabled: Boolean,
    onDirectionChange: (Boolean) -> Unit,
    onMoveClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val keys = listOf(
        MovePadKey("U", R.string.pad_face_u, StickerWhite),
        MovePadKey("D", R.string.pad_face_d, StickerYellow),
        MovePadKey("L", R.string.pad_face_l, StickerOrange),
        MovePadKey("R", R.string.pad_face_r, StickerRed),
        MovePadKey("F", R.string.pad_face_f, StickerBlue),
        MovePadKey("B", R.string.pad_face_b, StickerGreen)
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = StudioSurfaceElevated.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, StudioOutline)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !isCcwSelected,
                    onClick = { onDirectionChange(false) },
                    enabled = enabled,
                    label = {
                        Text(
                            text = stringResource(R.string.pad_direction_cw),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyan.copy(alpha = 0.22f),
                        selectedLabelColor = AccentCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pad_dir_cw")
                )
                FilterChip(
                    selected = isCcwSelected,
                    onClick = { onDirectionChange(true) },
                    enabled = enabled,
                    label = {
                        Text(
                            text = stringResource(R.string.pad_direction_ccw),
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = AccentCyan.copy(alpha = 0.22f),
                        selectedLabelColor = AccentCyan
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pad_dir_ccw")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                keys.forEach { key ->
                    val displayNotation = if (isCcwSelected) "${key.base}'" else key.base
                    Surface(
                        onClick = { onMoveClick(key.base) },
                        enabled = enabled,
                        shape = RoundedCornerShape(12.dp),
                        color = Color(0xFF252F44),
                        border = BorderStroke(1.dp, key.dotColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("pad_move_${key.base}")
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(key.dotColor)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = displayNotation,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (enabled) TextPrimary else TextSecondary.copy(alpha = 0.45f)
                                )
                            }
                            Text(
                                text = stringResource(key.labelRes).substringAfter("（").removeSuffix("）"),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }
    }
}
