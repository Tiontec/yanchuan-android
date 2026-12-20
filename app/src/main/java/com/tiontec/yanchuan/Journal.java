package com.tiontec.yanchuan;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.nio.charset.StandardCharsets;

public class Journal extends Activity {
  TextView log;
  ScrollView scroll;
  String pending;

  int dp(int v) {
    return (int) (getResources().getDisplayMetrics().density * v);
  }

  void btn(LinearLayout r, String label, Runnable action) {
    Button b = new Button(this);
    b.setText(label);
    b.setTextSize(14);
    b.setTextColor(0xff095858);
    b.setPadding(0, 0, 0, 0);
    b.setOnClickListener(v -> action.run());
    r.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
  }

  void say(String s) {
    Toast.makeText(this, s, Toast.LENGTH_SHORT).show();
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    LinearLayout list = new LinearLayout(this);
    list.setOrientation(1);
    list.setBackgroundColor(0xffeef6f5);
    list.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(
              dp(12),
              i.getSystemWindowInsetTop() + dp(12),
              dp(12),
              i.getSystemWindowInsetBottom() + dp(8));
          return i;
        });
    setContentView(list);
    TextView title = new TextView(this);
    title.setText("‹   运行日记");
    title.setTextSize(23);
    title.setTextColor(0xff103d40);
    title.setOnClickListener(v -> finish());
    list.addView(title);
    TextView note = new TextView(this);
    note.setText("仅保存在本机，滚动保留约 80–160 KB。含机型、时间、功能操作与错误，不含输入正文、音频或密钥。导出前可先检查。");
    note.setPadding(0, dp(10), 0, dp(5));
    list.addView(note);
    Switch sw = new Switch(this);
    sw.setText("记录运行情况");
    sw.setChecked(Diary.enabled);
    sw.setOnCheckedChangeListener((v, on) -> Diary.set(on));
    list.addView(sw);
    LinearLayout tools = new LinearLayout(this);
    list.addView(tools);
    btn(
        tools,
        "复制全部",
        () ->
            Diary.read(
                text -> {
                  try {
                    ClipData clip = ClipData.newPlainText("言川运行日记", text);
                    PersistableBundle hints = new PersistableBundle();
                    hints.putBoolean("android.content.extra.IS_SENSITIVE", true);
                    clip.getDescription().setExtras(hints);
                    getSystemService(ClipboardManager.class).setPrimaryClip(clip);
                    say("已复制全部日记");
                  } catch (Exception e) {
                    say("复制失败，请下载文本");
                  }
                }));
    btn(tools, "下载全部", () -> Diary.read(this::save));
    btn(tools, "刷新", this::refresh);
    btn(
        tools,
        "清空",
        () ->
            new AlertDialog.Builder(this)
                .setMessage("清空本机运行日记？已导出的文件会保留。")
                .setPositiveButton("清空", (d, i) -> Diary.clear(this::refresh))
                .setNegativeButton("取消", null)
                .show());
    scroll = new ScrollView(this);
    list.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    log = new TextView(this);
    log.setTextSize(13);
    log.setTextColor(0xff22474b);
    log.setTextIsSelectable(true);
    log.setPadding(dp(6), dp(8), dp(6), dp(8));
    scroll.addView(log);
    refresh();
  }

  void refresh() {
    Diary.read(
        s -> {
          log.setText(s);
          scroll.post(() -> scroll.fullScroll(View.FOCUS_DOWN));
        });
  }

  void save(String s) {
    String name = "Yanchuan-" + System.currentTimeMillis() + ".txt";
    if (Build.VERSION.SDK_INT < 29) {
      pending = s;
      startActivityForResult(
          new Intent(Intent.ACTION_CREATE_DOCUMENT)
              .setType("text/plain")
              .putExtra(Intent.EXTRA_TITLE, name),
          10);
      return;
    }
    Diary.io.execute(
        () -> {
          Uri u = null;
          try {
            ContentValues v = new ContentValues();
            v.put("_display_name", name);
            v.put("mime_type", "text/plain");
            v.put("is_pending", 1);
            u = getContentResolver().insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            write(u, s);
            v.clear();
            v.put("is_pending", 0);
            getContentResolver().update(u, v, null, null);
            runOnUiThread(() -> say("已保存至下载目录 / " + name));
          } catch (Exception e) {
            if (u != null)
              try {
                getContentResolver().delete(u, null, null);
              } catch (Exception ignored) {
              }
            fail(e);
          }
        });
  }

  void write(Uri u, String s) throws IOException {
    try (OutputStream out = getContentResolver().openOutputStream(u)) {
      out.write(s.getBytes(StandardCharsets.UTF_8));
    }
  }

  void fail(Exception e) {
    Diary.error("导出", e);
    runOnUiThread(() -> say("保存失败，请检查剩余空间"));
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == 10 && result == RESULT_OK && data != null && data.getData() != null)
      Diary.read(
          s ->
              Diary.io.execute(
                  () -> {
                    try {
                      write(data.getData(), pending == null ? s : pending);
                      runOnUiThread(() -> say("已保存"));
                    } catch (Exception e) {
                      fail(e);
                    }
                  }));
  }
}
