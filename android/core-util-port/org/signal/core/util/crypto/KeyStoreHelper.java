/*
 * Copyright 2026 Signal Messenger, LLC
 * SPDX-License-Identifier: AGPL-3.0-only
 */

package org.signal.core.util.crypto;


import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;

import org.signal.core.util.logging.Log;


import java.io.IOException;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.KeyStore;
import java.security.KeyStoreException;
import java.security.NoSuchAlgorithmException;
import java.security.NoSuchProviderException;
import java.security.UnrecoverableEntryException;
import java.security.UnrecoverableKeyException;
import java.security.cert.CertificateException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import javax.crypto.BadPaddingException;
import javax.crypto.Cipher;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.KeyGenerator;
import javax.crypto.NoSuchPaddingException;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

public final class KeyStoreHelper {

  private static final String   ANDROID_KEY_STORE = "AndroidKeyStore";
  private static final String   KEY_ALIAS         = "SignalSecret";
  private static final Executor executor          = Executors.newSingleThreadExecutor();

  /*
   * OURS (Main, 30/12). THE MAIN THREAD WAITS HERE, AND NOTHING SAID SO.
   *
   * The keystore work already runs on [executor]; the cost is that the caller blocks on [latch] until
   * it is done. On his phone the main thread stalled 3147ms, 2080ms and 1535ms with
   * `keystore2 ... createOperation` in the stack, and the frames after that were cut, so the caller
   * could not be named. This names it: the first frame outside this class, this package and the
   * platform, one diag row, only when the caller is the main thread. It never throws and it changes
   * nothing the caller sees.
   */
  private static void noteMainThreadCaller(@NonNull String op) {
    try {
      if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return;
      String caller = "unknown";
      for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
        String cls = frame.getClassName();
        if (cls.startsWith("org.signal.core.util.crypto.KeyStoreHelper")) continue;
        if (cls.startsWith("java.") || cls.startsWith("android.") || cls.startsWith("jdk.")) continue;
        caller = cls + "." + frame.getMethodName() + ":" + frame.getLineNumber();
        break;
      }
      com.devicehealth.app.attach.MediaDiag.step("keystore.main", "warn", op + " " + caller);
    } catch (Throwable ignored) {
    }
  }

  public static SealedData seal(@NonNull byte[] input) {
    noteMainThreadCaller("seal");
    CountDownLatch              latch  = new CountDownLatch(1);
    AtomicReference<SealedData> result = new AtomicReference<>();

    executor.execute(() -> {
      try {
        SecretKey secretKey = getOrCreateKeyStoreEntry();

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, secretKey);

        byte[] iv   = cipher.getIV();
        byte[] data = cipher.doFinal(input);

        result.set(new SealedData(iv, data));
      } catch (NoSuchAlgorithmException | NoSuchPaddingException | InvalidKeyException | IllegalBlockSizeException | BadPaddingException e) {
        throw new AssertionError(e);
      } finally {
        latch.countDown();
      }
    });

    try {
      latch.await();
    } catch (InterruptedException e) {
      throw new AssertionError(e);
    }

    return result.get();
  }

  public static byte[] unseal(@NonNull SealedData sealedData) {
    noteMainThreadCaller("unseal");
    CountDownLatch          latch  = new CountDownLatch(1);
    AtomicReference<byte[]> result = new AtomicReference<>();

    executor.execute(() -> {
      try {
        SecretKey secretKey = getKeyStoreEntry();

        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, secretKey, new GCMParameterSpec(128, sealedData.iv));

        result.set(cipher.doFinal(sealedData.data));
      } catch (NoSuchAlgorithmException | NoSuchPaddingException | InvalidKeyException | InvalidAlgorithmParameterException | IllegalBlockSizeException | BadPaddingException e) {
        throw new AssertionError(e);
      } finally {
        latch.countDown();
      }
    });

    try {
      latch.await();
    } catch (InterruptedException e) {
      throw new AssertionError(e);
    }

    return result.get();
  }

  @RequiresApi(23)
  private static SecretKey getOrCreateKeyStoreEntry() {
    if (hasKeyStoreEntry()) return getKeyStoreEntry();
    else                    return createKeyStoreEntry();
  }

  @RequiresApi(23)
  private static SecretKey createKeyStoreEntry() {
    try {
      KeyGenerator keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEY_STORE);
      KeyGenParameterSpec keyGenParameterSpec = new KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
          .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
          .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
          .build();

      keyGenerator.init(keyGenParameterSpec);

      return keyGenerator.generateKey();
    } catch (NoSuchAlgorithmException | NoSuchProviderException | InvalidAlgorithmParameterException e) {
      throw new AssertionError(e);
    }
  }

  @RequiresApi(23)
  private static SecretKey getKeyStoreEntry() {
    KeyStore keyStore = getKeyStore();

    try {
      // Attempt 1
      return getSecretKey(keyStore);
    } catch (UnrecoverableKeyException e) {
      try {
        // Attempt 2
        return getSecretKey(keyStore);
      } catch (UnrecoverableKeyException e2) {
        throw new AssertionError(e2);
      }
    }
  }

  private static SecretKey getSecretKey(KeyStore keyStore) throws UnrecoverableKeyException {
    try {
      KeyStore.SecretKeyEntry entry = (KeyStore.SecretKeyEntry) keyStore.getEntry(KEY_ALIAS, null);
      return entry.getSecretKey();
    } catch (UnrecoverableKeyException e) {
      throw e;
    } catch (KeyStoreException | NoSuchAlgorithmException | UnrecoverableEntryException e) {
      throw new AssertionError(e);
    }
  }

  private static KeyStore getKeyStore() {
    try {
      KeyStore keyStore = KeyStore.getInstance(ANDROID_KEY_STORE);
      keyStore.load(null);
      return keyStore;
    } catch (KeyStoreException | CertificateException | IOException | NoSuchAlgorithmException e) {
      throw new AssertionError(e);
    }
  }

  @RequiresApi(23)
  private static boolean hasKeyStoreEntry() {
    try {
      KeyStore ks = KeyStore.getInstance(ANDROID_KEY_STORE);
      ks.load(null);

      return ks.containsAlias(KEY_ALIAS) && ks.entryInstanceOf(KEY_ALIAS, KeyStore.SecretKeyEntry.class);
    } catch (KeyStoreException | IOException | NoSuchAlgorithmException | CertificateException e) {
      throw new AssertionError(e);
    }
  }

  public static class SealedData {

    @SuppressWarnings("unused")
    private static final String TAG = Log.tag(SealedData.class);

    private final byte[] iv;
    private final byte[] data;

    SealedData(@Nullable byte[] iv, @Nullable byte[] data) {
      this.iv   = iv;
      this.data = data;
    }

    public String serialize() {
      return SealedDataJson.writeSealedData(iv, data);
    }

    public static SealedData fromString(@NonNull String value) {
      return SealedDataJson.readSealedData(value);
    }
  }

}
