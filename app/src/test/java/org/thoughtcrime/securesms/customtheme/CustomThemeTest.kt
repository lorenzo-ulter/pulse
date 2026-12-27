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

  @Test
  fun `the premade themes are readable, and are what they say they are`() {
    for (preset in ThemePreset.BUILT_IN) {
      for (dark in listOf(true, false)) {
        val theme = (if (dark) preset.dark else preset.light) ?: continue
        val label = "${preset.name}, ${if (dark) "dark" else "light"}"
        val background = theme.background!!

        assertThat(CustomTheme.needsLightText(background), label).isEqualTo(dark)
        assertThat(ColorUtils.calculateContrast(theme.accent!!, background), "accent of $label").isGreaterThanOrEqualTo(3.0)
        for (bubble in listOf(theme.sentBubble!!, theme.receivedBubble!!)) {
          assertThat(ColorUtils.calculateContrast(CustomTheme.inkOn(bubble), bubble), "text of $label").isGreaterThanOrEqualTo(4.5)
          assertThat(ColorUtils.calculateContrast(bubble, background), "bubble of $label").isGreaterThanOrEqualTo(1.1)
        }
      }
    }
    assertThat(ThemePreset.BUILT_IN.map { it.id }.distinct().size).isEqualTo(ThemePreset.BUILT_IN.size)
  }

  @Test
  fun `AMOLED is really black, and only dark`() {
    val amoled = ThemePreset.BUILT_IN.single { it.id == "amoled" }
    assertThat(amoled.dark!!.background).isEqualTo(Color.BLACK)
    assertThat(amoled.light).isNull()
  }

  @Test
  fun `editing a premade theme makes a new one, and editing that changes it`() {
    val red = CustomTheme(accent = Color.RED)
    val blue = CustomTheme(accent = Color.BLUE)

    val once = ThemeSettings(id = "nord").edit(red)
    assertThat(once.own).isEqualTo(listOf(OwnTheme(1, red)))
    assertThat(once.id).isEqualTo("own-1")

    val twice = once.edit(blue)
    assertThat(twice.own).isEqualTo(listOf(OwnTheme(1, blue)))

    val another = twice.select("nord").edit(red)
    assertThat(another.own).isEqualTo(listOf(OwnTheme(1, blue), OwnTheme(2, red)))
    assertThat(another.delete()).isEqualTo(ThemeSettings(own = listOf(OwnTheme(1, blue))))
  }

  @Test
  fun `an own theme survives being stored`() {
    val theme = OwnTheme(3, CustomTheme(background = Color.BLACK, sentBubble = 0xFF2457C5.toInt()))
    assertThat(OwnTheme.parse(theme.serialize())).isEqualTo(theme)
    assertThat(OwnTheme.parse("")).isNull()
    assertThat(OwnTheme.parse("nonsense")).isNull()
  }

  private fun Int.hex() = "#%06X".format(this and 0xFFFFFF)
}
