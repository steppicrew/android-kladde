package de.steppicrew.kladde.vault

import android.content.Context
import android.provider.Settings

/**
 * The question for fingerprint, device PIN or passphrase when Kladde opens: once per phone start
 * (ADR 0003, "unlock once per phone start"). A gate, not crypto: with A1 the vault key is in memory
 * either way; the gate keeps someone holding the unlocked phone out of the screens.
 */
class Gate(
    context: Context,
) {
    private val resolver = context.contentResolver
    private val prefs = context.getSharedPreferences("vault", Context.MODE_PRIVATE)

    private val boot: Int get() = Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1)

    val passed: Boolean get() = prefs.getInt(PASSED_BOOT, NEVER) == boot

    /**
     * Written at once, not in the background: right after setup the app restarts its process,
     * which would drop a pending write and ask for the passphrase that was just typed.
     */
    fun pass(): Boolean = prefs.edit().putInt(PASSED_BOOT, boot).commit()

    /** Debug builds: asks again without a restart of the phone. */
    fun close() {
        prefs.edit().remove(PASSED_BOOT).apply()
    }

    private companion object {
        const val PASSED_BOOT = "gate_passed_boot"
        const val NEVER = -2
    }
}
