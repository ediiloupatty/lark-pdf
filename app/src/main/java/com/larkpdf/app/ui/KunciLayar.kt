package com.larkpdf.app.ui

import android.app.Activity
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import androidx.annotation.RequiresApi
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * Sidik jari/wajah, atau PIN/pola/sandi kunci layar, lewat BiometricPrompt sistem (Android 10+).
 * True = berhasil; dibatalkan atau ditolak = false.
 */
suspend fun mintaKunciLayar(activity: Activity, judul: String): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tanya(activity, judul) else false

@RequiresApi(Build.VERSION_CODES.Q)
private suspend fun tanya(activity: Activity, judul: String): Boolean = suspendCancellableCoroutine { lanjut ->
    val pembangun = BiometricPrompt.Builder(activity)
        .setTitle(judul)
        .setConfirmationRequired(false)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        pembangun.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
    } else {
        @Suppress("DEPRECATION")
        pembangun.setDeviceCredentialAllowed(true)
    }
    val batal = CancellationSignal()
    lanjut.invokeOnCancellation { batal.cancel() }
    pembangun.build().authenticate(
        batal,
        activity.mainExecutor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                if (lanjut.isActive) lanjut.resume(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (lanjut.isActive) lanjut.resume(false)
            }
        },
    )
}
