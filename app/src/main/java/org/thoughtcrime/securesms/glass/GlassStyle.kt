package org.thoughtcrime.securesms.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import org.thoughtcrime.securesms.R
import org.signal.core.ui.R as CoreUiR

/** Fork only: text and color rules of the glass look, for the parts of the app that are made of views. */
object GlassStyle {
  private const val AVATAR_SATURATION = 0.12f
  private const val AVATAR_LIGHTNESS = 0.37f

  @Volatile private var regularFont: Typeface? = null
  @Volatile private var mediumFont: Typeface? = null
  @Volatile private var semiboldFont: Typeface? = null

  private val hslScratch = ThreadLocal.withInitial { FloatArray(3) }

  /** Unread chats stand out by weight and brightness, not by color. */
  @JvmStatic
  fun styleChatRow(name: TextView, preview: TextView, date: TextView, isRead: Boolean) {
    val context = name.context
    val ink = ContextCompat.getColor(context, R.color.glass_ink)
    val quiet = if (isRead) ContextCompat.getColor(context, R.color.glass_dim) else ink

    val nameFont = if (isRead) medium(context) else semibold(context)
    if (name.typeface !== nameFont) {
      name.typeface = nameFont
    }
    if (preview.currentTextColor != quiet) {
      preview.setTextColor(quiet)
    }
    val dateFont = regular(context)
    if (date.typeface !== dateFont) {
      date.typeface = dateFont
    }
    if (date.currentTextColor != quiet) {
      date.setTextColor(quiet)
    }
  }

  /** The muted, nearly grey version of an avatar color. */
  @JvmStatic
  @ColorInt
  fun mutedAvatarColor(@ColorInt color: Int): Int {
    val hsl = hslScratch.get()!!
    ColorUtils.colorToHSL(color, hsl)
    hsl[1] = minOf(hsl[1], AVATAR_SATURATION)
    hsl[2] = AVATAR_LIGHTNESS
    return ColorUtils.HSLToColor(hsl)
  }

  /** Muted avatars only replace the pastel ones on dark, where those glare. */
  @JvmStatic
  fun usesMutedAvatars(context: Context): Boolean {
    return context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
  }

  @ColorInt
  const val AVATAR_INK: Int = Color.WHITE

  private fun regular(context: Context): Typeface? = regularFont ?: ResourcesCompat.getFont(context.applicationContext, CoreUiR.font.glass_sans_regular)?.also { regularFont = it }
  private fun medium(context: Context): Typeface? = mediumFont ?: ResourcesCompat.getFont(context.applicationContext, CoreUiR.font.glass_sans_medium)?.also { mediumFont = it }
  private fun semibold(context: Context): Typeface? = semiboldFont ?: ResourcesCompat.getFont(context.applicationContext, CoreUiR.font.glass_sans_semibold)?.also { semiboldFont = it }
}
