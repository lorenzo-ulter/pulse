package org.thoughtcrime.securesms.glass

import kotlin.math.log10

/**
 * Fork only: turns what the microphone hears into how tall a bar is, from 0 to 1. Phones make up for a quiet room by
 * turning the microphone up, so this follows the noise of the room and shows only what stands out from it.
 */
class SoundLevels {

  private var noiseDb = START_NOISE_DB
  private var samples = 0

  /** @param amplitude the loudest sample since the last call, from 0 to 32767 */
  fun next(amplitude: Int): Float {
    val db = if (amplitude > 0) 20 * log10(amplitude / 32767f) else SILENCE_DB

    // The microphone is still being turned up at first, which says nothing about the room
    if (samples < WARM_UP_SAMPLES) {
      samples++
    } else {
      // Down fast in the pauses between words, up slowly so that a voice does not count as noise
      noiseDb = if (db < noiseDb) noiseDb + (db - noiseDb) * NOISE_FALL else minOf(noiseDb + NOISE_RISE_DB, db)
      noiseDb = noiseDb.coerceIn(MIN_NOISE_DB, MAX_NOISE_DB)
    }

    val quiet = noiseDb + NOISE_MARGIN_DB
    return ((db - quiet) / (LOUD_DB - quiet)).coerceIn(0f, 1f)
  }

  /** All in dB below the loudest possible sound. */
  companion object {
    private const val SILENCE_DB = -90f
    private const val LOUD_DB = -5f

    private const val START_NOISE_DB = -28f
    private const val MIN_NOISE_DB = -45f

    /** Above this it is a sound worth showing, even if it never stops. */
    private const val MAX_NOISE_DB = -22f

    private const val NOISE_MARGIN_DB = 3f
    private const val NOISE_FALL = 0.08f
    private const val NOISE_RISE_DB = 0.15f
    private const val WARM_UP_SAMPLES = 12
  }
}
