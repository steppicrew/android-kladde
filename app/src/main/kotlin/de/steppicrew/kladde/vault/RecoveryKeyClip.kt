package de.steppicrew.kladde.vault

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle

/**
 * The recovery key on the clipboard, for a password manager: marked sensitive, so Android 13 and
 * later show no preview of it, and taken off again when the key screen is left.
 */
internal object RecoveryKeyClip {
    private const val LABEL = "Kladde recovery key"

    fun copy(
        context: Context,
        recoveryKey: String,
    ) {
        val clip = ClipData.newPlainText(LABEL, recoveryKey)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
        }
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
    }

    /** Clears the clipboard if it still holds the key; something copied since stays. */
    fun clear(context: Context) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        if (clipboard.primaryClipDescription?.label != LABEL) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            clipboard.clearPrimaryClip()
        } else {
            clipboard.setPrimaryClip(ClipData.newPlainText("", ""))
        }
    }
}
