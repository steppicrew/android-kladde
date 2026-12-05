package de.steppicrew.kladde

import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.hardware.biometrics.BiometricManager.Authenticators
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.adx.LabelsActivity
import de.steppicrew.kladde.adx.OtherAppsScreen
import de.steppicrew.kladde.adx.showSystemBars
import de.steppicrew.kladde.diary.DayScreen
import de.steppicrew.kladde.diary.EntriesScreen
import de.steppicrew.kladde.diary.ManageFields
import de.steppicrew.kladde.export.ExportScreen
import de.steppicrew.kladde.export.ImportScreen
import de.steppicrew.kladde.intro.IntroScreen
import de.steppicrew.kladde.intro.IntroSeen
import de.steppicrew.kladde.routines.DayRoutines
import de.steppicrew.kladde.routines.Reminders
import de.steppicrew.kladde.routines.RoutinesScreen
import de.steppicrew.kladde.vault.AppVault
import de.steppicrew.kladde.vault.NewPassphraseScreen
import de.steppicrew.kladde.vault.NewRecoveryKeyScreen
import de.steppicrew.kladde.vault.SetupScreen
import de.steppicrew.kladde.vault.UnlockScreen
import java.time.LocalDate
import de.steppicrew.kladde.adx.R as AdxR
import de.steppicrew.kladde.diary.R as DiaryR

/** The main screen's tabs. */
enum class MainTab {
    ENTRIES,
    DAY,
    ROUTINES,
}

class MainActivity : ComponentActivity() {
    /** A tab the debug backdoor asked for; the user's own choice is kept otherwise. */
    private val requestedTab = mutableStateOf<MainTab?>(null)

    /** A day page a reminder or the shortcut asked for. */
    private val requestedDay = mutableStateOf<LocalDate?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        showSystemBars()
        val app = application as KladdeApp
        requestedTab.value = DebugCommand.handle(app, intent) ?: shownByReminder(intent)
        setContent {
            val state by app.vault.state.collectAsStateWithLifecycle()
            val needsNewPassphrase by app.vault.needsNewPassphrase.collectAsStateWithLifecycle()
            var gateOpen by remember { mutableStateOf(app.gate.passed) }
            var shown by rememberSaveable { mutableStateOf<MenuScreen?>(null) }
            val introSeen = remember { IntroSeen(this) }
            val pass = {
                app.gate.pass()
                gateOpen = true
            }
            MaterialTheme {
                // Edge-to-edge is forced from SDK 35; keep content clear of the system bars.
                Surface(Modifier.fillMaxSize()) {
                    // Debug builds: stripes behind everything (BuildMark in src/debug).
                    Box(Modifier.fillMaxSize().buildMark().safeDrawingPadding()) {
                        when {
                            state == AppVault.State.NONE && !introSeen.seen -> IntroScreen(onOtherApps = null, onDone = introSeen::mark)
                            state == AppVault.State.NONE ->
                                SetupScreen(app.vault::create) {
                                    // The passphrase was just typed: no gate right after the restart.
                                    app.gate.pass()
                                    restart()
                                }
                            state == AppVault.State.LOCKED -> UnlockScreen(app.vault, locked = true, deviceUnlock = null, onOpened = pass)
                            needsNewPassphrase -> NewPassphraseScreen(app.vault)
                            !gateOpen -> {
                                val device = deviceUnlock(pass)
                                // Straight to the fingerprint or screen lock; the passphrase stays below it.
                                LaunchedEffect(Unit) { device?.invoke() }
                                UnlockScreen(app.vault, locked = false, device, onOpened = pass)
                            }
                            else ->
                                when (val screen = shown) {
                                    null -> MainScreen(app) { shown = it }
                                    else -> MenuScreenShown(app, screen, introSeen) { shown = it }
                                }
                        }
                    }
                }
            }
        }
    }

    /** A screen from the menu; [onShow] switches to another one, or back to the tabs with null. */
    @Composable
    private fun MenuScreenShown(
        app: KladdeApp,
        screen: MenuScreen,
        introSeen: IntroSeen,
        onShow: (MenuScreen?) -> Unit,
    ) {
        val done = { onShow(null) }
        when (screen) {
            MenuScreen.INTRO ->
                IntroScreen(onOtherApps = { onShow(MenuScreen.OTHER_APPS) }) {
                    introSeen.mark()
                    done()
                }
            MenuScreen.FIELDS -> ManageFields(app.diaryStores, done)
            MenuScreen.EXPORT -> ExportScreen(app.dataExport, app.sodium, done)
            MenuScreen.IMPORT -> ImportScreen(app.dataImport, app.sodium, done)
            MenuScreen.OTHER_APPS -> OtherAppsScreen(done)
            MenuScreen.NEW_RECOVERY_KEY -> NewRecoveryKeyScreen(app.vault, done)
        }
    }

    /** The day, once the vault is open; history (day cards) and plan (routines) behind icons above it. */
    @Composable
    private fun MainScreen(
        app: KladdeApp,
        onMenu: (MenuScreen) -> Unit,
    ) {
        val labels by app.subTypeLabelRepository.observeAll().collectAsStateWithLifecycle(emptyList())
        val open by app.subTypeLabelRepository.observeOpen().collectAsStateWithLifecycle(emptyList())
        val routines by app.routineRepository.observeAll().collectAsStateWithLifecycle(emptyList())
        var tab by rememberSaveable { mutableStateOf(MainTab.DAY) }
        // A routine's form asked for from the day page's menu.
        var editRoutine by remember { mutableStateOf<Pair<String, LocalDate>?>(null) }
        requestedTab.value?.let {
            tab = it
            requestedTab.value = null
        }
        Column {
            if (tab == MainTab.DAY) {
                DayBar(open.size, onMenu) { tab = it }
            } else {
                // History and plan sit behind the day: Back returns to it.
                BackHandler { tab = MainTab.DAY }
                BackBar(if (tab == MainTab.ENTRIES) R.string.tab_entries else R.string.tab_routines) { tab = MainTab.DAY }
            }
            when (tab) {
                MainTab.ENTRIES -> {
                    EntriesScreen(
                        app.diaryStores,
                        app.routineRepository::observeCompletions,
                        routines.associate { it.id to it.title },
                        labels,
                    ) { day ->
                        requestedDay.value = day
                        tab = MainTab.DAY
                    }
                }
                MainTab.DAY ->
                    DayScreen(app.diaryStores, requestedDay.value, { requestedDay.value = null }, onManageFields = {
                        onMenu(
                            MenuScreen.FIELDS,
                        )
                    }, routines = { date ->
                        DayRoutines(date, app.routineRepository, app.routinePauseRepository, app.routineExtraRepository) { id, from ->
                            editRoutine = id to from
                            tab = MainTab.ROUTINES
                        }
                    })
                MainTab.ROUTINES ->
                    RoutinesScreen(
                        app.routineRepository,
                        app.routinePauseRepository,
                        app.routineExtraRepository,
                        app.reminders,
                        editRoutine,
                        onRequestHandled = { editRoutine = null },
                    ) { day ->
                        requestedDay.value = day
                        tab = MainTab.DAY
                    }
            }
        }
    }

    /**
     * Fingerprint or screen lock for the gate, or null where there is none (no screen lock, or
     * Android before 11, which can't offer both in one prompt): then the passphrase opens it.
     */
    private fun deviceUnlock(onPassed: () -> Unit): (() -> Unit)? {
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || !keyguard.isDeviceSecure) return null
        return {
            BiometricPrompt
                .Builder(this)
                .setTitle(getString(R.string.vault_unlock_title))
                .setAllowedAuthenticators(Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL)
                .build()
                .authenticate(
                    CancellationSignal(),
                    mainExecutor,
                    object : BiometricPrompt.AuthenticationCallback() {
                        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onPassed()
                    },
                )
        }
    }

    /** After setup: a new process, whose first database access encrypts the plain database. */
    private fun restart() {
        startActivity(Intent.makeRestartActivityTask(ComponentName(this, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        (DebugCommand.handle(application as KladdeApp, intent) ?: shownByReminder(intent))?.let { requestedTab.value = it }
    }

    /** A tap on a reminder opens today (its routines are on it), or the day a linked one asks for; so does the shortcut. */
    private fun shownByReminder(intent: Intent?): MainTab? {
        val day = intent?.getStringExtra(Reminders.EXTRA_SHOW_DAY)
        val routines = intent?.getBooleanExtra(Reminders.EXTRA_SHOW_ROUTINES, false) == true
        if (day == null && !routines) return null
        requestedDay.value =
            when (day) {
                null, DayShortcut.TODAY -> LocalDate.now()
                else -> runCatching { LocalDate.parse(day) }.getOrNull()
            }
        return MainTab.DAY
    }

    /** Above the day: open labels, history, plan and the menu. */
    @Composable
    private fun DayBar(
        openLabels: Int,
        onMenu: (MenuScreen) -> Unit,
        onShow: (MainTab) -> Unit,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
            OpenLabels(openLabels) { startActivity(LabelsActivity.intent(this@MainActivity)) }
            TopIcon(R.drawable.ic_kladde_history, R.string.tab_entries) { onShow(MainTab.ENTRIES) }
            TopIcon(R.drawable.ic_kladde_routines, R.string.tab_routines) { onShow(MainTab.ROUTINES) }
            MainMenu(onMenu)
        }
    }
}

/** Above history and plan: back to the day, and what is shown. */
@Composable
private fun BackBar(
    title: Int,
    onBack: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        TopIcon(R.drawable.ic_kladde_back, R.string.back, onBack)
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
    }
}

