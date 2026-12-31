package org.thoughtcrime.securesms.conversation.colors

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.view.View
import androidx.core.graphics.withClip
import androidx.recyclerview.widget.RecyclerView
import org.thoughtcrime.securesms.glass.GlassBackdropLayout

/**
 * Draws the ChatColors color or gradient under each bubble that asks for it. A gradient spans the RecyclerView, so each
 * bubble shows the part of it at its own place on the screen.
 *
 * Fork: Signal fills the whole RecyclerView and cuts the bubbles out of it, which needs an opaque background and an
 * opaque color. On glass there is neither, so the bubbles are painted one by one.
 */
class RecyclerViewColorizer(private val recyclerView: RecyclerView) {

  private var chatColors: ChatColors? = null
  private var cachedGradient: android.graphics.drawable.Drawable? = null

  fun setChatColors(chatColors: ChatColors) {
    this.chatColors = chatColors
    this.cachedGradient = if (chatColors.isGradient()) chatColors.chatBubbleMask else null
    recyclerView.invalidateItemDecorations()
  }

  private val itemDecoration = object : RecyclerView.ItemDecoration() {
    private val colorPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
      outRect.setEmpty()
    }

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
      super.onDraw(c, parent, state)

      val colors = chatColors ?: return
      val gradient = cachedGradient

      if (gradient != null) {
        val spaceBelow = (parent.parent as? GlassBackdropLayout)?.spaceBelow ?: 0
        gradient.setBounds(0, 0, parent.width, parent.height + spaceBelow)
      } else {
        colorPaint.color = colors.asSingleColor()
      }

      for (i in 0 until parent.childCount) {
        val child = parent.getChildAt(i)
        val holder = parent.getChildViewHolder(child)
        if (holder is Colorizable) {
          // A new message fades in, and its bubble with it.
          val layer = if (child.alpha < 1f) {
            c.saveLayerAlpha(
              child.left.toFloat(),
              child.top.toFloat(),
              child.right.toFloat(),
              child.bottom.toFloat(),
              (child.alpha * 255).toInt()
            )
          } else {
            null
          }
          holder.getColorizerProjections(parent).use { list ->
            list.forEach { projection ->
              if (gradient != null) {
                c.withClip(projection.path) { gradient.draw(this) }
              } else {
                c.drawPath(projection.path, colorPaint)
              }
            }
          }
          layer?.let { c.restoreToCount(it) }
        }
      }
    }
  }

  init {
    recyclerView.addItemDecoration(itemDecoration)
  }
}
