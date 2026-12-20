package com.tiontec.yanchuan;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public class Check {
  public static void main(String[] args) throws Exception {
    for (boolean nine : new boolean[] {false, true}) {
      Engine e = new Engine();
      e.load(new FileInputStream("words"), nine, false);
      for (String k : new String[] {"nihao", "yanchuan", "shurufa"}) {
        List<String> hit = e.find(nine ? Engine.digits(k) : k, false);
        System.out.println(k + " " + hit.subList(0, Math.min(4, hit.size())));
        if (!hit.contains(k.equals("nihao") ? "你好" : k.equals("yanchuan") ? "言川" : "输入法"))
          throw new AssertionError();
      }
    }
    List<String> result =
        Engine.match(
            Files.readAllBytes(Paths.get("ink")),
            Engine.sample(Arrays.asList(new float[] {0, 50, 100, 50})));
    System.out.println(result);
    if (!result.contains("一")) throw new AssertionError();
  }
}
