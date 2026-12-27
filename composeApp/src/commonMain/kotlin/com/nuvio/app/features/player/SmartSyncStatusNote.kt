package com.nuvio.app.features.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.features.autosync.SmartSyncStage
import com.nuvio.app.features.autosync.SmartSyncStatus
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.smart_sync_note_loading
import nuvio.composeapp.generated.resources.smart_sync_note_matching
import org.jetbrains.compose.resources.stringResource

/**
 * Smart subtitles' quiet note where the subtitles sit, at subtitle size and not bold, like Hisense:
 * "Subtitles are getting ready" while the subtitle loads, then "Matching…" while it is synced.
 */
@Composable
internal fun SmartSyncStatusNote(
    subtitleStyle: SubtitleStyleState,
    modifier: Modifier = Modifier,
) {
    val stage by remember { SmartSyncStatus.stage }.collectAsState()
    Box(modifier = modifier, contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(visible = stage != null, enter = fadeIn(), exit = fadeOut()) {
            val text = when (stage) {
                SmartSyncStage.MATCHING -> stringResource(Res.string.smart_sync_note_matching)
                else -> stringResource(Res.string.smart_sync_note_loading)
            }
            Text(
                text = text,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp)
                    .padding(bottom = (subtitleStyle.bottomOffset + 24).dp),
                textAlign = TextAlign.Center,
                style = TextStyle(
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = subtitleStyle.fontSizeSp.sp,
                    fontWeight = FontWeight.Normal,
                    shadow = Shadow(Color.Black, Offset(0f, 2f), 6f),
                ),
            )
        }
    }
}
