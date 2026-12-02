package com.nuvio.app.core.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.jetbrains.compose.resources.painterResource

/**
 * A left-edge, 10-foot-UI navigation rail for Android TV: each destination is a focusable
 * icon the D-pad moves between (Up/Down), replacing the touch-oriented floating pill bar
 * which has no good TV equivalent (it's meant to be dragged/tapped, and sits awkwardly at
 * the top of a TV screen). Mirrors the Hisense/webOS Moseyo TV app's rail: icon-only while
 * focus is elsewhere, and it grows to show text labels the moment focus lands anywhere
 * inside it, with a white pill behind whichever item is selected/focused.
 */
@Composable
internal fun TvSideNavigationRail(
    items: List<FloatingNavigationItem>,
    modifier: Modifier = Modifier,
) {
    val tokens = MaterialTheme.nuvio
    var focusedIndex by remember { mutableStateOf<Int?>(null) }
    val expanded = focusedIndex != null
    val railWidth by animateDpAsState(targetValue = if (expanded) 196.dp else 96.dp, label = "tvRailWidth")

    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(railWidth)
            .background(tokens.colors.background)
            .padding(vertical = 24.dp, horizontal = if (expanded) 16.dp else 0.dp),
        horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        items.forEachIndexed { index, item ->
            if (item.content != null) {
                item.content.invoke(item.onClick)
            } else {
                TvRailItem(
                    item = item,
                    expanded = expanded,
                    onFocusChanged = { focused ->
                        focusedIndex = when {
                            focused -> index
                            focusedIndex == index -> null
                            else -> focusedIndex
                        }
                    },
                )
            }
            if (index != items.lastIndex) {
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun TvRailItem(
    item: FloatingNavigationItem,
    expanded: Boolean,
    onFocusChanged: (Boolean) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()
    val highlighted = item.selected || isFocused
    // Matches the official app's own sidebar (SidebarNavigation.kt): a tinted background
    // highlight - never a solid white fill - plus a colored ring border only while the item
    // actually has focus, with text/icon staying light-colored rather than inverting to
    // black. That white-fill/black-text look belongs to the auth screen's pill buttons, not
    // this rail - no scale here either, same as theirs.
    val pillColor by animateColorAsState(
        targetValue = if (highlighted) tokens.colors.accent.copy(alpha = 0.18f) else Color.Transparent,
        label = "tvRailItemBackground",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isFocused) tokens.colors.accent else Color.Transparent,
        label = "tvRailItemBorder",
    )
    val contentColor = if (highlighted) tokens.colors.textPrimary else tokens.colors.textMuted

    Row(
        modifier = Modifier
            .let { if (expanded) it.wrapContentWidth() else it }
            .animateContentSize()
            .clip(RoundedCornerShape(28.dp))
            .background(pillColor)
            .border(1.5.dp, borderColor, RoundedCornerShape(28.dp))
            .onFocusChanged { onFocusChanged(it.isFocused) }
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = item.onClick,
            )
            .padding(horizontal = if (expanded) 16.dp else 15.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            item.icon != null -> Icon(
                imageVector = item.icon,
                contentDescription = if (expanded) null else item.label,
                tint = contentColor,
                modifier = Modifier.size(26.dp),
            )
            item.drawable != null -> Icon(
                painter = painterResource(item.drawable),
                contentDescription = if (expanded) null else item.label,
                tint = contentColor,
                modifier = Modifier.size(26.dp),
            )
        }
        if (expanded) {
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = item.label,
                style = MaterialTheme.typography.labelLarge,
                color = contentColor,
                textAlign = TextAlign.Start,
                maxLines = 1,
            )
        }
    }
}
