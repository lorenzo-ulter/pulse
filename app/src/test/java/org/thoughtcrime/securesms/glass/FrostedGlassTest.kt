package org.thoughtcrime.securesms.glass

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import androidx.test.core.app.ApplicationProvider
import assertk.assertThat
import assertk.assertions.isEqualTo
import assertk.assertions.isFalse
import assertk.assertions.isGreaterThan
import assertk.assertions.isLessThan
import assertk.assertions.isNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(manifest = Config.NONE, application = Application::class, qualifiers = "night-xxhdpi")
class FrostedGlassTest {

  @Test
  @Config(sdk = [36])
  fun `the shaders compile and take all their values`() {
    val glass = FrostedGlass(ApplicationProvider.getApplicationContext())

    assertThat(glass.effect(left = 10f, top = 10f, width = 300f, height = 150f, radius = 75f)).isNotNull()
  }

  @Test
  @Config(sdk = [31])
  fun `there is a plain blur before the shaders exist`() {
    val glass = FrostedGlass(ApplicationProvider.getApplicationContext())

    assertThat(glass.effect(left = 10f, top = 10f, width = 300f, height = 150f, radius = 75f)).isNotNull()
  }

  @Test
  @Config(sdk = [34])
  fun `the light is on the top and bottom edge and not along the sides`() {
    val pill = drawPill()
    val middle = brightness(pill, 200, 100)

    assertThat(brightness(pill, 200, 21)).isGreaterThan(middle + 15)
    assertThat(brightness(pill, 200, 178)).isGreaterThan(middle + 5)
    assertThat(brightness(pill, 22, 100)).isLessThan(middle + 15)
  }

  @Test
  @Config(sdk = [36])
  fun `without the contour glow the pill is the same all over`() {
    val pill = drawPill(GlassOptions(contourGlow = false))
    val middle = brightness(pill, 200, 100)

    assertThat(brightness(pill, 200, 21)).isEqualTo(middle)
    assertThat(brightness(pill, 200, 178)).isEqualTo(middle)
  }

  @Test
  @Config(sdk = [36])
  fun `the choices are kept`() {
    val context = ApplicationProvider.getApplicationContext<Application>()
    GlassOptionsStore.set(context, GlassOptions(blur = false, contourGlow = true))

    assertThat(FrostedGlass(context).canBlur).isFalse()
    assertThat(context.getSharedPreferences("glass", 0).getBoolean("blur", true)).isFalse()
    GlassOptionsStore.set(context, GlassOptions())
  }

  /** In software, which gets the gradient of the older versions. */
  private fun drawPill(style: GlassOptions = GlassOptions()): Bitmap {
    val bitmap = Bitmap.createBitmap(400, 200, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap).apply { drawColor(0xFF1A1A1A.toInt()) }
    FrostedGlass(ApplicationProvider.getApplicationContext(), style).drawWithoutBlur(canvas, RectF(20f, 20f, 380f, 180f), 80f, solid = false)
    return bitmap
  }

  private fun brightness(bitmap: Bitmap, x: Int, y: Int): Int = Color.red(bitmap.getPixel(x, y))
}
