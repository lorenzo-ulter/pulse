package org.thoughtcrime.securesms.glass

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

/**
 * Fork only: the user's choices about the glass, see [FrostedGlass].
 *
 * @param blur Whether the glass shows what is behind it, blurred. Without it the pieces are solid.
 * @param contourGlow Whether there is light along the edge of the glass.
 */
data class GlassOptions(val blur: Boolean = true, val contourGlow: Boolean = true)

/** Fork only: keeps the [GlassOptions], in a preference file of its own because it stays out of Signal's storage and backups. */
object GlassOptionsStore {
  private const val PREFERENCES = "glass"
  private const val BLUR = "blur"
  private const val CONTOUR_GLOW = "contour_glow"

  /** Android before 12 cannot blur, and always has the solid pieces. */
  val isBlurSupported: Boolean = Build.VERSION.SDK_INT >= 31

  /** Compose state, so that the pieces on screen change with it. Null until it is read for the first time. */
  private var loaded: GlassOptions? by mutableStateOf(null)

  fun get(context: Context): GlassOptions = loaded ?: read(context).also { loaded = it }

  fun set(context: Context, style: GlassOptions) {
    preferences(context).edit {
      putBoolean(BLUR, style.blur)
      putBoolean(CONTOUR_GLOW, style.contourGlow)
    }
    loaded = style
  }

  private fun read(context: Context): GlassOptions {
    val preferences = preferences(context)
    return GlassOptions(
      blur = preferences.getBoolean(BLUR, true),
      contourGlow = preferences.getBoolean(CONTOUR_GLOW, true)
    )
  }

  private fun preferences(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
