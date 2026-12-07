package com.yutamusic.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class SecurePrefs {
 private static final String PREF="yuta_secure", FIELD="audius_key", ALIAS="YutaMusicApiKeyV1";
 private SecurePrefs(){}
 private static SecretKey key() throws Exception {
  KeyStore ks=KeyStore.getInstance("AndroidKeyStore"); ks.load(null);
  if(ks.containsAlias(ALIAS)) return (SecretKey)ks.getKey(ALIAS,null);
  KeyGenerator gen=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore");
  gen.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setRandomizedEncryptionRequired(true).build());
  return gen.generateKey();
 }
 public static void saveApiKey(Context c,String value) throws Exception {
  String v=value==null?"":value.trim(); if(v.isEmpty()){clearApiKey(c);return;}
  Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding"); cipher.init(Cipher.ENCRYPT_MODE,key());
  byte[] encrypted=cipher.doFinal(v.getBytes(StandardCharsets.UTF_8)); byte[] iv=cipher.getIV();
  byte[] packed=new byte[iv.length+encrypted.length]; System.arraycopy(iv,0,packed,0,iv.length);System.arraycopy(encrypted,0,packed,iv.length,encrypted.length);
  c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().putString(FIELD,Base64.encodeToString(packed,Base64.NO_WRAP)).apply();
 }
 public static String getApiKey(Context c) {
  try {String raw=c.getSharedPreferences(PREF,Context.MODE_PRIVATE).getString(FIELD,null);if(raw==null)return "";byte[] packed=Base64.decode(raw,Base64.NO_WRAP);byte[] iv=new byte[12];byte[] data=new byte[packed.length-12];System.arraycopy(packed,0,iv,0,12);System.arraycopy(packed,12,data,0,data.length);Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");cipher.init(Cipher.DECRYPT_MODE,key(),new GCMParameterSpec(128,iv));return new String(cipher.doFinal(data),StandardCharsets.UTF_8);}catch(Exception e){return "";}
 }
 public static void clearApiKey(Context c){c.getSharedPreferences(PREF,Context.MODE_PRIVATE).edit().remove(FIELD).apply();}
}
