package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * A left-edge, 10-foot-UI navigation rail for Android TV: each destination is a focusable
 * icon the D-pad moves between (Up/Down), replacing the touch-oriented floating pill bar
 * which has no good TV equivalent.
 *
 * Only ever rendered when [rememberIsAndroidTv] is true, which on this codebase's targets
 * only ever happens on Android - so the real implementation lives in androidMain, built on
 * the genuine androidx.tv.material3 framework (native D-pad focus, focusedContainerColor/
 * focusedBorder, scroll-into-view-on-focus) instead of hand-matching that behavior in shared
 * code. The iOS actual is a never-invoked stub kept only so the expect/actual pair compiles.
 */
@Composable
internal expect fun TvSideNavigationRail(
    items: List<FloatingNavigationItem>,
    modifier: Modifier = Modifier,
)
