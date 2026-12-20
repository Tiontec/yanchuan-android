package com.tiontec.yanchuan;

import android.content.*;
import android.net.*;
import android.os.SystemClock;
import android.util.Base64;
import java.util.*;
import java.util.concurrent.*;
import okhttp3.*;
import org.json.*;

/** One utterance. Race authenticated handshakes only, never duplicate audio. */
final class Cloud {
  static final OkHttpClient http =
      new OkHttpClient.Builder()
          .connectTimeout(1800, TimeUnit.MILLISECONDS)
          .readTimeout(4, TimeUnit.SECONDS)
          .followRedirects(false)
          .followSslRedirects(false)
          .build();
  final long began = SystemClock.elapsedRealtime();
  final List<WebSocket> dials = new ArrayList<>();
  final List<String> backlog = new ArrayList<>();
  final CountDownLatch done = new CountDownLatch(1);
  final String[] names = {"北京", "新加坡"};
  WebSocket active;
  volatile String preview = "", finalText = "", route = "连接中";
  boolean ended = false;
  int seq;
  long latest = 0;

  static Cloud open(Context ctx, SharedPreferences p) {
    int policy = p.getInt("route", 0);
    if (policy == 0) return null;
    try {
      ConnectivityManager cm = ctx.getSystemService(ConnectivityManager.class);
      NetworkCapabilities n = cm.getNetworkCapabilities(cm.getActiveNetwork());
      if (n == null || !n.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) {
        Diary.log("无网络 · 离线");
        return null;
      }
      Diary.log(
          "网络类型 "
              + (n.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                  ? "VPN"
                  : n.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                      ? "Wi-Fi"
                      : n.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ? "移动网络" : "其他"));
      Cloud cloud = new Cloud();
      synchronized (cloud) {
        for (int i = 0; i < 2; i++) {
          if ((policy == 1 && i == 1) || (policy == 2 && i == 0) || !p.contains("api" + i))
            continue;
          try {
            cloud.dial(p, i);
          } catch (Exception e) {
            Diary.error("线路设置", e);
          }
        }
        if (!cloud.dials.isEmpty()) return cloud;
      }
      Diary.log("缺少线路授权 · 本地");
    } catch (Exception e) {
      Diary.error("网络状态", e);
    }
    return null;
  }

  void dial(SharedPreferences p, int region) throws Exception {
    String space = p.getString("ws" + region, "");
    String url =
        "wss://" + Vault.host(region, space) + "/api-ws/v1/realtime?model=qwen3-asr-flash-realtime";
    Request req =
        new Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + Vault.read(p, region, space))
            .build();
    dials.add(
        http.newWebSocket(
            req,
            new WebSocketListener() {
              public void onOpen(WebSocket ws, Response r) {
                synchronized (Cloud.this) {
                  if (ended || active != null) {
                    ws.cancel();
                    return;
                  }
                  ws.send(
                      "{\"type\":\"session.update\",\"event_id\":\"setup\",\"session\":{\"modalities\":[\"text\"],\"input_audio_format\":\"pcm\",\"sample_rate\":16000,\"turn_detection\":null}}");
                }
              }

              public void onMessage(WebSocket ws, String data) {
                synchronized (Cloud.this) {
                  if (ended || (active != null && active != ws)) return;
                  try {
                    JSONObject msg = new JSONObject(data);
                    String type = msg.optString("type");
                    if (type.equals("error") || type.endsWith(".failed")) {
                      failed(ws, region, "服务拒绝");
                      return;
                    }
                    if (type.equals("session.updated") && active == null) {
                      active = ws;
                      route = names[region];
                      latest = SystemClock.elapsedRealtime();
                      Diary.log("云端就绪 " + route + " " + (latest - began) + "ms");
                      for (WebSocket other : dials) if (other != ws) other.cancel();
                      for (String s : backlog) ws.send(s);
                      backlog.clear();
                    }
                    if (ws != active) return;
                    if (type.endsWith("transcription.text")) {
                      preview = msg.optString("text") + msg.optString("stash");
                      latest = SystemClock.elapsedRealtime();
                    }
                    if (type.endsWith("transcription.completed")) {
                      finalText = msg.optString("transcript").trim();
                      done.countDown();
                    }
                    if (type.equals("session.finished")) done.countDown();
                  } catch (Exception e) {
                    failed(ws, region, "响应错误");
                  }
                }
              }

              public void onFailure(WebSocket ws, Throwable t, Response r) {
                failed(ws, region, r == null ? t.getClass().getSimpleName() : "HTTP " + r.code());
              }

              public void onClosed(WebSocket ws, int code, String reason) {
                failed(ws, region, "关闭 " + code);
              }
            }));
  }

  synchronized void failed(WebSocket ws, int region, String error) {
    if (ended || (active != null && active != ws)) return;
    if (!dials.remove(ws)) return;
    ws.cancel();
    Diary.log(names[region] + " " + error);
    if (ws == active || dials.isEmpty()) close();
  }

  synchronized void audio(short[] pcm, boolean hasLocalText) {
    if (ended) return;
    long now = SystemClock.elapsedRealtime();
    if (active == null && (now - began > 2200 || backlog.size() > 40)
        || active != null && (active.queueSize() > 64000 || hasLocalText && now - latest > 3000)) {
      Diary.log("云端延迟 · 切回本地");
      close();
      return;
    }
    byte[] b = new byte[pcm.length * 2];
    for (int i = 0; i < pcm.length; i++) {
      b[i * 2] = (byte) pcm[i];
      b[i * 2 + 1] = (byte) (pcm[i] >> 8);
    }
    String message =
        "{\"event_id\":\"a"
            + (++seq)
            + "\",\"type\":\"input_audio_buffer.append\",\"audio\":\""
            + Base64.encodeToString(b, Base64.NO_WRAP)
            + "\"}";
    if (active == null) backlog.add(message);
    else if (!active.send(message)) close();
  }

  String finish() throws InterruptedException {
    synchronized (this) {
      if (ended || active == null) {
        close();
        return "";
      }
      active.send("{\"event_id\":\"commit\",\"type\":\"input_audio_buffer.commit\"}");
      active.send("{\"event_id\":\"end\",\"type\":\"session.finish\"}");
    }
    if (!done.await(1050, TimeUnit.MILLISECONDS)) Diary.log("云端校准超时 · 本地");
    close();
    return finalText;
  }

  synchronized void close() {
    if (ended) return;
    ended = true;
    route = "本地";
    preview = "";
    backlog.clear();
    for (WebSocket ws : dials) ws.cancel();
    done.countDown();
  }
}
