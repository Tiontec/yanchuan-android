package com.tiontec.yanchuan;

import java.util.regex.*;

final class Spoken {
  static final Pattern SERIES = Pattern.compile("[〇零一二三四五六七八九幺]{3,}");

  static String digits(String text) {
    Matcher m = SERIES.matcher(text);
    StringBuffer out = new StringBuffer();
    while (m.find()) {
      StringBuilder num = new StringBuilder();
      for (char c : m.group().toCharArray())
        num.append("012345678901".charAt("零一二三四五六七八九〇幺".indexOf(c)));
      m.appendReplacement(out, num.toString());
    }
    m.appendTail(out);
    return out.toString();
  }
}
