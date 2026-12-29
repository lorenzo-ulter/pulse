package org.thoughtcrime.securesms.glass

import android.animation.ValueAnimator
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.view.Choreographer
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import org.signal.core.ui.util.ViewUtil
import org.thoughtcrime.securesms.R
import org.thoughtcrime.securesms.components.ConversationTypingView
import org.thoughtcrime.securesms.conversation.v2.items.InteractiveConversationElement
import kotlin.math.abs
import kotlin.math.min

/**
 * Fork only: moves the messages of a chat like one sheet when some come or go.
 *
 * Every message that stays glides from where it was to its new place. The ones that come and go hold on to their
 * neighbour and move with it while they fade, so a message rises out of the place of the typing bubble that it replaces.
 * If something else changes meanwhile, all of it goes on from where it is, see [ChatSlide]. A message that is sent or that
 * was announced by the typing bubble has a more interesting way to go, see [MessageFlight].
 *
 * @param canAnimate Whether to start anything. What is moving already always gets to finish.
 * @param listShift  How far the whole list is going to be drawn from where it is laid out. A short chat hangs from the
 *                   top of the screen that way, while it is laid out from the bottom.
 */
class ChatItemAnimator(
  private val list: RecyclerView,
  private val flight: MessageFlight,
  private val canAnimate: () -> Boolean,
  private val listShift: () -> Float
) : RecyclerView.ItemAnimator() {

  private enum class Fade { NONE, IN, OUT }

  private class Motion(val holder: RecyclerView.ViewHolder) {
    val slide = ChatSlide()

    /** Where the slide ends, which is only another place than the holder's own for one that leaves. */
    var end = 0f
    var isLeaving = false

    var fade = Fade.NONE
    var fadeFrom = 1f
    var fadeStart = 0L
    var alpha = 1f

    private var popFrom = 1f
    private var popStart = 0L
    private var scale = 1f

    val isDone: Boolean
      get() = slide.isDone && fade == Fade.NONE && (scale == 1f || isLeaving)

    fun startFade(kind: Fade) {
      fade = kind
      fadeFrom = alpha
      fadeStart = 0L
    }

    fun hide() {
      fade = Fade.NONE
      alpha = 0f
    }

    fun show() {
      fade = Fade.NONE
      alpha = 1f
      scale = 1f
    }

    /** Grows out of the corner that its bubble hangs on. */
    fun startPop(from: Float) {
      val item = holder.itemView
      val bubble: View? = holder.element?.bubbleView ?: item.findViewById<View?>(R.id.indicator_card)
      item.pivotX = when {
        bubble == null -> item.width / 2f
        item.width - bubble.right < bubble.left -> bubble.right.toFloat()
        else -> bubble.left.toFloat()
      }
      item.pivotY = (bubble?.bottom ?: item.height).toFloat()
      popFrom = from
      popStart = 0L
      scale = from
    }

    fun onFrame(frameNanos: Long) {
      slide.onFrame(frameNanos)

      if (fade != Fade.NONE) {
        if (fadeStart == 0L) fadeStart = frameNanos
        val target = if (fade == Fade.IN) 1f else 0f
        val duration = if (fade == Fade.IN) FADE_IN_NANOS else FADE_OUT_NANOS
        val progress = min(1f, (frameNanos - fadeStart).toFloat() / duration)
        alpha = fadeFrom + (target - fadeFrom) * progress
        if (progress == 1f) fade = Fade.NONE
      }

      if (scale != 1f) {
        if (popStart == 0L) popStart = frameNanos
        val progress = ChatSlide.ease((frameNanos - popStart) / 1e9f, ChatSlide.STIFFNESS.toFloat())
        scale = if (progress > 0.998f) 1f else popFrom + (1f - popFrom) * progress
      }
    }

    fun apply() {
      holder.itemView.translationY = end + slide.distance
      holder.itemView.alpha = alpha
      holder.itemView.scaleX = scale
      holder.itemView.scaleY = scale
    }
  }

  /** A message that is on the screen before and after a layout, for the others to hold on to. */
  private class Neighbour(val oldTop: Float, val newTop: Float, val growth: Float, val slide: ChatSlide?)

  /** One that came or went in a layout, at [top] in the new or the old one. */
  private class Follower(val motion: Motion, val top: Float, val from: Float, val drawnTop: Float, val isRemoved: Boolean) {
    var isFlying = false
    val messageId: Long? = motion.holder.element?.conversationMessage?.messageRecord?.id
  }

  private class Info : ItemHolderInfo() {
    var listShift = 0f
  }

  private val motions = LinkedHashMap<RecyclerView.ViewHolder, Motion>()

  // Of the layout that is going on.
  private val neighbours = mutableListOf<Neighbour>()
  private val followers = mutableListOf<Follower>()
  private var isBeforeLayout = false

  private val choreographer = Choreographer.getInstance()
  private var isFramePosted = false
  private var isSmooth = false

  // Runs with the frames, except that a late one does not make it skip ahead. That would show as a jump.
  private var clock = 0L
  private var lastFrame = 0L
  private val frameCallback = Choreographer.FrameCallback { onFrame(it) }

  override fun obtainHolderInfo(): ItemHolderInfo = Info()

  override fun recordPreLayoutInformation(state: RecyclerView.State, viewHolder: RecyclerView.ViewHolder, changeFlags: Int, payloads: MutableList<Any>): ItemHolderInfo {
    if (!isBeforeLayout) {
      isBeforeLayout = true
      neighbours.clear()
      followers.clear()
    }

    return super.recordPreLayoutInformation(state, viewHolder, changeFlags, payloads).also {
      it.changeFlags = changeFlags
      (it as Info).listShift = list.translationY
    }
  }

  override fun recordPostLayoutInformation(state: RecyclerView.State, viewHolder: RecyclerView.ViewHolder): ItemHolderInfo {
    isBeforeLayout = false

    return super.recordPostLayoutInformation(state, viewHolder).also {
      (it as Info).listShift = listShift()
    }
  }

  override fun animatePersistence(viewHolder: RecyclerView.ViewHolder, preLayoutInfo: ItemHolderInfo, postLayoutInfo: ItemHolderInfo): Boolean {
    val oldTop = preLayoutInfo.top + preLayoutInfo.shift
    val newTop = postLayoutInfo.top + postLayoutInfo.shift
    val jump = oldTop - newTop
    val growth = (postLayoutInfo.bottom - postLayoutInfo.top) - (preLayoutInfo.bottom - preLayoutInfo.top)

    val running = motions[viewHolder]
    // Further than the screen is tall is another place in the chat, not a message that made room.
    val motion = running ?: if (jump != 0f && abs(jump) < list.height && isAllowed()) Motion(viewHolder) else null

    if (motion != null) {
      if (motion.isLeaving) comeBack(motion)
      motion.slide.add(jump)
      motion.apply()
    }

    neighbours += Neighbour(oldTop, newTop, growth.toFloat(), motion?.slide)
    placeFollowers()

    return keep(viewHolder, motion, isNew = running == null)
  }

  override fun animateChange(oldHolder: RecyclerView.ViewHolder, newHolder: RecyclerView.ViewHolder, preLayoutInfo: ItemHolderInfo, postLayoutInfo: ItemHolderInfo): Boolean {
    if (oldHolder !== newHolder) {
      dispatchAnimationFinished(oldHolder)
    }
    return animatePersistence(newHolder, preLayoutInfo, postLayoutInfo)
  }

  override fun animateAppearance(viewHolder: RecyclerView.ViewHolder, preLayoutInfo: ItemHolderInfo?, postLayoutInfo: ItemHolderInfo): Boolean {
    if (preLayoutInfo != null) {
      return animatePersistence(viewHolder, preLayoutInfo, postLayoutInfo)
    }

    val running = motions[viewHolder]
    val motion = running ?: if (isAllowed()) Motion(viewHolder) else null

    if (motion != null) {
      if (motion.isLeaving) comeBack(motion)
      if (flight.take(viewHolder)) {
        fly(motion)
      } else {
        val top = postLayoutInfo.top + postLayoutInfo.shift
        followers += Follower(motion, top = top, from = 0f, drawnTop = top, isRemoved = false)
        placeFollowers()
      }
    }

    return keep(viewHolder, motion, isNew = running == null)
  }

  override fun animateDisappearance(viewHolder: RecyclerView.ViewHolder, preLayoutInfo: ItemHolderInfo, postLayoutInfo: ItemHolderInfo?): Boolean {
    val running = motions[viewHolder]
    val motion = running ?: if (isAllowed()) Motion(viewHolder) else null

    if (motion != null) {
      motion.isLeaving = true
      followers += Follower(
        motion = motion,
        top = preLayoutInfo.top + preLayoutInfo.shift,
        from = viewHolder.itemView.translationY + preLayoutInfo.shift - listShift(),
        drawnTop = viewHolder.itemView.translationY + preLayoutInfo.top + preLayoutInfo.shift,
        isRemoved = preLayoutInfo.changeFlags and FLAG_REMOVED != 0
      )
      placeFollowers()
    }

    return keep(viewHolder, motion, isNew = running == null)
  }

  /** Each call to animate something has to be answered with one dispatchAnimationFinished, now or at the end. */
  private fun keep(holder: RecyclerView.ViewHolder, motion: Motion?, isNew: Boolean): Boolean {
    if (motion == null || !isNew) {
      dispatchAnimationFinished(holder)
      return false
    }

    motions[holder] = motion
    dispatchAnimationStarted(holder)
    postFrame()
    return true
  }

  private fun comeBack(motion: Motion) {
    motion.isLeaving = false
    motion.slide.add(motion.end)
    motion.end = 0f
    motion.startFade(Fade.IN)
  }

  /**
   * Puts the ones that came and went next to a neighbour. RecyclerView reports them in no particular order, so this
   * happens again for each neighbour that turns up. All of it is before the first frame is drawn.
   */
  private fun placeFollowers() {
    turnTypingIntoMessage()

    for (follower in followers) {
      if (follower.isFlying) continue
      val motion = follower.motion
      val isReplaced = followers.any { it !== follower && it.motion.isLeaving != motion.isLeaving && it.messageId != null && it.messageId == follower.messageId }
      val above = neighbours.filter { it.topFor(motion) < follower.top }.maxByOrNull { it.topFor(motion) }
      val neighbour = above ?: neighbours.minByOrNull { it.topFor(motion) } ?: continue

      if (neighbour.slide != null) {
        motion.slide.follow(neighbour.slide)
      } else {
        motion.slide.stop()
      }
      if (above != null) {
        // It is the lower end of the one above that this has to stay clear of.
        motion.slide.add(-above.growth)
      }

      if (motion.isLeaving) {
        motion.end = follower.from - motion.slide.distance
        if (isReplaced) {
          motion.hide()
        } else if (follower.isRemoved && motion.fade != Fade.OUT) {
          motion.startFade(Fade.OUT)
        }
      } else if (isReplaced) {
        // The same message in another kind of view, such as one that somebody replied to.
        motion.show()
      } else if (above != null) {
        if (motion.fade != Fade.IN && motion.alpha == 1f) {
          motion.alpha = 0f
          motion.startFade(Fade.IN)
          motion.startPop(if (motion.holder.isTyping) TYPING_POP else MESSAGE_POP)
        }
        if (motion.slide.distance == 0f && followers.none { it.isRemoved }) {
          // Nothing had to make room, in a chat that does not fill the screen yet.
          motion.slide.add(min(motion.holder.itemView.height, ViewUtil.dpToPx(list.context, SLIDE_IN_DP)).toFloat())
        }
      }

      motion.apply()
    }
  }

  /** The typing bubble turns into the first of the messages that came in the same moment. */
  private fun turnTypingIntoMessage() {
    val typing = followers.find { it.isRemoved && it.motion.holder.isTyping } ?: return
    val message = followers
      .filter { !it.motion.isLeaving && it.motion.holder.element?.conversationMessage?.messageRecord?.isOutgoing == false }
      .minByOrNull { it.top } ?: return

    if (message.isFlying || !flight.morph(typing.motion.holder.itemView, typing.drawnTop, message.motion.holder)) return

    followers.forEach { it.isFlying = false }
    message.isFlying = true
    fly(message.motion)
  }

  /** The item is at its place from the start, its double is what moves. Only the date above it still fades in. */
  private fun fly(motion: Motion) {
    motion.slide.stop()
    if (motion.alpha == 1f && motion.fade != Fade.IN) {
      motion.alpha = 0f
      motion.startFade(Fade.IN)
    }
    motion.apply()
  }

  private val RecyclerView.ViewHolder.isTyping: Boolean
    get() = itemView is ConversationTypingView

  private fun Neighbour.topFor(motion: Motion): Float = if (motion.isLeaving) oldTop else newTop

  private val ItemHolderInfo.shift: Float
    get() = (this as Info).listShift

  private fun isAllowed(): Boolean {
    return canAnimate() && (Build.VERSION.SDK_INT < 26 || ValueAnimator.areAnimatorsEnabled())
  }

  private fun postFrame() {
    if (!isFramePosted) {
      isFramePosted = true
      choreographer.postFrameCallback(frameCallback)
      requestSmoothFrames(true)
    }
  }

  private fun onFrame(frameNanos: Long) {
    isFramePosted = false
    clock += (frameNanos - lastFrame).coerceIn(0L, LONGEST_STEP_NANOS)
    lastFrame = frameNanos

    flight.onFrame(clock)
    for (motion in motions.values.toList()) {
      motion.onFrame(clock)
      if (motion.isDone && !flight.isFlying(motion.holder)) {
        finish(motion)
      } else {
        motion.apply()
      }
    }

    // The dates and the colors of the bubbles are drawn by the list.
    list.invalidate()

    if (motions.isNotEmpty()) {
      postFrame()
    } else {
      requestSmoothFrames(false)
    }
  }

  /** Screens go down to 60 frames per second while nobody touches them, which is when messages arrive. */
  private fun requestSmoothFrames(isMoving: Boolean) {
    if (Build.VERSION.SDK_INT >= 35 && isMoving != isSmooth) {
      isSmooth = isMoving
      val fastest = list.display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
      val rate = if (isMoving) fastest else View.REQUESTED_FRAME_RATE_CATEGORY_DEFAULT
      list.requestedFrameRate = rate
      flight.requestedFrameRate = rate

      // With the keyboard open, some phones only listen to the window.
      (list.context.findActivity())?.window?.let { window ->
        window.attributes = window.attributes.apply { preferredRefreshRate = if (isMoving) fastest else 0f }
      }
    }
  }

  private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

  private fun finish(motion: Motion) {
    if (motions.remove(motion.holder) == null) return

    motion.holder.itemView.translationY = 0f
    motion.holder.itemView.alpha = 1f
    motion.holder.itemView.scaleX = 1f
    motion.holder.itemView.scaleY = 1f
    flight.cancel(motion.holder)
    dispatchAnimationFinished(motion.holder)
    if (motions.isEmpty()) {
      dispatchAnimationsFinished()
    }
  }

  /** Everything has started by itself by now. RecyclerView calls this after the layout, so that one is done with. */
  override fun runPendingAnimations() {
    neighbours.clear()
    followers.clear()
  }

  override fun endAnimation(item: RecyclerView.ViewHolder) {
    motions[item]?.let { finish(it) }
  }

  override fun endAnimations() {
    motions.values.toList().forEach { finish(it) }
    choreographer.removeFrameCallback(frameCallback)
    isFramePosted = false
    requestSmoothFrames(false)
  }

  override fun isRunning(): Boolean = motions.isNotEmpty()

  companion object {
    /** Messages with more than text are still Signal's older kind, where it is the view that knows the message. */
    private val RecyclerView.ViewHolder.element: InteractiveConversationElement?
      get() = this as? InteractiveConversationElement ?: itemView as? InteractiveConversationElement

    private const val FADE_IN_NANOS = 180_000_000L
    private const val FADE_OUT_NANOS = 120_000_000L
    private const val LONGEST_STEP_NANOS = 17_000_000L
    private const val SLIDE_IN_DP = 48
    private const val TYPING_POP = 0.5f
    private const val MESSAGE_POP = 0.85f
  }
}
