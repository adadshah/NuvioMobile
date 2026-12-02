package com.nuvio.app.core.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// Never invoked: rememberIsAndroidTv() is always false on iOS, and every call site gates
// this behind that check. Exists only so the expect/actual pair compiles for this target.
@Composable
internal actual fun TvSideNavigationRail(
    items: List<FloatingNavigationItem>,
    modifier: Modifier,
) {
}
