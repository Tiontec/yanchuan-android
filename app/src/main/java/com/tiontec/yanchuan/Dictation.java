package com.tiontec.yanchuan;

import android.content.*;
import android.media.*;
import android.os.*;
import android.view.inputmethod.*;
import com.k2fsa.sherpa.onnx.*;
import java.util.*;
import java.util.concurrent.*;

final class Dictation {
  final Keyboard ime;
  final SharedPreferences prefs;
  final InputConnection target;
  final SpeechModels models;
  final int lang;
  final long started = SystemClock.elapsedRealtime();
  final ArrayBlockingQueue<short[]> frames = new ArrayBlockingQueue<>(120);
  volatile boolean stopped, cancelled, paused, done;
  volatile String fault = "";
  volatile Cloud network;
  boolean composing, first = true, stopRequested;
  String draft = "";

  Dictation(Keyboard k) {
    ime = k;
    target = k.ic();
    prefs = k.prefs;
    models = k.models;
    int l = ime.opt("language");
    lang = l > 1 && !Packs.ready(k) ? 0 : l;
  }

  void start() {
    Diary.log(
        "听写开始 · " + new String[] {"普通话", "英语", "粤语", "混合"}[lang] + " · 线路 " + ime.opt("route"));
    new Thread(this::capture, "AudioIn").start();
    ime.speech.execute(this::process);
  }

