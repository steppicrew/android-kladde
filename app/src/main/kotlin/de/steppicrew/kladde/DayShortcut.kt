package de.steppicrew.kladde

import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import de.steppicrew.kladde.routines.Reminders

/** "Tag erfassen" on a long press of the app icon: opens today's day page. */
object DayShortcut {
    private const val ID = "day"

    /** Sets the shortcut, with its label in the current language. */
    fun publish(context: Context) {
        val intent =
            Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_VIEW)
                .putExtra(Reminders.EXTRA_SHOW_DAY, TODAY)
        val shortcut =
            ShortcutInfo
                .Builder(context, ID)
                .setShortLabel(context.getString(R.string.shortcut_day))
                .setIcon(Icon.createWithResource(context, R.mipmap.ic_launcher))
                .setIntent(intent)
                .build()
        context.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = listOf(shortcut)
    }

    /** The day the shortcut asks for: today, whenever it is tapped. */
    const val TODAY = "today"
}
