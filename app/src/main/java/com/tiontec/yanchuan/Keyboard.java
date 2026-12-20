package com.tiontec.yanchuan;

import android.content.*;
import android.graphics.drawable.*;
import android.inputmethodservice.*;
import android.os.*;
import android.speech.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;

public class Keyboard extends InputMethodService {
  LinearLayout root, bar, row;
  TextView info;
  SharedPreferences prefs;
  int fg, key, accent, bg, height, mode, loaded = -1, stamp;
  boolean secure, upper, full;
  String typed = "";
  Ink ink;
  byte[] templates;
  Engine engine;
  final Handler ui = new Handler(Looper.getMainLooper());
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  Runnable auto;
  Voice voice;

  int dp(int i) {
    return Math.round(i * getResources().getDisplayMetrics().density);
  }

  int opt(String k) {
    return prefs.getInt(k, 0);
  }

  InputConnection ic() {
    return getCurrentInputConnection();
  }

  public boolean onEvaluateFullscreenMode() {
    return false;
  }

  public View onCreateInputView() {
    prefs = getSharedPreferences("prefs", 0);
    root = new LinearLayout(this);
    root.setOrientation(1);
    return root;
  }

  public void onStartInputView(EditorInfo e, boolean restarting) {
    super.onStartInputView(e, restarting);
    reset();
    int t = e.inputType & 0xfff;
    secure = t == 129 || t == 145 || t == 225 || t == 18;
    mode = (t & 15) == 2 || (t & 15) == 3 ? 2 : secure || (t & 0xfff) == 33 ? 1 : 0;
    upper = full = false;
    layout();
  }

  public void onFinishInputView(boolean finishing) {
    reset();
    super.onFinishInputView(finishing);
  }

  public void onFinishInput() {
    reset();
    super.onFinishInput();
  }

  public void onDestroy() {
    reset();
    worker.shutdownNow();
    super.onDestroy();
  }

  void reset() {
    cancelInk();
    typed = "";
    ink = null;
    if (voice != null) voice.close(false);
  }

  void cancelInk() {
    stamp++;
    if (auto != null) ui.removeCallbacks(auto);
  }

  LinearLayout line(int h) {
    row = new LinearLayout(this);
    row.setGravity(Gravity.CENTER);
    root.addView(row, -1, dp(h));
    return row;
  }

  TextView button(LinearLayout parent, String label, float weight, int color, Runnable click) {
    TextView v = new TextView(this);
    v.setText(label);
    v.setGravity(17);
    v.setSingleLine();
    v.setTextSize((label.length() > 1 ? 14 : 19) + (opt("size") == 1 ? 2 : 0));
    v.setTextColor(color == accent ? 0xffffffff : fg);
    GradientDrawable g = new GradientDrawable();
    g.setColor(color);
    g.setCornerRadius(dp(opt("theme") == 5 ? 3 : 10));
    v.setBackground(
        new RippleDrawable(android.content.res.ColorStateList.valueOf(0x4073c5ba), g, null));
    v.setOnClickListener(x -> click.run());
    v.setPadding(dp(2), 0, dp(2), 0);
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(weight == 0 ? -2 : 0, -1, weight);
    p.setMargins(dp(2), dp(3), dp(2), dp(3));
    parent.addView(v, p);
    return v;
  }

  void btn(String s, Runnable f) {
    button(row, s, 1, key, f);
  }

