package org.thoughtcrime.securesms.glass

import android.graphics.RectF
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
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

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
  internal var blurEnabled: Boolean = true
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
  val context = LocalContext.current
  val style = GlassOptionsStore.get(context)
  val layer = rememberGraphicsLayer()
  val blurredLayer = rememberGraphicsLayer()
  val density = LocalDensity.current
  val scaledBlurPx = with(density) { FrostedGlass.BLUR_RADIUS_DP.dp.toPx() * FrostedGlass.BLUR_SCALE }
  val effect = remember(scaledBlurPx) {
    if (Build.VERSION.SDK_INT >= 31) BlurEffect(scaledBlurPx, scaledBlurPx, TileMode.Clamp) else null
  }
  if (blurredLayer.renderEffect != effect) {
    blurredLayer.renderEffect = effect
  }
  return remember(layer, blurredLayer) { GlassBackdrop(layer, blurredLayer) }.also {
    it.blurEnabled = style.blur && GlassOptionsStore.isBlurSupported
  }
}

/**
 * Goes on the container that holds both the content and the glass pieces over it. A piece has to erase the sharp content
 * under it before drawing the blurred copy, down to the background, and this keeps that erasing inside.
 */
fun Modifier.glassScene(): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)

/** Goes on the content behind the glass pieces. Optionally fades out at the top, where it scrolls under the title. */
fun Modifier.glassBackdrop(backdrop: GlassBackdrop, topFade: Dp = TOP_FADE): Modifier {
  return this
    .onGloballyPositioned { backdrop.origin = it.positionInWindow() }
    .drawWithCache {
      val fade = topFade.toPx()
      val fadeBrush = if (fade > 0f) {
        Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade)
      } else {
        null
      }
      val fadeSize = Size(size.width, fade)
      val canBlur = Build.VERSION.SDK_INT >= 31 && size.width > 0f && size.height > 0f
      val scaledSize = IntSize(
        ceil(size.width * FrostedGlass.BLUR_SCALE).toInt().coerceAtLeast(1),
        ceil(size.height * FrostedGlass.BLUR_SCALE).toInt().coerceAtLeast(1)
      )

      onDrawWithContent {
        backdrop.layer.record { this@onDrawWithContent.drawContent() }
        drawLayer(backdrop.layer)

        if (canBlur && backdrop.blurEnabled) {
          backdrop.blurredLayer.record(size = scaledSize) {
            scale(FrostedGlass.BLUR_SCALE, FrostedGlass.BLUR_SCALE, pivot = Offset.Zero) {
              drawLayer(backdrop.layer)
            }
          }
          backdrop.hasBlurred = true
        } else {
          backdrop.hasBlurred = false
        }

        if (fadeBrush != null) {
          drawRect(
            brush = fadeBrush,
            size = fadeSize,
            blendMode = BlendMode.DstIn
          )
        }
      }
    }
}

/**
 * A frosted piece of glass, see [FrostedGlass]. With a [backdrop] it blurs the content behind it, and must be drawn after
 * that content, in the same [glassScene]. Without one it is just the tint and the light, for pieces that have only the
 * background behind them.
 */
@Composable
fun Modifier.glassPane(shape: Shape, backdrop: GlassBackdrop? = null): Modifier {
  val context = LocalContext.current
  val style = GlassOptionsStore.get(context)
  val glass = remember(context, LocalConfiguration.current, style) { FrostedGlass(context, style) }
  val finishLayer = rememberGraphicsLayer()
  val originRef = remember { OffsetRef() }

  return this
    .onGloballyPositioned { originRef.value = it.positionInWindow() }
    .drawWithCache {
      val outline = shape.createOutline(size, layoutDirection, this)
      val path = Path().apply { addOutline(outline) }
      val androidPath = path.asAndroidPath()
      val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
      val rect = RectF(0f, 0f, size.width, size.height)
      val lightBelowPx = glass.lightBelowPx

      if (Build.VERSION.SDK_INT >= 33 && backdrop != null && glass.canBlur && !size.isEmpty()) {
        finishLayer.renderEffect = glass.finishEffect(0f, 0f, size.width, size.height, radius)?.asComposeRenderEffect()
      } else {
        finishLayer.renderEffect = null
      }

      onDrawBehind {
        val canvas = drawContext.canvas.nativeCanvas

        glass.drawShadow(canvas, rect, radius, androidPath)

        if (backdrop != null) {
          drawPath(path, Color.Black, blendMode = BlendMode.Clear)
        }

        if (backdrop != null && glass.canBlur && backdrop.hasBlurred) {
          val offset = backdrop.origin - originRef.value
          if (Build.VERSION.SDK_INT >= 33 && glass.isEffectComplete) {
            finishLayer.topLeft = IntOffset.Zero
            finishLayer.record(size = IntSize(size.width.roundToInt().coerceAtLeast(1), size.height.roundToInt() + lightBelowPx)) {
              translate(offset.x, offset.y) {
                scale(FrostedGlass.INV_BLUR_SCALE, FrostedGlass.INV_BLUR_SCALE, pivot = Offset.Zero) {
                  drawLayer(backdrop.blurredLayer)
                }
              }
            }
            drawLayer(finishLayer)
          } else {
            clipPath(path) {
              translate(offset.x, offset.y) {
                scale(FrostedGlass.INV_BLUR_SCALE, FrostedGlass.INV_BLUR_SCALE, pivot = Offset.Zero) {
                  drawLayer(backdrop.blurredLayer)
                }
              }
            }
            glass.drawOverBlur(canvas, rect, radius)
          }
        } else {
          glass.drawWithoutBlur(canvas, rect, radius, solid = backdrop != null)
        }
      }
    }
    .clip(shape)
}
