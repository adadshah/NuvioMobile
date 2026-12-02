package com.nuvio.app.features.auth

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nuvio.app.core.auth.DeviceLinkAuthFailure
import com.nuvio.app.core.auth.DeviceLinkAuthState
import com.nuvio.app.core.ui.rememberIsAndroidTv
import io.github.goquati.qr.QrCode
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.compose_auth_link_cancel
import nuvio.composeapp.generated.resources.compose_auth_link_code_expired
import nuvio.composeapp.generated.resources.compose_auth_link_creating_code
import nuvio.composeapp.generated.resources.compose_auth_link_failed
import nuvio.composeapp.generated.resources.compose_auth_link_open
import nuvio.composeapp.generated.resources.compose_auth_link_open_failed
import nuvio.composeapp.generated.resources.compose_auth_link_sign_in
import nuvio.composeapp.generated.resources.compose_auth_link_signing_in
import nuvio.composeapp.generated.resources.compose_auth_link_try_again
import nuvio.composeapp.generated.resources.compose_auth_link_waiting
import nuvio.composeapp.generated.resources.compose_auth_tv_expires
import org.jetbrains.compose.resources.stringResource

/**
 * Renders [content] (the device-link verification URL) as a scannable QR code.
 * Nothing on TV can tell someone where a link "really" leads except seeing a code they can
 * scan with a phone they already trust - the plain code/URL text isn't enough on its own,
 * which is why the TV-side layout below shows this alongside the manual fallback text.
 */
