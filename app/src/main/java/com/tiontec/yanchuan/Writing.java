package com.tiontec.yanchuan;

import android.content.SharedPreferences;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import okhttp3.*;
import org.json.*;

final class Writing {
  static String run(SharedPreferences p, String input, int action) throws Exception {
    int route = p.getInt("route", 0);
    if (route == 0) throw new IOException();
    int region = route == 2 || route == 3 && !p.contains("api0") ? 1 : 0;
    String workspace = p.getString("ws" + region, "");
    String url =
        "https://" + Vault.host(region, workspace) + "/compatible-mode/v1/chat/completions";
    String prompt =
        new String[] {"在不改变原意的前提下润色下文，直接输出结果", "将中文译成英文，其余语言译成中文，直接输出译文", "帮我写一段简短得体的回复，只输出回复正文"}
            [action];
    JSONObject body =
        new JSONObject()
            .put("model", "qwen-plus")
            .put(
                "messages",
                new JSONArray()
                    .put(new JSONObject().put("role", "system").put("content", prompt))
                    .put(new JSONObject().put("role", "user").put("content", input)));
    Request req =
        new Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + Vault.read(p, region, workspace))
            .post(
                RequestBody.create(
                    MediaType.get("application/json; charset=utf-8"), body.toString()))
            .build();
    try (Response response =
        Cloud.http.newBuilder().readTimeout(20, TimeUnit.SECONDS).build().newCall(req).execute()) {
      if (!response.isSuccessful()) throw new IOException();
      return new JSONObject(response.body().string())
          .getJSONArray("choices")
          .getJSONObject(0)
          .getJSONObject("message")
          .getString("content");
    }
  }
}