/** An icon in the bar above the day, or the back arrow above history and plan. */
@Composable
private fun TopIcon(
    icon: Int,
    label: Int,
    onClick: () -> Unit,
) {
    IconButton(onClick = onClick) { Icon(painterResource(icon), contentDescription = stringResource(label)) }
}

/** What the menu beside the tabs opens, in its order. */
private enum class MenuScreen(
    val label: Int,
) {
    FIELDS(DiaryR.string.diary_manage_fields),
    INTRO(R.string.intro_menu),
    EXPORT(R.string.export_menu),
    IMPORT(R.string.import_menu),
    OTHER_APPS(AdxR.string.adx_apps_title),
    NEW_RECOVERY_KEY(R.string.vault_new_recovery_title),
}

/** The menu beside the tabs: the introduction, export, import, other apps, and a new recovery key. */
@Composable
private fun MainMenu(onMenu: (MenuScreen) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_kladde_more), contentDescription = stringResource(R.string.menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            MenuScreen.entries.forEach { screen ->
                DropdownMenuItem(
                    text = { Text(stringResource(screen.label)) },
                    onClick = {
                        open = false
                        onMenu(screen)
                    },
                )
            }
        }
    }
}

/** A small counter of labels still to look at, until there are none (docs/decisions/0002). */
@Composable
private fun OpenLabels(
    count: Int,
    onOpen: () -> Unit,
) {
    if (count == 0) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), horizontalArrangement = Arrangement.End) {
        IconButton(onClick = onOpen) {
            BadgedBox(badge = { Badge { Text(count.toString()) } }) {
                Icon(
                    painterResource(AdxR.drawable.ic_kladde_label),
                    contentDescription = pluralStringResource(AdxR.plurals.adx_labels_badge, count, count),
                )
            }
        }
    }
}
