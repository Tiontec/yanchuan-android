package com.tiontec.yanchuan;

import ai.onnxruntime.*;
import android.content.Context;
import android.graphics.*;
import java.io.*;
import java.nio.*;
import java.util.*;

final class InkReader {
  final Context context;
  OrtSession session;
  OrtEnvironment env;
  final ArrayList<String> labels = new ArrayList<>();
  byte[] templates;

  InkReader(Context c) {
    context = c;
  }

  void load() throws Exception {
    if (session != null) return;
    env = OrtEnvironment.getEnvironment();
    labels.clear();
    labels.add("");
    try (BufferedReader in =
        new BufferedReader(
            new InputStreamReader(context.getAssets().open("characters.txt"), "UTF-8"))) {
      String s;
      while ((s = in.readLine()) != null) labels.add(s);
    }
    labels.add(" ");
    try (OrtSession.SessionOptions opts = new OrtSession.SessionOptions();
        InputStream in = context.getAssets().open("models/ink.onnx")) {
      opts.setIntraOpNumThreads(2);
      opts.setInterOpNumThreads(1);
      opts.setMemoryPatternOptimization(false);
      opts.setCPUArenaAllocator(false);
      ByteBuffer model = ByteBuffer.allocateDirect(in.available());
      byte[] b = new byte[65536];
      int n;
      while ((n = in.read(b)) > 0) model.put(b, 0, n);
      model.flip();
      session = env.createSession(model, opts);
    }
  }

  void release() {
    if (session != null)
      try {
        session.close();
      } catch (Exception ignored) {
      } finally {
        session = null;
        labels.clear();
        templates = null;
      }
  }

  static RectF box(List<float[]> paths) {
    float l = Float.MAX_VALUE, t = l, r = -l, b = -l;
    for (float[] a : paths)
      for (int i = 0; i < a.length; i += 2) {
        l = Math.min(l, a[i]);
        t = Math.min(t, a[i + 1]);
        r = Math.max(r, a[i]);
        b = Math.max(b, a[i + 1]);
      }
    return new RectF(l, t, r, b);
  }

  // Split only at a clear line break. No pen-up segmentation of adjacent characters.
  static List<List<float[]>> lines(List<float[]> strokes, boolean vertical) {
    // Cluster by vertical projection across the complete line, so a top dot
    // followed by the body of one character does not become a separate row.
    List<float[]> sorted = new ArrayList<>(strokes);
    sorted.sort(Comparator.comparingDouble(line -> box(Collections.singletonList(line)).top));
    ArrayList<List<float[]>> rows = new ArrayList<>();
    List<float[]> row = new ArrayList<>();
    RectF total = box(strokes);
    float gap = Math.max(6, vertical ? total.width() * .09f : total.height() * .09f);
    float bottom = -Float.MAX_VALUE;
    for (float[] path : sorted) {
      RectF curr = box(Collections.singletonList(path));
      if (!row.isEmpty() && curr.top > bottom + gap && rows.size() < 5) {
        RectF previous = box(row);
        boolean enough =
            vertical
                ? previous.height() > .38f * total.width()
                : previous.height() > .22f * total.height()
                    && total.height() - curr.top + total.top > .22f * total.height();
        if (enough) {
          rows.add(row);
          row = new ArrayList<>();
        }
      }
      row.add(path);
      bottom = Math.max(bottom, curr.bottom);
    }
    rows.add(row);
    if (rows.size() == 1) return Collections.singletonList(strokes);
    for (List<float[]> group : rows) group.sort(Comparator.comparingInt(strokes::indexOf));
    return rows;
  }

  List<String> read(List<float[]> strokes, boolean vertical) throws Exception {
    List<List<float[]>> groups = lines(strokes, vertical);
    if (groups.size() == 1) return one(strokes);
    List<List<String>> rows = new ArrayList<>();
    for (List<float[]> row : groups) {
      List<String> r = one(row);
      if (r.isEmpty()) return one(strokes);
      rows.add(r);
    }
    List<String> results = new ArrayList<>();
    for (int i = 0; i < rows.size(); i++)
      for (int j = 0; j < Math.min(4, rows.get(i).size()); j++) {
        StringBuilder s = new StringBuilder();
        for (int k = 0; k < rows.size(); k++) s.append(rows.get(k).get(i == k ? j : 0));
        if (!results.contains(s.toString())) results.add(s.toString());
      }
    return results;
  }

