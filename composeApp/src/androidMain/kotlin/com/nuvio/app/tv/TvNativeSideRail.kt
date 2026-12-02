package com.nuvio.app.tv

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border as TvBorder
import androidx.tv.material3.Card as TvCard
import androidx.tv.material3.CardDefaults as TvCardDefaults
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.app.core.ui.FloatingNavigationItem
import com.nuvio.app.core.ui.nuvio
import org.jetbrains.compose.resources.painterResource

/**
 * The real Android-TV sidebar. Same visual language the hand-rolled commonMain
 * TvSideNavigationRail used (a tinted background highlight + colored ring on focus, matching
 * the official app's own SidebarNavigation.kt) but now backed by genuine
 * androidx.tv.material3 Card focus handling (CardDefaults.colors/border react to real focus
 * state internally) instead of a manually tracked MutableInteractionSource +
 * animateColorAsState pair per item. Text/Icon stay on regular Compose Material3 (explicit
 * colors, as before) rather than androidx.tv.material3's own Text/Icon, since those expect a
 * tv.material3 MaterialTheme wrapper this app doesn't set up - no need to take that on just
 * for this rail.
 */
@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
internal fun TvNativeSideRail(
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
                TvNativeRailItem(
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

@OptIn(ExperimentalTvMaterial3Api::class)
@Composable
private fun TvNativeRailItem(
    item: FloatingNavigationItem,
    expanded: Boolean,
    onFocusChanged: (Boolean) -> Unit,
) {
    val tokens = MaterialTheme.nuvio
    val shape = RoundedCornerShape(28.dp)
    val accentTint = tokens.colors.accent.copy(alpha = 0.18f)
    val selectedColor = if (item.selected) tokens.colors.textPrimary else tokens.colors.textMuted

    TvCard(
        onClick = item.onClick,
        modifier = Modifier
            .let { if (expanded) it.wrapContentWidth() else it }
            .animateContentSize()
            .onFocusChanged { onFocusChanged(it.isFocused || it.hasFocus) },
        shape = TvCardDefaults.shape(shape = shape),
        colors = TvCardDefaults.colors(
            containerColor = if (item.selected) accentTint else Color.Transparent,
            focusedContainerColor = accentTint,
            contentColor = selectedColor,
            focusedContentColor = tokens.colors.textPrimary,
        ),
        border = TvCardDefaults.border(
            border = TvBorder.None,
            focusedBorder = TvBorder(
                border = BorderStroke(1.5.dp, tokens.colors.accent),
                shape = shape,
            ),
        ),
        // No scale - matches the official sidebar exactly: a tinted fill + ring on focus,
        // nothing moves.
        scale = TvCardDefaults.scale(scale = 1f, focusedScale = 1f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (expanded) 16.dp else 15.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                item.icon != null -> Icon(
                    imageVector = item.icon,
                    contentDescription = if (expanded) null else item.label,
                    tint = selectedColor,
                    modifier = Modifier.size(26.dp),
                )
                item.drawable != null -> Icon(
                    painter = painterResource(item.drawable),
                    contentDescription = if (expanded) null else item.label,
                    tint = selectedColor,
                    modifier = Modifier.size(26.dp),
                )
            }
            if (expanded) {
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = item.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = selectedColor,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                )
            }
        }
    }
}
