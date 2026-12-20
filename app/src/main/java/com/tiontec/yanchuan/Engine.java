package com.tiontec.yanchuan;

import java.io.*;
import java.util.*;

class Engine {
  static String digits(String s) {
    StringBuilder b = new StringBuilder();
    for (char c : s.toCharArray())
      if (c >= 'a' && c <= 'z') b.append("22233344455566677778889999".charAt(c - 'a'));
    return b.toString();
  }

  static String fold(String s) {
    return s.replace("zh", "z").replace("sh", "s").replace("ch", "c");
  }

  final HashMap<String, String> dict = new HashMap<>();

  void load(InputStream input, boolean nine, boolean fuzzy) throws Exception {
    try (BufferedReader r = new BufferedReader(new InputStreamReader(input, "UTF-8"))) {
      String l;
      while ((l = r.readLine()) != null) {
        int i = l.indexOf(' ');
        String k = l.substring(0, i), v = l.substring(i + 1);
        if (nine) k = digits(k);
        else if (fuzzy) k = fold(k);
        String prev = dict.get(k);
        if (prev == null) dict.put(k, v);
        else if (prev.length() < 180) dict.put(k, prev + " " + v);
      }
    }
  }

  List<String> find(String key, boolean fuzzy) {
    for (int i = key.length(); i > 0; i--) {
      String q = key.substring(0, i);
      String v = dict.get(fuzzy ? fold(q) : q);
      if (v != null) return Arrays.asList((i + " " + v).split(" "));
    }
    return Collections.emptyList();
  }

  static int[] sample(List<float[]> strokes) {
    float x = Float.MAX_VALUE, y = x, X = -x, Y = -x;
    for (float[] a : strokes)
      for (int i = 0; i < a.length; i += 2) {
        x = Math.min(x, a[i]);
        X = Math.max(X, a[i]);
        y = Math.min(y, a[i + 1]);
        Y = Math.max(Y, a[i + 1]);
      }
    float scale = 180 / Math.max(1, Math.max(X - x, Y - y));
    int[] out = new int[12 * strokes.size()];
    int n = 0;
    for (float[] a : strokes) {
      float[] d = new float[a.length / 2];
      for (int i = 1; i < d.length; i++)
        d[i] = d[i - 1] + (float) Math.hypot(a[i * 2] - a[i * 2 - 2], a[i * 2 + 1] - a[i * 2 - 1]);
      for (int i = 0; i < 6; i++) {
        float t = d[d.length - 1] * i / 5;
        int j = 0;
        while (j < d.length - 1 && d[j] < t) j++;
        int k = Math.max(0, j - 1);
        float u = (t - d[k]) / Math.max(.001f, d[j] - d[k]);
        for (int h = 0; h < 2; h++)
          out[n++] =
              Math.round(
                  100
                      + scale
                          * (a[k * 2 + h] * (1 - u)
                              + a[j * 2 + h] * u
                              - (h == 0 ? x + X : y + Y) / 2));
      }
    }
    return out;
  }

  static List<String> match(byte[] data, int[] points) {
    ArrayList<String> r = new ArrayList<>();
    ArrayList<Integer> scores = new ArrayList<>();
    for (int i = 0; i < data.length; ) {
      char c = (char) ((data[i] & 255) * 256 + (data[i + 1] & 255));
      int len = (data[i + 2] & 255) * 12;
      i += 3;
      if (len == points.length) {
        int score = 0;
        for (int k = 0; k < len; k++) {
          int diff = points[k] - (data[i + k] & 255);
          score += diff * diff;
        }
        int j = 0;
        while (j < scores.size() && scores.get(j) <= score) j++;
        if (j < 16) {
          r.add(j, "" + c);
          scores.add(j, score);
          if (r.size() > 16) {
            r.remove(16);
            scores.remove(16);
          }
        }
      }
      i += len;
    }
    return r;
  }
}
