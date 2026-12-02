package com.nuvio.app.core.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * True when running on an Android TV / Google TV device (leanback launcher).
 * Always false on iOS and other non-Android targets. Used to switch between the
 * touch-oriented phone shell (floating pill nav bar, drag-to-scroll rows) and a
 * TV-appropriate layout (side navigation rail, D-pad focus navigation).
 */
@Composable
expect fun rememberIsAndroidTv(): Boolean

/**
 * Visible focus indicator for D-pad/keyboard navigation: a slight scale-up plus an
 * accent-colored ring while [focused]. Safe to apply everywhere (not just TV) since it
 * only reacts to real focus state, not touch taps.
 */
@Composable
fun Modifier.tvFocusHighlight(
    focused: Boolean,
    color: Color = MaterialTheme.nuvio.colors.accent,
    cornerRadius: Dp = 10.dp,
): Modifier {
    val scale by animateFloatAsState(
        targetValue = if (focused) 1.06f else 1f,
        animationSpec = spring(),
        label = "tvFocusScale",
    )
    return this
        .scale(scale)
        .then(
            if (focused) {
                Modifier
                    .clip(RoundedCornerShape(cornerRadius))
                    .border(2.5.dp, color, RoundedCornerShape(cornerRadius))
            } else {
                Modifier
            }
        )
}
