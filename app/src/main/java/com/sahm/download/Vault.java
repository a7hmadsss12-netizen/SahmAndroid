package com.sahm.download;

import android.app.*;
import android.content.*;
import android.hardware.biometrics.*;
import android.os.*;
import android.security.keystore.*;
import android.view.WindowManager;
import android.widget.Toast;
import com.google.crypto.tink.*;
import com.google.crypto.tink.streamingaead.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Android protects the Tink streaming key with a per-use biometric Keystore key. The journal
 * contains no filenames, media data or plaintext key material.
 */
final class Vault {
  private static final String ALIAS = "SahmVault-v1";
  final MainActivity a;
  final File root, keyFile;
  private CancellationSignal signal;
  private AlertDialog dialog;
  private volatile int generation;

  Vault(MainActivity a) {
    this.a = a;
    root = new File(a.getNoBackupFilesDir(), "vault");
    keyFile = new File(root, "sealed.key");
  }

  private void toast(String msg) {
    if (!a.isDestroyed()) Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
  }

  private AlertDialog show(AlertDialog.Builder b) {
    AlertDialog d = b.create();
    d.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    d.show();
    dialog = d;
    return d;
  }

  void lock() {
    generation++;
    if (signal != null) signal.cancel();
    signal = null;
    if (dialog != null) dialog.dismiss();
    dialog = null;
  }

