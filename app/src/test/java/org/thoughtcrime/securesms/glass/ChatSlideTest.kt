package org.thoughtcrime.securesms.glass

import assertk.assertThat
import assertk.assertions.isBetween
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isLessThan
import assertk.assertions.isTrue
import org.junit.Test
import kotlin.math.abs

class ChatSlideTest {

  private val frame = 8_333_333L

  @Test
  fun `the first frame is where it started`() {
    val slide = ChatSlide().apply { add(200f) }
    slide.onFrame(5_000_000_000L)

    assertThat(slide.distance).isEqualTo(200f)
    assertThat(slide.isDone).isFalse()
  }

  @Test
  fun `it gets there without overshooting`() {
    val slide = ChatSlide().apply { add(200f) }
    var last = 200f

    for (i in 0L..90L) {
      slide.onFrame(i * frame)
      assertThat(slide.distance).isBetween(0f, last)
      last = slide.distance
    }

    assertThat(slide.isDone).isTrue()
  }

  @Test
  fun `a second message adds to the distance without a jump in speed`() {
    val slide = ChatSlide().apply { add(200f) }
    for (i in 0L..9L) slide.onFrame(i * frame)
    val before = slide.distance
    slide.onFrame(10 * frame)
    val step = slide.distance - before

    slide.add(150f)
    val moved = slide.distance
    slide.onFrame(11 * frame)

    assertThat(abs(moved - (before + step + 150f))).isLessThan(0.01f)
    // At the same speed, apart from what the spring adds in one frame.
    assertThat(abs((slide.distance - moved) - step)).isLessThan(4f)
  }

  @Test
  fun `one that follows stays next to the other`() {
    val slide = ChatSlide().apply { add(200f) }
    for (i in 0L..9L) slide.onFrame(i * frame)

    val follower = ChatSlide().apply { follow(slide) }
    for (i in 10L..40L) {
      slide.onFrame(i * frame)
      follower.onFrame(i * frame)
      assertThat(follower.distance).isEqualTo(slide.distance)
    }
  }
}
