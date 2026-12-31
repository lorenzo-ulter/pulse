package org.thoughtcrime.securesms.components;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;
import android.view.ViewOutlineProvider;

import androidx.annotation.NonNull;

public class CornerMask {

  private final View    view;
  private final float[] radii      = new float[8];
  private final Paint   clearPaint = new Paint();
  private final Path    outline    = new Path();
  private final Path    corners    = new Path();
  private final RectF   bounds     = new RectF();
  private final Rect    clipRect   = new Rect();
  private final RectF   lastBounds = new RectF();

  private boolean useOutlineClip = true;
  private boolean pathDirty      = true;

  public CornerMask(@NonNull View view) {
    this.view = view;

    clearPaint.setColor(Color.BLACK);
    clearPaint.setStyle(Paint.Style.FILL);
    clearPaint.setAntiAlias(true);
    clearPaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.CLEAR));

    view.setOutlineProvider(new ViewOutlineProvider() {
      @Override
      public void getOutline(View v, Outline out) {
        if (useOutlineClip) {
          out.setRoundRect(0, 0, v.getWidth(), v.getHeight(), radii[0]);
        } else {
          out.setRect(0, 0, v.getWidth(), v.getHeight());
        }
      }
    });
    view.setClipToOutline(true);
  }

  public void mask(Canvas canvas) {
    if (useOutlineClip) {
      return;
    }

    canvas.getClipBounds(clipRect);
    bounds.set(clipRect);

    if (pathDirty || !bounds.equals(lastBounds)) {
      lastBounds.set(bounds);
      pathDirty = false;

      corners.rewind();
      corners.addRoundRect(bounds, radii, Path.Direction.CW);

      outline.rewind();
      outline.addRect(bounds, Path.Direction.CW);
      outline.op(corners, Path.Op.DIFFERENCE);
    }

    canvas.drawPath(outline, clearPaint);
  }

  public void setRadius(int radius) {
    setRadii(radius, radius, radius, radius);
  }

  public void setRadii(int topLeft, int topRight, int bottomRight, int bottomLeft) {
    setRadii((float) topLeft, (float) topRight, (float) bottomRight, (float) bottomLeft);
  }

  public void setRadii(float topLeft, float topRight, float bottomRight, float bottomLeft) {
    if (radii[0] == topLeft && radii[2] == topRight && radii[4] == bottomRight && radii[6] == bottomLeft) {
      return;
    }
    radii[0] = radii[1] = topLeft;
    radii[2] = radii[3] = topRight;
    radii[4] = radii[5] = bottomRight;
    radii[6] = radii[7] = bottomLeft;
    onRadiiChanged();
  }

  public void setTopLeftRadius(int radius) {
    if (radii[0] == radius) return;
    radii[0] = radii[1] = radius;
    onRadiiChanged();
  }

  public void setTopRightRadius(int radius) {
    if (radii[2] == radius) return;
    radii[2] = radii[3] = radius;
    onRadiiChanged();
  }

  public void setBottomRightRadius(int radius) {
    if (radii[4] == radius) return;
    radii[4] = radii[5] = radius;
    onRadiiChanged();
  }

  public void setBottomLeftRadius(int radius) {
    if (radii[6] == radius) return;
    radii[6] = radii[7] = radius;
    onRadiiChanged();
  }

  private void onRadiiChanged() {
    pathDirty = true;
    boolean uniform = radii[0] == radii[2] && radii[0] == radii[4] && radii[0] == radii[6];
    if (uniform != useOutlineClip) {
      useOutlineClip = uniform;
      view.setClipToOutline(uniform);
      view.setLayerType(uniform ? View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE, null);
    }
    if (uniform) {
      view.invalidateOutline();
    }
  }

  public float[] getRadii() {
    return radii;
  }
}
