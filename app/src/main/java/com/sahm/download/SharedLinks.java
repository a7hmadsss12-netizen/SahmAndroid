package com.sahm.download;

import android.net.Uri;
import java.util.Locale;
import java.util.regex.*;

final class SharedLinks {
    private static final Pattern LINK=Pattern.compile("https://[^\\s<>]+",Pattern.CASE_INSENSITIVE);
    static boolean valid(String raw){try{Uri u=Uri.parse(raw);String h=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||h==null||u.getUserInfo()!=null)return false;h=h.toLowerCase(Locale.ROOT);return h.equals("youtu.be")||h.equals("youtube.com")||h.endsWith(".youtube.com")||h.equals("facebook.com")||h.endsWith(".facebook.com")||h.equals("fb.watch");}catch(Exception e){return false;}}
    static String extract(String text){if(text==null||text.length()>65536)return "";Matcher m=LINK.matcher(text);while(m.find()){String candidate=m.group().replaceAll("[),.;]+$","");if(candidate.length()<=4096&&valid(candidate))return candidate;}return "";}
}
