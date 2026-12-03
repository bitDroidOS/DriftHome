package org.driftvane.launcher.ui

import android.content.Context
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal

/*
 * bitDroid: a fingerprint / face / PIN gate, using the framework BiometricPrompt (no extra
 * library). Falls straight through to [onOk] on a device with no lock set, so it never traps you.
 */
object Biometric {
    fun available(ctx: Context): Boolean = runCatching {
        val km = ctx.getSystemService(android.app.KeyguardManager::class.java)
        km != null && km.isDeviceSecure
    }.getOrDefault(false)

    fun prompt(ctx: Context, title: String, subtitle: String, onOk: () -> Unit, onFail: () -> Unit = {}) {
        if (!available(ctx)) { onOk(); return }
        runCatching {
            val prompt = BiometricPrompt.Builder(ctx)
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(
                    android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(CancellationSignal(), ctx.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) { onOk() }
                    override fun onAuthenticationError(code: Int, msg: CharSequence?) { onFail() }
                })
        }.onFailure { onOk() }
    }
}
