package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.nuvio.app.tv.TvNativeSideRail

// Real implementation lives in the dedicated com.nuvio.app.tv package (built on genuine
// androidx.tv.material3, not shared commonMain code) - this is just the expect/actual bridge.
@Composable
internal actual fun TvSideNavigationRail(
    items: List<FloatingNavigationItem>,
    modifier: Modifier,
) {
    TvNativeSideRail(items = items, modifier = modifier)
}
