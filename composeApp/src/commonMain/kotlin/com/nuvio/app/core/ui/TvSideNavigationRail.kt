package com.nuvio.app.core.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource

/**
 * A left-edge, 10-foot-UI navigation rail for Android TV: each destination is a focusable
 * icon the D-pad moves between (Up/Down), replacing the touch-oriented floating pill bar
 * which has no good TV equivalent (it's meant to be dragged/tapped, and sits awkwardly at
 * the top of a TV screen). Mirrors the simple icon-rail pattern most TV apps use (including
 * the Hisense/webOS Moseyo TV app), rather than trying to adapt the phone's nav bar.
 */
@Composable
internal fun TvSideNavigationRail(
    items: List<FloatingNavigationItem>,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(96.dp)
            .background(tokens.colors.background.copy(alpha = 0.92f))
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        items.forEachIndexed { index, item ->
            if (item.content != null) {
                item.content.invoke(item.onClick)
            } else {
                TvRailItem(item = item)
            }
            if (index != items.lastIndex) {
                Spacer(modifier = Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun TvRailItem(item: FloatingNavigationItem) {
    val tokens = MaterialTheme.nuvio
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val highlighted = item.selected || isFocused

    Column(
        modifier = Modifier.widthIn(max = 88.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(if (highlighted) tokens.colors.accent.copy(alpha = 0.22f) else Color.Transparent)
                .tvFocusHighlight(isFocused, cornerRadius = 16.dp)
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = item.onClick,
                ),
            contentAlignment = Alignment.Center,
        ) {
            val tint = if (highlighted) tokens.colors.accent else tokens.colors.textMuted
            when {
                item.icon != null -> Icon(
                    imageVector = item.icon,
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(26.dp),
                )
                item.drawable != null -> Icon(
                    painter = painterResource(item.drawable),
                    contentDescription = item.label,
                    tint = tint,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = item.label,
            style = MaterialTheme.typography.labelSmall,
            color = if (highlighted) tokens.colors.textPrimary else tokens.colors.textMuted,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}
