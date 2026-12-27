package com.sahm.download;

import android.net.Uri;
import java.util.Locale;
import java.util.regex.*;

final class SharedLinks {
    private static final Pattern LINK=Pattern.compile("https://[^\\s<>]+",Pattern.CASE_INSENSITIVE);
    static boolean valid(String raw){try{Uri u=Uri.parse(raw);String h=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||h==null||u.getUserInfo()!=null)return false;h=h.toLowerCase(Locale.ROOT);return h.equals("youtu.be")||h.equals("youtube.com")||h.endsWith(".youtube.com")||h.equals("facebook.com")||h.endsWith(".facebook.com")||h.equals("fb.watch")||h.equals("instagram.com")||h.endsWith(".instagram.com");}catch(Exception e){return false;}}
    static boolean instagram(String raw){try{String h=Uri.parse(raw).getHost();return h!=null&&(h.equalsIgnoreCase("instagram.com")||h.toLowerCase(Locale.ROOT).endsWith(".instagram.com"));}catch(Exception e){return false;}}
    static boolean facebook(String raw){try{String h=Uri.parse(raw).getHost();if(h==null)return false;h=h.toLowerCase(Locale.ROOT);return h.equals("facebook.com")||h.endsWith(".facebook.com")||h.equals("fb.watch");}catch(Exception e){return false;}}
    static String canonical(String raw){try{Uri u=Uri.parse(raw);String h=u.getHost().toLowerCase(Locale.ROOT),p=u.getPath();if(h.equals("youtu.be")){String id=u.getLastPathSegment();if(id!=null&&id.matches("[A-Za-z0-9_-]{11}"))return "https://www.youtube.com/watch?v="+id;}if((h.equals("youtube.com")||h.endsWith(".youtube.com"))&&"/watch".equals(p)){String id=u.getQueryParameter("v");if(id!=null&&id.matches("[A-Za-z0-9_-]{11}"))return "https://www.youtube.com/watch?v="+id;}String normalized=instagram(raw)?InstagramPublicPolicy.canonicalMediaPath(raw):null;if(normalized!=null){String canonical="https://www.instagram.com"+normalized;if(normalized.startsWith("/p/")){int index=PublicImageSelection.index(u.getQueryParameter("img_index"));if(index>1)canonical+="?img_index="+index;}return canonical;}}catch(Exception ignored){}return raw;}
    static String extract(String text){if(text==null||text.length()>65536)return "";Matcher m=LINK.matcher(text);while(m.find()){String candidate=m.group().replaceAll("[),.;]+$","");if(candidate.length()<=4096&&valid(candidate))return canonical(candidate);}return "";}
}
