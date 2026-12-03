package de.steppicrew.kladde

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/**
 * Debug builds only: faint diagonal stripes behind every screen, so the debug app can't be taken for
 * the Play version at a glance. The release twin returns the modifier unchanged.
 */
@Composable
fun Modifier.buildMark(): Modifier {
    val color = MaterialTheme.colorScheme.primary.copy(alpha = STRIPE_ALPHA)
    return drawBehind {
        val gap = STRIPE_GAP.toPx()
        val width = STRIPE_WIDTH.toPx()
        var x = -size.height
        while (x < size.width) {
            drawLine(color, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = width)
            x += gap
        }
    }
}

private const val STRIPE_ALPHA = 0.07f
private val STRIPE_GAP = 32.dp
private val STRIPE_WIDTH = 12.dp
