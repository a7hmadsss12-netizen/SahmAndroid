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
    private static HttpURLConnection connect(String address,boolean photo)throws Exception{URL u=new URL(address);String h=u.getHost().toLowerCase(Locale.ROOT);boolean ok=photo?(h.endsWith(".cdninstagram.com")||h.endsWith(".fbcdn.net")):(h.equals("instagram.com")||h.endsWith(".instagram.com"));if(!ok||!"https".equals(u.getProtocol())||u.getUserInfo()!=null)throw new IOException("رابط الصورة غير مدعوم");HttpURLConnection c=(HttpURLConnection)u.openConnection();c.setInstanceFollowRedirects(false);c.setConnectTimeout(12000);c.setReadTimeout(12000);int code=c.getResponseCode();if(code!=200){c.disconnect();throw new IOException("HTTP "+code);}return c;}
    static File download(String post,File dir)throws Exception{String image=null;HttpURLConnection c=connect(post,false);try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1){if(out.size()+n>2_000_000)break;out.write(b,0,n);}String html=out.toString("UTF-8");Matcher tags=META.matcher(html);while(tags.find()){String property=null,content=null;Matcher attrs=ATTR.matcher(tags.group());while(attrs.find()){String k=attrs.group(1).toLowerCase(Locale.ROOT);if(k.equals("property")||k.equals("name"))property=attrs.group(3);if(k.equals("content"))content=attrs.group(3);}if("og:image".equalsIgnoreCase(property)&&content!=null){image=Html.fromHtml(content,Html.FROM_HTML_MODE_LEGACY).toString();break;}}}finally{c.disconnect();}
        if(image==null)throw new IOException("لا توجد صورة عامة متاحة من المنشور");c=connect(image,true);try{String type=c.getContentType();if(type==null||!type.startsWith("image/"))throw new IOException("المحتوى ليس صورة");String ext=type.contains("png")?"png":type.contains("webp")?"webp":type.contains("jpeg")||type.contains("jpg")?"jpg":null;if(ext==null)throw new IOException("صيغة الصورة غير مدعومة");File f=new File(dir,"Instagram-"+System.currentTimeMillis()+"."+ext);try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(f)){byte[] b=new byte[16384];int n;long total=0;while((n=in.read(b))!=-1){total+=n;if(total>25_000_000)throw new IOException("الصورة كبيرة جداً");out.write(b,0,n);}}return f;}finally{c.disconnect();}}
}
