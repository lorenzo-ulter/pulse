package org.signal.core.ui.compose.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import org.signal.core.ui.R

/** Fork only: Google Sans Flex, the font of the whole app. The view version is @font/glass_sans. */
val GlassSans = FontFamily(
  Font(R.font.glass_sans_regular, FontWeight.Normal),
  Font(R.font.glass_sans_medium, FontWeight.Medium),
  Font(R.font.glass_sans_semibold, FontWeight.SemiBold)
)

internal fun Typography.withFontFamily(family: FontFamily): Typography = copy(
  displayLarge = displayLarge.copy(fontFamily = family),
  displayMedium = displayMedium.copy(fontFamily = family),
  displaySmall = displaySmall.copy(fontFamily = family),
  headlineLarge = headlineLarge.copy(fontFamily = family),
  headlineMedium = headlineMedium.copy(fontFamily = family),
  headlineSmall = headlineSmall.copy(fontFamily = family),
  titleLarge = titleLarge.copy(fontFamily = family),
  titleMedium = titleMedium.copy(fontFamily = family),
  titleSmall = titleSmall.copy(fontFamily = family),
  bodyLarge = bodyLarge.copy(fontFamily = family),
  bodyMedium = bodyMedium.copy(fontFamily = family),
  bodySmall = bodySmall.copy(fontFamily = family),
  labelLarge = labelLarge.copy(fontFamily = family),
  labelMedium = labelMedium.copy(fontFamily = family),
  labelSmall = labelSmall.copy(fontFamily = family)
)
