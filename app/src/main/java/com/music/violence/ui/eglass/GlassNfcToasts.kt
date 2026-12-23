/*
 * Enhanced Liquid Glass: what a tap between phones is doing, said by one toast that changes as it
 * goes (the kit's Toast: loading, then what became of it).
 */
package com.music.violence.ui.eglass

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.music.violence.R
import com.music.violence.nfc.NfcReceiveState
import com.music.violence.nfc.NfcSendState
import com.music.violence.nfc.NfcShareSession
import kotlinx.coroutines.delay

private const val SEND = "nfc-send"

/** One key for everything receiving: a failed try is replaced by the one that works. */
const val NFC_RECEIVE_TOAST = "nfc-receive"

/** Resuming comes a moment after the screen is first composed: not a failure yet. */
private const val SETTLE_MS = 600L

private fun openNfcSettings(context: Context) {
    runCatching { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** The sending side: waiting for the other phone, sent, or why nothing can be. */
@Composable
fun TapToShareToasts(active: Boolean, sent: Boolean, fits: Boolean) {
    if (!enhancedGlass()) return
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val title = stringResource(R.string.tap_to_share_title)
    val waiting = stringResource(R.string.eg_nfc_waiting)
    val sentTitle = stringResource(R.string.tap_to_share_sent)
    val sentBody = stringResource(R.string.tap_to_share_sent_body)
    val tooLong = stringResource(R.string.share_nfc_too_long)
    val off = stringResource(R.string.share_nfc_off_subtitle)
    val unavailable = stringResource(R.string.tap_to_share_failed)
    val open = stringResource(R.string.share_open_nfc_settings)
    LaunchedEffect(active, sent, fits) {
        when {
            sent -> GlassToaster.show(sentTitle, sentBody, GlassToastType.Success, key = SEND)
            active -> GlassToaster.show(title, waiting, GlassToastType.Loading, key = SEND)
            else -> {
                delay(SETTLE_MS)
                if (!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) return@LaunchedEffect
                val isOff = NfcShareSession.sendState(context) == NfcSendState.NFC_OFF
                GlassToaster.show(
                    title = title,
                    message = when {
                        !fits -> tooLong
                        isOff -> off
                        else -> unavailable
                    },
                    type = GlassToastType.Error,
                    action = if (isOff) GlassToastAction(open) { openNfcSettings(context) } else null,
                    key = SEND,
                )
            }
        }
    }
    val delivered by rememberUpdatedState(sent)
    // A "Sent" still up when the screen closes is left to be read; anything else goes with it.
    DisposableEffect(Unit) { onDispose { if (!delivered) GlassToaster.dismiss(SEND) } }
}

/** The receiving side: a tap that landed, or NFC being switched off. */
@Composable
fun TapToReceiveToasts(state: NfcReceiveState, received: Boolean) {
    if (!enhancedGlass()) return
    val context = LocalContext.current
    val header = stringResource(R.string.receive_nfc_header)
    val done = stringResource(R.string.receive_received)
    val off = stringResource(R.string.receive_nfc_off)
    val open = stringResource(R.string.share_open_nfc_settings)
    LaunchedEffect(received) {
        if (received) GlassToaster.show(done, header, GlassToastType.Success, key = NFC_RECEIVE_TOAST)
    }
    LaunchedEffect(state) {
        if (state == NfcReceiveState.NFC_OFF) {
            GlassToaster.show(
                title = header,
                message = off,
                type = GlassToastType.Warning,
                action = GlassToastAction(open) { openNfcSettings(context) },
                duration = 0L,
                key = NFC_RECEIVE_TOAST,
            )
        } else {
            // The warning is out of date the moment NFC is back on.
            GlassToaster.dismissWarning(NFC_RECEIVE_TOAST)
        }
    }
    DisposableEffect(Unit) { onDispose { GlassToaster.dismissWarning(NFC_RECEIVE_TOAST) } }
}