  void layout() {
    if (root == null) return;
    cancelInk();
    ink = null;
    root.removeAllViews();
    int theme = opt("theme");
    boolean dark =
        theme == 2 || theme == 0 && (getResources().getConfiguration().uiMode & 48) == 32;
    bg =
        dark
            ? 0xff182328
            : theme == 3
                ? 0xffdbeafa
                : theme == 4 ? 0xffdedfe4 : theme == 5 ? 0xffeeeeee : 0xffe3efed;
    fg = dark ? 0xffecf7f5 : 0xff153639;
    key = dark ? 0xff34434b : 0xffffffff;
    accent = theme == 3 ? 0xff316aa6 : 0xff09776e;
    height = new int[] {49, 57, 41}[opt("size")];
    if (getResources().getConfiguration().orientation == 2) height = 35;
    root.setBackgroundColor(bg);
    int pad = getResources().getDisplayMetrics().widthPixels / 6;
    root.setPadding(opt("hand") == 2 ? pad : dp(3), dp(3), opt("hand") == 1 ? pad : dp(3), dp(4));
    line(41);
    btn("拼音", () -> change(0));
    btn("九键", () -> change(3));
    btn("手写", () -> change(4));
    btn("更多", () -> change(5));
    button(
        row,
        voice == null ? "语音" : "结束",
        1,
        accent,
        () -> {
          if (voice != null) voice.stop();
          else speak();
        });
    HorizontalScrollView scroll = new HorizontalScrollView(this);
    scroll.setHorizontalScrollBarEnabled(false);
    bar = new LinearLayout(this);
    scroll.addView(bar);
    root.addView(scroll, -1, dp(41));
    status(
        secure
            ? "安全输入"
            : mode == 4
                ? "在下方写字 · 停顿后上屏"
                : mode == 3 ? "九键拼音" : mode == 1 ? "English" : mode == 0 ? "言川  ·  中文" : "言川");
    if (voice != null) {
      line(height * 3);
      button(row, "正在聆听  ·  点此完成", 1, accent, () -> voice.stop());
      line(height);
      btn(
          "取消听写",
          () -> {
            voice.close(false);
            layout();
          });
      return;
    }
    if (mode == 4) {
      ink = new Ink(this);
      ink.setBackgroundColor(key);
      root.addView(ink, -1, dp(height * (full ? 5 : 2)));
      line(height);
      btn("撤笔", () -> ink.undo());
      btn("清空", () -> change(4));
      btn(
          full ? "缩小" : "展开",
          () -> {
            full = !full;
            layout();
          });
      back();
    } else if (mode == 5) {
      line(height);
      btn("剪贴板", this::paste);
      btn("短语", this::phrases);
      btn(
          "新闻 ↗",
          () ->
              open(
                  new Intent(
                      Intent.ACTION_VIEW, android.net.Uri.parse("https://www.chinanews.com.cn/"))));
      line(height);
      btn("设置", () -> open(new Intent(this, Home.class)));
      btn("切换键盘", () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
      btn(
          "撤销",
          () -> {
            if (ic() != null) ic().performContextMenuAction(android.R.id.undo);
          });
      letters("😊😂👍❤️🎉🙏", true);
    } else if (mode == 3) {
      for (int i = 0; i < 3; i++) {
        line(height);
        for (int j = 0; j < 3; j++) {
          int num = 1 + i * 3 + j;
          String label =
              new String[] {"，", "ABC", "DEF", "GHI", "JKL", "MNO", "PQRS", "TUV", "WXYZ"}[num - 1];
          btn(
              label,
              () -> {
                if (num == 1) literal("，");
                else type("" + num);
              });
        }
        if (i == 0) back();
        else if (i == 1) btn("。", () -> literal("。"));
        else btn("123", () -> change(2));
      }
    } else if (mode == 2) {
      letters("1234567890", true);
      letters("+-×÷=％@#&_", true);
      line(height);
      chars("（）？！：；、");
      back();
    } else {
      letters("qwertyuiop", true);
      letters("asdfghjkl", true);
      line(height);
      btn(
          mode == 1 ? (upper ? "↑" : "⇧") : "，",
          () -> {
            if (mode == 1) {
              upper = !upper;
              layout();
            } else literal("，");
          });
      chars("zxcvbnm");
      back();
    }
    line(height);
    btn(mode == 2 ? "拼音" : "123", () -> change(mode == 2 ? 0 : 2));
    btn(mode == 1 ? "中" : "英", () -> change(mode == 1 ? 0 : 1));
    TextView space =
        button(
            row,
            "空格",
            2.5f,
            key,
            () -> {
              if (typed.isEmpty()) commit(" ");
              else flush();
            });
    space.setOnTouchListener(
        new View.OnTouchListener() {
          float start;
          boolean moved;

          public boolean onTouch(View v, MotionEvent e) {
            if (e.getAction() == 0) {
              start = e.getX();
              moved = false;
            }
            if (e.getAction() == 2 && Math.abs(start - e.getX()) > dp(14)) {
              flush();
              sendDownUpKeyEvents(e.getX() > start ? 22 : 21);
              start = e.getX();
              moved = true;
              v.setPressed(false);
            }
            return moved;
          }
        });
    btn(mode == 1 ? "." : "。", () -> literal(mode == 1 ? "." : "。"));
    if (mode == 5) back();
    button(
        row,
        "↵",
        1,
        accent,
        () -> {
          flush();
          if (!sendDefaultEditorAction(true)) sendDownUpKeyEvents(66);
        });
  }

  void chars(String s) {
    s.codePoints()
        .forEach(
            c -> {
              String a = new String(Character.toChars(c));
              btn(
                  upper ? a.toUpperCase(Locale.ROOT) : a,
                  () -> {
                    if (mode == 0 && c >= 'a' && c <= 'z') type(a);
                    else literal(upper ? a.toUpperCase(Locale.ROOT) : a);
                  });
            });
  }

  void letters(String s, boolean newRow) {
    if (newRow) line(height);
    chars(s);
  }

  void back() {
    btn(
        "⌫",
        () -> {
          if (!typed.isEmpty()) {
            typed = typed.substring(0, typed.length() - 1);
            suggest();
          } else sendDownUpKeyEvents(67);
        });
  }

  void change(int m) {
    flush();
    upper = false;
    mode = m;
    layout();
  }

  void commit(String s) {
    if (ic() != null && !s.isEmpty()) ic().commitText(s, 1);
  }

  void literal(String s) {
    flush();
    commit(s);
  }

  void status(String s) {
    bar.removeAllViews();
    info = button(bar, s, 0, bg, () -> {});
    info.setPadding(dp(10), 0, dp(10), 0);
    info.setTextSize(15);
  }

  void choice(String s, Runnable r) {
    button(bar, s, 0, key, r).setPadding(dp(12), 0, dp(12), 0);
  }

  void open(Intent i) {
    try {
      startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    } catch (Exception e) {
      status("无法打开");
    }
  }

  void paste() {
    if (secure) return;
    ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
    if (clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null)
      commit(clip.getItemAt(0).getText().toString());
    else status("暂无可用文字");
  }

  void phrases() {
    if (secure) return;
    status("短语");
    for (String w : prefs.getString("words", "你好\n谢谢\n稍后联系").split("\n"))
      if (!w.isEmpty()) choice(w, () -> commit(w));
  }

  void type(String s) {
    if (typed.length() < 40) typed += s;
    suggest();
  }

  void suggest() {
    status(typed.isEmpty() ? "言川" : typed);
    if (typed.isEmpty()) return;
    int id = mode * 2 + opt("fuzzy");
    if (loaded != id) {
      if (loaded == -id - 2) return;
      loaded = -id - 2;
      engine = null;
      worker.execute(
          () -> {
            try {
              Engine e = new Engine();
              e.load(getAssets().open("words"), id >= 6, id % 2 == 1);
              ui.post(
                  () -> {
                    if (loaded == -id - 2) {
                      loaded = id;
                      engine = e;
                      if (!typed.isEmpty()) suggest();
                    }
                  });
            } catch (Exception e) {
              ui.post(
                  () -> {
                    loaded = -1;
                    status("词库加载失败");
                  });
            }
          });
      return;
    }
    List<String> hits = engine.find(typed, opt("fuzzy") == 1);
    for (int i = 1; i < hits.size(); i++) {
      String word = hits.get(i);
      choice(
          word,
          () -> {
            commit(word);
            typed = typed.substring(Integer.parseInt(hits.get(0)));
            suggest();
          });
    }
  }

  void flush() {
    if (voice != null) voice.close(true);
    while (!typed.isEmpty()) {
      List<String> hits =
          engine == null ? Collections.emptyList() : engine.find(typed, opt("fuzzy") == 1);
      if (hits.isEmpty()) {
        commit(typed);
        typed = "";
      } else {
        commit(hits.get(1));
        typed = typed.substring(Integer.parseInt(hits.get(0)));
      }
    }
    status("言川");
  }

  void recognize() {
    cancelInk();
    int token = stamp;
    if (ink.strokes.isEmpty()) {
      status("请书写");
      return;
    }
    int[] q = Engine.sample(ink.strokes);
    worker.execute(
        () -> {
          try {
            if (templates == null)
              try (InputStream in = getAssets().open("ink");
                  ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] b = new byte[8192];
                int n;
                while ((n = in.read(b)) > 0) out.write(b, 0, n);
                templates = out.toByteArray();
              }
            List<String> r = Engine.match(templates, q);
            ui.post(
                () -> {
                  if (stamp != token) return;
                  status(r.isEmpty() ? "请重写" : "");
                  for (String w : r) choice(w, () -> write(w));
                  if (!r.isEmpty() && opt("delay") != 3) {
                    auto =
                        () -> {
                          if (stamp == token) write(r.get(0));
                        };
                    ui.postDelayed(auto, new int[] {850, 510, 1350}[opt("delay")]);
                  }
                });
          } catch (Exception ignored) {
            ui.post(() -> status("笔迹识别失败"));
          }
        });
  }

