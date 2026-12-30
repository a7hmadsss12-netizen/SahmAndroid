package com.sahm.download;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.*;
import android.os.*;
import androidx.work.*;
import com.yausername.youtubedl_android.*;
import java.io.*;
import java.net.SocketException;
import java.net.SocketTimeoutException;
import java.util.*;
import java.util.concurrent.*;
import java.util.regex.*;
import kotlin.Unit;

/**
 * One isolated transfer per worker. Android re-enqueues constrained jobs after a lost network or
 * reboot.
 */
public final class TransferWorker extends Worker {
  private final Context c;
  private final FileTransfer direct = new FileTransfer();
  private final NotificationManager notices;
  private String process;
  private volatile Jobs job;
  private int notificationId;
  private volatile boolean lost;
  private long lastTime, lastBytes, shownAt;
  private static final Semaphore slots = new Semaphore(3, true);
  private static final Pattern PROGRESS =
      Pattern.compile("at\\s+([0-9.]+\\s*[KMG]?i?B/s)", Pattern.CASE_INSENSITIVE);
  private static final Pattern SIZE =
      Pattern.compile("of\\s+~?\\s*([0-9.]+)\\s*([KMG]?)i?B", Pattern.CASE_INSENSITIVE);

  public TransferWorker(Context context, WorkerParameters params) {
    super(context, params);
    c = getApplicationContext();
    process = getId().toString();
    notices = c.getSystemService(NotificationManager.class);
    notificationId = 10000 + Math.floorMod(getId().hashCode(), 1000000000);
  }

  private void halt() {
    direct.stop();
    new Thread(
            () -> {
              try {
                YoutubeDL.getInstance().destroyProcessById(process);
              } catch (Exception ignored) {
              }
            })
        .start();
  }

  @Override
  public void onStopped() {
    halt();
    Jobs record = job;
    synchronized (Jobs.class) {
      if (record != null && Jobs.RUN.equals(record.state))
        record.update(
            c,
            Jobs.WAIT,
            record.progress,
            record.wifi ? "بانتظار Wi-Fi" : "بانتظار استئناف المهمة");
    }
  }

  private boolean stopped() {
    return lost || isStopped() || Thread.currentThread().isInterrupted();
  }

  private void check() throws IOException {
    if (stopped() || !job.owns(c)) throw new IOException("Cancelled");
  }

