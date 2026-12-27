package org.thoughtcrime.securesms.customtheme

import android.content.Context
import androidx.annotation.RequiresApi

/**
 * Fork only: a theme to choose from. With a dark and a light version it follows the app's light/dark setting, and with
 * only one of them it decides that setting.
 */
data class ThemePreset(
  val id: String,
  val name: String,
  val dark: CustomTheme?,
  val light: CustomTheme?
) {

  fun colors(dark: Boolean): CustomTheme = (if (dark) this.dark ?: light else light ?: this.dark) ?: CustomTheme()

  companion object {
    const val MATERIAL_ID = "material"

    /** The app as it comes. */
    val PULSE = ThemePreset(id = "pulse", name = "Pulse", dark = CustomTheme(), light = CustomTheme())

    /**
     * Catppuccin, Rosé Pine, Gruvbox, Everforest and Nord are after the open palettes of those names. The backgrounds are
     * calm and the accents on dark ones pale, so that the bubbles carry the color. The person's own bubble stands out the
     * most, and the text on it has a contrast of at least 4.5.
     */
    val BUILT_IN: List<ThemePreset> = listOf(
      ThemePreset(id = "amoled", name = "AMOLED", dark = theme(0x000000, 0xF3F3F3, 0x3A3A3A, 0x1C1C1C), light = null),
      ThemePreset(id = "midnight", name = "Midnight", dark = theme(0x0B1220, 0x7AA2F7, 0x2F56B0, 0x1B2740), light = theme(0xF4F7FD, 0x2F5FD0, 0x2F5FD0, 0xDDE6F7)),
      ThemePreset(id = "ocean", name = "Ocean", dark = theme(0x081A20, 0x4FD1E0, 0x0E6B7C, 0x16323B), light = theme(0xF0F9FA, 0x0B7285, 0x0B7285, 0xD5EBEE)),
      ThemePreset(id = "catppuccin", name = "Catppuccin", dark = theme(0x1E1E2E, 0xCBA6F7, 0x6C4FA3, 0x313244), light = theme(0xEFF1F5, 0x8839EF, 0x8839EF, 0xDCE0E8)),
      ThemePreset(id = "rose-pine", name = "Rosé Pine", dark = theme(0x191724, 0xEBBCBA, 0x31748F, 0x2A273F), light = theme(0xFAF4ED, 0xB4637A, 0x286983, 0xEFE3DA)),
      ThemePreset(id = "blossom", name = "Blossom", dark = theme(0x1F141A, 0xFF9EBB, 0xA23E66, 0x38252F), light = theme(0xFFF5F7, 0xD6336C, 0xC92F63, 0xFBDDE6)),
      ThemePreset(id = "ember", name = "Ember", dark = theme(0x1C1310, 0xFFA06B, 0xA3471F, 0x35251F), light = theme(0xFFF7F0, 0xC2410C, 0xC2410C, 0xF8E2D3)),
      ThemePreset(id = "gruvbox", name = "Gruvbox", dark = theme(0x282828, 0xFABD2F, 0xAF3A03, 0x3C3836), light = theme(0xFBF1C7, 0xAF3A03, 0x427B58, 0xEBDBB2)),
      ThemePreset(id = "coffee", name = "Coffee", dark = theme(0x1D1714, 0xE0B58A, 0x7A5236, 0x352B26), light = theme(0xFAF5EF, 0x8A5A35, 0x8A5A35, 0xEBDFD1)),
      ThemePreset(id = "everforest", name = "Everforest", dark = theme(0x2D353B, 0xA7C080, 0x4F6F52, 0x3D484D), light = theme(0xFDF6E3, 0x6F7F0A, 0x5B7A4A, 0xEFEBD4)),
      ThemePreset(id = "citrus", name = "Citrus", dark = theme(0x14170F, 0xC6F24E, 0x4C6B12, 0x2A3020), light = theme(0xF9FBEF, 0x4D7C0F, 0x4D7C0F, 0xE7EFCF)),
      ThemePreset(id = "nord", name = "Nord", dark = theme(0x2E3440, 0x88C0D0, 0x4C6C94, 0x434C5E), light = theme(0xECEFF4, 0x4F729E, 0x4F729E, 0xD8DEE9))
    )

    private fun theme(background: Int, accent: Int, sentBubble: Int, receivedBubble: Int) = CustomTheme(
      background = background.opaque(),
      accent = accent.opaque(),
      sentBubble = sentBubble.opaque(),
      receivedBubble = receivedBubble.opaque()
    )

    private fun Int.opaque(): Int = this or 0xFF000000.toInt()

    /** The colors that Android makes from the wallpaper, or that were picked in its settings. */
    @RequiresApi(31)
    fun material(context: Context): ThemePreset = ThemePreset(
      id = MATERIAL_ID,
      name = "Material",
      dark = CustomTheme(
        background = context.getColor(android.R.color.system_neutral1_900),
        accent = context.getColor(android.R.color.system_accent1_200),
        sentBubble = context.getColor(android.R.color.system_accent1_700),
        receivedBubble = context.getColor(android.R.color.system_neutral2_800)
      ),
      light = CustomTheme(
        background = context.getColor(android.R.color.system_neutral1_10),
        accent = context.getColor(android.R.color.system_accent1_600),
        sentBubble = context.getColor(android.R.color.system_accent1_600),
        receivedBubble = context.getColor(android.R.color.system_neutral2_100)
      )
    )
  }
}
