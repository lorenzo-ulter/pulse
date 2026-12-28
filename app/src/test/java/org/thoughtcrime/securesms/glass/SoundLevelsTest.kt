package org.thoughtcrime.securesms.glass

import assertk.assertThat
import assertk.assertions.isBetween
import assertk.assertions.isEqualTo
import assertk.assertions.isGreaterThan
import assertk.assertions.isLessThan
import org.junit.Test

class SoundLevelsTest {

  private val levels = SoundLevels()

  @Test
  fun `a dead microphone stays flat`() {
    assertThat(List(100) { levels.next(0) }.max()).isEqualTo(0f)
  }

  @Test
  fun `the noise of the room settles to flat`() {
    repeat(60) { levels.next(1500) }
    assertThat(levels.next(1500)).isEqualTo(0f)
  }

  @Test
  fun `a voice stands out from a noisy room`() {
    repeat(60) { levels.next(1500) }
    assertThat(levels.next(9000)).isBetween(0.4f, 0.8f)
    assertThat(levels.next(30000)).isGreaterThan(0.9f)
  }

  @Test
  fun `a long talk with pauses keeps showing`() {
    val voice = List(600) { i ->
      val pause = i % 10 >= 7
      levels.next(if (pause) 1000 else 9000).takeUnless { pause }
    }.filterNotNull()

    assertThat(voice.takeLast(50).min()).isGreaterThan(0.4f)
  }

  @Test
  fun `a loud sound that never stops keeps showing`() {
    repeat(600) { levels.next(9000) }
    assertThat(levels.next(9000)).isGreaterThan(0.3f)
  }

  @Test
  fun `a soft voice shows in a quiet room`() {
    repeat(60) { levels.next(150) }
    assertThat(levels.next(150)).isLessThan(0.1f)
    assertThat(levels.next(2000)).isGreaterThan(0.3f)
  }
}
