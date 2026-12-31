package org.thoughtcrime.securesms.glass

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.os.Build
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.appcompat.widget.ActionMenuView
import androidx.appcompat.widget.SearchView
import androidx.appcompat.widget.Toolbar
import androidx.core.content.ContextCompat
import androidx.core.graphics.withClip
import androidx.core.graphics.withSave
import androidx.core.view.isVisible
import org.signal.core.ui.util.ViewUtil
import org.thoughtcrime.securesms.R
import kotlin.math.ceil

/**
 * Fork only: the view version of [GlassBackdrop]. Holds the content that scrolls behind the frosted pieces of a screen
 * made of views, and lets those pieces, set up with [frost], show it blurred.
 *
 * A piece erases the sharp content under it before drawing the blurred copy, down to the chat's background or wallpaper.
 * The parent therefore has to draw into a layer of its own, with this as its first child, which [onAttachedToWindow]
 * sets up.
 */
class GlassBackdropLayout @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

  /** How far the parent goes on below this view. The content is drawn there too, under the message box. */
  var spaceBelow: Int = 0
    private set

  private val backdrop: Backdrop? = if (Build.VERSION.SDK_INT >= 31) Backdrop(ViewUtil.dpToPx(context, BLUR_RADIUS_DP).toFloat()) else null
  private val panes = mutableListOf<View>()
  private val fadePaint = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }

  private val topFadePx = ViewUtil.dpToPx(context, TOP_FADE_DP).toFloat()
  private var topFadeShader: LinearGradient? = null
  private var bottomFadeShader: LinearGradient? = null
  private var cachedFadeHeight = -1
  private var cachedFadeSpaceBelow = -1

  init {
    clipChildren = false
  }

  /** Makes [view] a frosted piece of glass. */
  fun frost(view: View, radius: Float = PANE_RADIUS_DP) {
    view.background = GlassPaneDrawable(view, ViewUtil.dpToPx(context, radius.toInt()).toFloat())
    if (view !in panes) {
      panes += view
    }
  }

  /** Splits [toolbar] into floating pieces: the back button, the buttons at the end, and the search field. */
  fun frostToolbar(toolbar: Toolbar) {
    for (i in 0 until toolbar.childCount) {
      frostToolbarChild(toolbar.getChildAt(i))
    }

    toolbar.setOnHierarchyChangeListener(object : OnHierarchyChangeListener {
      override fun onChildViewAdded(parent: View, child: View) = frostToolbarChild(child)
      override fun onChildViewRemoved(parent: View, child: View) {
        panes.remove(child)
      }
    })
  }

  private fun frostToolbarChild(child: View) {
    val size = ViewUtil.dpToPx(context, PANE_SIZE_DP)

    when (child) {
      is ImageButton -> {
        child.updateSize(size, size)
        child.minimumWidth = 0
        child.setPadding(0, 0, 0, 0)
        child.scaleType = ImageView.ScaleType.CENTER
        child.foreground = ContextCompat.getDrawable(context, R.drawable.glass_pane_ripple)
      }

      is ActionMenuView -> child.updateSize(ViewGroup.LayoutParams.WRAP_CONTENT, size)
      is SearchView -> {
        child.updateSize(ViewGroup.LayoutParams.WRAP_CONTENT, size)
        (child.layoutParams as? ViewGroup.MarginLayoutParams)?.marginStart = ViewUtil.dpToPx(context, SEARCH_GAP_DP)
        // The line under the text.
        child.findViewById<View>(androidx.appcompat.R.id.search_plate)?.background = null
      }
      else -> return
    }

    frost(child)
  }

  private fun View.updateSize(width: Int, height: Int) {
    val params = layoutParams ?: return
    params.width = width
    params.height = height
  }

  override fun onAttachedToWindow() {
    super.onAttachedToWindow()
    (parent as? View)?.setLayerType(View.LAYER_TYPE_HARDWARE, null)
  }

  override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
    spaceBelow = maxOf(0, ((parent as? View)?.height ?: bottom) - bottom)
    super.onLayout(changed, left, top, right, bottom)
    refreshPanes()
  }

  override fun onDescendantInvalidated(child: View, target: View) {
    super.onDescendantInvalidated(child, target)
    refreshPanes()
  }

  private fun refreshPanes() {
    for (i in panes.indices) {
      val pane = panes[i]
      if (pane.isVisible && pane.isAttachedToWindow) {
        pane.invalidate()
      }
    }
  }

  override fun dispatchDraw(canvas: Canvas) {
    val totalHeight = height + spaceBelow

    if (Build.VERSION.SDK_INT >= 31 && backdrop != null && canvas.isHardwareAccelerated && width > 0 && totalHeight > 0) {
      backdrop.record(width, totalHeight) { super.dispatchDraw(it) }
      canvas.drawRenderNode(backdrop.content)
    } else {
      super.dispatchDraw(canvas)
    }

    if (canvas.isHardwareAccelerated && width > 0 && totalHeight > 0) {
      ensureFadeShaders(totalHeight)
      fadePaint.shader = topFadeShader
      canvas.drawRect(0f, 0f, width.toFloat(), topFadePx, fadePaint)
      if (spaceBelow > 0) {
        fadePaint.shader = bottomFadeShader
        val solidY = totalHeight - spaceBelow * BOTTOM_FADE
        canvas.drawRect(0f, solidY, width.toFloat(), totalHeight.toFloat(), fadePaint)
      }
    }
  }

  private fun ensureFadeShaders(totalHeight: Int) {
    if (topFadeShader == null) {
      topFadeShader = LinearGradient(0f, 0f, 0f, topFadePx, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
    }
    if (spaceBelow > 0 && (bottomFadeShader == null || cachedFadeHeight != totalHeight || cachedFadeSpaceBelow != spaceBelow)) {
      cachedFadeHeight = totalHeight
      cachedFadeSpaceBelow = spaceBelow
      val gone = totalHeight.toFloat()
      val solid = totalHeight - spaceBelow * BOTTOM_FADE
      bottomFadeShader = LinearGradient(0f, gone, 0f, solid, Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
    }
  }

  @RequiresApi(31)
  private class Backdrop(blurRadiusPx: Float) {
    val content = RenderNode("glass content")
    val blurred = RenderNode("glass blurred").apply {
      val scaledRadius = blurRadiusPx * BLUR_SCALE
      setRenderEffect(RenderEffect.createBlurEffect(scaledRadius, scaledRadius, Shader.TileMode.CLAMP))
    }

    inline fun record(width: Int, height: Int, draw: (Canvas) -> Unit) {
      content.setPosition(0, 0, width, height)
      val canvas = content.beginRecording(width, height)
      try {
        draw(canvas)
      } finally {
        content.endRecording()
      }

      // Downscale once and run a single GPU blur shared by every glass pane on screen.
      val scaledW = ceil(width * BLUR_SCALE).toInt().coerceAtLeast(1)
      val scaledH = ceil(height * BLUR_SCALE).toInt().coerceAtLeast(1)
      blurred.setPosition(0, 0, scaledW, scaledH)
      val blurCanvas = blurred.beginRecording(scaledW, scaledH)
      try {
        blurCanvas.scale(BLUR_SCALE, BLUR_SCALE)
        blurCanvas.drawRenderNode(content)
      } finally {
        blurred.endRecording()
      }
    }
  }

  private inner class GlassPaneDrawable(private val pane: View, private val radius: Float) : Drawable() {
    /** How far the pane reaches above its view, while it shrinks to it. */
    var extraTop = 0f

    private val path = Path()
    private val rect = RectF()
    private val paneLocation = IntArray(2)
    private val contentLocation = IntArray(2)

    private val erasePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
      style = Paint.Style.STROKE
      strokeWidth = ViewUtil.dpToPx(context, 2).toFloat()
      color = ContextCompat.getColor(context, R.color.glass_line)
    }

    private val tint = ContextCompat.getColor(context, R.color.glass_pane_chat)
    private val tintWithoutBlur = ContextCompat.getColor(context, R.color.glass_pane_no_blur)

    override fun draw(canvas: Canvas) {
      if (bounds.isEmpty) return

      rect.set(bounds)
      rect.top -= extraTop
      path.rewind()
      path.addRoundRect(rect, radius, radius, Path.Direction.CW)

      val blurred = Build.VERSION.SDK_INT >= 31 && drawBlur(canvas)

      tintPaint.color = if (blurred) tint else tintWithoutBlur
      canvas.drawPath(path, tintPaint)
      // Half of the stroke is clipped away, which leaves a crisp line on the inside of the edge.
      canvas.withClip(path) { drawPath(path, linePaint) }
    }

    @RequiresApi(31)
    private fun drawBlur(canvas: Canvas): Boolean {
      val blurredNode = backdrop?.blurred ?: return false
      if (!canvas.isHardwareAccelerated || !blurredNode.hasDisplayList()) return false

      pane.getLocationInWindow(paneLocation)
      this@GlassBackdropLayout.getLocationInWindow(contentLocation)

      canvas.drawPath(path, erasePaint)
      canvas.withSave {
        clipPath(path)
        translate(
          (contentLocation[0] - paneLocation[0]).toFloat(),
          (contentLocation[1] - paneLocation[1]).toFloat()
        )
        scale(INV_BLUR_SCALE, INV_BLUR_SCALE)
        drawRenderNode(blurredNode)
      }
      return true
    }

    override fun getOutline(outline: Outline) {
      outline.setRoundRect(bounds, radius)
      outline.alpha = 0f
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(colorFilter: ColorFilter?) = Unit

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
  }

  companion object {
    /** Draws a frosted [view] that just became [pixels] less tall as it was, and shrinks it to its new height from there. */
    @JvmStatic
    fun shrinkPane(view: View, pixels: Int) {
      val pane = view.background as? GlassPaneDrawable ?: return
      if (pixels <= 0) return

      pane.extraTop = pixels.toFloat()
      ValueAnimator.ofFloat(pixels.toFloat(), 0f).apply {
        duration = ChatSlide.DURATION
        interpolator = ChatSlide.INTERPOLATOR
        addUpdateListener {
          pane.extraTop = it.animatedValue as Float
          view.invalidate()
        }
        start()
      }
    }

    const val PANE_SIZE_DP = 52
    const val PANE_RADIUS_DP = 26f

    private const val SEARCH_GAP_DP = 8
    private const val BLUR_RADIUS_DP = 24
    private const val BLUR_SCALE = 0.25f
    private const val INV_BLUR_SCALE = 1f / BLUR_SCALE
    private const val TOP_FADE_DP = 36

    /** The part of the space below that the content fades out in. */
    private const val BOTTOM_FADE = 0.55f
  }
}
