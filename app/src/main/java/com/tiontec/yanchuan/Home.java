package com.tiontec.yanchuan;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.Uri;
import android.os.*;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.*;
import android.widget.*;
import java.io.*;
import java.util.*;

public class Home extends Activity {
  LinearLayout list;
  SharedPreferences p;
  TextView mic, pack, testStatus;
  EditText test;

  int d(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  TextView line(String title, int size, Runnable action) {
    TextView v = new TextView(this);
    v.setText(title);
    v.setTextSize(size);
    v.setTextColor(0xff134547);
    v.setPadding(d(16), d(action == null ? 8 : 13), d(16), d(action == null ? 8 : 13));
    if (action != null) {
      GradientDrawable bg = new GradientDrawable();
      bg.setCornerRadius(d(17));
      bg.setColor(0xffffffff);
      v.setBackground(
          new RippleDrawable(android.content.res.ColorStateList.valueOf(0x33167772), bg, null));
      v.setOnClickListener(x -> action.run());
    }
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
    params.bottomMargin = d(6);
    list.addView(v, params);
    return v;
  }

  void section(String s) {
    TextView t = line(s, 18, null);
    t.setTypeface(Typeface.DEFAULT_BOLD);
    t.setPadding(d(14), d(22), 0, d(7));
  }

  void say(String message) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }

