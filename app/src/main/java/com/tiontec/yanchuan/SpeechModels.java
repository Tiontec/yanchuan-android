package com.tiontec.yanchuan;

import android.content.*;
import com.k2fsa.sherpa.onnx.*;
import java.io.*;
import java.util.*;

/** All native handles are owned by one decoder thread. */
final class SpeechModels {
  OnlineRecognizer live;
  OfflineRecognizer second;
  int selected = -1;

  void load(Context c, int language) {
    if (selected == language && live != null) return;
    release();
    String path = "models/" + (language == 1 ? "en" : "zh") + "/";
    OnlineRecognizerConfig cfg = new OnlineRecognizerConfig();
    OnlineModelConfig m = cfg.getModelConfig();
    m.getTransducer().setEncoder(path + "encoder-epoch-99-avg-1.int8.onnx");
    m.getTransducer().setDecoder(path + "decoder-epoch-99-avg-1.onnx");
    m.getTransducer().setJoiner(path + "joiner-epoch-99-avg-1.int8.onnx");
    m.setTokens(path + "tokens.txt");
    m.setNumThreads(2);
    cfg.setDecodingMethod("modified_beam_search");
    cfg.setMaxActivePaths(3);
    cfg.getEndpointConfig().getRule2().setMinTrailingSilence(0.9f);
    cfg.getEndpointConfig().getRule3().setMinUtteranceLength(15f);
    live = new OnlineRecognizer(c.getAssets(), cfg);
    selected = language;
  }

  String refine(Context c, float[] audio) {
    if (second == null) {
      OfflineRecognizerConfig config = new OfflineRecognizerConfig();
      OfflineModelConfig m = config.getModelConfig();
      String root = Packs.dir(c).getAbsolutePath() + "/";
      m.setTokens(root + Packs.TOKENS);
      m.setNumThreads(2);
      m.getSenseVoice().setModel(root + Packs.MODEL);
      m.getSenseVoice().setLanguage(selected == 2 ? "yue" : "auto");
      m.getSenseVoice().setUseInverseTextNormalization(true);
      second = new OfflineRecognizer(null, config);
    }
    OfflineStream stream = second.createStream();
    try {
      stream.acceptWaveform(audio, 16000);
      second.decode(stream);
      return second.getResult(stream).getText().trim();
    } finally {
      stream.release();
    }
  }

  void release() {
    if (live != null) {
      live.release();
      live = null;
    }
    if (second != null) {
      second.release();
      second = null;
    }
    selected = -1;
  }
}
