package org.thoughtcrime.securesms.glass

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.os.Build
import android.text.Layout
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.SuggestionSpan
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.view.inputmethod.BaseInputConnection
import android.widget.TextView
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import org.signal.core.ui.util.ViewUtil
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.conversation.v2.items.ChatColorsDrawable
import org.thoughtcrime.securesms.conversation.v2.items.InteractiveConversationElement
import kotlin.math.max
import kotlin.math.min

/**
 * Fork only: draws the messages that are on their way to their place in the chat, above everything else on the screen.
 *
 * - A text that is sent stays where it was typed, gets a bubble around it, and glides out of the message box.
 * - The typing bubble stretches into the message that it announced.
 *
 * The real message is in the chat from the start, only invisible until its double has arrived. [ChatItemAnimator] runs
 * the clock, so that the messages that make room move in step with this.
 */
@SuppressLint("ViewConstructor")
class MessageFlight(
  context: Context,
  private val list: RecyclerView,
  sentColors: () -> ChatColorsDrawable.ChatColorsData,
  private val listShift: () -> Float
) : View(context) {

  /** Where a flight starts, in the coordinates of this view. */
  private sealed interface Origin {
    val bubble: RectF
  }

  /** The text in the message box. */
  private class Box(
    override val bubble: RectF,
    val field: TextView,
    val text: String,
    val layout: Layout,
    val textAt: PointF
  ) : Origin {
    private val textColor = layout.paint.color
    private val liftedAt = AnimationUtils.currentAnimationTimeMillis()

    /** Large emojis have no bubble. */
    val hasBubble = text.any { it.isLetterOrDigit() }

    /** The bubble starts to show at once, while the message is still being saved. */
    val bubbleAlpha: Float
      get() = ramp((AnimationUtils.currentAnimationTimeMillis() - liftedAt) / 1000f, BUBBLE_IN)

    /** The color of the text, which stays readable while the bubble around it appears. */
    fun textColor(inBubble: Int): Int = if (hasBubble) ColorUtils.blendARGB(textColor, inBubble, bubbleAlpha) else textColor
  }

  /** The typing bubble. */
  private class Typing(
    override val bubble: RectF,
    val row: View,
    val dots: View,
    val dotsAt: PointF,
    val hasAvatar: Boolean
  ) : Origin

  private class Flight(val origin: Origin, val holder: RecyclerView.ViewHolder) {
    val element = holder as InteractiveConversationElement
    val bubble: View = element.bubbleView
    val body: TextView? = bubble.findViewById<TextView?>(R.id.conversation_item_body)

    var start = 0L
    var seconds = 0f

    /** The parts of the text that each go their own way, or nothing if the text is not the same in both places. */
    val pieces: List<Piece> by lazy(LazyThreadSafetyMode.NONE) {
      val from = (origin as? Box)?.layout
      val to = body?.layout
      if (from == null || to == null) emptyList() else findPieces(from, to)
    }
  }

  /** Some words that are next to each other in the message box as well as in the bubble. */
  private class Piece(val fromX: Float, val fromBaseline: Float, val area: RectF, val baseline: Float)

  private val sentBubble = ChatColorsDrawable(sentColors)

  private var waiting: Box? = null
  private val flights = mutableListOf<Flight>()

  private val path = Path()
  private val rect = RectF()
  private val target = RectF()
  private val radii = FloatArray(8)
  private val location = IntArray(2)
  private val ownLocation = IntArray(2)
  private val cachedListAt = PointF()

  private val padding = resources.getDimensionPixelSize(R.dimen.message_bubble_horizontal_padding).toFloat()
  private val sentTextColor = ContextCompat.getColor(context, R.color.conversation_item_sent_text_primary_color)
  private val boxRadius = ViewUtil.dpToPx(context, BOX_RADIUS_DP).toFloat()
  private val giveUp = Runnable { land() }

  init {
    isClickable = false
    importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
  }

  /** Call when the text in [field] is sent, before it is cleared. It stays visible at its place until [take]. */
  fun lift(field: TextView, box: View) {
    land()

    val layout = field.layout ?: return
    if (Build.VERSION.SDK_INT < 29 || !ValueAnimator.areAnimatorsEnabled() || field.text.isBlank() || layout.lineCount > MOST_LINES) return

    val text = SpannableString(field.text)
    BaseInputConnection.removeComposingSpans(text)
    text.getSpans(0, text.length, SuggestionSpan::class.java).forEach { text.removeSpan(it) }

    val copy = StaticLayout.Builder.obtain(text, 0, text.length, TextPaint(layout.paint), layout.width)
      .setLineSpacing(layout.spacingAdd, layout.spacingMultiplier)
      .setIncludePad(field.includeFontPadding)
      .setBreakStrategy(field.breakStrategy)
      .setHyphenationFrequency(field.hyphenationFrequency)
      .setUseLineSpacingFromFallbacks(field.isFallbackLineSpacing)
      .build()

    val at = locate(field)
    at.offset((field.totalPaddingLeft - field.scrollX).toFloat(), (field.totalPaddingTop - field.scrollY).toFloat())

    val left = (0 until copy.lineCount).minOf { copy.getLineLeft(it) }
    val right = (0 until copy.lineCount).maxOf { copy.getLineRight(it) }
    val boxAt = locate(box)

    waiting = Box(
      bubble = RectF(at.x + left - padding, boxAt.y, at.x + right + padding, boxAt.y + box.height),
      field = field,
      text = text.toString().trim(),
      layout = copy,
      textAt = at
    )
    field.alpha = 0f
    postDelayed(giveUp, LONGEST_WAIT_MILLIS)
    invalidate()
  }

  /** Whether [holder], which just came into the chat, is the text that was sent. If so, it flies from now on. */
  fun take(holder: RecyclerView.ViewHolder): Boolean {
    if (flights.any { it.holder === holder }) return true

    val box = waiting ?: return false
    val message = (holder as? InteractiveConversationElement)?.conversationMessage?.messageRecord ?: return false
    if (!canFly(holder) || !message.isOutgoing || message.body.trim() != box.text) return false

    removeCallbacks(giveUp)
    waiting = null
    depart(Flight(box, holder))
    return true
  }

  /** Makes the typing bubble in [row], whose top was at [rowTop] in the list, turn into [holder]. */
  fun morph(row: View, rowTop: Float, holder: RecyclerView.ViewHolder): Boolean {
    if (flights.any { it.holder === holder }) return true

    val card = row.findViewById<View?>(R.id.indicator_card)
    val dots = row.findViewById<View?>(R.id.typing_indicator)
    if (card == null || dots == null || !canFly(holder)) return false

    val listAt = locate(list, withTranslation = false)
    val left = listAt.x + row.left + card.left
    val top = listAt.y + rowTop + card.top

    flights.filter { (it.origin as? Typing)?.row === row }.forEach { arrive(it) }
    depart(
      Flight(
        Typing(
          bubble = RectF(left, top, left + card.width, top + card.height),
          row = row,
          dots = dots,
          dotsAt = PointF(dots.left.toFloat(), dots.top.toFloat()),
          hasAvatar = row.findViewById<View?>(R.id.typing_avatar_1)?.isVisible == true
        ),
        holder
      )
    )
    return true
  }

  private fun canFly(holder: RecyclerView.ViewHolder): Boolean {
    val bubble = (holder as? InteractiveConversationElement)?.bubbleView
    return Build.VERSION.SDK_INT >= 29 &&
      bubble?.background is ChatColorsDrawable &&
      bubble.parent === holder.itemView &&
      holder.itemView.height < list.height * TALLEST_PART
  }

  @SuppressLint("NewApi")
  private fun depart(flight: Flight) {
    flights += flight
    flight.holder.itemView.transitionAlpha = 0f
    (flight.origin as? Typing)?.row?.transitionAlpha = 0f
    invalidate()
  }

  /** @return Whether [holder] is still on its way. */
  fun isFlying(holder: RecyclerView.ViewHolder): Boolean = flights.any { it.holder === holder }

  fun onFrame(nanos: Long) {
    if (flights.isEmpty()) return

    var i = flights.size - 1
    while (i >= 0) {
      val flight = flights[i]
      if (flight.start == 0L) flight.start = nanos
      flight.seconds = (nanos - flight.start) / 1e9f

      (flight.origin as? Box)?.field?.let { if (waiting == null) it.alpha = max(it.alpha, ramp(flight.seconds, FIELD_IN)) }
      if (flight.seconds >= DURATION) arrive(flight)
      i--
    }
    invalidate()
  }

  fun cancel(holder: RecyclerView.ViewHolder) {
    flights.filter { it.holder === holder }.forEach { arrive(it) }
  }

  @SuppressLint("NewApi")
  private fun arrive(flight: Flight) {
    flights -= flight
    flight.holder.itemView.transitionAlpha = 1f
    when (val origin = flight.origin) {
      is Typing -> origin.row.transitionAlpha = 1f
      is Box -> if (waiting == null) origin.field.alpha = 1f
    }
    invalidate()
  }

  /** The text that was sent did not come into the chat, or not as something that can fly. */
  fun land() {
    removeCallbacks(giveUp)
    waiting?.field?.alpha = 1f
    waiting = null
    invalidate()
  }

  override fun onDetachedFromWindow() {
    super.onDetachedFromWindow()
    land()
    flights.toList().forEach { arrive(it) }
  }

  override fun onDraw(canvas: Canvas) {
    if (Build.VERSION.SDK_INT < 29) return

    val hasWork = waiting != null || flights.isNotEmpty()
    if (!hasWork) return

    locateInto(list, cachedListAt, withTranslation = false)

    waiting?.let { box ->
      if (box.hasBubble) {
        path.rewind()
        path.addRoundRect(box.bubble, boxRadius, boxRadius, Path.Direction.CW)
        sentBubble.drawShape(canvas, path, box.bubbleAlpha, cachedListAt.x, cachedListAt.y)
      }
      canvas.withClip(box.bubble) {
        box.layout.paint.color = box.textColor(sentTextColor)
        withTranslation(box.textAt.x, box.textAt.y) { box.layout.draw(this) }
      }
      if (box.bubbleAlpha < 1f) postInvalidateOnAnimation()
    }

    for (i in 0 until flights.size) {
      draw(canvas, flights[i], cachedListAt)
    }
  }

  @RequiresApi(29)
  private fun draw(canvas: Canvas, flight: Flight, listAt: PointF) {
    val item = flight.holder.itemView
    val bubble = flight.bubble
    val colors = bubble.background as? ChatColorsDrawable ?: return
    val from = flight.origin.bubble
    val seconds = flight.seconds

    // Sideways is faster than up, which bends the way there into an arc.
    val across = ease(seconds, SPEED_ACROSS)
    val up = ease(seconds, ChatSlide.STIFFNESS.toFloat())

    val itemX = listAt.x + item.left
    val itemY = listAt.y + listShift() + item.top + item.translationY
    target.set(itemX + bubble.left, itemY + bubble.top, itemX + bubble.right, itemY + bubble.bottom)

    rect.set(
      lerp(from.left, target.left, across),
      lerp(from.top, target.top, up),
      lerp(from.right, target.right, across),
      lerp(from.bottom, target.bottom, up)
    )

    val fromRadius = min(boxRadius, from.height() / 2)
    for (i in radii.indices) {
      radii[i] = min(lerp(fromRadius, colors.cornerRadii[i], up), rect.height() / 2)
    }
    path.rewind()
    path.addRoundRect(rect, radii, Path.Direction.CW)

    val color = (flight.origin as? Box)?.bubbleAlpha ?: 1f
    colors.drawShape(canvas, path, color, listAt.x, listAt.y)

    canvas.withClip(path) {
      when (val origin = flight.origin) {
        is Box -> drawSentText(this, flight, origin, across, up)
        is Typing -> drawReceivedText(this, flight, origin)
      }
    }

    drawSurroundings(canvas, flight)
  }

  private fun drawSentText(canvas: Canvas, flight: Flight, origin: Box, across: Float, up: Float) {
    val body = flight.body ?: return drawContents(canvas, flight, rect.left, rect.top, ramp(flight.seconds, TEXT_CHANGE))
    val to = body.layout ?: return

    // The first line is the anchor.
    val inBubbleX = body.left + body.totalPaddingLeft + to.getLineLeft(0)
    val inBubbleY = body.top + body.totalPaddingTop + to.getLineBaseline(0)
    val inBoxX = origin.textAt.x + origin.layout.getLineLeft(0)
    val inBoxY = origin.textAt.y + origin.layout.getLineBaseline(0)

    val x = lerp(inBoxX, target.left + inBubbleX, across)
    val y = lerp(inBoxY, target.top + inBubbleY, up)

    if (flight.pieces.isNotEmpty()) {
      // The lines find their new shape early on, and then all of it moves as one.
      val anchor = flight.pieces.first()
      val reflow = ease(flight.seconds, SPEED_REFLOW)
      for (piece in flight.pieces) {
        val pieceX = x + lerp(piece.fromX - anchor.fromX, piece.area.left - anchor.area.left, reflow)
        val pieceY = y + lerp(piece.fromBaseline - anchor.fromBaseline, piece.baseline - anchor.baseline, reflow)

        canvas.withTranslation(pieceX - piece.area.left, pieceY - piece.baseline) {
          withClip(piece.area) {
            if (origin.bubbleAlpha < 1f) {
              // The view would draw it in its final color.
              to.paint.color = origin.textColor(body.currentTextColor)
              to.draw(this)
              to.paint.color = body.currentTextColor
            } else {
              withTranslation(-body.totalPaddingLeft.toFloat(), -body.totalPaddingTop.toFloat()) { body.draw(this) }
            }
          }
        }
      }
      return
    }

    val change = ramp(flight.seconds, TEXT_CHANGE)

    if (change < 1f) {
      canvas.withAlpha(1f - change) {
        withTranslation(x - origin.layout.getLineLeft(0), y - origin.layout.getLineBaseline(0)) { origin.layout.draw(this) }
      }
    }
    drawContents(canvas, flight, x - inBubbleX, y - inBubbleY, change)
  }

  private fun drawReceivedText(canvas: Canvas, flight: Flight, origin: Typing) {
    val dots = 1f - ramp(flight.seconds, DOTS_OUT)
    if (dots > 0f) {
      canvas.withAlpha(dots) {
        withTranslation(rect.left + origin.dotsAt.x, rect.top + origin.dotsAt.y) { origin.dots.draw(this) }
      }
    }
    drawContents(canvas, flight, rect.left, rect.top, ramp(flight.seconds - DOTS_OUT / 2, TEXT_CHANGE))
  }

  private fun drawContents(canvas: Canvas, flight: Flight, x: Float, y: Float, alpha: Float) {
    if (alpha <= 0f) return
    canvas.withAlpha(alpha) {
      for (child in (flight.bubble as? ViewGroup)?.children ?: return@withAlpha) {
        if (child.isVisible) {
          withTranslation(x + child.left, y + child.top) { child.draw(this) }
        }
      }
    }
  }

  /** The time, the check marks and the sender's picture. They hold on to the corner of the bubble that they belong to. */
  private fun drawSurroundings(canvas: Canvas, flight: Flight) {
    val item = flight.holder.itemView as? ViewGroup ?: return
    val bubble = flight.bubble
    val isAtEnd = item.width - bubble.right < bubble.left
    val x = if (isAtEnd) rect.right - bubble.right else rect.left - bubble.left
    val y = rect.bottom - bubble.bottom
    val alpha = ramp(flight.seconds - SURROUNDINGS_DELAY, SURROUNDINGS_IN)
    val picture = flight.element.contactPhotoHolderView

    for (child in item.children) {
      if (child === bubble || !child.isVisible || child.width == 0) continue

      val isKnown = child === picture && (flight.origin as? Typing)?.hasAvatar == true
      val childAlpha = child.alpha * if (isKnown) 1f else alpha
      if (childAlpha <= 0f) continue

      canvas.withTranslation(x + child.left, y + child.top + child.translationY) {
        withAlpha(childAlpha, child.width, child.height) { child.draw(this) }
      }
    }
  }

  private fun locate(view: View, withTranslation: Boolean = true): PointF {
    val out = PointF()
    locateInto(view, out, withTranslation)
    return out
  }

  private fun locateInto(view: View, out: PointF, withTranslation: Boolean = true) {
    view.getLocationInWindow(location)
    getLocationInWindow(ownLocation)
    val y = (location[1] - ownLocation[1]).toFloat()
    out.set((location[0] - ownLocation[0]).toFloat(), if (withTranslation) y else y - view.translationY)
  }

  private inline fun Canvas.withAlpha(alpha: Float, width: Int = -1, height: Int = -1, block: Canvas.() -> Unit) {
    if (alpha >= 1f) {
      block()
      return
    }

    val count = if (width < 0) {
      saveLayerAlpha(rect, (alpha * 255).toInt())
    } else {
      saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), (alpha * 255).toInt())
    }
    block()
    restoreToCount(count)
  }

  companion object {
    private const val DURATION = 0.45f
    private const val SPEED_ACROSS = 34f
    private const val SPEED_REFLOW = 55f

    private const val BUBBLE_IN = 0.09f
    private const val TEXT_CHANGE = 0.12f
    private const val DOTS_OUT = 0.09f
    private const val FIELD_IN = 0.12f
    private const val SURROUNDINGS_DELAY = 0.08f
    private const val SURROUNDINGS_IN = 0.15f

    private const val BOX_RADIUS_DP = 24
    private const val MOST_LINES = 12
    private const val TALLEST_PART = 0.6f
    private const val LONGEST_WAIT_MILLIS = 400L

    /** The text breaks into lines at other words in the bubble than in the message box, which is less wide. */
    private fun findPieces(from: Layout, to: Layout): List<Piece> {
      if (from.text.toString() != to.text.toString()) return emptyList()
      if ((0 until to.lineCount).any { to.getParagraphDirection(it) != Layout.DIR_LEFT_TO_RIGHT }) return emptyList()

      val starts = (0 until from.lineCount).map { from.getLineStart(it) } + (0 until to.lineCount).map { to.getLineStart(it) }
      val bounds = starts.distinct().sorted() + to.text.length
      return bounds.zipWithNext { start, end ->
        val fromLine = from.getLineForOffset(start)
        val toLine = to.getLineForOffset(start)
        val left = to.getPrimaryHorizontal(start)
        val right = if (end >= to.getLineEnd(toLine)) max(left, to.getLineRight(toLine)) else to.getPrimaryHorizontal(end)

        Piece(
          fromX = from.getPrimaryHorizontal(start),
          fromBaseline = from.getLineBaseline(fromLine).toFloat(),
          area = RectF(left - 1, to.getLineTop(toLine).toFloat(), right + 1, to.getLineBottom(toLine).toFloat()),
          baseline = to.getLineBaseline(toLine).toFloat()
        )
      }
    }

    private fun ease(seconds: Float, speed: Float): Float = if (seconds >= DURATION) 1f else ChatSlide.ease(seconds, speed)

    private fun ramp(seconds: Float, duration: Float): Float {
      val x = (seconds / duration).coerceIn(0f, 1f)
      return x * x * (3 - 2 * x)
    }

    private fun lerp(from: Float, to: Float, progress: Float): Float = from + (to - from) * progress
  }
}