@Composable
internal fun DeviceLinkQrImage(content: String, modifier: Modifier = Modifier, qrSize: Dp = 176.dp) {
    val qrCode = remember(content) {
        runCatching { QrCode.encodeText(content, QrCode.Ecc.MEDIUM) }.getOrNull()
    }
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(12.dp))
            .padding(12.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (qrCode != null) {
            Canvas(modifier = Modifier.size(qrSize)) {
                val moduleCount = qrCode.size
                if (moduleCount > 0) {
                    val moduleSize = this.size.minDimension / moduleCount
                    for (y in 0 until moduleCount) {
                        for (x in 0 until moduleCount) {
                            if (qrCode[x, y]) {
                                drawRect(
                                    color = Color.Black,
                                    topLeft = androidx.compose.ui.geometry.Offset(
                                        x * moduleSize,
                                        y * moduleSize,
                                    ),
                                    size = Size(moduleSize, moduleSize),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * "Expires in MM:SS", ticking once a second. Only this small piece of text recomposes while it
 * counts down - everything else around it (the QR image, the code) stays still.
 */
@Composable
internal fun DeviceLinkExpiresText(expiresAtMillis: Long, scale: Float) {
    val nowMillis by produceState(initialValue = kotlin.time.Clock.System.now().toEpochMilliseconds(), key1 = expiresAtMillis) {
        while (true) {
            value = kotlin.time.Clock.System.now().toEpochMilliseconds()
            kotlinx.coroutines.delay(1_000)
        }
    }
    val remainingMillis = (expiresAtMillis - nowMillis).coerceAtLeast(0L)
    Text(
        text = stringResource(Res.string.compose_auth_tv_expires, formatDeviceLinkDuration(remainingMillis)),
        style = MaterialTheme.typography.bodyMedium.copy(
            color = AuthTextSecondary,
            fontSize = (13f * scale).sp,
            lineHeight = (18f * scale).sp,
        ),
    )
}

private fun formatDeviceLinkDuration(millis: Long): String {
    val totalSeconds = (millis / 1000).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val minutesText = if (minutes < 10) "0$minutes" else minutes.toString()
    val secondsText = if (seconds < 10) "0$seconds" else seconds.toString()
    return "$minutesText:$secondsText"
}

@Composable
internal fun DeviceLinkAuthSection(
    state: DeviceLinkAuthState,
    enabled: Boolean,
    height: Dp,
    scale: Float,
    onStart: () -> Unit,
    onCancel: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val isTv = rememberIsAndroidTv()
    var openFailed by remember(state) { mutableStateOf(false) }

    when (state) {
        DeviceLinkAuthState.Idle -> {
            AuthSecondaryButton(
                text = stringResource(Res.string.compose_auth_link_sign_in),
                enabled = enabled,
                height = height,
                scale = scale,
                onClick = onStart,
            )
        }
        DeviceLinkAuthState.Starting -> {
            AuthSecondaryButton(
                text = stringResource(Res.string.compose_auth_link_creating_code),
                enabled = false,
                height = height,
                scale = scale,
                onClick = {},
            )
        }
        is DeviceLinkAuthState.Waiting -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isTv) {
                    // On a TV there is no point opening a browser on the TV itself - the whole
                    // flow is "scan this with the phone you're already signed in on". Show a
                    // real scannable QR plus the manual host/code as a readable fallback, and
                    // skip the phone-only "Open" button entirely.
                    DeviceLinkQrImage(content = state.verificationUrl)

                    Spacer(modifier = Modifier.height(14.dp * scale))

                    val manualHost = remember(state.verificationUrl) {
                        state.verificationUrl
                            .substringAfter("://")
                            .trimEnd('/')
                    }
                    if (manualHost.isNotBlank()) {
                        Text(
                            text = manualHost,
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = AuthTextSecondary,
                                fontSize = (13f * scale).sp,
                                lineHeight = (18f * scale).sp,
                            ),
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(6.dp * scale))
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(AuthFieldBackground)
                            .border(1.dp, AuthFieldBorder, RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.code,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                color = AuthTextPrimary,
                                fontSize = (22f * scale).sp,
                                lineHeight = (26f * scale).sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (2.5f * scale).sp,
                            ),
                        )
                    }

                    if (state.expiresAtMillis != null && !state.isCompleting) {
                        Spacer(modifier = Modifier.height(8.dp * scale))
                        DeviceLinkExpiresText(expiresAtMillis = state.expiresAtMillis, scale = scale)
                    }

                    Spacer(modifier = Modifier.height(12.dp * scale))

                    Text(
                        text = if (state.isCompleting) {
                            stringResource(Res.string.compose_auth_link_signing_in)
                        } else {
                            stringResource(Res.string.compose_auth_link_waiting)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = AuthTextSecondary,
                            fontSize = (13f * scale).sp,
                            lineHeight = (18f * scale).sp,
                        ),
                        textAlign = TextAlign.Center,
                    )

                    if (!state.isCompleting) {
                        Spacer(modifier = Modifier.height(10.dp * scale))
                        Text(
                            text = stringResource(Res.string.compose_auth_link_cancel),
                            modifier = Modifier.clickable(onClick = onCancel),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = AuthTextPrimary,
                                fontSize = (13f * scale).sp,
                                lineHeight = (18f * scale).sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(AuthFieldBackground)
                            .border(1.dp, AuthFieldBorder, RoundedCornerShape(16.dp))
                            .padding(horizontal = 18.dp, vertical = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = state.code,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                color = AuthTextPrimary,
                                fontSize = (26f * scale).sp,
                                lineHeight = (30f * scale).sp,
                                fontWeight = FontWeight.SemiBold,
                                letterSpacing = (2.5f * scale).sp,
                            ),
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp * scale))

                    AuthPrimaryButton(
                        text = stringResource(Res.string.compose_auth_link_open),
                        isLoading = state.isCompleting,
                        enabled = enabled && !state.isCompleting,
                        height = height,
                        scale = scale,
                        onClick = {
                            openFailed = runCatching {
                                uriHandler.openUri(state.verificationUrl)
                            }.isFailure
                        },
                    )

                    Spacer(modifier = Modifier.height(10.dp * scale))

                    Text(
                        text = if (state.isCompleting) {
                            stringResource(Res.string.compose_auth_link_signing_in)
                        } else {
                            stringResource(Res.string.compose_auth_link_waiting)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            color = AuthTextSecondary,
                            fontSize = (13f * scale).sp,
                            lineHeight = (18f * scale).sp,
                        ),
                        textAlign = TextAlign.Center,
                    )

                    if (openFailed) {
                        Spacer(modifier = Modifier.height(8.dp * scale))
                        Text(
                            text = stringResource(Res.string.compose_auth_link_open_failed),
                            modifier = Modifier.fillMaxWidth(),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = MaterialTheme.colorScheme.error,
                                fontSize = (13f * scale).sp,
                                lineHeight = (18f * scale).sp,
                            ),
                            textAlign = TextAlign.Center,
                        )
                    }

                    if (!state.isCompleting) {
                        Spacer(modifier = Modifier.height(10.dp * scale))
                        Text(
                            text = stringResource(Res.string.compose_auth_link_cancel),
                            modifier = Modifier.clickable(onClick = onCancel),
                            style = MaterialTheme.typography.bodyMedium.copy(
                                color = AuthTextPrimary,
                                fontSize = (13f * scale).sp,
                                lineHeight = (18f * scale).sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }
        is DeviceLinkAuthState.Failed -> {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = when (state.reason) {
                        DeviceLinkAuthFailure.Expired -> {
                            stringResource(Res.string.compose_auth_link_code_expired)
                        }
                        DeviceLinkAuthFailure.Start,
                        DeviceLinkAuthFailure.Complete,
                        -> stringResource(Res.string.compose_auth_link_failed)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.error,
                        fontSize = (13f * scale).sp,
                        lineHeight = (18f * scale).sp,
                    ),
                    textAlign = TextAlign.Center,
                )

                Spacer(modifier = Modifier.height(12.dp * scale))

                AuthSecondaryButton(
                    text = stringResource(Res.string.compose_auth_link_try_again),
                    enabled = enabled,
                    height = height,
                    scale = scale,
                    onClick = onStart,
                )
            }
        }
    }
}
