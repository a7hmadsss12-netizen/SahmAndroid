package com.sahm.download;

import android.content.*;
import android.net.*;
import androidx.work.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Private journal, stable per-transfer directories and durable system scheduling. */
final class Jobs {
  static final String CHANGED = "com.sahm.download.JOBS";
  static final String WAIT = "wait", RUN = "run", PAUSE = "pause", DONE = "done", ERROR = "error";
  final String id, link, selection, key;
  final int quality;
  final boolean audio, wifi;
  final long created, when;
  String state, detail;
  int progress;
  String workerId;

  private Jobs(JSONObject o) throws JSONException {
    id = o.getString("id");
    link = o.getString("link");
    quality = o.getInt("q");
    audio = o.getBoolean("a");
    selection = o.getString("sel");
    created = o.getLong("created");
    when = o.getLong("when");
    wifi = o.getBoolean("wifi");
    workerId = o.getString("wid");
    progress = o.optInt("pct", -1);
    state = o.getString("state");
    detail = o.getString("detail");
    key = key(link, quality, audio, selection);
  }

  static String key(String url, int h, boolean audio, String selection) {
    return SharedLinks.canonical(url) + "\n" + h + "\n" + audio + "\n" + selection;
  }

  private static SharedPreferences store(Context c) {
    return c.getSharedPreferences("sahm_jobs_v8", 0);
  }

  static synchronized Jobs read(Context c, String id) {
    try {
      return new Jobs(new JSONObject(store(c).getString(id, "")));
    } catch (Exception ignored) {
      return null;
    }
  }

  static synchronized List<Jobs> list(Context c) {
    List<Jobs> rows = new ArrayList<>();
    for (String id : store(c).getAll().keySet()) {
      Jobs job = read(c, id);
      if (job != null) rows.add(job);
    }
    rows.sort((a, b) -> Long.compare(b.created, a.created));
    return rows;
  }

  private void persist(Context c) {
    try {
      JSONObject o =
          new JSONObject()
              .put("id", id)
              .put("link", link)
              .put("q", quality)
              .put("a", audio)
              .put("sel", selection)
              .put("created", created)
              .put("when", when)
              .put("wifi", wifi)
              .put("wid", workerId)
              .put("pct", progress)
              .put("state", state)
              .put("detail", detail);
      store(c).edit().putString(id, o.toString()).apply();
      c.sendBroadcast(new Intent(CHANGED).setPackage(c.getPackageName()));
    } catch (JSONException e) {
      throw new IllegalStateException(e);
    }
  }

  static synchronized Jobs duplicate(
      Context c, String link, int quality, boolean audio, String selection) {
    String k = key(link, quality, audio, selection);
    for (Jobs j : list(c)) if (k.equals(j.key) && !ERROR.equals(j.state)) return j;
    return null;
  }

  static synchronized Jobs add(
      Context c, String link, int q, boolean audio, String selection, long when, boolean wifi)
      throws Exception {
    if (!SharedLinks.valid(link)) throw new IOException("رابط غير صالح");
    Jobs existing = duplicate(c, link, q, audio, selection);
    if (existing != null && !DONE.equals(existing.state))
      throw new IOException("الرابط موجود في القائمة");
    Jobs job =
        new Jobs(
            new JSONObject()
                .put("id", UUID.randomUUID().toString())
                .put("link", link)
                .put("q", q)
                .put("a", audio)
                .put("sel", selection)
                .put("when", when)
                .put("created", System.currentTimeMillis())
                .put("wifi", wifi)
                .put("state", WAIT)
                .put("detail", "")
                .put("wid", ""));
    job.schedule(c);
    int n = 0;
    for (Jobs j : list(c))
      if (DONE.equals(j.state) && ++n > 100) store(c).edit().remove(j.id).apply();
    return job;
  }

  File dir(Context c) {
    return new File(c.getNoBackupFilesDir(), "queue8/" + id);
  }

  static boolean connected(Context c, boolean wifi) {
    ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
    NetworkCapabilities caps = cm.getNetworkCapabilities(cm.getActiveNetwork());
    return caps != null
        && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        && (!wifi || caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI));
  }

  private void schedule(Context c) {
    long delay = Math.max(0, when - System.currentTimeMillis());
    Constraints constraints =
        new Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build();
    OneTimeWorkRequest work =
        new OneTimeWorkRequest.Builder(TransferWorker.class)
            .setConstraints(constraints)
            .setInputData(new Data.Builder().putString("job", id).build())
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.SECONDS)
            .addTag("sahm-transfer")
            .build();
    workerId = work.getId().toString();
    state = WAIT;
    detail =
        delay > 0
            ? "مجدول • "
                + new java.text.SimpleDateFormat("dd/MM HH:mm", Locale.US).format(new Date(when))
            : wifi && !connected(c, true)
                ? "بانتظار Wi-Fi"
                : !connected(c, false) ? "بانتظار الإنترنت" : "في قائمة الانتظار";
    persist(c);
    WorkManager.getInstance(c).enqueueUniqueWork("sahm-" + id, ExistingWorkPolicy.REPLACE, work);
  }

  boolean owns(Context c) {
    Jobs current = read(c, id);
    return current != null && current.workerId.equals(workerId);
  }

  boolean update(Context c, String state, int percent, String message) {
    synchronized (Jobs.class) {
      if (!owns(c)) return false;
      this.state = state;
      progress = percent;
      detail = message;
      persist(c);
      return true;
    }
  }

  static synchronized void action(Context c, String id, String action) {
    Jobs job = read(c, id);
    if (job == null) return;
    if ("resume".equals(action)) {
      if (PAUSE.equals(job.state) || ERROR.equals(job.state) || WAIT.equals(job.state))
        job.schedule(c);
      return;
    }
    if (DONE.equals(job.state) && !"remove".equals(action)) return;
    if (RUN.equals(job.state) && job.detail.startsWith("جارٍ الحفظ")) return;
    if ("remove".equals(action)) {
      store(c).edit().remove(id).apply();
      c.sendBroadcast(new Intent(CHANGED).setPackage(c.getPackageName()));
      new Thread(
              () -> {
                synchronized (job.lock()) {
                  wipe(job.dir(c));
                }
              })
          .start();
    } else {
      job.workerId = "";
      job.state = PAUSE;
      job.detail = "متوقف مؤقتًا";
      job.persist(c);
    }
    WorkManager.getInstance(c).cancelUniqueWork("sahm-" + id);
  }

  Object lock() {
    return ("sahm-job-" + id).intern();
  }

  static void wipe(File f) {
    File[] children = f.listFiles();
    if (children != null) for (File a : children) wipe(a);
    f.delete();
  }
}
