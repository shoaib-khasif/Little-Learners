package com.bsg.littlelearners.core.permissions

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat

enum class MicPermissionAction {
    /** Permission held – start recording now. */
    START,
    /** Never asked (or asked once and not permanently refused) – show the system dialog. */
    REQUEST,
    /** User refused once – explain why before asking again. */
    SHOW_RATIONALE,
    /** Permission refused – continue with tap answers; never nag. */
    USE_TAP,
}

/**
 * Pure decision logic for the microphone permission (unit tested). The permission is only ever
 * requested in response to the child tapping the microphone.
 */
object MicPermissionPolicy {
    fun onMicTapped(granted: Boolean, shouldShowRationale: Boolean): MicPermissionAction = when {
        granted -> MicPermissionAction.START
        shouldShowRationale -> MicPermissionAction.SHOW_RATIONALE
        else -> MicPermissionAction.REQUEST
    }

    fun onRequestResult(granted: Boolean): MicPermissionAction =
        if (granted) MicPermissionAction.START else MicPermissionAction.USE_TAP
}

class MicPermissionHandler internal constructor(
    private val onTap: () -> Unit,
    private val onRationaleAccepted: () -> Unit,
    private val onRationaleDeclined: () -> Unit,
    showRationaleState: () -> Boolean,
) {
    private val rationaleGetter = showRationaleState
    val showRationale: Boolean get() = rationaleGetter()

    /** Call when the microphone button is tapped. */
    fun requestMicrophone() = onTap()
    fun acceptRationale() = onRationaleAccepted()
    fun declineRationale() = onRationaleDeclined()
}

/**
 * Compose wrapper around [MicPermissionPolicy]. [onGranted] starts listening; [onDenied] switches
 * the current activity to tap answers.
 */
@Composable
fun rememberMicPermissionHandler(onGranted: () -> Unit, onDenied: () -> Unit): MicPermissionHandler {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val granted by rememberUpdatedState(onGranted)
    val denied by rememberUpdatedState(onDenied)
    var rationaleVisible by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
        when (MicPermissionPolicy.onRequestResult(isGranted)) {
            MicPermissionAction.START -> granted()
            else -> denied()
        }
    }

    return remember(launcher) {
        MicPermissionHandler(
            onTap = {
                val has = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                val rationale = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO) } ?: false
                when (MicPermissionPolicy.onMicTapped(has, rationale)) {
                    MicPermissionAction.START -> granted()
                    MicPermissionAction.SHOW_RATIONALE -> rationaleVisible = true
                    MicPermissionAction.REQUEST -> launcher.launch(Manifest.permission.RECORD_AUDIO)
                    MicPermissionAction.USE_TAP -> denied()
                }
            },
            onRationaleAccepted = {
                rationaleVisible = false
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onRationaleDeclined = {
                rationaleVisible = false
                denied()
            },
            showRationaleState = { rationaleVisible },
        )
    }
}
