package com.tiontec.yanchuan;

import android.graphics.*;
import android.view.*;
import java.util.*;

class Ink extends View {
  final Keyboard ime;
  final ArrayList<float[]> strokes = new ArrayList<>();
  final Paint paint = new Paint(1);
  final Path path = new Path();
  float[] buffer = new float[4096];
  int n;

  Ink(Keyboard k) {
    super(k);
    ime = k;
    paint.setColor(k.fg);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(k.dp(4));
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeJoin(Paint.Join.ROUND);
  }

  void undo() {
    if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
    ime.recognize();
    invalidate();
  }

  public boolean onTouchEvent(MotionEvent e) {
    int a = e.getActionMasked();
    if (a == 0) {
      n = 0;
      ime.cancelInk();
    }
    if (a == 3) {
      n = 0;
      invalidate();
      return true;
    }
    if (n < buffer.length) {
      buffer[n++] = e.getX();
      buffer[n++] = e.getY();
    }
    if (a == 1) {
      strokes.add(Arrays.copyOf(buffer, n));
      n = 0;
      ime.recognize();
    }
    invalidate();
    return true;
  }

  void drawLine(Canvas c, float[] p, int count) {
    if (count == 0) return;
    if (count == 2) {
      c.drawPoint(p[0], p[1], paint);
      return;
    }
    path.reset();
    path.moveTo(p[0], p[1]);
    for (int i = 2; i < count; i += 2) path.lineTo(p[i], p[i + 1]);
    c.drawPath(path, paint);
  }

  protected void onDraw(Canvas c) {
    for (float[] p : strokes) drawLine(c, p, p.length);
    drawLine(c, buffer, n);
  }
}
