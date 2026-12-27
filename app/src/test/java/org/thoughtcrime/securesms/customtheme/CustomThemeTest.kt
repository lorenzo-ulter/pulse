package org.thoughtcrime.securesms.customtheme

import android.app.Application
import android.graphics.Color
import androidx.core.graphics.ColorUtils
import assertk.assertThat
import assertk.assertions.isEmpty
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThanOrEqualTo
import assertk.assertions.isNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.thoughtcrime.securesms.R
import org.signal.core.ui.R as CoreUiR

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, application = Application::class)
class CustomThemeTest {

  /** Every corner and middle of the color cube, and the greys, where the choice between black and white text is hardest. */
  private val samples: List<Int> = buildList {
    val steps = listOf(0, 64, 128, 192, 255)
    for (r in steps) for (g in steps) for (b in steps) add(Color.rgb(r, g, b))
    for (grey in 0..255 step 5) add(Color.rgb(grey, grey, grey))
  }

  @Test
  fun `the default theme changes nothing`() {
    assertThat(CustomTheme().colorOverrides(dark = true)).isEmpty()
    assertThat(CustomTheme().colorOverrides(dark = false)).isEmpty()
  }

  @Test
  fun `a dark background only goes for the dark theme, and a light one for the light theme`() {
    val navy = CustomTheme(background = 0xFF0E1A2B.toInt())
    assertThat(navy.colorOverrides(dark = true)[CoreUiR.color.signal_colorBackground]).isEqualTo(0xFF0E1A2B.toInt())
    assertThat(navy.colorOverrides(dark = false)).isEmpty()

    val cream = CustomTheme(background = 0xFFF3EDE2.toInt())
    assertThat(cream.colorOverrides(dark = false)[CoreUiR.color.signal_colorBackground]).isEqualTo(0xFFF3EDE2.toInt())
    assertThat(cream.colorOverrides(dark = true)).isEmpty()
  }

  @Test
  fun `text is readable on every background`() {
    for (background in samples) {
      val dark = CustomTheme.needsLightText(background)
      val colors = CustomTheme(background = background).colorOverrides(dark)

      for (ink in listOf(CoreUiR.color.signal_colorOnSurface, CoreUiR.color.signal_colorOnSurfaceVariant, R.color.glass_ink, R.color.glass_dim)) {
        assertThat(ColorUtils.calculateContrast(colors.getValue(ink), background), "on ${background.hex()}").isGreaterThanOrEqualTo(3.9)
      }
    }
  }

  @Test
  fun `text is readable on every bubble, and on a quote in it`() {
    for (bubble in samples) {
      val colors = CustomTheme(sentBubble = bubble, receivedBubble = bubble).colorOverrides(dark = true)

      for (ink in listOf(R.color.conversation_outgoing_body_color, R.color.glass_bubble_ink)) {
        assertThat(ColorUtils.calculateContrast(colors.getValue(ink), bubble), "on ${bubble.hex()}").isGreaterThanOrEqualTo(3.9)
      }

      val quote = ColorUtils.compositeColors(colors.getValue(R.color.quote_view_background_outgoing_normal), bubble)
      assertThat(ColorUtils.calculateContrast(colors.getValue(R.color.quote_view_foreground_outgoing_normal), quote), "quote on ${bubble.hex()}").isGreaterThanOrEqualTo(3.9)
    }
  }

  @Test
  fun `the button has the exact accent, and links stand out from the background`() {
    for (accent in samples) {
      val colors = CustomTheme(accent = accent).colorOverrides(dark = true)

      assertThat(colors[R.color.glass_solid]).isEqualTo(accent)
      assertThat(ColorUtils.calculateContrast(colors.getValue(R.color.glass_on_solid), accent)).isGreaterThanOrEqualTo(3.9)
      assertThat(ColorUtils.calculateContrast(colors.getValue(CoreUiR.color.signal_colorPrimary), CustomTheme.DEFAULT_DARK_BACKGROUND)).isGreaterThanOrEqualTo(3.0)
    }
  }

  @Test
  fun `a bubble color leaves the rest alone`() {
    val colors = CustomTheme(sentBubble = Color.RED).colorOverrides(dark = true)
    assertThat(colors[CoreUiR.color.signal_colorBackground]).isNull()
    assertThat(colors[R.color.glass_solid]).isNull()
    assertThat(colors[R.color.glass_bubble]).isNull()
  }

  private fun Int.hex() = "#%06X".format(this and 0xFFFFFF)
}
