package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.feature.common.lock.DeviceAuth
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.suspendCancellableCoroutine
import platform.LocalAuthentication.LABiometryTypeFaceID
import platform.LocalAuthentication.LABiometryTypeTouchID
import platform.LocalAuthentication.LAContext
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthentication
import platform.LocalAuthentication.LAPolicyDeviceOwnerAuthenticationWithBiometrics
import kotlin.coroutines.resume

/**
 * iPhone's [DeviceAuth]: Face ID or Touch ID, with the passcode to fall back on
 * (`LAPolicyDeviceOwnerAuthentication`). Info.plist's NSFaceIDUsageDescription says why.
 */
@OptIn(ExperimentalForeignApi::class)
class IosDeviceAuth : DeviceAuth {

    override fun isAvailable(): Boolean =
        LAContext().canEvaluatePolicy(LAPolicyDeviceOwnerAuthentication, error = null)

    override fun methodName(): String {
        val context = LAContext()
        // biometryType is only set once canEvaluatePolicy has been asked.
        context.canEvaluatePolicy(LAPolicyDeviceOwnerAuthenticationWithBiometrics, error = null)
        return when (context.biometryType) {
            LABiometryTypeFaceID -> "Face ID"
            LABiometryTypeTouchID -> "Touch ID"
            else -> "passcode"
        }
    }

    override suspend fun authenticate(reason: String): Boolean = suspendCancellableCoroutine { cont ->
        val context = LAContext()
        context.evaluatePolicy(LAPolicyDeviceOwnerAuthentication, localizedReason = reason) { success, _ ->
            if (cont.isActive) cont.resume(success)
        }
        cont.invokeOnCancellation { context.invalidate() }
    }
}
