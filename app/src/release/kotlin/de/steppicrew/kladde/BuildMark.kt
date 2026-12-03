package de.steppicrew.kladde

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/** The release build has no mark; debug builds draw stripes (src/debug). */
@Composable
@Suppress("FunctionOnlyReturningConstant", "ModifierFactoryExtensionFunction")
fun Modifier.buildMark(): Modifier = this
