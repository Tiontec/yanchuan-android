package com.tiontec.yanchuan;

import android.app.Application;
import android.content.*;
import android.os.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * App operations and numeric diagnostics only. Never pass user text, exception messages or URLs.
 */
public class Diary extends Application {
  static final ExecutorService io = Executors.newSingleThreadExecutor();
  static final Handler main = new Handler(Looper.getMainLooper());
  static File now, previous;
  static SharedPreferences settings;
  static volatile boolean enabled;
  static final int LIMIT = 80 * 1024;
  static String header;

  public void onCreate() {
    super.onCreate();
    now = new File(getNoBackupFilesDir(), "current.log");
    previous = new File(getNoBackupFilesDir(), "older.log");
    settings = getSharedPreferences("prefs", 0);
    enabled = settings.getBoolean("record", true);
    header =
        "言川输入法 1.0.0 · "
            + Build.MANUFACTURER
            + " "
            + Build.MODEL
            + " · Android "
            + Build.VERSION.RELEASE
            + " / API "
            + Build.VERSION.SDK_INT
            + " · "
            + Build.SUPPORTED_ABIS[0]
            + "\n";
    Thread.UncaughtExceptionHandler parent = Thread.getDefaultUncaughtExceptionHandler();
    Thread.setDefaultUncaughtExceptionHandler(
        (thread, error) -> {
          try {
            if (enabled) append("崩溃 " + summary(error));
          } finally {
            if (parent != null) parent.uncaughtException(thread, error);
          }
        });
    log("进程启动");
    if (Build.VERSION.SDK_INT >= 30)
      io.execute(
          () -> {
            try {
              java.util.List<android.app.ApplicationExitInfo> list =
                  getSystemService(android.app.ActivityManager.class)
                      .getHistoricalProcessExitReasons(null, 0, 1);
              if (!list.isEmpty()) {
                int reason = list.get(0).getReason();
                if (reason == 3 || reason == 4 || reason == 5 || reason == 6)
                  log(
                      "上次进程退出 "
                          + (reason == 3
                              ? "内存不足"
                              : reason == 4 ? "崩溃" : reason == 5 ? "原生库崩溃" : "未响应"));
              }
            } catch (Exception ignored) {
            }
          });
  }

  static String summary(Throwable t) {
    StringBuilder s = new StringBuilder();
    for (int i = 0; i < 3 && t != null; i++, t = t.getCause()) {
      s.append(" ").append(t.getClass().getSimpleName());
      for (StackTraceElement f : t.getStackTrace())
        if (f.getClassName().startsWith("com.tiontec.yanchuan")) {
          s.append(" ").append(f.getFileName()).append(":").append(f.getLineNumber());
          break;
        }
    }
    return s.toString();
  }

  static void error(String op, Throwable t) {
    log("异常 " + op + summary(t));
  }

  static void log(String op) {
    if (!enabled) return;
    long time = System.currentTimeMillis();
    io.execute(
        () -> {
          if (enabled) appendAt(time, op);
        });
  }

  static void append(String op) {
    appendAt(System.currentTimeMillis(), op);
  }

  static synchronized void appendAt(long time, String op) {
    if (now == null) return;
    try {
      if (now.length() >= LIMIT) {
        previous.delete();
        now.renameTo(previous);
      }
      try (FileOutputStream out = new FileOutputStream(now, true)) {
        out.write(
            (new SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.ROOT).format(new Date(time))
                    + "  "
                    + op
                    + "\n")
                .getBytes(StandardCharsets.UTF_8));
      }
    } catch (IOException ignored) {
    }
  }

  static void set(boolean on) {
    enabled = on;
    settings.edit().putBoolean("record", on).apply();
  }

  static void clear(Runnable done) {
    io.execute(
        () -> {
          synchronized (Diary.class) {
            previous.delete();
            now.delete();
          }
          main.post(done);
        });
  }

  static void read(Consumer<String> done) {
    io.execute(
        () -> {
          StringBuilder s = new StringBuilder(header);
          synchronized (Diary.class) {
            for (File f : new File[] {previous, now})
              if (f.isFile())
                try {
                  s.append(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
                } catch (Exception e) {
                  s.append("读取失败\n");
                }
          }
          main.post(() -> done.accept(s.toString()));
        });
  }
}