  TextView option(String title, String key, String... items) {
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
                      if (key.equals("language") && i > 1 && !Packs.ready(this)) {
                        say("请先下载或导入下方增强包");
                        dialog.dismiss();
                        return;
                      }
                      if (key.equals("route") && i != 0) {
                        if (i == 1 && !p.contains("api0")
                            || i == 2 && !p.contains("api1")
                            || i == 3 && !p.contains("api0") && !p.contains("api1")) {
                          say("请先配置对应地域密钥");
                          dialog.dismiss();
                          return;
                        }
                        new AlertDialog.Builder(this)
                            .setTitle("允许云端听写？")
                            .setMessage(
                                "语音会发往阿里云百炼，可能计费。"
                                    + (i == 1
                                        ? "仅北京线路。"
                                        : i == 2 ? "音频将传至新加坡。" : "自动选择已配置的线路，可能将音频传至新加坡。")
                                    + "随时可切回仅离线。")
                            .setPositiveButton(
                                "同意",
                                (d, n) -> {
                                  update(key, i);
                                  refresh.run();
                                })
                            .setNegativeButton("取消", null)
                            .show();
                      } else {
                        update(key, i);
                        refresh.run();
                      }
                      dialog.dismiss();
                    })
                .show());
    return v;
  }

  void update(String key, int value) {
    p.edit().putInt(key, value).apply();
    Diary.log("设置 " + key + " = " + value);
  }

  protected void onResume() {
    super.onResume();
    if (mic != null) refresh();
  }

  void refresh() {
    boolean ok = checkSelfPermission("android.permission.RECORD_AUDIO") == 0;
    mic.setText(ok ? "03    麦克风已授权     ✓" : "03    允许使用麦克风");
    testStatus.setText("本机识别  ·  普通话、英语已内置" + (Packs.ready(this) ? "  ·  增强包已安装" : ""));
  }

  public void onRequestPermissionsResult(int code, String[] permissions, int[] result) {
    super.onRequestPermissionsResult(code, permissions, result);
    refresh();
    if (code == 1) {
      boolean allowed = result.length > 0 && result[0] == 0;
      Diary.log("录音授权 " + allowed);
      if (!allowed)
        new AlertDialog.Builder(this)
            .setMessage("语音需要麦克风权限，可在应用权限中开启。")
            .setPositiveButton(
                "去设置",
                (d, n) ->
                    startActivity(
                        new Intent(
                            android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                            Uri.parse("package:" + getPackageName()))))
            .setNegativeButton("取消", null)
            .show();
    }
  }

  void api(int region) {
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    LinearLayout body = new LinearLayout(this);
    body.setOrientation(1);
    body.setPadding(d(20), 0, d(20), 0);
    EditText space = new EditText(this), token = new EditText(this);
    space.setHint("业务空间 ID（如需）");
    space.setSingleLine();
    space.setText(p.getString("ws" + region, ""));
    token.setHint(p.contains("api" + region) ? "已保存，输入新密钥替换" : "API Key");
    token.setSingleLine();
    token.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
    token.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
    body.addView(space);
    body.addView(token);
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle(region == 0 ? "阿里云百炼 · 北京" : "阿里云百炼 · 新加坡")
            .setMessage("可选项。本地语音无需密钥。密钥用本机 Android Keystore 加密，请勿发送给他人。")
            .setView(body)
            .setPositiveButton(
                "保存",
                (a, i) -> {
                  try {
                    String value = token.getText().toString().trim();
                    if (value.isEmpty()) return;
                    Vault.save(p, region, value, space.getText().toString().trim());
                    say("已保存，请选择语音线路");
                    Diary.log("配置云端地域 " + region);
                  } catch (Exception e) {
                    Diary.error("保存授权", e);
                    say("请检查密钥与空间 ID");
                  }
                })
            .setNeutralButton(
                "移除授权",
                (a, i) -> {
                  p.edit().remove("api" + region).remove("ws" + region).putInt("route", 0).apply();
                  recreate();
                })
            .setNegativeButton("取消", null)
            .create();
    dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    dialog.setOnDismissListener(
        x -> getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE));
    dialog.show();
  }

  void packMessage(String text) {
    if (isDestroyed()) return;
    pack.setText(text);
    if (Packs.ready(this)) refresh();
  }

  void install(Uri uri) {
    if (Packs.ready(this)) {
      say("增强包已安装");
      return;
    }
    new AlertDialog.Builder(this)
        .setTitle("SenseVoiceSmall 增强包")
        .setMessage(
            "阿里巴巴 FunAudioLLM 多语言模型，约 155 MB 下载，展开约 230 MB。粤语和混合模式在停顿时校准，低内存手机建议使用普通话。请阅读模型许可后使用。")
        .setPositiveButton("同意并安装", (a, b) -> Packs.install(this, uri, this::packMessage))
        .setNeutralButton("模型许可", (a, b) -> license("SenseVoice-license.txt"))
        .setNegativeButton("取消", null)
        .show();
  }

  void license(String name) {
    try (Scanner sc = new Scanner(getAssets().open(name), "UTF-8")) {
      new AlertDialog.Builder(this)
          .setMessage(sc.useDelimiter("\\A").next())
          .setPositiveButton("关闭", null)
          .show();
    } catch (Exception e) {
      Diary.error("许可", e);
    }
  }

  protected void onActivityResult(int code, int result, Intent data) {
    super.onActivityResult(code, result, data);
    if (code == 22 && result == RESULT_OK && data != null && data.getData() != null)
      install(data.getData());
  }

  public void onCreate(Bundle b) {
    super.onCreate(b);
    p = getSharedPreferences("prefs", 0);
    if (!p.contains("disableSpeech"))
      p.edit().putInt("disableSpeech", p.getInt("service", 0) == 2 ? 1 : 0).apply();
    Diary.log("进入言川首页");
    ScrollView scroll = new ScrollView(this);
    scroll.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            new int[] {0xffd6f2eb, 0xffeff5f5, 0xffe4f0ee}));
    scroll.setOnApplyWindowInsetsListener(
        (v, i) -> {
          v.setPadding(0, i.getSystemWindowInsetTop(), 0, i.getSystemWindowInsetBottom());
          return i;
        });
    list = new LinearLayout(this);
    list.setOrientation(1);
    list.setPadding(d(13), d(14), d(13), d(24));
    scroll.addView(list);
    setContentView(scroll);
    list.setFocusableInTouchMode(true);
    list.requestFocus();
    line("言川    /    YANCHUAN     1.0", 13, null);
    line("随口说，随心写", 27, null).setTypeface(Typeface.DEFAULT_BOLD);
    testStatus = line("", 13, null);
    line(
        "01    启用言川输入法",
        16,
        () -> {
          Diary.log("打开输入法设置");
          startActivity(new Intent(android.provider.Settings.ACTION_INPUT_METHOD_SETTINGS));
        });
    line(
        "02    切换到言川",
        16,
        () -> {
          Diary.log("打开输入法选择器");
          getSystemService(InputMethodManager.class).showInputMethodPicker();
        });
    mic =
        line("", 16, () -> requestPermissions(new String[] {"android.permission.RECORD_AUDIO"}, 1));
    test = new EditText(this);
    test.setHint("点这里，试试语音或手写");
    test.setTextSize(17);
    test.setMinLines(2);
    test.setMaxLines(5);
    test.setPadding(d(13), d(8), d(13), d(8));
    list.addView(test);
    line("运行日记      复制 / 下载全部    ›", 16, () -> startActivity(new Intent(this, Journal.class)));
    section("语音输入");
    line("点语音开始，点完成结束，或长按语音松手结束。默认离线，不依赖手机语音服务。切换输入框会停止录音。", 14, null);
    option("语音开关", "disableSpeech", "开启", "关闭");
    option("语音预热", "warm", "内存充足时提前加载", "关闭 · 优先省内存");
    option("识别语言", "language", "普通话", "英语", "粤语 · 增强包", "多语混合校准 · 增强包");
    option("听写方式", "listen", "连续听写", "停顿后结束");
    option("拼音词库语音热词", "boost", "关闭", "增强本机中文识别");
    option("连续数字", "digits", "保留原文", "转换三位及以上数字串");
    option("语音整理", "clean", "保留原话", "删起始语气词、补句号");
    option("语音指令", "commands", "关闭", "换行、分段、删除上一句");
    pack = line(Packs.ready(this) ? "增强包已安装" : "下载可选增强包    约 155 MB", 16, () -> install(null));
    line(
        "从本机导入 SenseVoice.zip",
        15,
        () ->
            startActivityForResult(
                new Intent(Intent.ACTION_OPEN_DOCUMENT)
                    .setType("*/*")
                    .addCategory(Intent.CATEGORY_OPENABLE),
                22));
    if (Packs.ready(this))
      line(
          "移除增强包",
          15,
          () ->
              new AlertDialog.Builder(this)
                  .setMessage("删除本机增强包并恢复普通话？")
                  .setPositiveButton(
                      "移除",
                      (a, i) -> {
                        File f = Packs.dir(this);
                        for (String name : new String[] {Packs.MODEL, Packs.TOKENS})
                          new File(f, name).delete();
                        f.delete();
                        update("language", 0);
                        recreate();
                      })
                  .setNegativeButton("取消", null)
                  .show());
    section("联网增强 · 可选");
    line("不配置也可以听写。授权后，本地持续识别，联网时用百炼校准。自动模式优先使用先就绪的已授权线路，故障时保留本地文字，下一句重试。", 14, null);
    option("语音线路", "route", "仅离线", "北京 + 本地", "新加坡 + 本地", "自动择优 + 本地");
    line("北京线路授权    ›", 16, () -> api(0));
    line("新加坡线路授权    ›", 16, () -> api(1));
    line("文本助手使用百炼通义千问。选中文字，点「更多」中的润色、翻译或回复，确认后发送。自动模式优先使用北京。", 14, null);
    section("手写与键盘");
    option("默认键盘", "startup", "全拼", "九键", "手写");
    option("手写方式", "inkMode", "整行连写", "同区叠写", "竖写");
    option("手写停顿", "delay", "正常", "快速", "慢速", "手动选字");
    option("笔迹粗细", "pen", "标准", "纤细", "加粗");
    option("笔迹颜色", "penColor", "随主题", "天蓝", "朱红");
    option("键盘外观", "theme", "跟随系统", "清透白", "月夜黑", "冰川蓝", "薄雾灰", "纯净");
    option("按键大小", "size", "标准", "大字", "紧凑");
    option("单手模式", "hand", "关闭", "靠左", "靠右");
    option("模糊拼音", "fuzzy", "关闭", "平翘舌兼容");
    option("剪贴板历史", "history", "关闭", "点开时记住最近 8 条，5 分钟后清空");
    section("常用短语与个人词库");
    line("短语每行一条。个人词库请用「拼音 词语」格式，例如 yanchuan 言川。", 14, null);
    EditText words = new EditText(this);
    words.setText(p.getString("words", "你好\n谢谢\n稍后联系"));
    list.addView(words);
    EditText personal = new EditText(this);
    personal.setText(p.getString("personal", ""));
    personal.setHint("个人拼音词条");
    list.addView(personal);
    line(
        "保存短语和词库",
        16,
        () -> {
          p.edit()
              .putString("words", words.getText().toString())
              .putString("personal", personal.getText().toString())
              .apply();
          Diary.log("保存短语与词库");
          say("已保存");
        });
    line(
        "清除短语和词库",
        16,
        () ->
            new AlertDialog.Builder(this)
                .setMessage("清空全部自定义短语和词条？")
                .setPositiveButton(
                    "清空",
                    (a, i) -> {
                      words.setText("");
                      personal.setText("");
                      p.edit().putString("words", "").remove("personal").apply();
                    })
                .setNegativeButton("取消", null)
                .show());
    line("仅在点击剪贴板时读取内容。无广告，不保存录音，不学习输入记录。可在运行日记关闭或清空诊断记录。", 14, null);
    line("开源项目及许可", 15, () -> license("NOTICE.txt"));
    refresh();
  }
}
