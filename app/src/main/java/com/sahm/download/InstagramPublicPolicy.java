package com.sahm.download;

import java.net.URI;
import java.util.Locale;
import java.util.regex.Pattern;

/** Only use media advertised for an identified public Instagram post.
 * Never retry through a different access path when access is denied. */
final class InstagramPublicPolicy {
    private static final Pattern POST=Pattern.compile("/(?:[A-Za-z0-9._]{1,30}/)?(p|reel|tv)/([A-Za-z0-9_-]+)/?");
    private static final Pattern DENIAL=Pattern.compile("\\b(?:401|403|404|429|500|502|503|504)\\b|forbidden|login|log in|sign in|sign-in|authentication|private|not a bot|rate limit|too many requests|drm|permission denied|access denied|challenge|checkpoint|captcha|copyright|geo.restrict|not available in your country|age.restrict|certificate|timed out|timeout|connection|network");
    /** Instagram's OG URL may insert the public account name before /p/.
     * Compare the exact media type and globally unique, case-sensitive shortcode. */
    static String canonicalMediaPath(String address){
        try{
            URI u=new URI(address);String host=u.getHost();
            if(host==null||!"https".equalsIgnoreCase(u.getScheme())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))return null;
            host=host.toLowerCase(Locale.ROOT);
            if(!host.equals("instagram.com")&&!host.equals("www.instagram.com")&&!host.equals("m.instagram.com"))return null;
            String path=u.getRawPath();if(path==null)return null;
            java.util.regex.Matcher m=POST.matcher(path);
            if(!m.matches())return null;
            return "/"+m.group(1)+"/"+m.group(2)+"/";
        }catch(Exception ignored){return null;}
    }
    static boolean sameMediaPost(String fetched,String advertised){
        String path=canonicalMediaPath(fetched);
        return path!=null&&path.equals(canonicalMediaPath(advertised));
    }
    static boolean samePhotoPost(String fetched,String advertised){
        String path=canonicalMediaPath(fetched);
        return path!=null&&path.startsWith("/p/")&&sameMediaPost(fetched,advertised);
    }
    /** If both tags are present, do not let one conflicting post identity
     * authorize an unrelated advertised image. Generic or missing tags alone
     * never authorize an automatic image-card download. */
    static boolean identifiedPhotoPost(String fetched,String advertised,String canonical){
        boolean og=samePhotoPost(fetched,advertised),link=samePhotoPost(fetched,canonical);
        boolean conflict=(advertised!=null&&!advertised.isEmpty()&&!og)||(canonical!=null&&!canonical.isEmpty()&&!link);
        return (og||link)&&!conflict;
    }
    static boolean allowAdvertisedImage(String fetched,String advertised,boolean videoAdvertised,boolean imageAvailable,int index){
        return allowAdvertisedImage(fetched,advertised,null,videoAdvertised,imageAvailable,index);
    }
    static boolean allowAdvertisedImage(String fetched,String advertised,String canonical,boolean videoAdvertised,boolean imageAvailable,int index){
        return imageAvailable&&!videoAdvertised&&index==1&&identifiedPhotoPost(fetched,advertised,canonical);
    }
    static boolean stopRequests(Throwable e){
        return e!=null&&e.getMessage()!=null&&DENIAL.matcher(e.getMessage().toLowerCase(Locale.ROOT)).find();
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
