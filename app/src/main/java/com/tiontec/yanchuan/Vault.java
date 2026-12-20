package com.tiontec.yanchuan;

import android.content.*;
import android.security.keystore.*;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

class Vault {
  private static final String ALIAS = "yanchuan.region.keys";

  static synchronized SecretKey key() throws Exception {
    KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
    ks.load(null);
    if (ks.containsAlias(ALIAS)) return (SecretKey) ks.getKey(ALIAS, null);
    KeyGenerator g = KeyGenerator.getInstance("AES", "AndroidKeyStore");
    g.init(
        new KeyGenParameterSpec.Builder(
                ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes("GCM")
            .setEncryptionPaddings("NoPadding")
            .build());
    return g.generateKey();
  }

  static void save(SharedPreferences p, int region, String token, String space) throws Exception {
    if (token.isEmpty()) {
      p.edit().remove("api" + region).remove("ws" + region).apply();
      return;
    }
    if (!space.matches("[a-z0-9-]{0,64}") || !token.matches("[a-zA-Z0-9_.-]{8,512}"))
      throw new IllegalArgumentException();
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.ENCRYPT_MODE, key());
    cipher.updateAAD((byteArray(region, space)));
    String enc =
        Base64.encodeToString(cipher.getIV(), 2)
            + "."
            + Base64.encodeToString(cipher.doFinal(token.getBytes(StandardCharsets.UTF_8)), 2);
    p.edit().putString("api" + region, enc).putString("ws" + region, space).apply();
  }

  static byte[] byteArray(int region, String space) {
    return (region + ":" + space).getBytes(StandardCharsets.UTF_8);
  }

  static String read(SharedPreferences p, int region, String space) throws Exception {
    String[] pair = p.getString("api" + region, "").split("\\.");
    Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
    cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(pair[0], 2)));
    cipher.updateAAD(byteArray(region, space));
    return new String(cipher.doFinal(Base64.decode(pair[1], 2)), StandardCharsets.UTF_8);
  }

  static String host(int region, String workspace) {
    return workspace.isEmpty()
        ? (region == 0 ? "dashscope.aliyuncs.com" : "dashscope-intl.aliyuncs.com")
        : workspace + (region == 0 ? ".cn-beijing" : ".ap-southeast-1") + ".maas.aliyuncs.com";
  }
}