  private Notification note(String detail, int percent, boolean complete) {
    String channel = complete ? "sahm_results" : "sahm_downloads";
    String header = SharedLinks.source(job.link) + (complete ? " • نتيجة التنزيل" : " • سهم");
    PendingIntent open =
        PendingIntent.getActivity(
            c,
            notificationId,
            new Intent(c, MainActivity.class)
                .setAction(Jobs.CHANGED)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    Notification.Builder b =
        new Notification.Builder(c, channel)
            .setContentTitle(header)
            .setContentText(detail)
            .setContentIntent(open)
            .setOngoing(!complete)
            .setOnlyAlertOnce(true)
            .setSmallIcon(R.drawable.notification_icon)
            .setAutoCancel(complete);
    if (!complete) b.setProgress(100, Math.max(0, percent), percent < 0);
    return b.build();
  }

  private void report(int p, String msg) {
    long now = android.os.SystemClock.elapsedRealtime();
    if (stopped() || (p >= 0 && p < 99 && now - shownAt < 450)) return;
    shownAt = now;
    if (job.update(c, Jobs.RUN, p, msg))
      try {
        notices.notify(notificationId, note(msg, p, false));
      } catch (SecurityException ignored) {
      }
  }

  private static String size(double n) {
    String[] names = {"B", "KB", "MB", "GB", "TB"};
    int i = 0;
    while (n >= 1024 && i < 4) {
      i++;
      n /= 1024;
    }
    return String.format(Locale.US, "%.1f %s", n, names[i]);
  }

  private static String eta(long sec) {
    return sec < 0 || sec > 604800
        ? ""
        : String.format(Locale.US, " • %02d:%02d:%02d", sec / 3600, sec / 60 % 60, sec % 60);
  }

  private InstagramPhoto.ByteProgress itemProgress(int index, int total, String label) {
    lastTime = android.os.SystemClock.elapsedRealtime();
    lastBytes = 0;
    return new InstagramPhoto.ByteProgress() {
      public void accept(int pct) {
        report(Math.min(98, (index * 100 + Math.max(0, pct)) / total), label);
      }

      public void bytes(long n, long size) {
        meter(n, size, index, total, label + " • ");
      }
    };
  }

  private void meter(long n, long total) {
    meter(n, total, 0, 1, "");
  }

  private void meter(long n, long total, int index, int items, String label) {
    long now = android.os.SystemClock.elapsedRealtime();
    if (lastTime == 0) {
      lastTime = now;
      lastBytes = n;
    }
    if (now - lastTime < 600 && n != total) return;
    double speed = (n - lastBytes) * 1000d / Math.max(1, now - lastTime);
    lastTime = now;
    lastBytes = n;
    int p = total > 0 ? (int) Math.min(98, n * 100d / total) : -1;
    report(
        p < 0 ? p : Math.min(98, (100 * index + p) / items),
        label
            + size(n)
            + (speed > 0 ? " • " + size(speed) + "/s" : "")
            + (total > 0
                ? " • متبقّي "
                    + size(total - n)
                    + (speed > 0 ? eta((long) ((total - n) / speed)) : "")
                : ""));
  }

  private void engine(
      String url, int quality, boolean audio, File dir, String prefix, int videoOrdinal)
      throws Exception {
    check();
    EngineBootstrap.initialize(c);
    check();
    YoutubeDLRequest req = new YoutubeDLRequest(url);
    if (videoOrdinal > 0) req.addOption("--playlist-items", Integer.toString(videoOrdinal));
    else req.addOption("--no-playlist");
    req.addOption("--continue");
    req.addOption("--no-mtime");
    req.addOption("--newline");
    req.addOption("--socket-timeout", "25");
    req.addOption("--retries", "2");
    req.addOption("--extractor-retries", "1");
    req.addOption(
        "-o",
        new File(dir, prefix.isEmpty() ? "%(title).80s [%(id)s].%(ext)s" : prefix + ".%(ext)s")
            .getAbsolutePath());
    if (audio) {
      req.addOption("-x");
      req.addOption("--audio-format", "mp3");
    } else {
      req.addOption("-f", FormatPolicy.selector());
      req.addOption("-S", FormatPolicy.sort(quality));
      req.addOption("--merge-output-format", "mp4");
      req.addOption("--remux-video", "mp4");
    }
    YoutubeDL.getInstance()
        .execute(
            req,
            process,
            true,
            (p, seconds, line) -> {
              if (!stopped() && p >= 0) {
                String msg = "جارٍ التحميل… " + p.intValue() + "%";
                if (line != null) {
                  Matcher speed = PROGRESS.matcher(line), amount = SIZE.matcher(line);
                  if (speed.find()) msg += " • " + speed.group(1);
                  if (amount.find())
                    try {
                      double total =
                          Double.parseDouble(amount.group(1))
                              * Math.pow(
                                  1024, " KMG".indexOf(amount.group(2).toUpperCase(Locale.ROOT)));
                      msg += " • متبقّي " + size(total * Math.max(0, 1 - p / 100d));
                    } catch (Exception ignored) {
                    }
                }
                report(Math.min(98, p.intValue()), msg + eta(seconds));
              }
              return Unit.INSTANCE;
            });
    check();
  }

  private static File completed(File dir, String prefix) {
    File[] rows =
        dir.listFiles(
            f ->
                f.isFile()
                    && f.length() > 0
                    && f.getName().startsWith(prefix + ".")
                    && mime(f) != null);
    if (rows != null)
      for (File f : rows) if (f.getName().lastIndexOf('.') == prefix.length()) return f;
    return null;
  }

  private int missed;
  private final Set<String> available = new HashSet<>();
  private String failedItem = "";

  static boolean requested(InstagramPhoto.Info info, int i, int quality, Set<String> selected) {
    if (!selected.isEmpty()) return selected.contains(Integer.toString(i));
    if (quality == InstagramRoute.ALL_IMAGES) return !info.isClip(i);
    return info.requestedIndex == 1 || info.requestedIndex == i + 1;
  }

  private void album(InstagramPhoto.Info info, File dir) throws Exception {
    int wanted = 0;
    Set<String> indices =
        job.selection.isEmpty()
            ? Collections.emptySet()
            : new HashSet<>(Arrays.asList(job.selection.split(",")));
    for (int i = 0; i < info.itemCount; i++) if (requested(info, i, job.quality, indices)) wanted++;
    if (wanted == 0) throw new IOException("حدّد عنصراً واحداً على الأقل");
    int ordinal = 0, count = 0;
    for (int i = 0; i < info.itemCount; i++) {
      boolean video = info.isClip(i);
      if (video) ordinal++;
      if (!requested(info, i, job.quality, indices)) continue;
      check();
      String name = String.format(Locale.US, "Instagram-%02d", i + 1);
      int position = count++, total = wanted;
      String detail = "جارٍ التحميل… " + count + " / " + total;
      InstagramPhoto.ByteProgress progress = itemProgress(position, total, detail);
      progress.accept(0);
      try {
        File ready = completed(dir, name);
        if (ready == null) {
          String url = info.slot(i);
          if (!video)
            ready = InstagramPhoto.downloadImageUrl(url, dir, name, this::stopped, progress);
          else if (url != null)
            ready = InstagramPhoto.video(url, dir, name, this::stopped, progress);
          else {
            // This extractor indexes the videos independently of the images.
            engine(job.link, -3, false, dir, name, ordinal);
            ready = completed(dir, name);
          }
        }
        if (ready == null) throw new IOException("العنصر غير متاح");
        available.add(ready.getName());
      } catch (Exception e) {
        check();
        if (e instanceof SocketTimeoutException
            || e instanceof SocketException
            || e instanceof EOFException
            || !Jobs.connected(c, job.wifi)) throw e;
        failedItem = DownloadErrors.describe(e, "", false, false);
        missed++;
        // Stop further requests on a denial. Already completed items remain usable.
        if (InstagramPublicPolicy.stopRequests(e)) {
          missed += total - count;
          break;
        }
      }
    }
  }

  private static String mime(File file) {
    String name = file.getName().toLowerCase(Locale.ROOT);
    if (name.endsWith(".mp4")) return "video/mp4";
    if (name.endsWith(".mp3")) return "audio/mpeg";
    if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
    if (name.endsWith(".png")) return "image/png";
    if (name.endsWith(".webp")) return "image/webp";
    if (name.endsWith(".pdf")) return "application/pdf";
    if (name.endsWith(".apk")) return "application/vnd.android.package-archive";
    if (name.endsWith(".zip")) return "application/zip";
    return null;
  }

  private String transfer(File dir) throws Exception {
    if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("تعذر تجهيز الملفات");
    DownloadLocation location = DownloadLocation.platform(c, SharedLinks.source(job.link));
    location.requireWritable(c);
    check();
    boolean isAlbum = false;
    if (SharedLinks.direct(job.link)) direct.get(job.link, dir, this::stopped, this::meter);
    else if (SharedLinks.instagram(job.link)) {
      InstagramPhoto.Info info = InstagramPhoto.inspect(job.link);
      check();
      InstagramRoute.Kind route = info.route(job.quality, job.audio);
      String postName = info.folder(job.link);
      if (info.carousel
          && (route == InstagramRoute.Kind.ALBUM
              || !job.selection.isEmpty()
              || job.quality == -2 && !job.audio)) {
        isAlbum = true;
        location = location.album(c, info.folder(job.link));
        album(info, dir);
        if (available.isEmpty())
          throw new IOException(failedItem.isEmpty() ? "لا توجد عناصر متاحة" : failedItem);
      } else if (route == InstagramRoute.Kind.IMAGE) {
        if (completed(dir, postName) == null)
          InstagramPhoto.downloadImageUrl(
              info.image, dir, postName, this::stopped, itemProgress(0, 1, "صورة"));
      } else if (route == InstagramRoute.Kind.VIDEO) {
        if (completed(dir, postName) == null)
          InstagramPhoto.video(
              info.videoUrl, dir, postName, this::stopped, itemProgress(0, 1, "فيديو"));
      } else if (route == InstagramRoute.Kind.FORMATS) {
        try {
          engine(job.link, job.quality, job.audio, dir, "", 0);
        } catch (Exception e) {
          check();
          if (!info.canFallback(job.quality, job.audio, e, "")
              || dir.listFiles() == null
              || dir.listFiles().length != 0) throw e;
          if (completed(dir, postName) == null)
            InstagramPhoto.downloadImageUrl(
                info.image, dir, postName, this::stopped, itemProgress(0, 1, "صورة"));
        }
      } else throw new IOException("نوع الوسائط المختار غير متاح");
    } else engine(job.link, job.quality, job.audio, dir, "", 0);
    check();
    final boolean albumFiles = isAlbum;
    File[] files =
        dir.listFiles(
            f ->
                f.isFile()
                    && (!albumFiles || available.contains(f.getName()))
                    && mime(f) != null
                    && f.length() > 0
                    && !f.getName().matches(".*\\.f[0-9]+\\.mp4$"));
    if (files == null || files.length == 0) throw new IOException("لا توجد ملفات متاحة");
    Arrays.sort(files, Comparator.comparing(File::getName));
    report(99, "جارٍ الحفظ… " + files.length);
    for (File f : files) {
      check();
      File marker = new File(dir, ".saved-" + f.getName());
      if (marker.exists()) continue;
      long length = f.length();
      try (InputStream src = new FileInputStream(f)) {
        DownloadStorage.save(
            c, location, f.getName(), mime(f), src, length, length, this::stopped, n -> {});
      }
      marker.createNewFile();
    }
    return "تم الحفظ في "
        + location.label
        + " • عدد الملفات "
        + files.length
        + (missed > 0 ? " • تعذر تنزيل " + missed + " من العناصر. " + failedItem : "");
  }

  private Result finishJob(String message, boolean ok) {
    if (job.update(c, ok ? Jobs.DONE : Jobs.ERROR, ok ? 100 : 0, message)) {
      try {
        notices.notify(notificationId + 1100000000, note(message, 100, true));
      } catch (SecurityException ignored) {
      }
    }
    return ok ? Result.success() : Result.failure();
  }

  @Override
  public Result doWork() {
    String id = getInputData().getString("job");
    if (id == null) return Result.failure();
    job = Jobs.read(c, id);
    if (job == null || Jobs.DONE.equals(job.state) || !job.workerId.equals(process))
      return Result.success();
    boolean acquired = false;
    ConnectivityManager cm = c.getSystemService(ConnectivityManager.class);
    ConnectivityManager.NetworkCallback observer =
        new ConnectivityManager.NetworkCallback() {
          @Override
          public void onCapabilitiesChanged(Network n, NetworkCapabilities caps) {
            if (job.wifi && !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
              lost = true;
              halt();
            }
          }

          @Override
          public void onLost(Network network) {
            lost = true;
            halt();
          }
        };
    try {
      slots.acquire();
      acquired = true;
      synchronized (job.lock()) {
        if (!job.owns(c) || isStopped()) return Result.success();
        if (!Jobs.connected(c, job.wifi)) {
          job.update(c, Jobs.WAIT, job.progress, job.wifi ? "بانتظار Wi-Fi" : "بانتظار الشبكة");
          return Result.retry();
        }
        cm.registerDefaultNetworkCallback(observer);
        notices.createNotificationChannel(
            new NotificationChannel(
                "sahm_downloads", "التنزيلات", NotificationManager.IMPORTANCE_LOW));
        notices.createNotificationChannel(
            new NotificationChannel(
                "sahm_results", "نتائج التنزيلات", NotificationManager.IMPORTANCE_DEFAULT));
        setForegroundAsync(
                new ForegroundInfo(
                    notificationId,
                    note("جارٍ الاتصال…", -1, false),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            .get();
        report(-1, "جارٍ الاتصال بالمنصة…");
        File dir = job.dir(c);
        String result = transfer(dir);
        if (missed == 0) Jobs.wipe(dir);
        return finishJob(result, missed == 0);
      }
    } catch (Exception e) {
      if (!job.owns(c)) return Result.success();
      boolean network = lost || isStopped() || !Jobs.connected(c, job.wifi);
      if (network
          || (getRunAttemptCount() < 3
              && (e instanceof SocketTimeoutException
                  || e instanceof SocketException
                  || e instanceof EOFException
                  || String.valueOf(e.getMessage()).contains("Incomplete transfer")))) {
        job.update(
            c, Jobs.WAIT, job.progress, job.wifi ? "بانتظار Wi-Fi" : "بانتظار استعادة الاتصال");
        return Result.retry();
      }
      return finishJob(DownloadErrors.describe(e, "", false, false), false);
    } finally {
      try {
        cm.unregisterNetworkCallback(observer);
      } catch (Exception ignored) {
      }
      if (acquired) slots.release();
    }
  }
}
