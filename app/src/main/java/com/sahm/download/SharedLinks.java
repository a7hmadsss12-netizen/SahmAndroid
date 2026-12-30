package com.sahm.download;

import android.net.Uri;
import java.net.URI;
import java.util.*;
import java.util.regex.*;

final class SharedLinks {
  private static final Pattern LINK =
      Pattern.compile("https://[^\\s<>]+", Pattern.CASE_INSENSITIVE);
  static final String[] SOURCES = {
    "Instagram", "YouTube", "Facebook", "TikTok", "X", "Pinterest", "Files"
  };

  private static boolean host(String h, String d) {
    return h.equals(d) || h.endsWith("." + d);
  }

  static String source(String raw) {
    try {
      URI u = new URI(raw);
      String h = u.getHost();
      if (!"https".equalsIgnoreCase(u.getScheme())
          || h == null
          || u.getUserInfo() != null
          || (u.getPort() != -1 && u.getPort() != 443)
          || raw.length() > 4096) return "";
      h = h.toLowerCase(Locale.ROOT);
      if (host(h, "instagram.com")) return SOURCES[0];
      if (host(h, "youtube.com") || h.equals("youtu.be")) return SOURCES[1];
      if (host(h, "facebook.com") || h.equals("fb.watch")) return SOURCES[2];
      if (host(h, "tiktok.com")) return SOURCES[3];
      if (host(h, "x.com") || host(h, "twitter.com")) return SOURCES[4];
      if (host(h, "pinterest.com") || h.equals("pin.it")) return SOURCES[5];
      if (h.contains(".")
          && !host(h, "local")
          && !host(h, "localhost")
          && !h.matches("[0-9.]+")
          && FileTransfer.extension(raw) != null) return SOURCES[6];
    } catch (Exception ignored) {
    }
    return "";
  }

  static boolean valid(String raw) {
    return !source(raw).isEmpty();
  }

  static boolean instagram(String raw) {
    return SOURCES[0].equals(source(raw));
  }

  static boolean facebook(String raw) {
    return SOURCES[2].equals(source(raw));
  }

  static boolean direct(String raw) {
    return SOURCES[6].equals(source(raw));
  }

  static String canonical(String raw) {
    try {
      Uri u = Uri.parse(raw);
      String h = u.getHost().toLowerCase(Locale.ROOT), p = u.getPath();
      if (h.equals("youtu.be") || host(h, "youtube.com") && "/watch".equals(p)) {
        String id = h.equals("youtu.be") ? u.getLastPathSegment() : u.getQueryParameter("v");
        if (id != null && id.matches("[A-Za-z0-9_-]{11}"))
          return "https://www.youtube.com/watch?v=" + id;
      }
      String normalized = instagram(raw) ? InstagramPublicPolicy.canonicalMediaPath(raw) : null;
      if (normalized != null) {
        String canonical = "https://www.instagram.com" + normalized;
        if (normalized.startsWith("/p/")) {
          int index = PublicImageSelection.index(u.getQueryParameter("img_index"));
          if (index > 1) canonical += "?img_index=" + index;
        }
        return canonical;
      }
    } catch (Exception ignored) {
    }
    return raw;
  }

  static List<String> links(String text) {
    LinkedHashSet<String> urls = new LinkedHashSet<>();
    if (text != null && text.length() <= 65536) {
      Matcher m = LINK.matcher(text);
      while (m.find()) {
        String candidate = m.group().replaceAll("[),.;،؛]+$", "");
        if (valid(candidate)) urls.add(canonical(candidate));
      }
    }
    return new ArrayList<>(urls);
  }

  static String extract(String text) {
    List<String> links = links(text);
    return links.isEmpty() ? "" : links.get(0);
  }
}
