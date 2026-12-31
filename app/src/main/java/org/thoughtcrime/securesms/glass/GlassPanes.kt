package org.thoughtcrime.securesms.glass

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import org.thoughtcrime.securesms.R
import kotlin.math.ceil

private val BLUR_RADIUS = 30.dp
private const val BLUR_SCALE = 0.25f
private const val INV_BLUR_SCALE = 1f / BLUR_SCALE
private val TOP_FADE = 12.dp

private class OffsetRef(var value: Offset = Offset.Zero)

/** What the content behind the floating glass pieces looks like, so that they can show it blurred. */
@Stable
class GlassBackdrop internal constructor(
  internal val layer: GraphicsLayer,
  internal val blurredLayer: GraphicsLayer
) {
  internal var origin: Offset = Offset.Zero
  internal var hasBlurred: Boolean = false
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
  val layer = rememberGraphicsLayer()
  val blurredLayer = rememberGraphicsLayer()
  val density = LocalDensity.current
  val scaledBlurPx = with(density) { BLUR_RADIUS.toPx() * BLUR_SCALE }
  val effect = remember(scaledBlurPx) {
    if (Build.VERSION.SDK_INT >= 31) BlurEffect(scaledBlurPx, scaledBlurPx, TileMode.Clamp) else null
  }
  if (blurredLayer.renderEffect != effect) {
    blurredLayer.renderEffect = effect
  }
  return remember(layer, blurredLayer) { GlassBackdrop(layer, blurredLayer) }
}

/**
 * Goes on the container that holds both the content and the glass pieces over it. A piece has to erase the sharp content
 * under it before drawing the blurred copy, down to the background, and this keeps that erasing inside.
 */
fun Modifier.glassScene(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)

/** Goes on the content behind the glass pieces. It also fades out at the top, where it scrolls under the title. */
fun Modifier.glassBackdrop(backdrop: GlassBackdrop): Modifier {
  return this
    .onGloballyPositioned { backdrop.origin = it.positionInWindow() }
    .drawWithCache {
      val fade = TOP_FADE.toPx()
      val fadeBrush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade)
      val fadeSize = Size(size.width, fade)
      val canBlur = Build.VERSION.SDK_INT >= 31 && size.width > 0f && size.height > 0f
      val scaledSize = IntSize(
        ceil(size.width * BLUR_SCALE).toInt().coerceAtLeast(1),
        ceil(size.height * BLUR_SCALE).toInt().coerceAtLeast(1)
      )

      onDrawWithContent {
        backdrop.layer.record { this@onDrawWithContent.drawContent() }
        drawLayer(backdrop.layer)

        if (canBlur) {
          backdrop.blurredLayer.record(size = scaledSize) {
            scale(BLUR_SCALE, BLUR_SCALE, pivot = Offset.Zero) {
              drawLayer(backdrop.layer)
            }
          }
          backdrop.hasBlurred = true
        }

        drawRect(
          brush = fadeBrush,
          size = fadeSize,
          blendMode = BlendMode.DstIn
        )
      }
    }
}

/**
 * A frosted piece of glass. With a [backdrop] it blurs the content behind it, and must be drawn after that content, in
 * the same [glassScene]. Without one it is just the tint, for pieces that have only the background behind them.
 */
@Composable
fun Modifier.glassPane(shape: Shape, backdrop: GlassBackdrop? = null): Modifier {
  val canBlur = Build.VERSION.SDK_INT >= 31
  val tint = colorResource(if (backdrop == null || canBlur) R.color.glass_pane else R.color.glass_pane_no_blur)
  val line = colorResource(R.color.glass_line)
  val originRef = remember { OffsetRef() }

  return this
    .onGloballyPositioned { originRef.value = it.positionInWindow() }
    .drawWithCache {
      val path = Path().apply { addOutline(shape.createOutline(size, layoutDirection, this@drawWithCache)) }
      val stroke = Stroke(width = 2.dp.toPx())

      onDrawBehind {
        if (backdrop != null) {
          drawPath(path, Color.Black, blendMode = BlendMode.Clear)

          if (canBlur && backdrop.hasBlurred) {
            val offset = backdrop.origin - originRef.value
            clipPath(path) {
              translate(offset.x, offset.y) {
                scale(INV_BLUR_SCALE, INV_BLUR_SCALE, pivot = Offset.Zero) {
                  drawLayer(backdrop.blurredLayer)
                }
              }
            }
          }
        }

        drawPath(path, tint)
        // Half of the stroke is clipped away, which leaves a crisp line on the inside of the edge.
        clipPath(path) { drawPath(path, line, style = stroke) }
      }
    }
    .clip(shape)
}
