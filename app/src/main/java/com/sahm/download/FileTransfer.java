package com.sahm.download;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.regex.*;
import okhttp3.*;

/** Bounded HTTPS redirects and conditional byte ranges. A changed object always starts clean. */
final class FileTransfer {
  interface Meter {
    void tick(long done, long total);
  }

  static String extension(String link) {
    try {
      String path = new URI(link).getPath().toLowerCase(Locale.ROOT);
      for (String e : new String[] {"pdf", "apk", "zip"}) if (path.endsWith("." + e)) return e;
    } catch (Exception ignored) {
    }
    return null;
  }

  static boolean publicIp(InetAddress a) {
    if (a.isLoopbackAddress()
        || a.isSiteLocalAddress()
        || a.isAnyLocalAddress()
        || a.isMulticastAddress()
        || a.isLinkLocalAddress()) return false;
    byte[] b = a.getAddress();
    if (b.length == 16) return (b[0] & 0xfe) != 0xfc;
    int x = b[0] & 255, y = b[1] & 255;
    return x != 0
        && x < 224
        && !(x == 100 && y >= 64 && y < 128)
        && !(x == 198 && (y == 18 || y == 19));
  }

  static final OkHttpClient CLIENT =
      new OkHttpClient.Builder()
          .dns(
              host -> {
                List<InetAddress> ips = Dns.SYSTEM.lookup(host);
                for (InetAddress address : ips)
                  if (!publicIp(address)) throw new UnknownHostException("عنوان غير عام");
                return ips;
              })
          .followRedirects(false)
          .connectTimeout(12, TimeUnit.SECONDS)
          .readTimeout(25, TimeUnit.SECONDS)
          .build();

  static String fileName(String url) throws Exception {
    String path = new URI(url).getPath(), ext = extension(url);
    if (ext == null) throw new IOException("صيغة غير مدعومة");
    String base =
        path.substring(path.lastIndexOf('/') + 1, path.length() - 4)
            .replaceAll("[^\\p{L}\\p{N}_ -]", "_")
            .trim();
    if (base.isEmpty()) base = "Sahm";
    return base.substring(0, Math.min(base.length(), 60)) + "." + ext;
  }

  static boolean validRange(String value, long offset, long size, long bytes) {
    if (value == null) return false;
    Matcher m = Pattern.compile("bytes ([0-9]+)-([0-9]+)/([0-9]+)").matcher(value);
    if (!m.matches()) return false;
    try {
      long start = Long.parseLong(m.group(1)),
          end = Long.parseLong(m.group(2)),
          total = Long.parseLong(m.group(3));
      return start == offset
          && end >= start
          && end == total - 1
          && total == size
          && (bytes < 0 || end - start + 1 == bytes);
    } catch (NumberFormatException e) {
      return false;
    }
  }

  private final Call.Factory calls;

  FileTransfer() {
    this(CLIENT);
  }

  FileTransfer(Call.Factory calls) {
    this.calls = calls;
  }

  private volatile Call current;

  void stop() {
    Call c = current;
    if (c != null) c.cancel();
  }

  private Response open(String url, long offset, String validator, BooleanSupplier stop)
      throws Exception {
    for (int i = 0; i <= 5; i++) {
      if (stop.getAsBoolean()) throw new IOException("Cancelled");
      URI u = new URI(url);
      if (!"https".equalsIgnoreCase(u.getScheme())
          || u.getHost() == null
          || u.getUserInfo() != null
          || (u.getPort() != -1 && u.getPort() != 443))
        throw new IOException("رابط تحويل غير صالح");
      Request.Builder b = new Request.Builder().url(url).header("Accept-Encoding", "identity");
      if (offset > 0) b.header("Range", "bytes=" + offset + "-").header("If-Range", validator);
      current = calls.newCall(b.build());
      Response response = current.execute();
      if (!response.isRedirect()) return response;
      String location = response.header("Location");
      response.close();
      if (location == null) break;
      url = u.resolve(location).toString();
    }
    throw new IOException("تعذر الوصول للملف");
  }

  private static void verify(File f, String ext) throws Exception {
    try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
      if ("pdf".equals(ext)) {
        byte[] header = new byte[5];
        in.readFully(header);
        if (!Arrays.equals(header, new byte[] {37, 80, 68, 70, 45}))
          throw new IOException("ملف PDF غير صالح");
      } else {
        int magic = in.readInt();
        if (magic != 0x504b0304 && magic != 0x504b0506) throw new IOException("ملف مضغوط غير صالح");
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(f)) {
          if ("apk".equals(ext) && zip.getEntry("AndroidManifest.xml") == null)
            throw new IOException("حزمة تطبيق غير صالحة");
        }
      }
    }
  }

  File get(String url, File dir, BooleanSupplier stop, Meter meter) throws Exception {
    File part = new File(dir, "direct.part"),
        meta = new File(dir, "direct.meta"),
        dest = new File(dir, fileName(url));
    if (dest.isFile()) {
      verify(dest, extension(url));
      return dest;
    }
    Properties props = new Properties();
    if (meta.isFile())
      try (InputStream in = new FileInputStream(meta)) {
        props.load(in);
      }
    long size = Long.parseLong(props.getProperty("size", "-1"));
    String validator = props.getProperty("validator", "");
    long offset = part.length();
    if (validator.isEmpty() || offset >= size) offset = 0;
    for (int attempt = 0; attempt < 2; attempt++) {
      try (Response r = open(url, offset, validator, stop)) {
        ResponseBody body = r.body();
        if (body == null) throw new IOException("لا يوجد ملف");
        long bytes = body.contentLength();
        String etag = r.header("ETag", "");
        String identity = etag.startsWith("\"") ? etag : r.header("Last-Modified", "");
        if (r.code() == 416 && offset > 0) {
          offset = 0;
          continue;
        }
        if (r.code() == 206) {
          if (offset == 0
              || !validRange(r.header("Content-Range"), offset, size, bytes)
              || !validator.equals(identity)) {
            offset = 0;
            continue;
          }
        } else if (r.code() == 200) {
          offset = 0;
          size = bytes;
          try (OutputStream clear = new FileOutputStream(part)) {}
          props.setProperty("validator", identity);
          props.setProperty("size", Long.toString(size));
          try (OutputStream out = new FileOutputStream(meta)) {
            props.store(out, null);
          }
        } else throw new IOException("HTTP " + r.code());
        if (r.header("Content-Type", "").toLowerCase(Locale.ROOT).contains("text/html"))
          throw new IOException("الرابط يشير لصفحة ويب، اختر رابط الملف المباشر");
        if (size > 0 && size - offset > dir.getUsableSpace())
          throw new IOException("مساحة الجهاز غير كافية");
        final long base = offset, total = size;
        try (OutputStream out = new FileOutputStream(part, offset > 0)) {
          TransferIntegrity.copy(
              body.byteStream(),
              out,
              size < 0 ? -1 : size - offset,
              Long.MAX_VALUE,
              stop,
              n -> meter.tick(base + n, total));
        }
        verify(part, extension(url));
        if (!part.renameTo(dest)) throw new IOException("تعذر تجهيز الملف");
        meta.delete();
        return dest;
      }
    }
    throw new IOException("تعذر التحقق من الجزء المستأنف");
  }
}
