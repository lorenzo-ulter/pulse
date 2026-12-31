package org.thoughtcrime.securesms.glass

import android.graphics.RectF
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.clipPath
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
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private val TOP_FADE = 12.dp

/** What the content behind the floating glass pieces looks like, so that they can show it blurred. */
@Stable
class GlassBackdrop internal constructor(internal val layer: GraphicsLayer) {
  internal var origin by mutableStateOf(Offset.Zero)
}

@Composable
fun rememberGlassBackdrop(): GlassBackdrop {
  val layer = rememberGraphicsLayer()
  return remember(layer) { GlassBackdrop(layer) }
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
    .drawWithContent {
      backdrop.layer.record { this@drawWithContent.drawContent() }
      drawLayer(backdrop.layer)

      val fade = TOP_FADE.toPx()
      drawRect(
        brush = Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = 0f, endY = fade),
        size = Size(size.width, fade),
        blendMode = BlendMode.DstIn
      )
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
  val blurLayer = rememberGraphicsLayer()
  var origin by remember { mutableStateOf(Offset.Zero) }

  return this
    .onGloballyPositioned { origin = it.positionInWindow() }
    .drawWithCache {
      val outline = shape.createOutline(size, layoutDirection, this)
      val path = Path().apply { addOutline(outline) }
      val radius = (outline as? Outline.Rounded)?.roundRect?.topLeftCornerRadius?.x ?: 0f
      val rect = RectF(0f, 0f, size.width, size.height)
      val margin = glass.margin

      if (Build.VERSION.SDK_INT >= 31 && backdrop != null && glass.canBlur && !size.isEmpty()) {
        blurLayer.renderEffect = glass.effect(margin.toFloat(), margin.toFloat(), size.width, size.height, radius).asComposeRenderEffect()
      }

      onDrawBehind {
        val canvas = drawContext.canvas.nativeCanvas

        glass.drawShadow(canvas, rect, radius, path.asAndroidPath())

        if (backdrop != null) {
          drawPath(path, Color.Black, blendMode = BlendMode.Clear)
        }

        if (backdrop != null && glass.canBlur) {
          val offset = backdrop.origin - origin
          blurLayer.topLeft = IntOffset(-margin, -margin)
          blurLayer.record(size = IntSize(size.width.roundToInt() + margin * 2, size.height.roundToInt() + margin * 2)) {
            translate(offset.x + margin, offset.y + margin) {
              drawLayer(backdrop.layer)
            }
          }
          if (glass.isEffectComplete) {
            drawLayer(blurLayer)
          } else {
            clipPath(path) { drawLayer(blurLayer) }
            glass.drawOverBlur(canvas, rect, radius)
          }
        } else {
          glass.drawWithoutBlur(canvas, rect, radius, solid = backdrop != null)
        }
      }
    }
    .clip(shape)
}
