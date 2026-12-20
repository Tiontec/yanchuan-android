package com.tiontec.yanchuan;

import android.app.*;
import android.content.*;
import android.graphics.drawable.*;
import android.os.*;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;

public class Home extends Activity {
  LinearLayout list;

  int d(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  TextView line(String title, int size, Runnable action) {
    TextView v = new TextView(this);
    v.setText(title);
    v.setTextSize(size);
    v.setTextColor(0xff134547);
    v.setPadding(d(16), d(13), d(16), d(13));
    if (action != null) {
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(d(18));
      bg.setColor(0xffffffff);
      v.setBackground(
          new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33167772), bg, null));
      v.setOnClickListener(x -> action.run());
    }
    LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
    p.bottomMargin = d(7);
    list.addView(v, p);
    return v;
  }

  void option(String title, String key, String[] items) {
    SharedPreferences p = getSharedPreferences("prefs", 0);
    TextView v = line("", 16, () -> {});
    Runnable refresh = () -> v.setText(title + "     " + items[p.getInt(key, 0)] + "   ›");
    refresh.run();
    v.setOnClickListener(
        x ->
            new AlertDialog.Builder(this)
                .setTitle(title)
                .setSingleChoiceItems(
                    items,
                    p.getInt(key, 0),
                    (dialog, i) -> {
                      p.edit().putInt(key, i).apply();
                      refresh.run();
                      dialog.dismiss();
                    })
                .show());
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    ScrollView scroll = new ScrollView(this);
    scroll.setBackgroundColor(0xffebf5f2);
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom());
          return i;
        });
    list = new LinearLayout(this);
    list.setOrientation(1);
    list.setPadding(d(16), d(24), d(16), d(24));
    scroll.addView(list);
    setContentView(scroll);
    line("言川   /   YANCHUAN     0.1", 13, null);
    line("随口说，随心写", 29, null);
    line(
        "01    启用言川输入法",
        17,
        () -> startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS)));
    line(
        "02    切换到言川",
        17,
        () -> getSystemService(InputMethodManager.class).showInputMethodPicker());
    line(
        "03    允许麦克风",
        17,
        () -> requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, 1));
    EditText e = new EditText(this);
    e.setHint("在这里试试拼音、手写或语音");
    e.setMinLines(2);
    list.addView(e);
    line("语音由手机的识别服务处理。默认仅用设备端，需 Android 12 或以上及可用模型。选择系统模式可能向服务商发送音频。言川不保存录音。", 14, null);
    option("语音服务", "service", new String[] {"仅设备端", "系统服务（可能联网）", "关闭语音"});
    option("识别语言", "lang", new String[] {"普通话", "英语", "粤语（视设备支持）"});
    option("语音整理", "clean", new String[] {"保留原话", "删口头禅、补句号"});
    option("键盘外观", "theme", new String[] {"跟随系统", "清透白", "月夜黑", "冰川蓝", "薄雾灰", "纯净"});
    option("按键大小", "size", new String[] {"标准", "大字", "紧凑"});
    option("单手模式", "hand", new String[] {"关闭", "靠左", "靠右"});
    option("手写停顿", "delay", new String[] {"正常", "快速", "慢速", "手动选字"});
    option("模糊拼音", "fuzzy", new String[] {"关闭", "平翘舌兼容"});
    line("常用短语与词库 · 每行一条，保存在本机", 15, null);
    SharedPreferences prefs = getSharedPreferences("prefs", 0);
    EditText words = new EditText(this);
    words.setText(prefs.getString("words", "你好\n谢谢\n稍后联系"));
    list.addView(words);
    line(
        "保存短语",
        16,
        () -> {
          prefs.edit().putString("words", words.getText().toString()).apply();
          Toast.makeText(this, "已保存", 0).show();
        });
    line(
        "清除短语",
        16,
        () -> {
          words.setText("");
          prefs.edit().putString("words", "").apply();
        });
    line("新闻入口通过浏览器打开外部网站。剪贴板仅在点击时读取当前一条。拼音与手写在本机运行，不学习聊天记录。", 14, null);
  }
}
