package de.steppicrew.kladde.intro

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import de.steppicrew.kladde.R
import kotlinx.coroutines.launch
import de.steppicrew.kladde.adx.R as AdxR

/** One page of the introduction: a picture (an emoji, like the day page's weather), a title and a text. */
private class IntroPage(
    val emoji: String,
    val title: Int,
    val text: Int,
    val aboutApps: Boolean = false,
)

private val PAGES =
    listOf(
        IntroPage("📔", R.string.intro_day_title, R.string.intro_day_text),
        IntroPage("🔁", R.string.intro_routines_title, R.string.intro_routines_text),
        IntroPage("🔗", R.string.intro_apps_title, R.string.intro_apps_text, aboutApps = true),
        IntroPage("🔒", R.string.intro_private_title, R.string.intro_private_text),
    )

/**
 * What Kladde is, in four pages: shown once before the setup of a new install, and again from the
 * menu ("Einführung"), there with a way to [onOtherApps]. [onDone] runs on "Überspringen", Back and the last page's button alike.
 */
@Composable
fun IntroScreen(
    onOtherApps: (() -> Unit)?,
    onDone: () -> Unit,
) {
    val pager = rememberPagerState { PAGES.size }
    val scope = rememberCoroutineScope()
    val last = pager.currentPage == PAGES.lastIndex
    BackHandler(onBack = onDone)
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth()) { index -> Page(PAGES[index], onOtherApps) }
        Dots(pager.currentPage)
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            if (last) Spacer(Modifier) else TextButton(onClick = onDone) { Text(stringResource(R.string.intro_skip)) }
            Button(onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }) {
                Text(stringResource(if (last) R.string.intro_start else R.string.intro_next))
            }
        }
    }
}

@Composable
private fun Page(
    page: IntroPage,
    onOtherApps: (() -> Unit)?,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Decoration: the title says the same.
        Text(page.emoji, fontSize = 72.sp, modifier = Modifier.semantics { contentDescription = "" })
        Text(stringResource(page.title), style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
        Text(stringResource(page.text), style = MaterialTheme.typography.bodyLarge)
        if (page.aboutApps && onOtherApps != null) {
            OutlinedButton(onClick = onOtherApps) { Text(stringResource(AdxR.string.adx_apps_more)) }
        }
    }
}

@Composable
private fun Dots(current: Int) {
    val page = stringResource(R.string.intro_page, current + 1, PAGES.size)
    Row(
        Modifier.fillMaxWidth().semantics { contentDescription = page },
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        PAGES.indices.forEach { index ->
            val color = if (index == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
            Box(Modifier.size(8.dp).background(color, CircleShape))
        }
    }
}

/** Whether this install has seen the introduction; a new install shows it before the setup. */
class IntroSeen(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("intro", Context.MODE_PRIVATE)

    /** Compose state, so the setup follows as soon as the intro is done. */
    var seen by mutableStateOf(prefs.getBoolean(SEEN, false))
        private set

    fun mark() {
        prefs.edit().putBoolean(SEEN, true).apply()
        seen = true
    }

    private companion object {
        const val SEEN = "seen"
    }
}
