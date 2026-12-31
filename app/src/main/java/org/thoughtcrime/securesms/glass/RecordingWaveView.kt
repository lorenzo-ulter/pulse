package org.thoughtcrime.securesms.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import org.signal.core.ui.util.ViewUtil
import org.signal.core.util.concurrent.SignalExecutors
import org.thoughtcrime.securesms.R
import java.util.concurrent.atomic.AtomicInteger

/**
 * Fork only: the sound the microphone picks up while a voice note is being recorded. New bars come in at the end, next
 * to the send button, and move towards the start. Silence is a row of dots.
 */
class RecordingWaveView @JvmOverloads constructor(
  context: Context,
  attrs: AttributeSet? = null
) : View(context, attrs) {

  fun interface Source {
    /** The loudest sample since the last call, from 0 to 32767. */
    fun getMaxAmplitude(): Int
  }

  private val barWidth = dp(2.5f)
  private val barStep = dp(5f)
  private val fadeWidth = dp(20f)

  private val inkColor = ContextCompat.getColor(context, R.color.glass_ink)
  private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    strokeCap = Paint.Cap.ROUND
    strokeWidth = barWidth
    color = inkColor
  }

  /** Newest first. */
  private val levels = ArrayDeque<Float>()
  private var soundLevels = SoundLevels()
  @Volatile private var source: Source? = null
  private val pendingAmplitude = AtomicInteger(0)
  @Volatile private var samplingInFlight = false
  private var lastSampleAt = 0L

  private val sampleTask = Runnable {
    val activeSource = source
    if (activeSource != null) {
      val amp = activeSource.getMaxAmplitude()
      pendingAmplitude.accumulateAndGet(amp, ::maxOf)
    }
    samplingInFlight = false
  }

  private val tick = object : Runnable {
    override fun run() {
      val activeSource = source ?: return
      val now = SystemClock.uptimeMillis()

      if (now - lastSampleAt >= SAMPLE_INTERVAL_MS) {
        val amplitude = pendingAmplitude.getAndSet(0)
        levels.addFirst(soundLevels.next(amplitude))
        while (levels.size > maxBars()) {
          levels.removeLast()
        }
        lastSampleAt = if (now - lastSampleAt < 2 * SAMPLE_INTERVAL_MS) lastSampleAt + SAMPLE_INTERVAL_MS else now

        if (!samplingInFlight) {
          samplingInFlight = true
          SignalExecutors.BOUNDED.execute(sampleTask)
        }
      }

      invalidate()
      postOnAnimation(this)
    }
  }

  fun start(source: Source) {
    stop()
    levels.clear()
    soundLevels = SoundLevels()
    pendingAmplitude.set(0)
    lastSampleAt = SystemClock.uptimeMillis()
    this.source = source
    if (!samplingInFlight) {
      samplingInFlight = true
      SignalExecutors.BOUNDED.execute(sampleTask)
    }
    postOnAnimation(tick)
  }

  fun stop() {
    source = null
    removeCallbacks(tick)
  }

  override fun onDetachedFromWindow() {
    stop()
    super.onDetachedFromWindow()
  }

  override fun onDraw(canvas: Canvas) {
    if (layoutDirection == LAYOUT_DIRECTION_RTL) {
      canvas.scale(-1f, 1f, width / 2f, height / 2f)
    }

    val moved = ((SystemClock.uptimeMillis() - lastSampleAt) / SAMPLE_INTERVAL_MS.toFloat()).coerceIn(0f, 1f)
    val middle = height / 2f
    val tallest = height - barWidth
    paint.color = inkColor

    for (bar in 0 until maxBars()) {
      val x = width - barWidth / 2 - (bar + moved) * barStep
      if (x < barWidth / 2) {
        break
      }

      val recorded = bar < levels.size
      val level = if (recorded) levels[bar] else 0f
      val grown = if (bar == 0) moved else 1f
      val half = level * grown * tallest / 2

      val alpha = (x / fadeWidth).coerceAtMost(1f) * (if (recorded) 1f else UNRECORDED_ALPHA) * grown
      paint.alpha = (alpha * 255).toInt()

      // A line without a length is not drawn on every device
      canvas.drawLine(x, middle - half - 0.01f, x, middle + half + 0.01f, paint)
    }
  }

  private fun maxBars(): Int = (width / barStep).toInt() + 2

  private fun dp(value: Float): Float = ViewUtil.dpToPx(100) * value / 100f

  companion object {
    private const val SAMPLE_INTERVAL_MS = 70L
    private const val UNRECORDED_ALPHA = 0.3f
  }
}
