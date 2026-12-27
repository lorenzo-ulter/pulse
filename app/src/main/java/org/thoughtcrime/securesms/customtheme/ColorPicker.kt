package org.thoughtcrime.securesms.customtheme

import androidx.annotation.ColorInt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.signal.core.ui.compose.theme.SignalTheme

private val HUES = List(7) { Color.hsv((it * 60f) % 360f, 1f, 1f) }

/** Fork only: a square for saturation and brightness, with a bar for the hue under it. */
@Composable
fun ColorPicker(
  @ColorInt color: Int,
  onColorChange: (Int) -> Unit,
  modifier: Modifier = Modifier
) {
  // Kept apart from the color, because a grey has no hue and black has no saturation to go back to.
  var hsv by remember { mutableStateOf(toHsv(color)) }
  if (toColor(hsv) != color) {
    val new = toHsv(color)
    hsv = if (new[1] == 0f) floatArrayOf(hsv[0], new[1], new[2]) else new
  }

  fun update(new: FloatArray) {
    hsv = new
    onColorChange(toColor(new))
  }

  Column(modifier = modifier) {
    Spacer(
      modifier = Modifier
        .fillMaxWidth()
        .height(168.dp)
        .clip(RoundedCornerShape(20.dp))
        .background(Brush.horizontalGradient(listOf(Color.White, Color.hsv(hsv[0], 1f, 1f))))
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black)))
        .border(1.dp, SignalTheme.colors.colorTransparent3, RoundedCornerShape(20.dp))
        .onPosition { x, y -> update(floatArrayOf(hsv[0], x, 1f - y)) }
        .drawWithContent {
          drawContent()
          drawThumb(Offset(hsv[1] * size.width, (1f - hsv[2]) * size.height), Color(toColor(hsv)))
        }
        .semantics { contentDescription = "Saturation and brightness" }
    )

    Spacer(modifier = Modifier.height(14.dp))

    Spacer(
      modifier = Modifier
        .fillMaxWidth()
        .height(32.dp)
        .clip(CircleShape)
        .background(Brush.horizontalGradient(HUES))
        .onPosition { x, _ -> update(floatArrayOf((x * 360f).coerceAtMost(359.9f), hsv[1], hsv[2])) }
        .drawWithContent {
          drawContent()
          drawThumb(Offset(hsv[0] / 360f * size.width, size.height / 2), Color.hsv(hsv[0], 1f, 1f))
        }
        .semantics { contentDescription = "Hue" }
    )
  }
}

/** Reports where the finger is, from 0 to 1 in both directions, from the first touch on. */
@Composable
private fun Modifier.onPosition(onPosition: (Float, Float) -> Unit): Modifier {
  val current by rememberUpdatedState(onPosition)

  return pointerInput(Unit) {
    fun report(position: Offset) = current((position.x / size.width).coerceIn(0f, 1f), (position.y / size.height).coerceIn(0f, 1f))

    awaitEachGesture {
      val down = awaitFirstDown()
      // Otherwise the page would scroll along.
      down.consume()
      report(down.position)
      drag(down.id) {
        it.consume()
        report(it.position)
      }
    }
  }
}

private fun DrawScope.drawThumb(position: Offset, color: Color) {
  val radius = 12.dp.toPx()
  val center = Offset(
    x = position.x.coerceIn(radius + 2.dp.toPx(), size.width - radius - 2.dp.toPx()),
    y = position.y.coerceIn(radius + 2.dp.toPx(), size.height - radius - 2.dp.toPx())
  )
  drawCircle(Color.Black.copy(alpha = 0.35f), radius + 1.dp.toPx(), center, style = Stroke(2.dp.toPx()))
  drawCircle(color, radius, center)
  drawCircle(Color.White, radius - 1.dp.toPx(), center, style = Stroke(3.dp.toPx()))
}

private fun toHsv(@ColorInt color: Int): FloatArray = FloatArray(3).also { android.graphics.Color.colorToHSV(color, it) }

@ColorInt
private fun toColor(hsv: FloatArray): Int = android.graphics.Color.HSVToColor(hsv)
