package com.sahm.download;

import android.text.Html;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.regex.*;

/** Saves only an image explicitly advertised by an accessible public post. */
final class InstagramPhoto {
    private static final Pattern META=Pattern.compile("<meta\\s+[^>]+>",Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z:_-]+)\\s*=\\s*(['\"])(.*?)\\2",Pattern.DOTALL);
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
    static final class Info {final String image,title;final boolean photo;Info(String i,String t,boolean p){image=i;title=t;photo=p;}}
    static Info inspect(String post)throws Exception{String image=null,title="منشور إنستغرام",kind="";boolean video=false;HttpURLConnection c=connect(post,false);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2_000_000)break;out.write(b,0,n);}String html=out.toString("UTF-8");Matcher tags=META.matcher(html);while(tags.find()){String property=null,content=null;Matcher attrs=ATTR.matcher(tags.group());while(attrs.find()){String k=attrs.group(1).toLowerCase(Locale.ROOT);if(k.equals("property")||k.equals("name"))property=attrs.group(3);if(k.equals("content"))content=attrs.group(3);}if(property==null||content==null)continue;String value=Html.fromHtml(content,Html.FROM_HTML_MODE_LEGACY).toString();if(("og:image".equalsIgnoreCase(property)||"og:image:secure_url".equalsIgnoreCase(property))&&image==null&&!value.trim().isEmpty())image=value.trim();else if("og:title".equalsIgnoreCase(property))title=value;else if("og:type".equalsIgnoreCase(property))kind=value.trim().toLowerCase(Locale.ROOT);else if(property.toLowerCase(Locale.ROOT).startsWith("og:video"))video=true;}}finally{c.disconnect();}return new Info(image,title,image!=null&&!video&&(kind.equals("instapp:photo")||kind.equals("photo")||kind.equals("image")));}
    static File download(String post,File dir)throws Exception{return downloadImage(inspect(post),dir);}
    static File downloadImage(Info info,File dir)throws Exception{if(info.image==null)throw new IOException("لا توجد صورة عامة متاحة من المنشور");HttpURLConnection c=connect(info.image,true);try{String type=c.getContentType();if(type==null||!type.startsWith("image/"))throw new IOException("المحتوى ليس صورة");String ext=type.contains("png")?"png":type.contains("webp")?"webp":type.contains("jpeg")||type.contains("jpg")?"jpg":null;if(ext==null)throw new IOException("صيغة الصورة غير مدعومة");File f=new File(dir,"Instagram-"+System.currentTimeMillis()+"."+ext);try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(f)){byte[] b=new byte[16384];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>25_000_000)throw new IOException("الصورة كبيرة جداً");out.write(b,0,n);}}return f;}finally{c.disconnect();}}
}