  void write(String s) {
    cancelInk();
    commit(s);
    ink.strokes.clear();
    ink.invalidate();
    status("继续书写");
  }

  void speak() {
    if (secure || opt("service") == 2) {
      status("语音已禁用");
      return;
    }
    if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
      status("请先在言川首页允许麦克风");
      return;
    }
    boolean local = opt("service") == 0;
    if (local
        && (Build.VERSION.SDK_INT < 31 || !SpeechRecognizer.isOnDeviceRecognitionAvailable(this))) {
      status("无设备端服务 · 更多 → 设置可选系统语音");
      return;
    }
    if (!local && !SpeechRecognizer.isRecognitionAvailable(this)) {
      status("手机未安装系统语音识别服务");
      return;
    }
    flush();
    try {
      voice = new Voice(local);
      layout();
      voice.start();
    } catch (Exception e) {
      if (voice != null) voice.close(false);
      layout();
      status("语音启动失败，请检查系统服务");
    }
  }

  class Voice implements RecognitionListener {
    final SpeechRecognizer sr;
    final InputConnection target = ic();
    String draft = "";
    boolean composing, stopping;
    Runnable timeout =
        () -> {
          if (voice == this) finish("识别超时");
        };

    Voice(boolean local) {
      sr =
          local && Build.VERSION.SDK_INT >= 31
              ? SpeechRecognizer.createOnDeviceSpeechRecognizer(Keyboard.this)
              : SpeechRecognizer.createSpeechRecognizer(Keyboard.this);
    }

    void start() {
      sr.setRecognitionListener(this);
      Intent i =
          new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
              .putExtra(
                  RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
              .putExtra(
                  RecognizerIntent.EXTRA_LANGUAGE,
                  new String[] {"zh-CN", "en-US", "yue-Hant-HK"}[opt("lang")])
              .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true);
      if (Build.VERSION.SDK_INT >= 33)
        i.putExtra(
            RecognizerIntent.EXTRA_ENABLE_FORMATTING, RecognizerIntent.FORMATTING_OPTIMIZE_LATENCY);
      sr.startListening(i);
      status("正在启动…");
    }

    void stop() {
      if (!stopping) {
        stopping = true;
        sr.stopListening();
        status("正在校准…");
        ui.postDelayed(timeout, 6000);
      }
    }

    void close(boolean keep) {
      if (voice != this) return;
      voice = null;
      ui.removeCallbacks(timeout);
      if (target != null && target == ic()) {
        if (keep && !draft.isEmpty()) target.commitText(draft, 1);
        else if (composing) {
          target.setComposingText("", 1);
          target.finishComposingText();
        }
      }
      sr.cancel();
      sr.destroy();
    }

    void finish(String s) {
      if (voice != this) return;
      close(true);
      layout();
      status(s);
    }

    String best(Bundle b) {
      ArrayList<String> a =
          b == null ? null : b.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
      return a == null || a.isEmpty() ? "" : a.get(0);
    }

    public void onPartialResults(Bundle b) {
      if (voice != this || target == null || ic() != target) return;
      String s = best(b);
      if (s.isEmpty()) return;
      draft = s;
      status(s);
      composing = target.setComposingText(s, 1);
    }

    public void onResults(Bundle b) {
      if (voice != this) return;
      String s = best(b);
      if (!s.isEmpty()) draft = s;
      if (opt("clean") == 1 && !draft.isEmpty()) {
        draft = draft.replaceFirst("^(嗯+|呃+)[，, ]*", "");
        if (!draft.isEmpty() && !draft.matches("(?s).*[。！？.!?]$"))
          draft += opt("lang") == 1 ? "." : "。";
      }
      finish(draft.isEmpty() ? "没有听清" : "已完成");
    }

    public void onError(int e) {
      finish(e == 9 ? "缺少录音权限" : e == 12 || e == 13 ? "语言不可用，请检查系统语音包" : "识别中断 · " + e);
    }

    public void onReadyForSpeech(Bundle b) {
      if (voice == this) status("正在聆听");
    }

    public void onBeginningOfSpeech() {}

    public void onRmsChanged(float f) {
      if (voice == this && draft.isEmpty() && !stopping)
        info.setText("正在聆听  " + "▏▎▍▌▋▊▉█".substring(0, Math.max(1, Math.min(8, (int) f + 2))));
    }

    public void onBufferReceived(byte[] b) {}

    public void onEndOfSpeech() {
      if (voice == this) {
        status("正在校准…");
        ui.removeCallbacks(timeout);
        ui.postDelayed(timeout, 6000);
      }
    }

    public void onEvent(int n, Bundle b) {}
  }
}
