package com.sahm.download;

import android.app.*;
import android.content.*;
import android.net.Uri;
import androidx.work.*;
import java.io.*;
import java.net.*;
import java.util.concurrent.TimeUnit;
import org.json.*;

public final class Updates extends Worker {
  static final String REPO = "a7hmadsss12-netizen/SahmAndroid";
  static final String LINK = "https://github.com/" + REPO + "/releases/latest/download/Sahm.apk";
  static final String UNIQUE = "sahm-update-check";

  public Updates(Context c, WorkerParameters params) {
    super(c, params);
  }

  static boolean newer(String candidate, String current) {
    if (!candidate.matches("v?[0-9]{1,6}(\\.[0-9]{1,6}){1,2}")
        || !current.matches("v?[0-9]{1,6}(\\.[0-9]{1,6}){1,2}")) return false;
    String[] a = candidate.replace("v", "").split("\\."), b = current.replace("v", "").split("\\.");
    for (int i = 0; i < 3; i++) {
      int x = i < a.length ? Integer.parseInt(a[i]) : 0,
          y = i < b.length ? Integer.parseInt(b[i]) : 0;
      if (x != y) return x > y;
    }
    return false;
  }

  static void schedule(Context c, boolean enabled) {
    WorkManager m = WorkManager.getInstance(c);
    if (!enabled) {
      m.cancelUniqueWork(UNIQUE);
      return;
    }
    PeriodicWorkRequest req =
        new PeriodicWorkRequest.Builder(Updates.class, 24, TimeUnit.HOURS)
            .setConstraints(
                new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build();
    m.enqueueUniquePeriodicWork(UNIQUE, ExistingPeriodicWorkPolicy.KEEP, req);
  }

  static String lookup(Context context) throws Exception {
    String current =
        context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName;
    HttpURLConnection con =
        (HttpURLConnection)
            new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
    con.setConnectTimeout(9000);
    con.setReadTimeout(10000);
    con.setInstanceFollowRedirects(false);
    con.setRequestProperty("User-Agent", "SahmAndroid/" + current);
    try {
      if (con.getResponseCode() != 200) throw new IOException();
      ByteArrayOutputStream out = new ByteArrayOutputStream();
      try (InputStream in = con.getInputStream()) {
        TransferIntegrity.copy(in, out, -1, 1048576, () -> false, n -> {});
      }
      JSONObject r = new JSONObject(out.toString("UTF-8"));
      String tag = r.getString("tag_name");
      if (r.optBoolean("draft") || r.optBoolean("prerelease")) return null;
      JSONArray assets = r.getJSONArray("assets");
      for (int i = 0; i < assets.length(); i++) {
        JSONObject f = assets.getJSONObject(i);
        if (f.optLong("size") > 0
            && "uploaded".equals(f.optString("state"))
            && "Sahm.apk".equals(f.optString("name"))
            && newer(tag, current)) return tag;
      }
      return null;
    } finally {
      con.disconnect();
    }
  }

  static Intent intent() {
    return new Intent(Intent.ACTION_VIEW, Uri.parse(LINK));
  }

  static void manual(Activity a) {
    android.widget.Toast.makeText(a, "جارٍ التحقق من التحديثات…", 0).show();
    new Thread(
            () -> {
              try {
                String tag = lookup(a);
                a.runOnUiThread(
                    () -> {
                      if (a.isDestroyed() || a.isFinishing()) return;
                      if (tag == null) {
                        android.widget.Toast.makeText(a, "لديك أحدث إصدار متاح", 0).show();
                        return;
                      }
                      new AlertDialog.Builder(a)
                          .setTitle("تحديث سهم " + tag)
                          .setMessage("نزّل التحديث وافتح الملف للموافقة على التثبيت.")
                          .setPositiveButton(
                              "تنزيل التحديث",
                              (d, w) -> {
                                try {
                                  a.startActivity(intent());
                                } catch (Exception e) {
                                  android.widget.Toast.makeText(a, "تعذر فتح المتصفح", 0).show();
                                }
                              })
                          .setNegativeButton("لاحقاً", null)
                          .show();
                    });
              } catch (Exception e) {
                a.runOnUiThread(
                    () ->
                        android.widget.Toast.makeText(a, "تعذر التحقق من التحديثات الآن", 0)
                            .show());
              }
            })
        .start();
  }

  @Override
  public Result doWork() {
    Context c = getApplicationContext();
    SharedPreferences p = c.getSharedPreferences("sahm", 0);
    if (!p.getBoolean("updates", true)) return Result.success();
    try {
      String tag = lookup(c);
      if (tag == null || tag.equals(p.getString("last_notice", ""))) return Result.success();
      NotificationManager m = c.getSystemService(NotificationManager.class);
      m.createNotificationChannel(
          new NotificationChannel(
              "updates", "إصدارات سهم", NotificationManager.IMPORTANCE_DEFAULT));
      if (!m.areNotificationsEnabled()) return Result.success();
      PendingIntent action =
          PendingIntent.getActivity(c, 830, intent(), PendingIntent.FLAG_IMMUTABLE);
      m.notify(
          830,
          new Notification.Builder(c, "updates")
              .setSmallIcon(R.drawable.notification_icon)
              .setContentTitle("يتوفر تحديث سهم " + tag)
              .setContentText("اضغط لتنزيل ملف APK")
              .setContentIntent(action)
              .addAction(new Notification.Action.Builder(null, "تحديث", action).build())
              .setAutoCancel(true)
              .build());
      p.edit().putString("last_notice", tag).apply();
      return Result.success();
    } catch (Exception e) {
      return getRunAttemptCount() < 2 ? Result.retry() : Result.failure();
    }
  }
}