  void capture() {
    ProcessPriority.audio();
    AudioRecord reader = null;
    try {
      int min =
          AudioRecord.getMinBufferSize(
              16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
      for (int source :
          new int[] {MediaRecorder.AudioSource.VOICE_RECOGNITION, MediaRecorder.AudioSource.MIC}) {
        if (stopped) return;
        try {
          reader =
              new AudioRecord(
                  source,
                  16000,
                  AudioFormat.CHANNEL_IN_MONO,
                  AudioFormat.ENCODING_PCM_16BIT,
                  Math.max(16000, min * 2));
          if (reader.getState() == AudioRecord.STATE_INITIALIZED) reader.startRecording();
          if (reader.getRecordingState() == AudioRecord.RECORDSTATE_RECORDING) break;
        } catch (SecurityException e) {
          throw e;
        } catch (Exception e) {
          Diary.error("麦克风源", e);
        }
        if (reader != null) {
          reader.release();
          reader = null;
        }
      }
      if (reader == null) {
        fault = "麦克风不可用，请检查占用和录音权限";
        return;
      }
      Diary.log("麦克风就绪 " + elapsed() + "ms · 16kHz");
      int zeros = 0, frame = 0;
      while (!stopped) {
        if (paused) {
          reader.stop();
          while (paused && !stopped) SystemClock.sleep(50);
          if (stopped) break;
          reader.startRecording();
          zeros = 0;
        }
        short[] data = new short[960];
        int n = reader.read(data, 0, data.length);
        if (n <= 0) {
          if (!stopped) {
            fault = "录音中断，检查麦克风";
            Diary.log("读取失败 " + n);
          }
          break;
        }
        if (paused) continue;
        int peak = 0;
        for (int i = 0; i < n; i++) peak = Math.max(peak, Math.abs((int) data[i]));
        zeros = peak == 0 ? zeros + 1 : 0;
        if (zeros == 85) {
          Diary.log("连续静音 5 秒");
          post(() -> ime.meter("检查麦克风开关", 0));
        }
        if (++frame % 2 == 0 && zeros < 85) {
          int level = peak;
          Cloud current = network;
          post(() -> ime.meter(paused ? "已暂停" : current == null ? "本地" : current.route, level));
        }
        if (!frames.offer(n == data.length ? data : Arrays.copyOf(data, n))) {
          fault = "设备处理较慢，请切换普通话轻量模式";
          break;
        }
      }
    } catch (SecurityException e) {
      fault = "请在言川首页允许录音";
      Diary.error("录音授权", e);
    } catch (Exception e) {
      fault = "录音失败，请检查是否有通话占用";
      Diary.error("录音", e);
    } finally {
      if (reader != null) {
        try {
          reader.stop();
        } catch (Exception ignored) {
        }
        reader.release();
      }
      done = true;
    }
  }

  long elapsed() {
    return SystemClock.elapsedRealtime() - started;
  }

  void post(Runnable callback) {
    ime.ui.post(
        () -> {
          if (ime.voice == this && !cancelled && target == ime.ic()) callback.run();
        });
  }

  void preview(String text) {
    if (text.isEmpty() || draft.equals(text)) return;
    if (first) {
      Diary.log("首次出字 " + elapsed() + "ms（从点击起）");
      first = false;
    }
    draft = text;
    if (target != null) composing = target.setComposingText(text, 1);
    ime.status(text);
  }

  void clearDraft() {
    if (composing && target != null && ime.ic() == target) {
      target.setComposingText("", 1);
      target.finishComposingText();
    }
    composing = false;
    draft = "";
  }

  void submit(String raw) {
    if (target == null || target != ime.ic()) return;
    if (raw.isEmpty()) {
      clearDraft();
      return;
    }
    String text = raw.trim();
    if (ime.opt("commands") == 1) {
      if (text.matches("(换行|另起一行)[。！]?")) text = "\n";
      else if (text.matches("(分段|另起一段)[。！]?")) text = "\n\n";
      else if (text.matches("删除上一句[。！]?")) {
        clearDraft();
        CharSequence prev = target.getTextBeforeCursor(250, 0);
        if (prev != null && prev.length() > 0) {
          int i = prev.length() - 1;
          while (i > 0 && "。！？.!?\n".indexOf(prev.charAt(i - 1)) < 0) i--;
          if (i > 0 || prev.length() < 250) target.deleteSurroundingText(prev.length() - i, 0);
        }
        ime.status("删除上一句");
        return;
      }
    }
    if (ime.opt("digits") == 1) text = Spoken.digits(text);
    if (ime.opt("clean") == 1 && !text.trim().isEmpty()) {
      text = text.replaceFirst("^(嗯+|呃+)[，, ]*", "");
      if (!text.isEmpty() && !text.matches("(?s).*[。！？.!?]$")) text += lang == 1 ? "." : "。";
    }
    if (text.isEmpty()) {
      clearDraft();
      return;
    }
    if (lang == 1 && text.matches("[A-Z ']+[.!?]?")) text = text.toLowerCase(Locale.US);
    target.commitText(text + (lang == 1 ? " " : ""), 1);
    composing = false;
    draft = "";
    ime.status(text);
  }

  void stop() {
    if (stopRequested || cancelled) return;
    stopRequested = true;
    stopped = true;
    ime.status("正在校准…");
    Diary.log("结束收音");
  }

  void pause() {
    if (stopped) return;
    paused = !paused;
    ime.meter(paused ? "已暂停" : "本地", 0);
    Diary.log(paused ? "暂停识别" : "继续识别");
  }

  void close(boolean keep) {
    if (ime.voice != this) return;
    stopped = cancelled = true;
    ime.voice = null;
    frames.clear();
    Cloud cloud = network;
    if (cloud != null) cloud.close();
    if (keep && !draft.isEmpty()) submit(draft);
    else clearDraft();
    Diary.log("听写退出 " + elapsed() + "ms");
    ime.releaseLater();
  }

  void process() {
    OnlineStream stream = null;
    try {
      if (cancelled) return;
      models.load(ime, lang);
      if (cancelled) return;
      Diary.log("流式模型就绪 " + elapsed() + "ms");
      OnlineRecognizer rec = models.live;
      String words = models.hotwords(ime, prefs);
      float[] memory = lang > 1 ? new float[16000 * 17] : null;
      int used = 0;
      int samples = 0;
      boolean heard = false;
      String local = "", last = "";
      boolean auto = ime.opt("listen") == 1;
      while (!cancelled) {
        short[] pcm = frames.poll(80, TimeUnit.MILLISECONDS);
        if (cancelled) break;
        boolean finish = pcm == null && done && frames.isEmpty();
        if (pcm == null && !finish) continue;
        if (stream == null) {
          if (finish) break;
          stream = rec.createStream(words);
          network = Cloud.open(ime, prefs);
          if (cancelled) break;
        }
        if (!finish) {
          samples += pcm.length;
          if (!heard)
            for (short sample : pcm)
              if (Math.abs((int) sample) > 210) {
                heard = true;
                break;
              }
          if (network != null) network.audio(pcm, !local.isEmpty());
          float[] x = new float[pcm.length];
          for (int j = 0; j < x.length; j++) x[j] = pcm[j] / 32768f;
          stream.acceptWaveform(x, 16000);
          if (memory != null && used + x.length <= memory.length) {
            System.arraycopy(x, 0, memory, used, x.length);
            used += x.length;
          }
        } else {
          stream.acceptWaveform(new float[12800], 16000);
          stream.inputFinished();
        }
        boolean changed = false;
        while (!cancelled && rec.isReady(stream)) {
          rec.decode(stream);
          changed = true;
        }
        if (cancelled) break;
        if (changed) local = rec.getResult(stream).getText().trim();
        String guess = network != null && !network.preview.isEmpty() ? network.preview : local;
        if (!guess.isEmpty() && !last.equals(guess)) {
          last = guess;
          post(() -> preview(guess));
        }
        if (!finish && !rec.isEndpoint(stream) && samples < 16000 * 16) continue;
        String cloud = network == null ? "" : network.finish();
        network = null;
        if (cancelled) break;
        String result = cloud.isEmpty() ? local : cloud;
        if (memory != null && cloud.isEmpty() && used > 4800 && !cancelled && heard) {
          try {
            long t = elapsed();
            String second = models.refine(ime, Arrays.copyOf(memory, used));
            if (!second.isEmpty()) result = second;
            Diary.log("端侧二次识别 " + (elapsed() - t) + "ms");
          } catch (Exception | LinkageError e) {
            Diary.error("增强校准", e);
            memory = null;
          }
        }
        final String output = result.isEmpty() ? last : result;
        if (!output.isEmpty()) {
          Diary.log(cloud.isEmpty() ? "本地定稿" : "云端校准");
          post(() -> submit(output));
        }
        stream.release();
        stream = null;
        used = 0;
        samples = 0;
        heard = false;
        local = last = "";
        if (finish || auto && !output.isEmpty()) break;
      }
    } catch (Exception | LinkageError e) {
      fault = "识别失败 · 请查看运行日记";
      Diary.error("语音引擎", e);
    } finally {
      stopped = true;
      if (network != null) network.close();
      if (stream != null) stream.release();
      if (!fault.isEmpty()) Diary.log(fault);
      post(
          () -> {
            close(true);
            ime.layout();
            ime.status(!fault.isEmpty() ? fault : first ? "没听清，请靠近麦克风" : "已完成");
          });
    }
  }

  static class ProcessPriority {
    static void audio() {
      try {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO);
      } catch (Exception ignored) {
      }
    }
  }
}
