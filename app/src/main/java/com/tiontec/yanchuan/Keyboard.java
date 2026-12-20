package com.tiontec.yanchuan;

import android.content.*;
import android.graphics.drawable.*;
import android.inputmethodservice.*;
import android.os.*;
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
  int fg, key, accent, bg, height, mode, loaded = -1;
  volatile int stamp;
  boolean secure, upper, full;
  String typed = "";
  Ink ink;
  volatile int generation;
  InkReader reader;
  final SpeechModels models = new SpeechModels();
  final ExecutorService speech = Executors.newSingleThreadExecutor();
  final Runnable unload =
      () -> {
        if (!speech.isShutdown()) speech.execute(models::release);
      };
  final Runnable freeInk =
      () -> {
        if (!this.worker.isShutdown() && reader != null) this.worker.execute(reader::release);
      };
  TextView meterView;
  int taps;
  final ArrayDeque<String> clips = new ArrayDeque<>();
  final Runnable clearClips = clips::clear;
  boolean hold;
  final Runnable preheat =
      () -> {
        if (secure
            || this.voice != null
            || mode == 4
            || opt("disableSpeech") == 1
            || opt("warm") == 1
            || speech.isShutdown()) return;
        if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) return;
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        getSystemService(android.app.ActivityManager.class).getMemoryInfo(info);
        if (info.lowMemory || info.availMem < info.threshold + 180L * 1024 * 1024) return;
        int language = opt("language");
        this.ui.removeCallbacks(unload);
        speech.execute(
            () -> {
              try {
                if (models.selected != language) {
                  long start = SystemClock.elapsedRealtime();
                  models.load(this, language);
                  Diary.log("后台预热完成 " + (SystemClock.elapsedRealtime() - start) + "ms");
                }
              } catch (Exception | LinkageError e) {
                Diary.error("预热", e);
              }
            });
        this.ui.postDelayed(unload, 16000);
      };

  void releaseLater() {
    ui.removeCallbacks(unload);
    ui.postDelayed(unload, opt("language") > 1 ? 1500 : 18000);
  }

  void removeInkLater() {
    ui.removeCallbacks(freeInk);
    ui.postDelayed(freeInk, 6000);
  }

  Engine engine;
  final Handler ui = new Handler(Looper.getMainLooper());
  final ExecutorService worker = Executors.newSingleThreadExecutor();
  Runnable auto;
  Dictation voice;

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
    if (reader == null) reader = new InkReader(this);
    root =
        new LinearLayout(this) {
          public boolean dispatchTouchEvent(MotionEvent event) {
            int a = event.getActionMasked();
            if (hold && (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL)) {
              hold = false;
              if (voice != null) {
                if (a == MotionEvent.ACTION_UP) voice.stop();
                else {
                  voice.close(false);
                  Keyboard.this.layout();
                }
              }
              return true;
            }
            return super.dispatchTouchEvent(event);
          }
        };
    root.setOrientation(1);
    return root;
  }

  public void onStartInputView(EditorInfo e, boolean restarting) {
    super.onStartInputView(e, restarting);
    reset();
    int t = e.inputType & 0xfff;
    secure = t == 129 || t == 145 || t == 225 || t == 18;
    mode = (t & 15) == 2 || (t & 15) == 3 ? 2 : secure || (t & 0xfff) == 33 ? 1 : 0;
    upper = false;
    full = prefs.getBoolean("expanded", false);
    if (!secure && mode == 0 && opt("startup") != 0) mode = opt("startup") == 1 ? 3 : 4;
    if (!secure) Diary.log("键盘展开 " + getResources().getConfiguration().screenWidthDp + "dp");
    layout();
    if (!secure) ui.postDelayed(preheat, 180);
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
    ui.removeCallbacksAndMessages(null);
    if (reader != null) worker.execute(reader::release);
    speech.execute(models::release);
    speech.shutdown();
    worker.shutdown();
    super.onDestroy();
  }

  public void onTrimMemory(int level) {
    super.onTrimMemory(level);
    if (level >= TRIM_MEMORY_RUNNING_LOW) {
      clips.clear();
      if (typed.isEmpty()) {
        engine = null;
        loaded = -1;
      }
      if (voice == null) unload.run();
      if (ink == null) freeInk.run();
    }
  }

  void reset() {
    generation++;
    ui.removeCallbacks(preheat);
    hold = false;
    if (!secure && taps > 0) Diary.log("键盘操作合计 " + taps + " 次");
    taps = 0;
    removeInkLater();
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
    if (opt("theme") != 5 && color != bg) {
      g.setColors(
          color == accent
              ? new int[] {0xff168d83, accent}
              : new int[] {
                key,
                android.graphics.Color.argb(
                    195,
                    android.graphics.Color.red(key),
                    android.graphics.Color.green(key),
                    android.graphics.Color.blue(key))
              });
      g.setOrientation(GradientDrawable.Orientation.TOP_BOTTOM);
      g.setStroke(1, 0x38ffffff);
      v.setElevation(dp(1));
    }
    v.setBackground(
        new RippleDrawable(android.content.res.ColorStateList.valueOf(0x4073c5ba), g, null));
    if (parent != bar) {
      v.setAutoSizeTextTypeUniformWithConfiguration(
          dp(10),
          Math.max(dp(11), (int) v.getTextSize()),
          1,
          android.util.TypedValue.COMPLEX_UNIT_PX);
      v.setMinHeight(0);
      v.setIncludeFontPadding(false);
    }
    v.setOnClickListener(
        x -> {
          if (!secure) taps++;
          click.run();
        });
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
    int sh = getResources().getConfiguration().screenHeightDp;
    int sw = getResources().getConfiguration().screenWidthDp;
    height =
        Math.min(new int[] {48, 55, 40}[opt("size")], Math.max(30, (int) ((sh * .59f - 84) / 4)));
    if (getResources().getConfiguration().orientation == 2) height = Math.min(height, 34);
    int tool = sh < 420 ? 34 : 41;
    root.setBackgroundColor(bg);
    int pad = getResources().getDisplayMetrics().widthPixels / (sw < 355 ? 10 : 6);
    root.setPadding(opt("hand") == 2 ? pad : dp(3), dp(2), opt("hand") == 1 ? pad : dp(3), dp(4));
    line(tool);
    if (voice == null) {
      for (int m : new int[] {0, 3, 4, 5})
        button(
            row,
            new String[] {"拼音", "", "", "九键", "手写", "更多"}[m],
            1,
            m == mode ? accent : key,
            () -> change(m));
      TextView talk = button(row, "语音", 1.1f, accent, this::speak);
      talk.setOnLongClickListener(
          v -> {
            speak();
            hold = voice != null;
            return true;
          });
    } else {
      button(
          row,
          "取消本句",
          1,
          key,
          () -> {
            voice.close(false);
            layout();
          });
      TextView pause = button(row, "暂停", 1, key, () -> {});
      pause.setOnClickListener(
          v -> {
            if (voice != null) {
              voice.pause();
              pause.setText(voice.paused ? "继续" : "暂停");
            }
          });
      button(row, "完成", 1, accent, () -> voice.stop());
    }
    button(row, "收起", voice == null ? 1 : 0.85f, key, this::hide);
    HorizontalScrollView scroll = new HorizontalScrollView(this);
    scroll.setHorizontalScrollBarEnabled(false);
    bar = new LinearLayout(this);
    scroll.addView(bar);
    root.addView(scroll, -1, dp(tool));
    status(
        secure
            ? "安全输入"
            : mode == 4
                ? "连写后可选字或点完成"
                : mode == 3 ? "九键拼音" : mode == 1 ? "English" : mode == 0 ? "言川  ·  中文" : "言川");
    if (voice != null) {
      line(height * 2);
      meterView = button(row, "正在打开麦克风", 1, bg, () -> {});
      meterView.setTextSize(18);
      meterView.setClickable(false);
      line(height * 2);
      button(row, "点此结束听写", 1, accent, () -> voice.stop());
      status("准备中 · 无需系统语音服务");
      return;
    }
    if (mode == 4) {
      ui.removeCallbacks(freeInk);
      ui.removeCallbacks(preheat);
      ui.removeCallbacks(unload);
      unload.run();
      ink = new Ink(this);
      GradientDrawable paper = new GradientDrawable();
      paper.setColor(key);
      paper.setCornerRadius(dp(13));
      ink.setBackground(paper);
      int space = Math.max(80, (int) (sh * (full ? .83 : .67)) - 2 * tool - 2 * height);
      root.addView(ink, -1, dp(full ? space : Math.min(space, height * 4)));
      line(height);
      btn(
          new String[] {"连写", "叠写", "竖写"}[opt("inkMode")],
          () -> {
            int which = (opt("inkMode") + 1) % 3;
            prefs.edit().putInt("inkMode", which).apply();
            Diary.log("切换手写方式 " + which);
            resizeInk();
          });
      btn(
          "撤笔",
          () -> {
            Diary.log("手写撤笔");
            ink.undo();
          });
      btn(
          "清空",
          () -> {
            cancelInk();
            ink.strokes.clear();
            ink.invalidate();
            status("已清空");
            Diary.log("清空手写");
          });
      btn(
          full ? "缩小" : "展开",
          () -> {
            full = !full;
            prefs.edit().putBoolean("expanded", full).apply();
            resizeInk();
          });
      button(row, "完成", 1, accent, () -> recognize(true));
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
      line(height);
      btn("日记", () -> open(new Intent(this, Journal.class)));
      btn("润色", () -> assist(0));
      btn("翻译", () -> assist(1));
      btn("回复", () -> assist(2));
      btn("表情", () -> change(6));
    } else if (mode == 6) {
      letters("😊😂👍❤🎉🙏🤣", true);
      letters("😁😘🤗🙈💪👌🤝", true);
      letters("🌹✨💕🌙☀💯🎁", true);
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
              if (mode == 4 && !ink.strokes.isEmpty()) recognize(true);
              else if (typed.isEmpty()) commit(" ");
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
    if (mode == 5 || mode == 6) back();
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
    if (!secure) Diary.log("模式 · " + new String[] {"拼音", "英文", "数字", "九键", "手写", "更多", "表情"}[m]);
    generation++;
    if (mode == 4 && m != 4) removeInkLater();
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
    if (bar == null) return;
    bar.removeAllViews();
    info = button(bar, s, 0, bg, () -> {});
    info.setPadding(dp(10), 0, dp(10), 0);
    info.setTextSize(15);
    info.setClickable(false);
    bar.post(
        () -> {
          if (bar != null && bar.getParent() instanceof HorizontalScrollView)
            ((HorizontalScrollView) bar.getParent()).scrollTo(0, 0);
        });
  }

  void choice(String s, Runnable r) {
    button(bar, s, 0, key, r).setPadding(dp(12), 0, dp(12), 0);
  }

  void open(Intent i) {
    try {
      startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
    } catch (Exception e) {
      Diary.error("打开功能", e);
      status("无法打开");
    }
  }

  void paste() {
    if (secure) return;
    Diary.log("打开剪贴板");
    if (opt("history") == 0) clips.clear();
    try {
      ClipData clip = getSystemService(ClipboardManager.class).getPrimaryClip();
      String current =
          clip != null && clip.getItemCount() > 0 && clip.getItemAt(0).getText() != null
              ? clip.getItemAt(0).getText().toString()
              : "";
      boolean sensitive =
          clip != null
              && clip.getDescription().getExtras() != null
              && clip.getDescription().getExtras().getBoolean("android.content.extra.IS_SENSITIVE");
      if (!sensitive && !current.isEmpty() && current.length() <= 500 && opt("history") == 1) {
        clips.remove(current);
        clips.addFirst(current);
        if (clips.size() > 8) clips.removeLast();
        ui.removeCallbacks(clearClips);
        ui.postDelayed(clearClips, 300000);
      }
      status(current.isEmpty() ? "暂无内容" : "");
      if (!current.isEmpty()) {
        choice(
            "粘贴",
            () -> {
              commit(current);
              status("已粘贴");
            });
        if (!sensitive && current.length() < 501)
          choice(
              "固定为短语",
              () -> {
                String before = prefs.getString("words", "你好\n谢谢\n稍后联系");
                prefs.edit().putString("words", current.replace('\n', ' ') + "\n" + before).apply();
                status("已固定");
                Diary.log("固定短语");
              });
      }
      if (!clips.isEmpty())
        choice(
            "清历史",
            () -> {
              clips.clear();
              status("已清空临时记录");
            });
      for (String item : clips)
        choice(
            item.substring(0, Math.min(16, item.length())),
            () -> {
              commit(item);
              status("已粘贴");
            });
    } catch (Exception e) {
      Diary.error("剪贴板", e);
      status("当前无法读取");
    }
  }

  void phrases() {
    if (secure) return;
    Diary.log("短语");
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
              Diary.error("拼音词库", e);
              ui.post(
                  () -> {
                    loaded = -1;
                    status("词库加载失败");
                  });
            }
          });
      return;
    }
    if (!secure && mode == 0) {
      for (String entry : prefs.getString("personal", "").split("\n")) {
        String[] item = entry.trim().split(" +", 2);
        if (item.length == 2 && item[0].equals(typed))
          choice(
              item[1],
              () -> {
                commit(item[1]);
                typed = "";
                suggest();
              });
      }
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
    if (mode == 0 && !typed.isEmpty() && !secure) {
      for (String entry : prefs.getString("personal", "").split("\n")) {
        String[] item = entry.trim().split(" +", 2);
        if (item.length == 2 && item[0].equals(typed)) {
          commit(item[1]);
          typed = "";
          break;
        }
      }
    }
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

  void hide() {
    if (!secure) Diary.log("收起键盘");
    if (voice != null) voice.close(true);
    if (!typed.isEmpty()) flush();
    cancelInk();
    requestHideSelf(0);
  }

  void meter(String line, int level) {
    if (meterView != null && voice != null && !voice.stopped) {
      int n = Math.min(12, 1 + (int) Math.sqrt(level / 110f));
      StringBuilder wave = new StringBuilder();
      for (int i = 0; i < 12; i++) wave.append(i < n ? "▮" : "·");
      meterView.setText(line + "   " + wave);
    }
  }

  void speak() {
    if (secure || opt("disableSpeech") == 1) {
      status("语音已禁用");
      return;
    }
    if (checkSelfPermission("android.permission.RECORD_AUDIO") != 0) {
      Diary.log("缺少录音权限");
      status("请在言川首页允许麦克风");
      choice("去授权", () -> open(new Intent(this, Home.class)));
      return;
    }
    if (voice != null || ic() == null) return;
    if (opt("language") > 1 && !Packs.ready(this)) {
      status("请先在设置下载增强包");
      return;
    }
    flush();
    generation++;
    ui.removeCallbacks(unload);
    ui.removeCallbacks(freeInk);
    if (reader != null) worker.execute(reader::release);
    engine = null;
    loaded = -1;
    ui.removeCallbacks(preheat);
    voice = new Dictation(this);
    layout();
    voice.start();
  }

  void resizeInk() {
    ArrayList<float[]> copy = new ArrayList<>(ink.strokes);
    layout();
    ink.strokes.addAll(copy);
    ink.invalidate();
    if (!copy.isEmpty()) recognize(false);
  }

  void recognize(boolean now) {
    cancelInk();
    int token = stamp;
    if (ink == null || ink.strokes.isEmpty()) {
      status("请书写");
      return;
    }
    List<float[]> copy = new ArrayList<>(ink.strokes);
    int which = opt("inkMode"), speed = opt("delay");
    long start = SystemClock.uptimeMillis();
    int wait =
        which == 1 ? new int[] {520, 330, 850, 0}[speed] : new int[] {1450, 900, 2300, 0}[speed];
    auto =
        () ->
            worker.execute(
                () -> {
                  if (token != stamp) return;
                  try {
                    List<String> list = reader.read(copy, which == 2);
                    ui.post(
                        () -> {
                          if (token != stamp || ink == null) return;
                          if (!secure)
                            Diary.log(
                                "手写识别 "
                                    + (SystemClock.uptimeMillis() - start)
                                    + "ms · 候选 "
                                    + list.size());
                          if (list.isEmpty()) {
                            status("请重写");
                            return;
                          }
                          if (now) {
                            write(list.get(0));
                            return;
                          }
                          status("");
                          for (String w : list) choice(w, () -> write(w));
                          if (speed != 3) {
                            auto =
                                () -> {
                                  if (token == stamp && ink != null) write(list.get(0));
                                };
                            ui.postDelayed(
                                auto, Math.max(100, wait - (SystemClock.uptimeMillis() - start)));
                          }
                        });
                  } catch (Exception | LinkageError e) {
                    Diary.error("笔迹识别", e);
                    ui.post(
                        () -> {
                          if (token == stamp) status("识别失败 · 请重写");
                        });
                  }
                });
    ui.postDelayed(auto, now ? 0 : which == 1 ? 100 : 195);
  }

  void write(String s) {
    cancelInk();
    commit(s);
    ink.strokes.clear();
    ink.invalidate();
    status("继续书写");
  }

  void assist(int action) {
    if (secure || ic() == null) return;
    CharSequence selection = ic().getSelectedText(0);
    if (selection == null || selection.length() == 0 || selection.length() > 1500) {
      status("请选中 1–1500 字");
      return;
    }
    if (opt("route") == 0 || !prefs.contains("api0") && !prefs.contains("api1")) {
      status("需先授权百炼线路");
      return;
    }
    String input = selection.toString();
    int token = ++generation;
    InputConnection dest = ic();
    status("将选中文字发至百炼");
    choice(
        "同意并发送",
        () -> {
          if (generation != token || ic() != dest) return;
          status("处理中…");
          Diary.log("文本助手 " + action);
          worker.execute(
              () -> {
                try {
                  String output = Writing.run(prefs, input, action);
                  ui.post(
                      () -> {
                        if (token != generation || dest != ic()) return;
                        status("预览");
                        choice(
                            "替换",
                            () -> {
                              if (token == generation
                                  && dest == ic()
                                  && input.contentEquals(String.valueOf(dest.getSelectedText(0)))) {
                                dest.commitText(output, 1);
                                status("已替换");
                              } else status("选区已改变");
                            });
                        choice(output, () -> {});
                      });
                } catch (Exception e) {
                  Diary.error("文本助手", e);
                  ui.post(
                      () -> {
                        if (token == generation) status("请求失败，请检查授权");
                      });
                }
              });
        });
  }
}
