package org.thoughtcrime.securesms.glass

import android.view.animation.Interpolator
import kotlin.math.abs
import kotlin.math.exp

/**
 * Fork only: a distance that glides to zero without overshooting, like a spring that is damped just enough.
 *
 * Unlike an animation with a fixed duration it can be moved while it runs, and goes on from there at the speed it had.
 * Two messages in a row are therefore one movement, not two.
 */
class ChatSlide {
  private var start = 0.0
  private var startSpeed = 0.0
  private var startNanos = UNSET
  private var nowNanos = UNSET

  /** The distance that is left, in pixels. */
  val distance: Float
    get() = distanceAt(seconds).toFloat()

  val isDone: Boolean
    get() = abs(distanceAt(seconds)) < DONE_DISTANCE && abs(speedAt(seconds)) < DONE_SPEED

  private val seconds: Double
    get() = if (startNanos == UNSET) 0.0 else (nowNanos - startNanos) / 1e9

  /** The first frame only starts the clock, so that whatever is moving is drawn where it was first. */
  fun onFrame(frameNanos: Long) {
    if (startNanos == UNSET) {
      startNanos = frameNanos
    }
    nowNanos = maxOf(frameNanos, startNanos)
  }

  /** Adds [pixels] to the distance that is left, at the same speed. */
  fun add(pixels: Float) {
    if (pixels == 0f) return

    val distance = distanceAt(seconds)
    val speed = speedAt(seconds)
    start = distance + pixels
    startSpeed = speed
    startNanos = nowNanos
  }

  fun stop() {
    start = 0.0
    startSpeed = 0.0
    startNanos = nowNanos
  }

  /** Moves along with [other] from now on. */
  fun follow(other: ChatSlide) {
    start = other.start
    startSpeed = other.startSpeed
    startNanos = other.startNanos
    nowNanos = other.nowNanos
  }

  private fun distanceAt(seconds: Double): Double {
    return (start + (startSpeed + STIFFNESS * start) * seconds) * exp(-STIFFNESS * seconds)
  }

  private fun speedAt(seconds: Double): Double {
    return (startSpeed - STIFFNESS * (startSpeed + STIFFNESS * start) * seconds) * exp(-STIFFNESS * seconds)
  }

  companion object {
    private const val UNSET = Long.MIN_VALUE

    /** Higher is faster. This one has covered half of the way after 76 ms and nine tenths after 177 ms. */
    const val STIFFNESS = 22.0
    private const val DONE_DISTANCE = 0.5
    private const val DONE_SPEED = 20.0

    /** The same movement from a standstill, for what is animated in another way next to the messages. */
    const val DURATION = 330L

    /** How much of the way is covered after [seconds], from a standstill. */
    fun ease(seconds: Float, speed: Float): Float = 1f - (1f + speed * seconds) * exp(-speed * seconds)

    @JvmField
    val INTERPOLATOR = Interpolator { fraction ->
      val time = STIFFNESS * fraction * DURATION / 1000.0
      if (fraction >= 1f) 1f else (1 - (1 + time) * exp(-time)).toFloat()
    }
  }
}
