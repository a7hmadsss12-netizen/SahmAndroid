package com.sahm.download;

import org.json.*;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import java.io.*;
import java.net.*;
import java.util.*;

/** Metadata only: reads advertised media formats and fetches a bounded HTTPS thumbnail. */
final class VideoPreview {
    final String title, author, duration;
    final Bitmap thumbnail;
    InstagramPhoto.Info instagram;
    final ArrayList<Choice> choices;
    static final class Choice {
        final int height; final boolean audio; final long bytes; final String label;
        Choice(int h,boolean a,long b){height=h;audio=a;bytes=b;label=h==-5?"الملف الأصلي":h==InstagramRoute.ALL_IMAGES?"كل صور الكاروسيل":h==FormatPolicy.AUTO_VIDEO?"فيديو — جودة تلقائية":h==-2?"تلقائي • كل الوسائط المتاحة":h==-1?"صورة واحدة":a?"صوت MP3" : "فيديو MP4 — "+h+"p (مفضّلة)";}
        String display(){return label+(bytes>0?String.format(Locale.US,"  ·  ~%.1f MB",bytes/1048576.0):"");}
    }
    VideoPreview(String t,String a,String d,Bitmap b,ArrayList<Choice> ch){title=t;author=a;duration=d;thumbnail=b;choices=ch;}
    static VideoPreview fromPhoto(InstagramPhoto.Info info){
        ArrayList<Choice> ch=new ArrayList<>();
        if(info.image!=null)ch.add(new Choice(-1,false,0));
        if(info.carousel&&!info.images.isEmpty())ch.add(new Choice(InstagramRoute.ALL_IMAGES,false,0));
        if(!info.photo||info.videoCount>0)ch.add(new Choice(FormatPolicy.AUTO_VIDEO,false,0));
        String meta=info.carousel?"Instagram • كاروسيل • "+info.images.size()+" صور"+(info.videoCount>0?" • "+info.videoCount+" فيديو":""):
            info.photo?"Instagram • صورة واحدة":"Instagram • الصورة العامة المتاحة";
        String thumb=info.image!=null?info.image:info.images.isEmpty()?null:info.images.get(0);
        return new VideoPreview(info.title,meta,"",thumbnail(thumb),ch);
    }
    static VideoPreview fromPublicVideo(InstagramPhoto.Info info){ArrayList<Choice> ch=new ArrayList<>();ch.add(new Choice(-2,false,0));return new VideoPreview(info.title,"Instagram • فيديو","",thumbnail(info.image),ch);}
    private static long bytes(JSONObject f){return Math.max(0,f.optLong("filesize",f.optLong("filesize_approx",0)));}
    private static boolean present(JSONObject f,String key){String v=f.optString(key,"");return !v.isEmpty()&&!"none".equals(v)&&!"null".equals(v);}
    static VideoPreview parse(String raw) throws Exception {
        JSONObject info=null;for(String line:raw.split("\\r?\\n")){String s=line.trim();if(s.startsWith("{")){try{info=new JSONObject(s);}catch(JSONException ignored){}}}if(info==null)throw new IOException("لم تصل معلومات الفيديو");
        if(info.optBoolean("is_live",false))throw new IOException("البث المباشر غير مدعوم في هذه النسخة");
        TreeMap<Integer,Long> heights=new TreeMap<>(Collections.reverseOrder());JSONArray fs=info.optJSONArray("formats");long audioBytes=0;boolean audio=false,video=false;
        if(fs!=null){for(int i=0;i<fs.length();i++){JSONObject f=fs.optJSONObject(i);if(f==null||f.optBoolean("has_drm",false))continue;if(present(f,"acodec")){audio=true;if(!present(f,"vcodec"))audioBytes=Math.max(audioBytes,bytes(f));}}
            for(int i=0;i<fs.length();i++){JSONObject f=fs.optJSONObject(i);if(f==null||f.optBoolean("has_drm",false))continue;String ext=f.optString("ext","");boolean advertised=present(f,"vcodec")||(!"none".equals(f.optString("vcodec",""))&&Arrays.asList("mp4","webm","mov","mkv","m4v").contains(ext));if(!advertised)continue;video=true;int h=f.optInt("height",0);if(h<=0||h>2160)continue;long n=bytes(f);if(n>0&&!present(f,"acodec"))n+=audioBytes;heights.merge(h,n,Math::max);}}
        int fallback=info.optInt("height",0);if(heights.isEmpty()&&fallback>0){heights.put(fallback,bytes(info));video=true;}
        ArrayList<Choice> choices=new ArrayList<>();for(Map.Entry<Integer,Long> e:heights.entrySet())choices.add(new Choice(e.getKey(),false,e.getValue()));if(audio||present(info,"acodec"))choices.add(new Choice(0,true,0));if(video||present(info,"vcodec"))choices.add(new Choice(FormatPolicy.AUTO_VIDEO,false,0));
        if(choices.isEmpty())throw new IOException("لا توجد صيغ تنزيل متاحة");
        long sec=Math.max(0,info.optLong("duration",0));String duration=sec>0?String.format(Locale.US,"%02d:%02d",sec/60,sec%60):"";
        return new VideoPreview(info.optString("title","فيديو"),info.optString("uploader",info.optString("channel","")),duration,thumbnail(info.optString("thumbnail","")),choices);
    }
    static Bitmap thumbnail(String address){HttpURLConnection conn=null;try{URL u=new URL(address);String h=u.getHost().toLowerCase(Locale.ROOT);boolean allowed=h.equals("i.ytimg.com")||h.endsWith(".ytimg.com")||h.endsWith(".fbcdn.net")||h.endsWith(".cdninstagram.com")||h.endsWith(".fbsbx.com");if(!allowed||!"https".equals(u.getProtocol())||u.getUserInfo()!=null)return null;conn=(HttpURLConnection)u.openConnection();conn.setInstanceFollowRedirects(false);conn.setConnectTimeout(5000);conn.setReadTimeout(5000);if(conn.getResponseCode()!=200)return null;if(conn.getContentLengthLong()>3000000)return null;try(InputStream in=conn.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>3000000)return null;out.write(b,0,n);}byte[] data=out.toByteArray();BitmapFactory.Options bounds=new BitmapFactory.Options();bounds.inJustDecodeBounds=true;BitmapFactory.decodeByteArray(data,0,data.length,bounds);if(bounds.outWidth<1||bounds.outHeight<1)return null;BitmapFactory.Options opts=new BitmapFactory.Options();opts.inSampleSize=1;while(bounds.outWidth/opts.inSampleSize>1024||bounds.outHeight/opts.inSampleSize>1024)opts.inSampleSize*=2;return BitmapFactory.decodeByteArray(data,0,data.length,opts);}}catch(Exception ignored){return null;}finally{if(conn!=null)conn.disconnect();}}
}
