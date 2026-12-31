package org.thoughtcrime.securesms.customtheme

import android.graphics.Color
import android.os.Parcelable
import androidx.annotation.ColorInt
import androidx.annotation.ColorRes
import androidx.core.graphics.ColorUtils
import kotlinx.parcelize.Parcelize
import org.thoughtcrime.securesms.R
import org.signal.core.ui.R as CoreUiR

/**
 * Fork only: the colors of a theme, all opaque. Null means the app's own color.
 *
 * A background belongs to the theme it is readable in: a dark one to the dark theme, a light one to the light theme.
 * The rest goes for both.
 */
@Parcelize
data class CustomTheme(
  @param:ColorInt val background: Int? = null,
  @param:ColorInt val accent: Int? = null,
  @param:ColorInt val sentBubble: Int? = null,
  @param:ColorInt val receivedBubble: Int? = null
) : Parcelable {

  /** The value of every color resource that this theme changes, in the dark or in the light theme. */
  fun colorOverrides(dark: Boolean): Map<Int, Int> {
    val colors = mutableMapOf<Int, Int>()
    val background = background?.takeIf { needsLightText(it) == dark }

    background?.let { colors.putBackground(it) }
    accent?.let { colors.putAccent(it, background ?: if (dark) DEFAULT_DARK_BACKGROUND else DEFAULT_LIGHT_BACKGROUND) }
    sentBubble?.let { colors.putSentBubble(it) }
    receivedBubble?.let { colors.putReceivedBubble(it) }

    return colors
  }

  private fun MutableMap<Int, Int>.putBackground(@ColorInt background: Int) {
    val dark = needsLightText(background)
    val pole = if (dark) Color.WHITE else Color.BLACK
    // Dark shades need bigger steps to be told apart.
    val scale = if (dark) 1f else 0.7f
    fun shade(amount: Float) = ColorUtils.blendARGB(background, pole, amount * scale)

    val surface2 = shade(0.066f)
    val surfaceVariant = shade(0.092f)
    val ink = readable(if (dark) 0xFFE4E4E4.toInt() else 0xFF1B1B1D.toInt(), surface2, TEXT_CONTRAST, pole)
    val dim = readable(if (dark) 0xFFBDBDBD.toInt() else 0xFF545863.toInt(), surface2, TEXT_CONTRAST, pole)
    val outline = shade(0.294f)

    put(CoreUiR.color.signal_colorBackground, background)
    put(CoreUiR.color.signal_colorBackground_0, background.withAlpha(0x00))
    put(CoreUiR.color.signal_colorSurface, background)
    put(CoreUiR.color.signal_colorSurface_60, background.withAlpha(0x99))
    put(CoreUiR.color.signal_colorSurface1, shade(0.04f))
    put(CoreUiR.color.signal_colorSurface2, surface2)
    put(CoreUiR.color.signal_colorSurface3, shade(0.088f))
    put(CoreUiR.color.signal_colorSurface4, shade(0.096f))
    put(CoreUiR.color.signal_colorSurface5, shade(0.114f))
    put(CoreUiR.color.signal_colorSurfaceVariant, surfaceVariant)
    put(CoreUiR.color.signal_colorSurfaceVariant_38, surfaceVariant.withAlpha(0x61))
    put(CoreUiR.color.signal_colorSurfaceVariant_64, surfaceVariant.withAlpha(0xA3))
    put(CoreUiR.color.signal_colorSurfaceVariant_16_no_alpha, shade(0.16f))
    put(CoreUiR.color.signal_colorSurfaceVariant_32_no_alpha, shade(0.29f))
    put(CoreUiR.color.signal_colorPrimaryContainer, shade(0.206f))
    put(CoreUiR.color.signal_colorSecondaryContainer, shade(0.184f))
    put(CoreUiR.color.signal_colorSecondaryContainer_12, shade(0.184f).withAlpha(0x1F))
    put(CoreUiR.color.signal_colorOutline, outline)
    put(CoreUiR.color.signal_colorOutline_38, outline.withAlpha(0x61))

    put(CoreUiR.color.signal_colorOnSurface, ink)
    put(CoreUiR.color.signal_colorOnSurface_12, ink.withAlpha(0x1F))
    put(CoreUiR.color.signal_colorOnSurface_50, ink.withAlpha(0x80))
    put(CoreUiR.color.signal_colorOnBackground, ink)
    put(CoreUiR.color.signal_colorOnBackground_60, ink.withAlpha(0x99))
    put(CoreUiR.color.signal_colorOnPrimaryContainer, ink)
    put(CoreUiR.color.signal_colorOnSecondaryContainer, ink)
    put(CoreUiR.color.signal_colorOnSurfaceVariant, dim)
    put(CoreUiR.color.signal_colorOnSurfaceVariant_60, dim.withAlpha(0x99))
    put(CoreUiR.color.signal_colorOnSurfaceVariant1, shade(0.232f))

    put(R.color.signal_background_tertiary, background)
    put(R.color.signal_background_dialog, surface2)
    put(R.color.signal_background_dialog_secondary, shade(0.114f))
    put(R.color.signal_divider_minor, shade(0.16f))
    put(R.color.signal_divider_major, shade(0.26f))
    put(R.color.megaphone_background_color, surface2)
    put(R.color.top_toast_background_color, surface2)
    put(R.color.reactions_screen_dark_shade_color, ColorUtils.blendARGB(background, Color.BLACK, 0.1f).withAlpha(0xD9))

    // The dark glass is about as dark on every background, but always a bit lighter than it.
    val brightness = (Color.red(background) + Color.green(background) + Color.blue(background)) / (3 * 255f)
    val glassTint = shade(((GLASS_BRIGHTNESS - brightness) / (1 - brightness)).coerceAtLeast(0.06f))
    // What a pane looks like over nothing but the background.
    val pane = if (dark) ColorUtils.compositeColors(glassTint.withAlpha(GLASS_ALPHA), background) else ColorUtils.blendARGB(background, Color.WHITE, 0.6f)
    // These are both on the panes and right on the background, and a light pane is easier to read on than its background.
    val hardest = if (dark) pane else background
    put(R.color.glass_ink, readable(if (dark) 0xFFF3F3F3.toInt() else 0xFF1B1B1D.toInt(), hardest, TEXT_CONTRAST, pole))
    put(R.color.glass_dim, readable(if (dark) 0xFFB4B4B4.toInt() else 0xFF55575C.toInt(), hardest, TEXT_CONTRAST, pole))
    put(R.color.glass_pane, if (dark) glassTint.withAlpha(GLASS_ALPHA) else pane.withAlpha(0x9E))
    put(R.color.glass_menu, if (dark) ColorUtils.blendARGB(glassTint, Color.BLACK, 0.5f).withAlpha(0xBF) else pane.withAlpha(0xC7))
    put(R.color.glass_pane_no_blur, pane.withAlpha(if (dark) 0xFF else 0xF2))
  }

  private fun MutableMap<Int, Int>.putAccent(@ColorInt accent: Int, @ColorInt background: Int) {
    // Links, switches and the like have to stand out from the background. The solid button is exactly what was picked.
    val primary = readable(accent, background, SHAPE_CONTRAST)
    // Signal's own blue, in the older screens, usually has white text on it.
    val underWhiteText = readable(accent, Color.WHITE, SHAPE_CONTRAST)

    put(R.color.glass_solid, accent)
    put(R.color.glass_on_solid, inkOn(accent))
    put(CoreUiR.color.signal_colorPrimary, primary)
    put(CoreUiR.color.signal_colorOnPrimary, inkOn(primary))
    put(CoreUiR.color.signal_accent_primary, primary)
    put(CoreUiR.color.core_ultramarine, underWhiteText)
    put(CoreUiR.color.core_ultramarine_light, underWhiteText)
    put(CoreUiR.color.core_ultramarine_dark, ColorUtils.blendARGB(underWhiteText, Color.BLACK, 0.25f))
    put(CoreUiR.color.core_ultramarine_33, underWhiteText.withAlpha(0x55))
    put(CoreUiR.color.core_ultramarine_50, underWhiteText.withAlpha(0x80))
  }

  private fun MutableMap<Int, Int>.putSentBubble(@ColorInt bubble: Int) {
    val ink = inkOn(bubble)
    val dim = dimOn(bubble)
    val fill = fillOn(bubble)

    put(R.color.conversation_outgoing_body_color, ink)
    put(R.color.conversation_outgoing_footer_color, dim)
    put(R.color.conversation_item_sent_text_primary_color, ink)
    put(R.color.conversation_item_sent_text_secondary_color, dim)
    put(R.color.conversation_item_outgoing_audio_foreground_tint, ink)
    put(R.color.conversation_item_sent_view_once_circle, fill)
    put(R.color.conversation_item_sent_view_once_circle_wallpaper, fill)
    put(R.color.conversation_item_sent_view_once_unopened, ink)
    put(R.color.conversation_item_sent_view_once_opened, dim)
    put(R.color.sent_gift_button_tint, fill)
    putQuote(
      background = R.color.quote_view_background_outgoing_normal,
      bar = R.color.quote_view_bar_outgoing_normal,
      foreground = R.color.quote_view_foreground_outgoing_normal,
      label = R.color.quote_view_label_background_outgoing_normal,
      bubble = bubble
    )
    putQuote(
      background = R.color.quote_view_background_outgoing_wallpaper,
      bar = R.color.quote_view_bar_outgoing_wallpaper,
      foreground = R.color.quote_view_foreground_outgoing_wallpaper,
      label = R.color.quote_view_label_background_outgoing_wallpaper,
      bubble = bubble
    )
  }

  private fun MutableMap<Int, Int>.putReceivedBubble(@ColorInt bubble: Int) {
    val ink = inkOn(bubble)
    val dim = dimOn(bubble)
    val fill = fillOn(bubble)

    put(R.color.glass_bubble, bubble)
    put(R.color.glass_bubble_wallpaper, bubble)
    put(R.color.glass_bubble_ink, ink)
    put(R.color.glass_bubble_ink_wallpaper, ink)
    put(R.color.glass_bubble_dim, dim)
    put(R.color.glass_bubble_dim_wallpaper, dim)
    put(R.color.conversation_item_quote_text_color, ink)
    put(R.color.conversation_item_recv_icon_color, dim)
    put(R.color.conversation_item_incoming_audio_foreground_tint_normal, ink)
    put(R.color.conversation_item_incoming_audio_foreground_tint_wallpaper, ink)
    put(R.color.conversation_item_incoming_audio_play_pause_background_tint_normal, fill)
    put(R.color.conversation_item_incoming_audio_play_pause_background_tint_wallpaper, fill)
    put(R.color.conversation_item_incoming_view_once_circle, fill)
    put(R.color.conversation_item_incoming_view_once_circle_wallpaper, fill)
    put(R.color.conversation_item_incoming_view_once_unopened, ink)
    put(R.color.conversation_item_incoming_view_once_opened, dim)
    put(R.color.conversation_typing_indicator_foreground_tint_normal, dim)
    put(R.color.conversation_typing_indicator_foreground_tint_wallpaper, dim)
    put(R.color.recv_gift_button_tint, fill)
    putQuote(
      background = R.color.quote_view_background_incoming_normal,
      bar = R.color.quote_view_bar_incoming_normal,
      foreground = R.color.quote_view_foreground_incoming_normal,
      label = R.color.quote_view_label_background_incoming_normal,
      bubble = bubble
    )
    putQuote(
      background = R.color.quote_view_background_incoming_wallpaper,
      bar = R.color.quote_view_bar_incoming_wallpaper,
      foreground = R.color.quote_view_foreground_incoming_wallpaper,
      label = R.color.quote_view_label_background_incoming_wallpaper,
      bubble = bubble
    )
  }

  /** A quote is always lighter (or darker) than its bubble in the direction that keeps its text readable. */
  private fun MutableMap<Int, Int>.putQuote(
    @ColorRes background: Int,
    @ColorRes bar: Int,
    @ColorRes foreground: Int,
    @ColorRes label: Int,
    @ColorInt bubble: Int
  ) {
    put(background, if (needsLightText(bubble)) 0x40000000 else 0x66FFFFFF)
    put(bar, inkOn(bubble))
    put(foreground, inkOn(bubble))
    put(label, fillOn(bubble))
  }

  companion object {
    /** signal_dark_colorBackground and signal_light_colorBackground. */
    const val DEFAULT_DARK_BACKGROUND = 0xFF1B1B1B.toInt()
    const val DEFAULT_LIGHT_BACKGROUND = 0xFFFBFCFF.toInt()

    private const val TEXT_CONTRAST = 4.5
    private const val SHAPE_CONTRAST = 3.0

    /** The tint of the dark glass, the same as glass_pane has without a theme. */
    private const val GLASS_BRIGHTNESS = 40 / 255f
    private const val GLASS_ALPHA = 0xC7

    private const val DARK_INK = 0xFF151515.toInt()

    /** White text down to a contrast of 4: on strong colors it looks right well before it measures better than black. */
    fun needsLightText(@ColorInt background: Int): Boolean = ColorUtils.calculateContrast(Color.WHITE, background) >= 4.0

    @ColorInt
    fun inkOn(@ColorInt background: Int): Int = if (needsLightText(background)) Color.WHITE else DARK_INK

    @ColorInt
    private fun dimOn(@ColorInt background: Int): Int = inkOn(background).withAlpha(0xB8)

    @ColorInt
    private fun fillOn(@ColorInt background: Int): Int = inkOn(background).withAlpha(0x29)

    /** [color], made lighter or darker by as little as it takes to reach [contrast] on [background], where possible. */
    @ColorInt
    fun readable(
      @ColorInt color: Int,
      @ColorInt background: Int,
      contrast: Double,
      @ColorInt pole: Int = if (needsLightText(background)) Color.WHITE else Color.BLACK
    ): Int {
      for (step in 0..20) {
        val candidate = ColorUtils.blendARGB(color, pole, step / 20f)
        if (ColorUtils.calculateContrast(candidate, background) >= contrast) return candidate
      }
      return pole
    }

    @ColorInt
    private fun Int.withAlpha(alpha: Int): Int = ColorUtils.setAlphaComponent(this, alpha)
  }
}
