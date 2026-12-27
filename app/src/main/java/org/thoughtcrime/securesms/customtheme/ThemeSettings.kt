package org.thoughtcrime.securesms.customtheme

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.thoughtcrime.securesms.keyvalue.SettingsValues

/**
 * Fork only: everything that is chosen in the theme editor.
 *
 * @param id The theme in use, a [ThemePreset.id] or an [OwnTheme.id].
 * @param mode The user's light/dark setting, for the themes that come in both.
 * @param isSentBubbleFromSignal Whether a color was picked in Signal's chat color settings after this theme was.
 */
@Parcelize
data class ThemeSettings(
  val id: String = ThemePreset.PULSE.id,
  val own: List<OwnTheme> = emptyList(),
  val mode: SettingsValues.Theme = SettingsValues.Theme.SYSTEM,
  val isSentBubbleFromSignal: Boolean = false
) : Parcelable {

  fun select(id: String): ThemeSettings = copy(id = id, isSentBubbleFromSignal = false)

  /** Changes the theme in use if it is the user's own, and otherwise makes a new one out of it. */
  fun edit(colors: CustomTheme): ThemeSettings {
    if (own.any { it.id == id }) {
      return copy(own = own.map { if (it.id == id) it.copy(colors = colors) else it }, isSentBubbleFromSignal = false)
    }

    val new = OwnTheme(number = (own.maxOfOrNull { it.number } ?: 0) + 1, colors = colors)
    return copy(own = own + new).select(new.id)
  }

  /** Deletes the theme in use, which has to be the user's own. */
  fun delete(): ThemeSettings = copy(own = own.filterNot { it.id == id }).select(ThemePreset.PULSE.id)
}

@Parcelize
data class OwnTheme(
  val number: Int,
  val colors: CustomTheme
) : Parcelable {

  val id: String
    get() = "own-$number"

  /** Without a background of its own it goes for light and dark, and otherwise for where that background is readable. */
  fun toPreset(): ThemePreset {
    val isDark = colors.background?.let { CustomTheme.needsLightText(it) }
    return ThemePreset(id = id, name = "Mine $number", dark = colors.takeIf { isDark != false }, light = colors.takeIf { isDark != true })
  }

  /** As in "1:FF1B1B1B,-,FF2457C5,-". */
  fun serialize(): String = "$number:" + listOf(colors.background, colors.accent, colors.sentBubble, colors.receivedBubble).joinToString(",") { it?.toUInt()?.toString(16) ?: "-" }

  companion object {
    fun parse(text: String): OwnTheme? {
      val number = text.substringBefore(':').toIntOrNull() ?: return null
      val colors = text.substringAfter(':').split(',').map { it.toUIntOrNull(16)?.toInt() }
      if (colors.size != 4) return null
      return OwnTheme(number, CustomTheme(background = colors[0], accent = colors[1], sentBubble = colors[2], receivedBubble = colors[3]))
    }
  }
}
