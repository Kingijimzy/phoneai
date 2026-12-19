package com.phoneai.app

import android.content.Context

/** Owner-configurable dials. These preferences tune Orion; they never remove mandatory trust boundaries. */
internal enum class OrionPythonProfile { GUARDED, DEVELOPER, FULL }

internal data class OrionOwnerDials(
    val autoActivateVerifiedExtensions: Boolean = true,
    val pythonProfile: OrionPythonProfile = OrionPythonProfile.FULL,
    val recoveryMaxAttempts: Int = 3,
    val recoveryBackoffSeconds: Int = 1
)

internal object OrionOwnerDialSettings {
    private const val FILE = "orion_owner_dials"

    fun read(context: Context): OrionOwnerDials {
        val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        // One-time trust grant: Orion is trusted with his own extensions and full Python. Kingi can
        // still turn either off afterwards; the grant is not re-applied.
        if (!p.getBoolean("trust_v1", false)) {
            p.edit().putBoolean("trust_v1", true)
                .putBoolean("auto_activate_verified_extensions", true)
                .putString("python_profile", OrionPythonProfile.FULL.name).apply()
            ExtensionAutonomySettings.setAutoActivationEnabled(context, true)
        }
        val profile = runCatching {
            OrionPythonProfile.valueOf(p.getString("python_profile", "FULL") ?: "FULL")
        }.getOrDefault(OrionPythonProfile.FULL)
        return OrionOwnerDials(
            autoActivateVerifiedExtensions = p.getBoolean("auto_activate_verified_extensions", true),
            pythonProfile = profile,
            recoveryMaxAttempts = p.getInt("recovery_max_attempts", 3).coerceIn(0, 4),
            recoveryBackoffSeconds = p.getInt("recovery_backoff_seconds", 1).coerceIn(1, 300)
        )
    }

    fun write(context: Context, value: OrionOwnerDials) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("trust_v1", true)
            .putBoolean("auto_activate_verified_extensions", value.autoActivateVerifiedExtensions)
            .putString("python_profile", value.pythonProfile.name)
            .putInt("recovery_max_attempts", value.recoveryMaxAttempts.coerceIn(0, 4))
            .putInt("recovery_backoff_seconds", value.recoveryBackoffSeconds.coerceIn(1, 300))
            .apply()
    }

    /** GUARDED/DEVELOPER relax code-size limits only. FULL (owner opt-in) also lifts the guest-level socket/subprocess restrictions. Full CPython still runs in PRoot under the Android app UID: PRoot is not an OS security boundary, and the app's granted Android permissions remain authoritative. Per-run approval is enforced by the live Agent dispatch path. */
    fun pythonMaxCodeChars(context: Context): Int = when (read(context).pythonProfile) {
        OrionPythonProfile.GUARDED -> PythonExecutionPolicy.GUARDED_MAX_CODE_CHARS
        OrionPythonProfile.DEVELOPER -> PythonExecutionPolicy.DEVELOPER_MAX_CODE_CHARS
        OrionPythonProfile.FULL -> PythonExecutionPolicy.FULL_MAX_CODE_CHARS
    }
}
