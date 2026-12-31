package org.thoughtcrime.securesms.glass

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withSave
import org.intellij.lang.annotations.Language
import org.thoughtcrime.securesms.R

/**
 * Fork only: what every frosted piece is made of, for both [GlassBackdropLayout] and [glassPane].
 *
 * The content behind the piece is blurred and tinted. On top comes the contour glow. Both have the values measured on
 * ColorOS 17 in the dark: a fine line of light on the top and bottom edge that dies out around the corners, a wide soft
 * glow inside the bottom edge, and a little light that falls out below the piece. The light has the color of what is
 * behind the glass.
 *
 * All of it happens in one pass over the blurred copy, from Android 13 on. Older versions get a plain gradient for the
 * light. The user can turn off the blur and the glow, see [GlassOptions].
 */
class FrostedGlass(
  context: Context,
  val style: GlassOptions = GlassOptionsStore.get(context),
  private val material: Material = Material.PANE
) {
  private val density = context.resources.displayMetrics.density

  /** Whether the glass is dark, with light text on it. */
  val isDark = ColorUtils.calculateLuminance(ContextCompat.getColor(context, R.color.glass_ink)) > 0.5

  val canBlur = style.blur && GlassOptionsStore.isBlurSupported

  @ColorInt
  private val tint = ContextCompat.getColor(context, if (material == Material.MENU) R.color.glass_menu else R.color.glass_pane)

  @ColorInt
  private val solidTint = ContextCompat.getColor(context, R.color.glass_pane_no_blur).let {
    if (material == Material.MENU) ColorUtils.compositeColors(tint, ColorUtils.setAlphaComponent(it, 0xFF)) else it
  }

  private val lightStrength = when {
    !style.contourGlow -> 0f
    isDark -> 0.32f
    else -> 0.65f
  }

  private val blurRadius = BLUR_RADIUS_DP * density

  /** Downscaled blur radius for the single-pass shared backdrop blur. */
  val scaledBlurRadius = blurRadius * BLUR_SCALE

  /** Extra pixels needed below the piece for the colored contour light that spills below it. */
  val lightBelowPx = kotlin.math.ceil(LIGHT_BELOW_DP * density).toInt()

  /**
   * The room the blurred copy needs around the piece. What is further away hardly shows in the blur, but costs as much to
   * draw. There is enough in it for the light below the piece too.
   */
  val margin = (blurRadius * 1.25f).toInt()

  private val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val lightPaint = Paint(Paint.ANTI_ALIAS_FLAG)
  private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
    color = SHADOW_COLOR
    maskFilter = BlurMaskFilter(SHADOW_BLUR_DP * density, BlurMaskFilter.Blur.NORMAL)
  }
  private val lightShader: RuntimeShader? = if (Build.VERSION.SDK_INT >= 33) RuntimeShader(LIGHT_SHADER) else null

  /**
   * Blur-only effect for a single shared [BLUR_SCALE]-downscaled backdrop node, avoiding per-pane full-res blurs.
   */
  @RequiresApi(31)
  fun backdropBlurEffect(): RenderEffect {
    return RenderEffect.createBlurEffect(scaledBlurRadius, scaledBlurRadius, Shader.TileMode.CLAMP)
  }

  /**
   * Contour glow, vivid boost, and tint applied on top of an already-blurred backdrop (Android 13+).
   * Returns null before Android 13 where [drawOverBlur] draws the tint and gradient light instead.
   */
  @RequiresApi(31)
  fun finishEffect(left: Float, top: Float, width: Float, height: Float, radius: Float): RenderEffect? {
    if (Build.VERSION.SDK_INT < 33) return null

    val shader = RuntimeShader(GLASS_SHADER).apply {
      setShape(left, top, width, height, radius)
      setFloatUniform("tint", Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f, Color.alpha(tint) / 255f)
    }
    return RenderEffect.createRuntimeShaderEffect(shader, "content")
  }

  /**
   * Turns a copy of the content into the finished glass, or only blurs it before Android 13. The piece starts at
   * [left], [top] in the copy. Not free to make, so keep it for as long as the size stays the same.
   */
  @RequiresApi(31)
  fun effect(left: Float, top: Float, width: Float, height: Float, radius: Float): RenderEffect {
    val blur = RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.DECAL)
    if (Build.VERSION.SDK_INT < 33) return blur

    val shader = RuntimeShader(GLASS_SHADER).apply {
      setShape(left, top, width, height, radius)
      setFloatUniform("tint", Color.red(tint) / 255f, Color.green(tint) / 255f, Color.blue(tint) / 255f, Color.alpha(tint) / 255f)
    }
    return RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), blur)
  }

  /** Goes under the piece, whose outline is [path]. Dark glass has light around it instead. */
  fun drawShadow(canvas: Canvas, rect: RectF, radius: Float, path: Path) {
    if (isDark || Build.VERSION.SDK_INT < 26) return

    val offset = SHADOW_OFFSET_DP * density
    // Only outside of the piece, or it would show through.
    canvas.withSave {
      clipOutPath(path)
      drawRoundRect(rect.left, rect.top + offset, rect.right, rect.bottom + offset, radius, radius, shadowPaint)
    }
  }

  /** Whether a copy with the [effect] is cut to the shape already, with nothing left to draw over it. */
  val isEffectComplete = Build.VERSION.SDK_INT >= 33

  /** What still has to be drawn over a copy with the [effect] when it is not complete. */
  fun drawOverBlur(canvas: Canvas, rect: RectF, radius: Float) {
    tintPaint.color = tint
    canvas.drawRoundRect(rect, radius, radius, tintPaint)
    drawLight(canvas, rect, radius)
  }

  /** The glass for a piece that has only the background behind it, or that is [solid] because it cannot show the content there. */
  fun drawWithoutBlur(canvas: Canvas, rect: RectF, radius: Float, solid: Boolean) {
    tintPaint.color = if (solid || !style.blur) solidTint else tint
    canvas.drawRoundRect(rect, radius, radius, tintPaint)
    drawLight(canvas, rect, radius)
  }

  private fun drawLight(canvas: Canvas, rect: RectF, radius: Float) {
    if (!style.contourGlow) return

    if (Build.VERSION.SDK_INT >= 33 && lightShader != null && canvas.isHardwareAccelerated) {
      val room = LIGHT_BELOW_DP * density
      lightShader.setShape(rect.left, rect.top, rect.width(), rect.height(), radius)
      lightPaint.shader = lightShader
      canvas.drawRect(rect.left, rect.top, rect.right, rect.bottom + room, lightPaint)
    } else {
      val half = density / 2
      lightPaint.style = Paint.Style.STROKE
      lightPaint.strokeWidth = density
      lightPaint.shader = LinearGradient(0f, rect.top, 0f, rect.bottom, OLD_LIGHT, OLD_LIGHT_STOPS, Shader.TileMode.CLAMP)
      canvas.drawRoundRect(rect.left + half, rect.top + half, rect.right - half, rect.bottom - half, radius - half, radius - half, lightPaint)
    }
  }

  @RequiresApi(33)
  private fun RuntimeShader.setShape(left: Float, top: Float, width: Float, height: Float, radius: Float) {
    setFloatUniform("origin", left, top)
    setFloatUniform("size", width, height)
    setFloatUniform("radius", radius)
    setFloatUniform("density", density)
    setFloatUniform("strength", lightStrength)
    setFloatUniform("edges", material.line, material.glow)
  }

  /** How strong the [line] on the edge and the [glow] inside of it are, against those of a button. */
  enum class Material(val line: Float, val glow: Float) {
    /** The floating buttons and bars. */
    PANE(1f, 1f),

    /** Menus, which are darker. */
    MENU(1.4f, 0.9f)
  }

  companion object {
    const val BLUR_RADIUS_DP = 28f
    const val BLUR_SCALE = 0.25f
    const val INV_BLUR_SCALE = 1f / BLUR_SCALE
    private const val SHADOW_BLUR_DP = 10f
    private const val SHADOW_OFFSET_DP = 4f
    private const val SHADOW_COLOR = 0x2E000000

    /** How far the light falls below the piece, the same as in [SHAPE]. */
    const val LIGHT_BELOW_DP = 5f

    private val OLD_LIGHT = intArrayOf(0x1AFFFFFF, 0x03FFFFFF, 0x03FFFFFF, 0x24FFFFFF)
    private val OLD_LIGHT_STOPS = floatArrayOf(0f, 0.3f, 0.6f, 1f)

    /**
     * The rounded rectangle and the light on it. [edgeOf] gives the way to the nearest edge and the distance to it, which
     * is negative inside. It works like the one in Kyant0/AndroidLiquidGlass, Copyright 2025 Kyant, Apache-2.0.
     */
    @Language("AGSL")
    const val SHAPE = """
      uniform float2 origin;
      uniform float2 size;
      uniform float radius;
      uniform float density;
      uniform float strength;
      uniform float2 edges;

      float3 edgeOf(float2 at) {
        float2 p = at - origin - size * 0.5;
        float2 corner = abs(p) - (size * 0.5 - radius);
        float gap = length(max(corner, 0.0)) - radius + min(max(corner.x, corner.y), 0.0);
        float2 way = corner.x < 0.0 && corner.y < 0.0
          ? float2(step(corner.y, corner.x), 1.0 - step(corner.y, corner.x))
          : max(corner, 0.0) / max(length(max(corner, 0.0)), 0.0001);
        return float3(sign(p) * way, gap);
      }

      float lightInside(float3 edge) {
        float depth = max(-edge.z, 0.0) / density;
        float up = max(-edge.y, 0.0);
        float down = max(edge.y, 0.0);
        float line = (1.0 - smoothstep(0.45, 1.6, depth)) * (0.01 + 0.085 * pow(up, 5.0) + 0.095 * pow(down, 2.4));
        float glow = exp(-depth * depth / 56.0) * 0.047 * (0.33 + 0.67 * down - 0.33 * up);
        return min((line * edges.x + glow * edges.y) * strength, 1.0);
      }

      float lightBelow(float3 edge) {
        float gap = max(edge.z, 0.0) / density;
        return min(max(1.0 - gap / 5.0, 0.0) * 0.025 * pow(max(edge.y, 0.0), 5.0) * strength, 1.0);
      }

      float coverOf(float3 edge) {
        return clamp(0.5 - edge.z, 0.0, 1.0);
      }
    """

    @Language("AGSL")
    const val LIGHT_SHADER = """
      $SHAPE

      half4 main(float2 at) {
        float3 edge = edgeOf(at);
        return half4(mix(lightBelow(edge), lightInside(edge), coverOf(edge)));
      }
    """

    @Language("AGSL")
    const val GLASS_SHADER = """
      uniform shader content;
      uniform float4 tint;
      $SHAPE

      float3 vivid(half4 behind) {
        float luma = dot(float3(behind.rgb), float3(0.213, 0.715, 0.072));
        return clamp(mix(float3(luma), float3(behind.rgb), 1.45), 0.0, float(behind.a));
      }

      float3 lightColor(float3 color) {
        float top = max(color.r, max(color.g, color.b));
        float3 hue = min(color * 1.15 / max(top, 0.235), 1.0);
        return 0.45 + 0.55 * mix(float3(1.0), hue, min(top / 0.35, 1.0));
      }

      half4 main(float2 at) {
        float3 edge = edgeOf(at);
        float cover = coverOf(edge);
        float below = lightBelow(edge);
        if (cover <= 0.0 && below <= 0.0) return half4(0.0);

        // Light from below comes out of the glass, so it has the color from just inside of the edge.
        half4 behind = content.eval(at - edge.xy * max(edge.z, 0.0) * 2.0);
        float3 color = vivid(behind);
        float3 light = lightColor(color);

        float shine = lightInside(edge);
        float alpha = float(behind.a) * (1.0 - tint.a) + tint.a;
        float3 glass = color * (1.0 - tint.a) + tint.rgb * tint.a;
        alpha += shine * (1.0 - alpha);
        glass = min(glass + light * shine, alpha);

        return half4(half3(mix(light * below, glass, cover)), half(mix(below, alpha, cover)));
      }
    """
  }
}
