package org.thoughtcrime.securesms.glass

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderNode
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.view.PixelCopy
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import org.signal.core.ui.compose.DropdownMenus
import org.signal.core.util.logging.Log
import org.thoughtcrime.securesms.R
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Fork only: the frosted background of a menu, see [FrostedGlass].
 *
 * A menu is a window of its own, which cannot see what the one below it draws. So this takes a small picture of that
 * window when the menu opens, and blurs the part that is behind the menu. Nothing moves there while the menu is open.
 *
 * @param anchor The view the menu belongs to. Without it that is taken to be in the activity, for menus made from a style.
 * @param dark Whether the menu is dark, when that is not the same as in the rest of the app.
 */
open class GlassMenuDrawable @JvmOverloads constructor(
  private val anchor: View? = null,
  private val dark: Boolean? = null
) : Drawable() {

  private var glass: FrostedGlass? = null
  private var behind: Bitmap? = null
  private val behindArea = RectF()
  private var radius = 0f

  private val node: RenderNode? = if (Build.VERSION.SDK_INT >= 31) menuNode() else null
  private val drawnRect = RectF()
  private val drawnLocation = IntArray(2)

  private val rect = RectF()
  private val path = Path()
  private val location = IntArray(2)
  private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)

  @RequiresApi(31)
  private fun menuNode() = RenderNode("glass menu")

  override fun draw(canvas: Canvas) {
    (callback as? View)?.let { draw(canvas, it) }
  }

  /** Draws the menu for [view], which has it all over. */
  fun draw(canvas: Canvas, view: View) {
    if (bounds.isEmpty) return

    val glass = glass ?: prepare(view)
    rect.set(bounds)
    path.rewind()
    path.addRoundRect(rect, radius, radius, Path.Direction.CW)
    glass.drawShadow(canvas, rect, radius, path)

    if (Build.VERSION.SDK_INT < 31 || !drawBlur(canvas, view, glass)) {
      glass.drawWithoutBlur(canvas, rect, radius, solid = true)
    }
  }

  private fun prepare(view: View): FrostedGlass {
    val glass = FrostedGlass(themed(view.context), material = FrostedGlass.Material.MENU)
    this.glass = glass
    radius = view.resources.getDimension(R.dimen.signal_context_menu_corner_radius)

    if (Build.VERSION.SDK_INT >= 31 && glass.canBlur) {
      val activity = (anchor ?: view).context.findActivity()
      val window = activity?.window?.peekDecorView()
      // In a dialog the activity is not what is behind the menu.
      if (window != null && (anchor == null || anchor.rootView === window)) {
        behind = takePicture(activity, window)
      }
    }
    return glass
  }

  private fun themed(context: Context): Context {
    val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    if (dark == null || dark == night) return context

    val configuration = Configuration(context.resources.configuration)
    configuration.uiMode = (configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or (if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO)
    return context.createConfigurationContext(configuration)
  }

  @RequiresApi(31)
  private fun takePicture(activity: Activity, window: View): Bitmap? {
    if (window.width < PICTURE_SCALE || window.height < PICTURE_SCALE) return null

    val picture = createBitmap(window.width / PICTURE_SCALE, window.height / PICTURE_SCALE)
    val done = CountDownLatch(1)
    var result = PixelCopy.ERROR_UNKNOWN
    try {
      PixelCopy.request(activity.window, picture, { result = it; done.countDown() }, pictureHandler)
    } catch (e: IllegalArgumentException) {
      Log.w(TAG, "Nothing on the screen to take a picture of.", e)
      return null
    }

    // The menu cannot be drawn without it. This is a few milliseconds, once.
    if (!done.await(PICTURE_TIMEOUT_MS, TimeUnit.MILLISECONDS) || result != PixelCopy.SUCCESS) {
      Log.w(TAG, "No picture for the menu, result $result.")
      return null
    }

    window.getLocationOnScreen(location)
    behindArea.set(location[0].toFloat(), location[1].toFloat(), (location[0] + window.width).toFloat(), (location[1] + window.height).toFloat())
    return picture
  }

  @RequiresApi(31)
  private fun drawBlur(canvas: Canvas, view: View, glass: FrostedGlass): Boolean {
    val picture = behind ?: return false
    if (node == null || !canvas.isHardwareAccelerated) return false

    view.getLocationOnScreen(location)
    if (drawnRect != rect || !drawnLocation.contentEquals(location) || !node.hasDisplayList()) {
      drawnRect.set(rect)
      location.copyInto(drawnLocation)

      val margin = glass.margin
      val width = bounds.width() + margin * 2
      val height = bounds.height() + margin * 2
      node.setPosition(bounds.left - margin, bounds.top - margin, bounds.right + margin, bounds.bottom + margin)
      node.setRenderEffect(glass.effect(margin.toFloat(), margin.toFloat(), rect.width(), rect.height(), radius))

      val recording = node.beginRecording(width, height)
      try {
        recording.translate(margin - rect.left - location[0], margin - rect.top - location[1])
        recording.drawBitmap(picture, null, behindArea, picturePaint)
      } finally {
        node.endRecording()
      }
    }

    if (glass.isEffectComplete) {
      canvas.drawRenderNode(node)
    } else {
      canvas.withClip(path) { drawRenderNode(node) }
      glass.drawOverBlur(canvas, rect, radius)
    }
    return true
  }

  override fun getOutline(outline: Outline) {
    outline.setRoundRect(Rect(bounds), radius)
    // It has a shadow of its own.
    outline.alpha = 0f
  }

  override fun setAlpha(alpha: Int) = Unit
  override fun setColorFilter(colorFilter: ColorFilter?) = Unit

  @Deprecated("Deprecated in Java")
  override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

  /** For the menus behind the three dots, which have no padding of their own. Named in glass_overflow_menu.xml. */
  class Overflow : GlassMenuDrawable() {
    override fun getPadding(padding: Rect): Boolean {
      val space = (VERTICAL_PADDING_DP * Resources.getSystem().displayMetrics.density).toInt()
      padding.set(0, space, 0, space)
      return true
    }
  }

  companion object {
    /** Gives the menus made with Compose this background, which are in modules that do not know it. */
    @JvmStatic
    fun useInCompose() {
      DropdownMenus.glass = { anchor, dark -> glassMenu(anchor, dark) }
    }

    private val TAG = Log.tag(GlassMenuDrawable::class.java)

    const val VERTICAL_PADDING_DP = 8

    /** It gets blurred, so it can be small. */
    private const val PICTURE_SCALE = 4
    private const val PICTURE_TIMEOUT_MS = 100L

    private val pictureHandler: Handler by lazy { Handler(HandlerThread("glass-menu").apply { start() }.looper) }
  }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
  is Activity -> this
  is ContextWrapper -> baseContext.findActivity()
  else -> null
}

/** The background of a menu made with Compose, in a popup that belongs to [anchor]. */
fun Modifier.glassMenu(anchor: View, dark: Boolean): Modifier = composed {
  val view = LocalView.current
  val drawable = remember(anchor, dark) { GlassMenuDrawable(anchor, dark) }

  drawBehind {
    drawable.setBounds(0, 0, size.width.toInt(), size.height.toInt())
    drawIntoCanvas { drawable.draw(it.nativeCanvas, view) }
  }
}