  void open(DownloadStorage.Entry entry) {
    lock();
    final int token = generation;
    if (!keyFile.isFile() && entry == null) {
      toast("الخزنة فارغة • افتح قائمة ملف واختر القفل بالبصمة");
      return;
    }
    try {
      if (!root.isDirectory() && !root.mkdirs()) throw new IOException();
      KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
      ks.load(null);
      boolean first = !keyFile.isFile();
      if (!ks.containsAlias(ALIAS)) {
        if (!first) throw new KeyStoreException();
        KeyGenerator kg =
            KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        KeyGenParameterSpec.Builder spec =
            new KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true);
        if (Build.VERSION.SDK_INT >= 30)
          spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        kg.init(spec.build());
        kg.generateKey();
      }
      SecretKey key = (SecretKey) ks.getKey(ALIAS, null);
      byte[] sealed = first ? null : Files.readAllBytes(keyFile.toPath());
      Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
      if (first) cipher.init(Cipher.ENCRYPT_MODE, key);
      else cipher.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, sealed, 0, 12));
      BiometricPrompt.Builder builder =
          new BiometricPrompt.Builder(a)
              .setTitle("خزنة سهم")
              .setSubtitle("أكّد هويتك بالبصمة أو المصادقة الحيوية القوية")
              .setNegativeButton("إلغاء", a.getMainExecutor(), (d, w) -> {});
      if (Build.VERSION.SDK_INT >= 30)
        builder.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);
      signal = new CancellationSignal();
      builder
          .build()
          .authenticate(
              new BiometricPrompt.CryptoObject(cipher),
              signal,
              a.getMainExecutor(),
              new BiometricPrompt.AuthenticationCallback() {
                @Override
                public void onAuthenticationError(int error, CharSequence msg) {
                  if (token == generation) toast(msg.toString());
                }

                @Override
                public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                  if (token != generation) return;
                  signal = null;
                  new Thread(
                          () -> {
                            try {
                              StreamingAeadConfig.register();
                              StreamingAead box =
                                  unlock(result.getCryptoObject().getCipher(), sealed);
                              if (token != generation) return;
                              if (entry != null) protect(box, entry, token);
                              else list(box, token);
                            } catch (Exception e) {
                              a.runOnUiThread(
                                  () ->
                                      toast("تعذر فتح الخزنة أو نسخ الملف. بقي الأصل دون تغيير."));
                            }
                          })
                      .start();
                }
              });
    } catch (Exception e) {
      toast("تحتاج الخزنة إلى بصمة قوية مسجّلة ومفتاح الجهاز الأصلي.");
    }
  }

  private synchronized StreamingAead unlock(Cipher cipher, byte[] sealed) throws Exception {
    KeysetHandle handle;
    if (sealed == null) {
      if (keyFile.exists()) throw new IOException();
      handle = KeysetHandle.generateNew(StreamingAeadKeyTemplates.AES128_GCM_HKDF_4KB);
      ByteArrayOutputStream raw = new ByteArrayOutputStream();
      CleartextKeysetHandle.write(handle, BinaryKeysetWriter.withOutputStream(raw));
      byte[] iv = cipher.getIV();
      if (iv.length != 12) throw new IOException();
      File stage = new File(root, "stage.key");
      try (FileOutputStream stream = new FileOutputStream(stage)) {
        stream.write(iv);
        stream.write(cipher.doFinal(raw.toByteArray()));
        stream.getFD().sync();
      }
      Files.move(stage.toPath(), keyFile.toPath(), StandardCopyOption.ATOMIC_MOVE);
    } else {
      byte[] raw = cipher.doFinal(sealed, 12, sealed.length - 12);
      try {
        handle = CleartextKeysetHandle.read(BinaryKeysetReader.withBytes(raw));
      } finally {
        Arrays.fill(raw, (byte) 0);
      }
    }
    return handle.getPrimitive(StreamingAead.class);
  }

  static DataInputStream reader(StreamingAead box, File f) throws Exception {
    return new DataInputStream(
        box.newDecryptingStream(
            new FileInputStream(f), f.getName().getBytes(StandardCharsets.UTF_8)));
  }

  private void protect(StreamingAead box, DownloadStorage.Entry entry, int token) throws Exception {
    File dest = new File(root, UUID.randomUUID() + ".vault"),
        temp = new File(root, dest.getName() + ".partial");
    try {
      try (InputStream in = a.getContentResolver().openInputStream(entry.uri);
          FileOutputStream stream = new FileOutputStream(temp);
          DataOutputStream out =
              new DataOutputStream(
                  box.newEncryptingStream(
                      stream, dest.getName().getBytes(StandardCharsets.UTF_8)))) {
        out.writeUTF(entry.name);
        out.writeUTF(entry.mime);
        out.writeLong(entry.size);
        TransferIntegrity.copy(
            in, out, entry.size > 0 ? entry.size : -1, Long.MAX_VALUE, () -> false, n -> {});
      }
      Files.move(temp.toPath(), dest.toPath(), StandardCopyOption.ATOMIC_MOVE);
      try (DataInputStream in = reader(box, dest)) {
        in.readUTF();
        in.readUTF();
        long size = in.readLong();
        TransferIntegrity.copy(
            in,
            new OutputStream() {
              public void write(int n) {}

              public void write(byte[] b, int i, int n) {}
            },
            size > 0 ? size : -1,
            Long.MAX_VALUE,
            () -> false,
            n -> {});
      }
    } finally {
      temp.delete();
    }
    a.runOnUiThread(
        () -> {
          if (token != generation || a.isFinishing() || a.isDestroyed()) return;
          show(
              new AlertDialog.Builder(a)
                  .setTitle("تم التحقق من النسخة المشفّرة")
                  .setMessage(
                      "الملف الأصلي ما زال ظاهراً. حذفه يترك النسخة داخل الخزنة فقط. استعدها قبل"
                          + " حذف التطبيق أو تغيير البصمات أو قفل الجهاز.")
                  .setNegativeButton("احتفظ بالأصل", null)
                  .setPositiveButton(
                      "حذف الأصل",
                      (d, w) ->
                          new Thread(
                                  () -> {
                                    try {
                                      if (!DownloadStorage.delete(a, entry))
                                        throw new IOException();
                                      a.runOnUiThread(
                                          () -> {
                                            if (!a.isDestroyed()) a.refresh();
                                          });
                                    } catch (Exception e) {
                                      a.runOnUiThread(() -> toast("تعذر حذف الأصل، ما زال ظاهراً"));
                                    }
                                  })
                              .start()));
        });
  }

  private void list(StreamingAead box, int token) throws Exception {
    File[] files = root.listFiles(f -> f.getName().endsWith(".vault"));
    if (files == null) throw new IOException();
    String[] labels = new String[files.length];
    for (int i = 0; i < files.length; i++)
      try (DataInputStream in = reader(box, files[i])) {
        labels[i] = in.readUTF();
      } catch (Exception ex) {
        labels[i] = "تعذر قراءة الملف";
      }
    a.runOnUiThread(
        () -> {
          if (token != generation || a.isDestroyed()) return;
          if (files.length == 0) {
            toast("الخزنة فارغة");
            return;
          }
          show(
              new AlertDialog.Builder(a)
                  .setTitle("خزنة سهم")
                  .setItems(
                      labels,
                      (d, i) -> {
                        show(
                            new AlertDialog.Builder(a)
                                .setTitle(labels[i])
                                .setMessage("استعادة نسخة ظاهرة في مجلد الحفظ العام؟")
                                .setPositiveButton(
                                    "استعادة نسخة",
                                    (v, w) ->
                                        new Thread(
                                                () -> {
                                                  try (DataInputStream in = reader(box, files[i])) {
                                                    String name = in.readUTF(), type = in.readUTF();
                                                    long size = in.readLong();
                                                    DownloadStorage.save(
                                                        a,
                                                        DownloadLocation.current(a),
                                                        name,
                                                        type,
                                                        in,
                                                        size > 0 ? size : -1,
                                                        Long.MAX_VALUE,
                                                        () -> false,
                                                        n -> {});
                                                    a.runOnUiThread(
                                                        () -> {
                                                          if (!a.isDestroyed()) {
                                                            toast("تمت الاستعادة");
                                                            a.refresh();
                                                          }
                                                        });
                                                  } catch (Exception ex) {
                                                    a.runOnUiThread(
                                                        () -> toast("تعذّرت الاستعادة"));
                                                  }
                                                })
                                            .start())
                                .setNeutralButton(
                                    "حذف من الخزنة",
                                    (v, w) ->
                                        show(
                                            new AlertDialog.Builder(a)
                                                .setMessage("حذف النسخة المشفرة نهائياً؟")
                                                .setNegativeButton("إلغاء", null)
                                                .setPositiveButton(
                                                    "حذف",
                                                    (v2, w2) ->
                                                        toast(
                                                            files[i].delete()
                                                                ? "تم الحذف"
                                                                : "تعذر الحذف"))))
                                .setNegativeButton("إلغاء", null));
                      })
                  .setNegativeButton("قفل", null));
        });
  }
}
