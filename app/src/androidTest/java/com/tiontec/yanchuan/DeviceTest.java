package com.tiontec.yanchuan;

import static org.junit.Assert.*;

import android.content.*;
import android.os.*;
import androidx.test.platform.app.InstrumentationRegistry;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.nio.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.Test;

public class DeviceTest {
  Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

  @Test
  public void streaming() throws Exception {
    SpeechModels models = new SpeechModels();
    for (int i = 0; i < 2; i++) {
      String lang = i == 0 ? "zh" : "en";
      models.load(context, i);
      OnlineRecognizer rec = models.live;
      OnlineStream stream = rec.createStream("");
      byte[] b;
      try (InputStream in =
          InstrumentationRegistry.getInstrumentation()
              .getContext()
              .getAssets()
              .open(lang + ".wav")) {
        b = new byte[in.available()];
        new DataInputStream(in).readFully(b);
      }
      int start = 12;
      while (ByteBuffer.wrap(b, start, 4).getInt() != 0x64617461)
        start += 8 + ByteBuffer.wrap(b, start + 4, 4).order(ByteOrder.LITTLE_ENDIAN).getInt();
      start += 8;
      ShortBuffer pcm =
          ByteBuffer.wrap(b, start, b.length - start)
              .order(ByteOrder.LITTLE_ENDIAN)
              .asShortBuffer();
      Set<String> out = new HashSet<>();
      while (pcm.hasRemaining()) {
        float[] x = new float[Math.min(960, pcm.remaining())];
        for (int j = 0; j < x.length; j++) x[j] = pcm.get() / 32768f;
        stream.acceptWaveform(x, 16000);
        while (rec.isReady(stream)) {
          rec.decode(stream);
          out.add(rec.getResult(stream).getText());
        }
      }
      assertTrue(out.toString(), out.size() > 2);
      stream.acceptWaveform(new float[12800], 16000);
      stream.inputFinished();
      while (rec.isReady(stream)) rec.decode(stream);
      String last = rec.getResult(stream).getText();
      assertTrue(last, last.toLowerCase(Locale.ROOT).contains(i == 0 ? "介绍" : "yellow"));
      stream.release();
    }
    models.release();
  }

  @Test
  public void handwriting() throws Exception {
    InkReader ink = new InkReader(context);
    List<float[]> strokes = new ArrayList<>();
    try (DataInputStream in = new DataInputStream(context.getAssets().open("ink"))) {
      HashMap<Character, List<float[]>> map = new HashMap<>();
      while (in.available() > 0) {
        char c = in.readChar();
        int count = in.readUnsignedByte();
        List<float[]> paths = new ArrayList<>();
        for (int j = 0; j < count; j++) {
          float[] line = new float[12];
          for (int k = 0; k < 12; k++) line[k] = in.readUnsignedByte();
          paths.add(line);
        }
        if ("你好".indexOf(c) >= 0) map.put(c, paths);
      }
      for (char c : "你好".toCharArray())
        for (float[] line : map.get(c)) {
          if (c == '好') for (int i = 0; i < 12; i += 2) line[i] += 218;
          strokes.add(line);
        }
    }
    List<String> result = ink.read(strokes, false);
    assertEquals(result.toString(), "你好", result.get(0));
    ink.release();
  }

  @Test
  public void diaryAndKeystore() throws Exception {
    SharedPreferences sandbox = context.getSharedPreferences("test", 0);
    assertEquals("手机号13800138000", Spoken.digits("手机号幺三八零零一三八零零零"));
    assertNull(Cloud.open(context, sandbox));
    Cloud cloud = new Cloud();
    for (int i = 0; i < 48; i++) cloud.audio(new short[960], true);
    assertTrue(cloud.ended);
    assertEquals("", cloud.finish());
    Vault.save(sandbox, 0, "not-a-real-key", "");
    assertEquals("not-a-real-key", Vault.read(sandbox, 0, ""));
    Diary.error("测试", new IOException("not-a-real-key"));
    ArrayBlockingQueue<String> queue = new ArrayBlockingQueue<>(1);
    Diary.read(queue::add);
    String data = queue.poll(5, TimeUnit.SECONDS);
    assertTrue(data.contains("IOException"));
    assertFalse(data.contains("not-a-real-key"));
    CountDownLatch latch = new CountDownLatch(1);
    Diary.clear(latch::countDown);
    assertTrue(latch.await(4, TimeUnit.SECONDS));
    Diary.read(queue::add);
    assertFalse(queue.poll(4, TimeUnit.SECONDS).contains("IOException"));
  }
}
