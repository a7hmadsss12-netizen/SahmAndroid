package com.sahm.download;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only use media advertised for an identified public Instagram post.
 * Never retry through a different access path when access is denied. */
final class InstagramPublicPolicy {
    private static final Pattern POST=Pattern.compile("/p/[A-Za-z0-9_-]+/?");
    private static final Pattern DENIAL=Pattern.compile("\\b(?:401|403|404|429|500|502|503|504)\\b|forbidden|login|log in|sign in|sign-in|authentication|private|not a bot|rate limit|too many requests|drm|permission denied|access denied|challenge|checkpoint|captcha|copyright|geo.restrict|not available in your country|age.restrict|certificate|timed out|timeout|connection|network");
    private static String postPath(String address){
        try{
            URI u=new URI(address);
            String host=u.getHost();
            if(host==null||!"https".equalsIgnoreCase(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return null;
            host=host.toLowerCase(Locale.ROOT);
            if(!host.equals("instagram.com")&&!host.equals("www.instagram.com"))return null;
            String p=u.getRawPath();
            if(p==null||!POST.matcher(p).matches())return null;
            return p.endsWith("/")?p.substring(0,p.length()-1):p;
        }catch(Exception ignored){return null;}
    }
    static boolean samePhotoPost(String fetched,String advertised){
        String path=postPath(fetched);
        return path!=null&&path.equals(postPath(advertised));
    }
    static boolean allowAdvertisedImage(String fetched,String advertised,boolean videoAdvertised,boolean imageAvailable,int index){
        return imageAvailable&&!videoAdvertised&&index==1&&samePhotoPost(fetched,advertised);
    }
    static boolean formatUnavailable(Throwable error,String detail){
        String raw=(error==null||error.getMessage()==null?"":error.getMessage())+" "+(detail==null?"":detail);
        String message=raw.toLowerCase(Locale.ROOT);
        if(DENIAL.matcher(message).find())return false;
        return message.contains("requested format is not available")||message.contains("format is not available")
            ||message.contains("no video formats")||message.contains("no formats found")
            ||message.contains("no video could be found")||message.contains("no suitable format")
            ||message.contains("no downloadable formats")||message.contains("no video found")
            ||message.contains("there is no video in this post")||message.contains("لا توجد صيغ تنزيل متاحة");
    }
}
