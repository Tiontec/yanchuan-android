package com.tiontec.yanchuan;

import android.graphics.*;
import android.view.*;
import java.util.*;

class Ink extends View {
  final Keyboard ime;
  final ArrayList<float[]> strokes = new ArrayList<>();
  final Paint paint = new Paint(1), guide = new Paint(1);
  final Path path = new Path();
  final float[] buffer = new float[8192];
  int n;

  Ink(Keyboard k) {
    super(k);
    ime = k;
    paint.setColor(
        k.opt("penColor") == 1 ? 0xff369dea : k.opt("penColor") == 2 ? 0xffec615b : k.fg);
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(k.dp(new int[] {3, 2, 5}[k.opt("pen")]));
    paint.setStrokeCap(Paint.Cap.ROUND);
    paint.setStrokeJoin(Paint.Join.ROUND);
    guide.setColor(k.fg);
    guide.setAlpha(65);
    guide.setTextSize(k.dp(15));
    guide.setTextAlign(Paint.Align.CENTER);
    setContentDescription("手写区域");
  }

  void undo() {
    if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
    ime.recognize(false);
    invalidate();
  }

  void push(float x, float y) {
    if (n + 2 <= buffer.length) {
      buffer[n++] = x;
      buffer[n++] = y;
    }
  }

  public boolean onTouchEvent(MotionEvent e) {
    int a = e.getActionMasked();
    if (a == MotionEvent.ACTION_DOWN) {
      if (strokes.size() >= 160) {
        ime.status("请先选字或清空");
        return false;
      }
      n = 0;
      ime.cancelInk();
      ime.status("书写中");
    }
    if (a == MotionEvent.ACTION_CANCEL) {
      n = 0;
      invalidate();
      ime.recognize(false);
      return true;
    }
    if (a == 0 || a == 1 || a == 2) {
      for (int i = 0; i < e.getHistorySize(); i++) push(e.getHistoricalX(i), e.getHistoricalY(i));
      push(e.getX(), e.getY());
      if (a == 1) {
        strokes.add(Arrays.copyOf(buffer, n));
        n = 0;
        ime.recognize(false);
      }
      invalidate();
    }
    return true;
  }

  void drawLine(Canvas c, float[] p, int count) {
    if (count == 0) return;
    c.drawPoint(p[0], p[1], paint);
    path.reset();
    path.moveTo(p[0], p[1]);
    for (int i = 2; i < count; i += 2) path.lineTo(p[i], p[i + 1]);
    c.drawPath(path, paint);
  }

  protected void onDraw(Canvas c) {
    if (strokes.isEmpty() && n == 0)
      c.drawText(
          new String[] {"从左到右，连写一行", "原地写字，短停换下一个", "从上到下，字间留空"}[ime.opt("inkMode")],
          getWidth() / 2f,
          getHeight() / 2f,
          guide);
    for (float[] p : strokes) drawLine(c, p, p.length);
    drawLine(c, buffer, n);
  }
}
