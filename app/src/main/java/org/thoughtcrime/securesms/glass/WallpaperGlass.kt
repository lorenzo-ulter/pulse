package org.thoughtcrime.securesms.glass

import android.app.Activity
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.WindowManager
import androidx.annotation.ColorInt
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.util.Material3OnScrollHelper
import java.util.function.Consumer
import org.signal.core.ui.R as CoreUiR

/**
 * "Wallpaper glass" (fork only): the window shows the phone's wallpaper, blurred, under a translucent tint.
 *
 * The tint and blur are the ones the system uses behind the launcher's app drawer. They are looked up by name because
 * they are not public API; where the system lacks them, the theme background at [TINT_ALPHA] is used instead.
 *
 * The blur is Android's own window blur (Android 12+), so no wallpaper permission is needed. Where it is off (older
 * versions, battery saver) the tint gets more opaque so that text stays readable over a sharp wallpaper.
 */
object WallpaperGlass {
  private const val TINT_ALPHA = 0.625f
  private const val TINT_ALPHA_NO_BLUR = 0.85f
  private const val BLUR_RADIUS_DP = 30

  /** Laid over the tint in the dark theme: 30% black, so the glass is 30% darker and less see-through than the system's. */
  @ColorInt
  private const val DARKEN = 0x4D000000

  /**
   * Call once from onCreate, after super.onCreate, in an activity that layers Signal.WallpaperGlassWindow on its runtime
   * theme. Only the runtime theme may be translucent (it lets the window blur what is behind it): the manifest theme
   * stays opaque so that the system still hides the launcher.
   */
  fun setUp(activity: FragmentActivity) {
    val window = activity.window
    val base = ContextCompat.getColor(activity, CoreUiR.color.signal_colorBackground)

    window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WALLPAPER)
    window.setFormat(PixelFormat.TRANSLUCENT)

    if (Build.VERSION.SDK_INT >= 33) {
      // The recents screenshot of a see-through window has no wallpaper in it, and shows briefly on reopening.
      activity.setRecentsScreenshotEnabled(false)
    }

    if (Build.VERSION.SDK_INT < 31) {
      window.setBackgroundDrawable(ColorDrawable(base.withAlpha(TINT_ALPHA_NO_BLUR)))
      return
    }

    window.setBackgroundBlurRadius((BLUR_RADIUS_DP * activity.resources.displayMetrics.density).toInt())

    val listener = Consumer<Boolean> { blurEnabled ->
      val tint = if (blurEnabled) {
        systemPanelTint(activity, base) ?: base.withAlpha(TINT_ALPHA)
      } else {
        base.withAlpha(TINT_ALPHA_NO_BLUR)
      }
      window.setBackgroundDrawable(ColorDrawable(if (ColorUtils.calculateLuminance(base) > 0.5) tint else ColorUtils.compositeColors(DARKEN, tint)))
    }

    activity.windowManager.addCrossWindowBlurEnabledListener(activity.mainExecutor, listener)
    activity.lifecycle.addObserver(object : DefaultLifecycleObserver {
      override fun onDestroy(owner: LifecycleOwner) {
        activity.windowManager.removeCrossWindowBlurEnabledListener(listener)
      }
    })
  }

  @ColorInt
  private fun systemPanelTint(activity: Activity, @ColorInt base: Int): Int? {
    val config = Configuration(activity.resources.configuration)
    val night = if (ColorUtils.calculateLuminance(base) > 0.5) Configuration.UI_MODE_NIGHT_NO else Configuration.UI_MODE_NIGHT_YES
    config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
    val system = activity.createConfigurationContext(config)

    fun color(name: String): Int? {
      val id = system.resources.getIdentifier(name, "color", "android")
      if (id == 0) return null
      return try {
        system.getColor(id)
      } catch (e: Resources.NotFoundException) {
        null
      }
    }

    val scrim = color("shade_panel_scrim") ?: return null
    val below = color("shade_panel_bg") ?: return null
    val above = color("shade_panel_fg") ?: return null
    return ColorUtils.compositeColors(above, ColorUtils.compositeColors(below, scrim)).toGrey()
  }

  /** Same lightness and alpha without the hue: some phones (ColorOS) tint their panels blue even over a grey wallpaper. */
  @ColorInt
  private fun Int.toGrey(): Int {
    val lab = DoubleArray(3)
    ColorUtils.colorToLAB(this, lab)
    return ColorUtils.setAlphaComponent(ColorUtils.LABToColor(lab[0], 0.0, 0.0), Color.alpha(this))
  }

  @ColorInt
  private fun Int.withAlpha(alpha: Float): Int = ColorUtils.setAlphaComponent(this, (alpha * 255).toInt())
}

/** [Material3OnScrollHelper] for bars that sit on the glass: always clear, because the content fades out under them. */
class GlassOnScrollHelper(
  activity: FragmentActivity,
  setChatFolderColor: (Int) -> Unit = {},
  onSetToolbarColor: (Int) -> Unit = {},
  views: List<android.view.View> = emptyList(),
  lifecycleOwner: LifecycleOwner
) : Material3OnScrollHelper(
  activity = activity,
  setChatFolderColor = setChatFolderColor,
  onSetToolbarColor = onSetToolbarColor,
  views = views,
  lifecycleOwner = lifecycleOwner
) {
  override val activeColorSet: ColorSet
    get() = ColorSet(toolbarColorRes = R.color.glass_clear, chatFolderColorRes = R.color.glass_chip)

  override val inactiveColorSet: ColorSet
    get() = ColorSet(toolbarColorRes = R.color.glass_clear, chatFolderColorRes = R.color.glass_chip)
}
