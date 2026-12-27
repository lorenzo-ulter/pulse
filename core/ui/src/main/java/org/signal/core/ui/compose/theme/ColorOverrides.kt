package org.signal.core.ui.compose.theme

import androidx.annotation.ColorRes
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import org.signal.core.ui.R

/**
 * Fork only: the colors of the user's own theme, from color resource to ARGB value, for the light and the dark theme.
 * Resources pick these up by themselves. The colors in [SignalTheme] are written in code, so it looks them up here.
 */
object ColorOverrides {
  var light: Map<Int, Int> by mutableStateOf(emptyMap())
  var dark: Map<Int, Int> by mutableStateOf(emptyMap())
}

private fun Map<Int, Int>.color(@ColorRes id: Int, default: Color): Color = get(id)?.let { Color(it) } ?: default

internal fun ColorScheme.with(overrides: Map<Int, Int>): ColorScheme {
  if (overrides.isEmpty()) return this

  return copy(
    primary = overrides.color(R.color.signal_colorPrimary, primary),
    onPrimary = overrides.color(R.color.signal_colorOnPrimary, onPrimary),
    primaryContainer = overrides.color(R.color.signal_colorPrimaryContainer, primaryContainer),
    onPrimaryContainer = overrides.color(R.color.signal_colorOnPrimaryContainer, onPrimaryContainer),
    secondaryContainer = overrides.color(R.color.signal_colorSecondaryContainer, secondaryContainer),
    onSecondaryContainer = overrides.color(R.color.signal_colorOnSecondaryContainer, onSecondaryContainer),
    background = overrides.color(R.color.signal_colorBackground, background),
    onBackground = overrides.color(R.color.signal_colorOnBackground, onBackground),
    surface = overrides.color(R.color.signal_colorSurface, surface),
    onSurface = overrides.color(R.color.signal_colorOnSurface, onSurface),
    surfaceVariant = overrides.color(R.color.signal_colorSurfaceVariant, surfaceVariant),
    onSurfaceVariant = overrides.color(R.color.signal_colorOnSurfaceVariant, onSurfaceVariant),
    surfaceContainerLow = overrides.color(R.color.signal_colorSurface1, surfaceContainerLow),
    surfaceContainerHighest = overrides.color(R.color.signal_colorSurfaceVariant, surfaceContainerHighest),
    outline = overrides.color(R.color.signal_colorOutline, outline)
  )
}

internal fun ExtendedColors.with(overrides: Map<Int, Int>): ExtendedColors {
  if (overrides.isEmpty()) return this

  return copy(
    colorSecondaryContainer1 = overrides.color(R.color.signal_colorSecondaryContainer, colorSecondaryContainer1),
    colorSurface1 = overrides.color(R.color.signal_colorSurface1, colorSurface1),
    colorSurface2 = overrides.color(R.color.signal_colorSurface2, colorSurface2),
    colorSurface3 = overrides.color(R.color.signal_colorSurface3, colorSurface3),
    colorSurface4 = overrides.color(R.color.signal_colorSurface4, colorSurface4),
    colorSurface5 = overrides.color(R.color.signal_colorSurface5, colorSurface5)
  )
}