  List<String> one(List<float[]> paths) throws Exception {
    RectF rect = box(paths);
    LinkedHashSet<String> result = new LinkedHashSet<>();
    List<String> fallback = Collections.emptyList();
    if (paths.size() <= 28) {
      if (templates == null)
        try (InputStream in = context.getAssets().open("ink");
            ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
          byte[] b = new byte[32768];
          int n;
          while ((n = in.read(b)) > 0) buf.write(b, 0, n);
          templates = buf.toByteArray();
        }
      fallback = Engine.match(templates, Engine.sample(paths));
    }
    if (paths.size() == 1 && rect.width() > rect.height() * 5) result.add("一");
    try {
      load();
      float scale = Math.min(40 / Math.max(rect.height(), 6), 368 / Math.max(1, rect.width()));
      if (paths.size() < 3 && rect.width() > rect.height() * 3)
        scale = Math.min(scale, 72 / Math.max(1, rect.width()));
      int width = Math.max(48, 8 * (int) Math.ceil((scale * rect.width() + 10) / 8));
      Bitmap bm = Bitmap.createBitmap(width, 48, Bitmap.Config.ARGB_8888);
      Canvas canvas = new Canvas(bm);
      canvas.drawColor(Color.WHITE);
      Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
      pen.setColor(Color.BLACK);
      pen.setStrokeCap(Paint.Cap.ROUND);
      pen.setStrokeJoin(Paint.Join.ROUND);
      pen.setStrokeWidth(2.25f);
      pen.setStyle(Paint.Style.STROKE);
      Path path = new Path();
      float x0 = (width - rect.width() * scale) / 2, y0 = (48 - rect.height() * scale) / 2;
      for (float[] a : paths) {
        path.reset();
        for (int j = 0; j < a.length; j += 2) {
          float x = (a[j] - rect.left) * scale + x0, y = (a[j + 1] - rect.top) * scale + y0;
          if (j == 0) {
            path.moveTo(x, y);
            canvas.drawPoint(x, y, pen);
          } else path.lineTo(x, y);
        }
        canvas.drawPath(path, pen);
      }
      int size = width * 48;
      int[] pixels = new int[size];
      bm.getPixels(pixels, 0, width, 0, 0, width, 48);
      bm.recycle();
      FloatBuffer input =
          ByteBuffer.allocateDirect(size * 12).order(ByteOrder.nativeOrder()).asFloatBuffer();
      for (int c = 0; c < 3; c++) for (int pixel : pixels) input.put((pixel & 255) / 127.5f - 1);
      input.rewind();
      try (OnnxTensor features = OnnxTensor.createTensor(env, input, new long[] {1, 3, 48, width});
          OrtSession.Result prediction =
              session.run(
                  Collections.singletonMap(session.getInputNames().iterator().next(), features))) {
        float[][] probs = ((float[][][]) prediction.get(0).getValue())[0];
        result.addAll(decode(probs));
      }
    } catch (Exception | LinkageError e) {
      Diary.error("手写模型", e);
      if (fallback.isEmpty()) throw new IOException();
    }
    result.addAll(fallback);
    result.remove("");
    return new ArrayList<>(result);
  }

  List<String> decode(float[][] probabilities) {
    int prev = -1;
    List<int[]> best = new ArrayList<>();
    for (float[] probs : probabilities) {
      int max = 0;
      for (int j = 1; j < probs.length; j++) if (probs[j] > probs[max]) max = j;
      if (max != prev && max != 0 && probs[max] > .09f) {
        int[] alt = new int[5];
        alt[0] = max;
        for (int j = 1; j < probs.length; j++) {
          if (j == max) continue;
          for (int k = 1; k < alt.length; k++)
            if (alt[k] == 0 || probs[j] > probs[alt[k]]) {
              for (int h = alt.length - 1; h > k; h--) alt[h] = alt[h - 1];
              alt[k] = j;
              break;
            }
        }
        best.add(alt);
      }
      prev = max;
    }
    ArrayList<String> text = new ArrayList<>();
    for (int k = 0; k < 5; k++)
      for (int j = 0; j < best.size() && text.size() < 14; j++) {
        StringBuilder s = new StringBuilder();
        for (int n = 0; n < best.size(); n++) s.append(labels.get(best.get(n)[j == n ? k : 0]));
        String word = s.toString().trim();
        if (!word.isEmpty() && !text.contains(word)) text.add(word);
      }
    return text;
  }
}
