package com.tiontec.yanchuan;

import android.content.*;
import android.net.Uri;
import java.io.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.zip.*;
import okhttp3.*;

class Packs {
  static final String URL =
      "https://github.com/Tiontec/yanchuan-android/releases/download/voice-v1/SenseVoice.zip";
  static final String MODEL = "model.int8.onnx", TOKENS = "tokens.txt";

  static File dir(Context c) {
    return new File(c.getNoBackupFilesDir(), "sense-v1");
  }

  static boolean ready(Context c) {
    return new File(dir(c), MODEL).isFile() && new File(dir(c), TOKENS).isFile();
  }

  static final AtomicBoolean busy = new AtomicBoolean();

  static String digest(byte[] bytes) {
    StringBuilder s = new StringBuilder();
    for (byte b : bytes) s.append(String.format(Locale.US, "%02x", b & 255));
    return s.toString();
  }

  static void install(Context context, Uri uri, Consumer<String> callback) {
    Context c = context.getApplicationContext();
    if (!busy.compareAndSet(false, true)) {
      callback.accept("正在处理语音包");
      return;
    }
    callback.accept("准备导入…");
    new Thread(
            () -> {
              File tmp = new File(c.getNoBackupFilesDir(), "sense-part");
              try {
                if (ready(c)) {
                  Diary.main.post(() -> callback.accept("增强包已安装"));
                  return;
                }
                if (c.getFilesDir().getUsableSpace() < 300L * 1024 * 1024)
                  throw new IOException("space");
                tmp.mkdirs();
                Diary.log(uri == null ? "下载增强包" : "从文件导入增强包");
                if (uri != null) {
                  try (InputStream in = c.getContentResolver().openInputStream(uri)) {
                    unpack(in, tmp, callback);
                  }
                } else {
                  try (Response r =
                      new OkHttpClient()
                          .newCall(new Request.Builder().url(URL).build())
                          .execute()) {
                    if (!r.isSuccessful() || r.body() == null) throw new IOException();
                    unpack(r.body().byteStream(), tmp, callback);
                  }
                }
                if (!tmp.renameTo(dir(c))) throw new IOException();
                Diary.log("增强包校验完成");
                Diary.main.post(() -> callback.accept("增强包已安装 · 可选择粤语或混合校准"));
              } catch (Exception e) {
                Diary.error("导入增强包", e);
                Diary.main.post(
                    () ->
                        callback.accept(
                            "space".equals(e.getMessage())
                                ? "需至少 300 MB 空间"
                                : "导入失败 · 可下载官方 ZIP 后在此导入"));
              } finally {
                for (String n : new String[] {MODEL, TOKENS}) new File(tmp, n).delete();
                tmp.delete();
                busy.set(false);
              }
            },
            "voice-pack")
        .start();
  }

  static void unpack(InputStream stream, File tmp, Consumer<String> callback) throws Exception {
    Set<String> found = new HashSet<>();
    long count = 0;
    try (ZipInputStream z = new ZipInputStream(new BufferedInputStream(stream, 65536))) {
      byte[] buffer = new byte[65536];
      ZipEntry e;
      while ((e = z.getNextEntry()) != null) {
        String name = e.getName();
        boolean model = name.equals(MODEL);
        boolean use = model || name.equals(TOKENS);
        if (!found.add(name) || found.size() > 10) throw new IOException();
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        try (FileOutputStream out = use ? new FileOutputStream(new File(tmp, name)) : null) {
          int n;
          while ((n = z.read(buffer)) != -1) {
            count += n;
            if (count > 260000000L) throw new IOException();
            if (use) {
              d.update(buffer, 0, n);
              out.write(buffer, 0, n);
            }
            if (count / 4194304 != (count - n) / 4194304) {
              long mb = count / 1048576;
              Diary.main.post(() -> callback.accept("正在展开 " + mb + " MB"));
            }
          }
        }
        if (use
            && !digest(d.digest())
                .equals(
                    model
                        ? "c71f0ce00bec95b07744e116345e33d8cbbe08cef896382cf907bf4b51a2cd51"
                        : "f449eb28dc567533d7fa59be34e2abca8784f771850c78a47fb731a31429a1dc"))
          throw new IOException();
      }
      if (!found.contains(MODEL) || !found.contains(TOKENS)) throw new IOException();
    }
  }
}
