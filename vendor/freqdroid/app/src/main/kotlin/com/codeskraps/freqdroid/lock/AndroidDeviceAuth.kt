package com.codeskraps.freqdroid.lock

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.codeskraps.freqdroid.feature.common.lock.DeviceAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.lang.ref.WeakReference
import kotlin.coroutines.resume

/**
 * Android's [DeviceAuth]: `BiometricPrompt` with the fingerprint or face, falling back to the
 * screen lock's PIN, pattern or password. It shows over [MainActivity][com.codeskraps.freqdroid.MainActivity],
 * which [attach]es itself while it lives.
 */
class AndroidDeviceAuth(private val context: Context) : DeviceAuth {

    private var activity: WeakReference<FragmentActivity>? = null

    fun attach(activity: FragmentActivity) {
        this.activity = WeakReference(activity)
    }

    fun detach(activity: FragmentActivity) {
        if (this.activity?.get() === activity) this.activity = null
    }

    // A strong biometric or the screen lock; before Android 11 that pair isn't allowed, so any biometric.
    private val authenticators: Int
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        else BIOMETRIC_WEAK or DEVICE_CREDENTIAL

    override fun isAvailable(): Boolean =
        BiometricManager.from(context).canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS

    // A fingerprint or face enrolled, or only the screen lock's PIN, pattern or password.
    override fun methodName(): String =
        if (BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS) "fingerprint or face"
        else "screen lock"

    override suspend fun authenticate(reason: String): Boolean = withContext(Dispatchers.Main) {
        val host = activity?.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@withContext false
        suspendCancellableCoroutine { cont ->
            val prompt = BiometricPrompt(
                host,
                ContextCompat.getMainExecutor(host),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        if (cont.isActive) cont.resume(true)
                    }

                    // Cancelled, too many tries, or no lock any more. A finger it didn't know
                    // (onAuthenticationFailed) leaves the prompt up for another try.
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (cont.isActive) cont.resume(false)
                    }
                }
            )
            prompt.authenticate(
                BiometricPrompt.PromptInfo.Builder()
                    .setTitle(reason)
                    .setAllowedAuthenticators(authenticators)
                    .build()
            )
            cont.invokeOnCancellation { prompt.cancelAuthentication() }
        }
    }
}
