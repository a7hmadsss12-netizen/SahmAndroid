package com.sahm.download;

import android.text.Html;
import org.json.*;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Iterator;
import java.util.regex.*;

/** Saves only an image explicitly advertised by an accessible public post. */
final class InstagramPhoto {
    private static final Pattern META=Pattern.compile("<meta\\s+[^>]+>",Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z:_-]+)\\s*=\\s*(['\"])(.*?)\\2",Pattern.DOTALL);
    private static final Pattern JSON_LD=Pattern.compile("<script\\b(?=[^>]*type\\s*=\\s*(?:\"application/ld\\+json\"|'application/ld\\+json'))[^>]*>(.*?)</script\\s*>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    private static final class Structured {
        final ArrayList<String> images=new ArrayList<>();
        String videoUrl;
        boolean photo,video;
    }
    private static String scalar(JSONObject object,String key){
        Object value=object.opt(key);
        return value instanceof String?(String)value:null;
    }
    private static void walkStructured(Object value,Structured result,int depth){
        if(depth>32||value==null)return;
        if(value instanceof JSONArray){
            JSONArray array=(JSONArray)value;
            for(int i=0;i<array.length();i++)walkStructured(array.opt(i),result,depth+1);
            return;
        }
        if(!(value instanceof JSONObject))return;
        JSONObject object=(JSONObject)value;
        String type=scalar(object,"@type");
        if(type!=null&&type.equalsIgnoreCase("ImageObject")){
            result.photo=true;
            String url=scalar(object,"contentUrl");
            if(url==null)url=scalar(object,"url");
            if(url!=null&&publicMediaUrl(url))result.images.add(url);
        }else if(type!=null&&type.equalsIgnoreCase("VideoObject")){
            result.video=true;
            String url=scalar(object,"contentUrl");
            String format=scalar(object,"encodingFormat");
            if(url!=null&&publicMediaUrl(url)&&(url.toLowerCase(Locale.ROOT).contains(".mp4")||(format!=null&&format.equalsIgnoreCase("video/mp4"))))
                result.videoUrl=url;
        }
        Iterator<String> keys=object.keys();
        while(keys.hasNext()){
            String key=keys.next();
            walkStructured(object.opt(key),result,depth+1);
        }
    }
    private static Structured structuredData(String html){
        Structured result=new Structured();
        Matcher scripts=JSON_LD.matcher(html);
        while(scripts.find()){
            try{walkStructured(new JSONTokener(scripts.group(1)).nextValue(),result,0);}
            catch(Exception ignored){ }
        }
        return result;
    }
    private static HttpURLConnection open(URL url)throws IOException,InterruptedException {
        for(int attempt=1;attempt<=InstagramConnectionPolicy.MAX_ATTEMPTS;attempt++){
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(8000);
            c.setReadTimeout(12000);
            try{
                int code=c.getResponseCode();
                if(attempt==InstagramConnectionPolicy.MAX_ATTEMPTS||!InstagramConnectionPolicy.retryStatus(code))return c;
            }catch(IOException e){
                c.disconnect();
                if(attempt==InstagramConnectionPolicy.MAX_ATTEMPTS||!InstagramConnectionPolicy.retryException(e))throw e;
            }
            c.disconnect();
            Thread.sleep(300);
        }
        throw new IOException("Connection failed");
    }
    private static HttpURLConnection connect(String address,boolean photo)throws Exception{
        URL u=new URL(address);
        for(int redirects=0;redirects<=3;redirects++){
            String h=u.getHost().toLowerCase(Locale.ROOT);
            boolean ok=photo?(h.endsWith(".cdninstagram.com")||h.endsWith(".fbcdn.net")):(h.equals("instagram.com")||h.endsWith(".instagram.com"));
            if(!ok||!"https".equals(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))throw new IOException("رابط الصورة غير مدعوم");
            if(!photo){
                String path=u.getPath().toLowerCase(Locale.ROOT);
                if(path.startsWith("/accounts/")||path.startsWith("/challenge/")||path.startsWith("/checkpoint/"))throw new IOException("login required");
                if(!(path.startsWith("/p/")||path.startsWith("/reel/")||path.startsWith("/tv/")||path.startsWith("/share/")))throw new IOException("رابط المنشور غير مدعوم");
            }
            HttpURLConnection c=open(u);
            int code=c.getResponseCode();
            if(code==200)return c;
            if(code==301||code==302||code==303||code==307||code==308){
                String location=c.getHeaderField("Location");
                c.disconnect();
                if(location==null||location.isEmpty())throw new IOException("HTTP "+code+" — رابط التحويل غير متاح");
                u=new URL(u,location);
                continue;
            }
            c.disconnect();
            throw new IOException("HTTP "+code);
        }
        throw new IOException("تعذر الوصول للمنشور بعد التحويل");
    }
    static final class Info {
        final String image,title,videoUrl;
        final boolean photo,videoAdvertised;
        final List<String> images;
        Info(String i,String t,boolean p,String v,boolean advertised,List<String> candidates){image=i;title=t;photo=p;videoUrl=v;videoAdvertised=advertised;images=PublicImageSelection.album(candidates);}
        InstagramRoute.Kind route(int height,boolean audio){if(height==InstagramRoute.ALL_IMAGES)return InstagramRoute.albumRoute(audio,photo,images.size());return InstagramRoute.select(height,audio,photo,image!=null,videoUrl!=null,videoAdvertised);}
    }
    static Info inspect(String post)throws Exception{
        String image=null,title="منشور إنستغرام",kind="",videoUrl=null,videoType="",secureImage=null;
        ArrayList<String> publicImages=new ArrayList<>();
        boolean video=false;
        HttpURLConnection c=connect(post,false);
        String html;
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;
            while((n=in.read(b))!=-1){if(out.size()+n>2_000_000)break;out.write(b,0,n);}
            html=out.toString("UTF-8");
            Matcher tags=META.matcher(html);
            while(tags.find()){
                String property=null,content=null;Matcher attrs=ATTR.matcher(tags.group());
                while(attrs.find()){
                    String k=attrs.group(1).toLowerCase(Locale.ROOT);
                    if(k.equals("property")||k.equals("name"))property=attrs.group(3);
                    if(k.equals("content"))content=attrs.group(3);
                }
                if(property==null||content==null)continue;
                String value=Html.fromHtml(content,Html.FROM_HTML_MODE_LEGACY).toString().trim();
                String key=property.toLowerCase(Locale.ROOT);
                if(key.equals("og:image")&&publicMediaUrl(value))publicImages.add(value);
                else if(key.equals("og:image:secure_url")&&secureImage==null&&publicMediaUrl(value))secureImage=value;
                else if(key.equals("og:title"))title=value;
                else if(key.equals("og:type"))kind=value.toLowerCase(Locale.ROOT);
                else if(key.startsWith("og:video")){
                    video=true;
                    if(key.equals("og:video:type"))videoType=value.toLowerCase(Locale.ROOT);
                    else if((key.equals("og:video")||key.equals("og:video:url")||key.equals("og:video:secure_url"))&&videoUrl==null&&!value.isEmpty())videoUrl=value;
                }
            }
        }finally{c.disconnect();}
        Structured structured=structuredData(html);
        for(String candidate:structured.images)if(publicMediaUrl(candidate))publicImages.add(candidate);
        if(publicImages.isEmpty()&&secureImage!=null)publicImages.add(secureImage);
        int requested=PublicImageSelection.fromPost(post);
        image=PublicImageSelection.select(publicImages,requested);
        if(videoUrl==null&&structured.videoUrl!=null){videoUrl=structured.videoUrl;videoType="video/mp4";}
        boolean videoAdvertised=video||structured.video||kind.equals("instapp:video")||kind.equals("video")||kind.startsWith("video.");
        boolean declaredPhoto=kind.equals("instapp:photo")||kind.equals("photo")||kind.equals("image");
        boolean photo=image!=null&&!videoAdvertised&&(declaredPhoto||structured.photo);
        if(requested>1&&!photo)throw new IOException("الصورة المحددة غير متاحة من البيانات العامة للمنشور");
        return new Info(image,title,photo,"video/mp4".equals(videoType)&&publicMediaUrl(videoUrl)?videoUrl:null,videoAdvertised,publicImages);
    }
    private static boolean publicMediaUrl(String address){
        try{
            URL u=new URL(address);String h=u.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)
                &&(h.endsWith(".cdninstagram.com")||h.endsWith(".fbcdn.net"));
        }catch(Exception e){return false;}
    }
    /** Only a public MP4 explicitly offered by the post metadata; no authentication or private requests. */
    static File downloadPublicVideo(Info info,File dir,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        if(info.videoUrl==null)throw new IOException("لا يوجد فيديو عام متاح");
        if(stopped.getAsBoolean())throw new IOException("Cancelled");
        HttpURLConnection c=connect(info.videoUrl,true);
        File file=new File(dir,"Instagram-"+System.currentTimeMillis()+".mp4");
        boolean complete=false;
        try{
            String mime=c.getContentType();
            if(mime==null||!mime.split(";")[0].trim().equalsIgnoreCase("video/mp4"))throw new IOException("صيغة الفيديو غير متاحة");
            long expected=c.getContentLengthLong(),limit=500_000_000;
            try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){
                TransferIntegrity.copy(in,out,expected,limit,stopped,total->progress.accept(expected>0?(int)Math.min(99,total*100/expected):-1));
            }
            complete=true;return file;
        }finally{c.disconnect();if(!complete)file.delete();}
    }
    static File downloadImage(Info info,File dir,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        return downloadImageUrl(info.image,dir,"Instagram-"+System.currentTimeMillis(),stopped,progress);
    }
    static void downloadAlbum(Info info,File dir,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        if(info.route(InstagramRoute.ALL_IMAGES,false)!=InstagramRoute.Kind.ALBUM)throw new IOException("الصور المتعددة غير متاحة");
        final String prefix="Instagram-"+System.currentTimeMillis();
        final int count=info.images.size();
        for(int i=0;i<count;i++){
            final int index=i;
            downloadImageUrl(info.images.get(i),dir,prefix+"-"+(i+1),stopped,n->progress.accept(Math.min(99,(index*100+Math.max(0,n))/count)));
            progress.accept(Math.min(99,(i+1)*100/count));
        }
    }
    private static File downloadImageUrl(String image,File dir,String name,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        if(!publicMediaUrl(image))throw new IOException("لا توجد صورة عامة متاحة من المنشور");
        if(stopped.getAsBoolean())throw new IOException("Cancelled");
        HttpURLConnection c=connect(image,true);
        File file=null;boolean complete=false;
        try{
            String raw=c.getContentType();
            String type=raw==null?"":raw.split(";")[0].trim().toLowerCase(Locale.ROOT);
            String ext=type.equals("image/png")?"png":type.equals("image/webp")?"webp":type.equals("image/jpeg")||type.equals("image/jpg")?"jpg":null;
            if(ext==null)throw new IOException("صيغة الصورة غير مدعومة");
            file=new File(dir,name+"."+ext);
            long expected=c.getContentLengthLong();
            try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){
                TransferIntegrity.copy(in,out,expected,25_000_000,stopped,total->progress.accept(expected>0?(int)Math.min(99,total*100/expected):-1));
            }
            complete=true;return file;
        }finally{c.disconnect();if(!complete&&file!=null)file.delete();}
    }
}
