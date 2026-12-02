package com.nuvio.app.core.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import kotlinx.coroutines.launch

/**
 * Makes a scrollable [LazyListState]-backed row/column (LazyRow, LazyColumn, or a
 * NuvioScreen/NuvioShelfSection built on one) respond to D-pad/arrow-key navigation.
 *
 * Compose's default focus search only finds *already-composed* focusable descendants —
 * on a virtualized Lazy list, the next row/card is often not composed yet because it's
 * just outside the viewport, so pressing the arrow key does nothing even though there
 * is more content. This modifier intercepts the relevant arrow key first: it tries the
 * normal focus move, and if that finds no target, it scrolls the list by one step and
 * lets the (now-composed) new content catch the next key press.
 *
 * Apply to the LazyRow/LazyColumn itself (the scroll container), not to individual items.
 */
@Composable
fun Modifier.tvDpadScrollAssist(
    listState: LazyListState,
    forwardKey: Key,
    backwardKey: Key,
    forwardDirection: FocusDirection,
    backwardDirection: FocusDirection,
    scrollStepPx: Float = 520f,
): Modifier {
    val focusManager = LocalFocusManager.current
    val coroutineScope = rememberCoroutineScope()
    return this
        .focusGroup()
        .onPreviewKeyEvent { event ->
            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            val isForward = event.key == forwardKey
            val isBackward = event.key == backwardKey
            if (!isForward && !isBackward) return@onPreviewKeyEvent false

            val moved = focusManager.moveFocus(if (isForward) forwardDirection else backwardDirection)
            if (moved) return@onPreviewKeyEvent true

            val canScrollMore = if (isForward) listState.canScrollForward else listState.canScrollBackward
            if (!canScrollMore) {
                // Nothing left to focus or scroll in this direction (e.g. already at the
                // first/last item) — let the key event bubble up so an ancestor (such as a
                // side navigation rail) gets a chance to handle it instead of swallowing it.
                return@onPreviewKeyEvent false
            }
            coroutineScope.launch {
                listState.animateScrollBy(if (isForward) scrollStepPx else -scrollStepPx)
            }
            true
        }
}

/** [tvDpadScrollAssist] preconfigured for a vertical list (Up/Down arrows). */
@Composable
fun Modifier.tvDpadVerticalScrollAssist(listState: LazyListState): Modifier = tvDpadScrollAssist(
    listState = listState,
    forwardKey = Key.DirectionDown,
    backwardKey = Key.DirectionUp,
    forwardDirection = FocusDirection.Down,
    backwardDirection = FocusDirection.Up,
)

/** [tvDpadScrollAssist] preconfigured for a horizontal row (Left/Right arrows). */
@Composable
fun Modifier.tvDpadHorizontalScrollAssist(listState: LazyListState): Modifier = tvDpadScrollAssist(
    listState = listState,
    forwardKey = Key.DirectionRight,
    backwardKey = Key.DirectionLeft,
    forwardDirection = FocusDirection.Right,
    backwardDirection = FocusDirection.Left,
)
