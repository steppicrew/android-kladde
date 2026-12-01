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
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.steppicrew.kladde.adx.LabelsActivity
import de.steppicrew.kladde.adx.showSystemBars
import de.steppicrew.kladde.diary.DayScreen
import de.steppicrew.kladde.diary.valueText
import de.steppicrew.kladde.model.DataPoint
import de.steppicrew.kladde.model.RoutineCompletion
import de.steppicrew.kladde.model.SubTypeLabel
import de.steppicrew.kladde.model.Tracker
import de.steppicrew.kladde.model.TrackerType
import de.steppicrew.kladde.routines.Reminders
import de.steppicrew.kladde.routines.RoutinesScreen
import de.steppicrew.kladde.vault.AppVault
import de.steppicrew.kladde.vault.NewPassphraseScreen
import de.steppicrew.kladde.vault.NewRecoveryKeyScreen
import de.steppicrew.kladde.vault.SetupScreen
import de.steppicrew.kladde.vault.UnlockScreen
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import de.steppicrew.kladde.adx.R as AdxR

/** How many of the latest entries and things done the entries list shows. */
private const val RECENT = 100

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
            var newRecoveryKey by rememberSaveable { mutableStateOf(false) }
            val pass = {
                app.gate.pass()
                gateOpen = true
            }
            MaterialTheme {
                // Edge-to-edge is forced from SDK 35; keep content clear of the system bars.
                Surface(Modifier.fillMaxSize().safeDrawingPadding()) {
                    when {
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
                        newRecoveryKey -> NewRecoveryKeyScreen(app.vault) { newRecoveryKey = false }
                        else -> MainScreen(app, onNewRecoveryKey = { newRecoveryKey = true })
                    }
                }
            }
        }
    }

    /** The entries and routines tabs, once the vault is open. */
    @Composable
    private fun MainScreen(
        app: KladdeApp,
        onNewRecoveryKey: () -> Unit,
    ) {
        val trackers by app.trackerRepository.observeAll().collectAsStateWithLifecycle(emptyList())
        val points by app.dataPointRepository.observeRecent(RECENT).collectAsStateWithLifecycle(emptyList())
        val labels by app.subTypeLabelRepository.observeAll().collectAsStateWithLifecycle(emptyList())
        val open by app.subTypeLabelRepository.observeOpen().collectAsStateWithLifecycle(emptyList())
        val done by app.routineHistoryRepository.observeRecentDone(RECENT).collectAsStateWithLifecycle(emptyList())
        val routines by app.routineRepository.observeAll().collectAsStateWithLifecycle(emptyList())
        var tab by rememberSaveable { mutableStateOf(MainTab.ENTRIES) }
        requestedTab.value?.let {
            tab = it
            requestedTab.value = null
        }
        Column {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Tabs(tab, Modifier.weight(1f)) { tab = it }
                MainMenu(onNewRecoveryKey)
            }
            when (tab) {
                MainTab.ENTRIES -> {
                    OpenLabels(open.size) { startActivity(LabelsActivity.intent(this@MainActivity)) }
                    RecentEntries(trackers, points, labels, done, routines.associate { it.id to it.title })
                }
                MainTab.DAY -> DayScreen(app.diaryStores, requestedDay.value) { requestedDay.value = null }
                MainTab.ROUTINES ->
                    RoutinesScreen(
                        app.routineRepository,
                        app.routinePauseRepository,
                        app.routineExtraRepository,
                        app.reminders,
                    )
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

    /** A tap on a reminder opens the routines, or the day page a linked one asks for; so does the shortcut. */
    private fun shownByReminder(intent: Intent?): MainTab? {
        val day = intent?.getStringExtra(Reminders.EXTRA_SHOW_DAY)
        if (day != null) {
            requestedDay.value = if (day == DayShortcut.TODAY) LocalDate.now() else runCatching { LocalDate.parse(day) }.getOrNull()
            return MainTab.DAY
        }
        return MainTab.ROUTINES.takeIf { intent?.getBooleanExtra(Reminders.EXTRA_SHOW_ROUTINES, false) == true }
    }
}

@Composable
private fun Tabs(
    tab: MainTab,
    modifier: Modifier,
    onSelect: (MainTab) -> Unit,
) {
    PrimaryTabRow(selectedTabIndex = tab.ordinal, modifier) {
        Tab(tab == MainTab.ENTRIES, onClick = { onSelect(MainTab.ENTRIES) }, text = { Text(stringResource(R.string.tab_entries)) })
        Tab(tab == MainTab.DAY, onClick = { onSelect(MainTab.DAY) }, text = { Text(stringResource(R.string.tab_day)) })
        Tab(tab == MainTab.ROUTINES, onClick = { onSelect(MainTab.ROUTINES) }, text = { Text(stringResource(R.string.tab_routines)) })
    }
}

/** The menu beside the tabs: for now only a new recovery key. */
@Composable
private fun MainMenu(onNewRecoveryKey: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(painterResource(R.drawable.ic_kladde_more), contentDescription = stringResource(R.string.menu))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.vault_new_recovery_title)) },
                onClick = {
                    open = false
                    onNewRecoveryKey()
                },
            )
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

/** Entries and things done, latest first, each with when it happened. */
@Composable
private fun RecentEntries(
    trackers: List<Tracker>,
    points: List<DataPoint>,
    labels: List<SubTypeLabel>,
    done: List<RoutineCompletion>,
    /** Routine titles by id. */
    routineTitles: Map<String, String>,
) {
    val entries =
        (points.map { Entry(it.at, it.zone, point = it) } + done.map { Entry(it.doneAt, it.zone, done = it) })
            .sortedByDescending { it.at }
            .take(RECENT)
    if (entries.isEmpty()) {
        Message(stringResource(R.string.empty_state))
        return
    }
    val byId = trackers.associateBy { it.id }
    val shown = labels.associate { (it.trackerId to it.key) to it.shownName }
    val format = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT)
    LazyColumn(Modifier.padding(horizontal = 16.dp)) {
        items(entries, key = { it.key }) { entry ->
            Column(Modifier.padding(vertical = 8.dp)) {
                val point = entry.point
                val title =
                    if (point != null) {
                        val tracker = byId[point.trackerId]
                        val sub = point.subType?.takeIf { tracker?.type != TrackerType.CHOICE }?.let { shown[point.trackerId to it] ?: it }
                        val value = listOfNotNull(valueText(tracker, point).ifEmpty { null }, sub).joinToString(" ")
                        "${tracker?.name ?: "?"}: $value"
                    } else {
                        stringResource(R.string.done_entry, entry.done?.let { routineTitles[it.routineId] } ?: "?")
                    }
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(
                    listOfNotNull(
                        entry.at.atZone(entry.zone).format(format),
                        point?.source?.let { stringResource(R.string.source_app, it.packageName) },
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            HorizontalDivider()
        }
    }
}

/** One line of the entries list: a data point, or a routine done. */
private class Entry(
    val at: Instant,
    val zone: ZoneId,
    val point: DataPoint? = null,
    val done: RoutineCompletion? = null,
) {
    val key: String get() = point?.id ?: "done-${done?.routineId}-${done?.date}"
}

@Composable
private fun Message(text: String) {
    Text(text, Modifier.padding(24.dp))
}

@Preview
@Composable
private fun EmptyStatePreview() {
    MaterialTheme { RecentEntries(emptyList(), emptyList(), emptyList(), emptyList(), emptyMap()) }
}
