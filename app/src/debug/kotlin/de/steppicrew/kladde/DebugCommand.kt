package de.steppicrew.kladde

import android.content.Context
import android.content.Intent
import android.util.Log
import kotlinx.coroutines.flow.first

/**
 * Debug builds only: `adb shell am start -n de.steppicrew.kladde.debug/de.steppicrew.kladde.MainActivity -e cmd <cmd>`.
 * Commands: lock (drops the vault key, as a lost device slot would), gate (asks for the gate again),
 * status, tab:entries, tab:routines, sleep:demo (a made-up night into Health Connect), sleep:show
 * (logs recent nights from Health Connect and their rating), demo:de / demo:en (made-up data for
 * screenshots, only into an empty app), view:list / view:week / view:month (the routines view, read
 * when the screen opens: start with -S). Logs under tag "Kladde" without any user content. Returns
 * the tab to show, if the command named one.
 */
object DebugCommand {
    private const val TAG = "Kladde"

    fun handle(
        app: KladdeApp,
        intent: Intent?,
    ): MainTab? {
        val cmd = intent?.getStringExtra("cmd") ?: return null
        intent.removeExtra("cmd")
        val tab = MainTab.entries.firstOrNull { cmd == "tab:${it.name.lowercase()}" }
        when (cmd) {
            "lock" -> app.vault.lock()
            "gate" -> app.gate.close()
            "status" ->
                // Counts only: no names leave the app.
                kotlinx.coroutines.runBlocking {
                    val routines = app.routineRepository.observeAll().first()
                    Log.i(
                        TAG,
                        "status: ${routines.size} routines, ${routines.count {
                            it.inCalendar
                        }} in the calendar, calendar allowed ${app.calendarMirror.isAllowed}",
                    )
                }
            "demo:de", "demo:en" -> DemoData.fill(app, german = cmd == "demo:de")
            "sleep:demo" -> DemoSleep.write(app)
            "sleep:show" -> DemoSleep.show(app)
            "view:list", "view:week", "view:month" ->
                app
                    .getSharedPreferences("routines", Context.MODE_PRIVATE)
                    .edit()
                    .putString("view", cmd.removePrefix("view:").uppercase())
                    .commit()
            else -> if (tab == null) Log.w(TAG, "unknown cmd $cmd")
        }
        Log.i(TAG, "cmd $cmd: vault ${app.vault.state.value}, gate ${if (app.gate.passed) "passed" else "closed"}")
        return tab
    }
}
