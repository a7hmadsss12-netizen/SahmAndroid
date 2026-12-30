package com.sahm.download;

import org.json.*;
import java.io.*;
import java.net.*;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.*;

/** Saves only an image explicitly advertised by an accessible public post. */
final class InstagramPhoto {
    private static final Pattern META=Pattern.compile("<meta\\s+[^>]+>",Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z:_-]+)\\s*=\\s*(['\"])(.*?)\\2",Pattern.DOTALL);
    private static final Pattern ENTITY=Pattern.compile("&(#x[0-9a-fA-F]+|#[0-9]+|amp|quot|apos|lt|gt|nbsp);");
    private static final Pattern LINK=Pattern.compile("<link\\s+[^>]+>",Pattern.CASE_INSENSITIVE);
    private static final Pattern JSON_LD=Pattern.compile("<script\\b(?=[^>]*type\\s*=\\s*(?:\"application/ld\\+json\"|'application/ld\\+json'))[^>]*>(.*?)</script\\s*>",Pattern.CASE_INSENSITIVE|Pattern.DOTALL);
    /** Decode HTML attribute entities without converting a URL into rendered markup. */
    static String decodeAttribute(String raw){
        Matcher entities=ENTITY.matcher(raw);StringBuffer result=new StringBuffer();
        while(entities.find()){
            String token=entities.group(1),replacement;
            switch(token){
                case "amp":replacement="&";break;case "quot":replacement="\"";break;
                case "apos":replacement="'";break;case "lt":replacement="<";break;
                case "gt":replacement=">";break;case "nbsp":replacement="\u00a0";break;
                default:
                    try{int code=token.startsWith("#x")?Integer.parseInt(token.substring(2),16):Integer.parseInt(token.substring(1));replacement=new String(Character.toChars(code));}
                    catch(Exception ignored){replacement=entities.group();}
            }
            entities.appendReplacement(result,Matcher.quoteReplacement(replacement));
        }
        entities.appendTail(result);return result.toString().trim();
    }
    private static final class Structured {
        final ArrayList<String> images=new ArrayList<>();
        String videoUrl;
        boolean photo,video;
    }
    private static String scalar(JSONObject object,String key){
        Object value=object.opt(key);
        return value instanceof String?(String)value:null;
    }
    private static boolean isType(JSONObject object,String wanted){
        Object type=object.opt("@type");
        if(type instanceof String)return wanted.equalsIgnoreCase((String)type);
        if(type instanceof JSONArray){
            JSONArray types=(JSONArray)type;
            for(int i=0;i<types.length();i++)if(wanted.equalsIgnoreCase(types.optString(i)))return true;
        }
        return false;
    }
    private static boolean mp4Url(String url,String mime){
        if(!publicMediaUrl(url))return false;
        if(mime!=null&&"video/mp4".equalsIgnoreCase(mime.trim()))return true;
        try{return new URL(url).getPath().toLowerCase(Locale.ROOT).endsWith(".mp4");}catch(Exception ignored){return false;}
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
        if(isType(object,"ImageObject")){
            String url=scalar(object,"contentUrl");
            if(!publicMediaUrl(url))url=scalar(object,"url");
            if(publicMediaUrl(url)){result.photo=true;result.images.add(url);}
            return;
        }
        if(isType(object,"VideoObject")){
            result.video=true;
            String url=scalar(object,"contentUrl");
            if(result.videoUrl==null&&mp4Url(url,scalar(object,"encodingFormat")))result.videoUrl=url;
            return; // thumbnail/author images are not downloadable photos.
        }
        // Traverse media-bearing fields, rather than mistaking an author's avatar
        // or publisher logo for a carousel image.
        for(String key:new String[]{"@graph","mainEntity","associatedMedia","media","itemListElement","item","image","video"})
            walkStructured(object.opt(key),result,depth+1);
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
    private static HttpURLConnection connect(String address,boolean photo)throws Exception{return connect(address,photo,null);}
    private static HttpURLConnection connect(String address,boolean photo,String embedPath)throws Exception{
        URL u=new URL(address);
        for(int redirects=0;redirects<=3;redirects++){
            String h=u.getHost().toLowerCase(Locale.ROOT);
            boolean ok=photo?(h.endsWith(".cdninstagram.com")||h.endsWith(".fbcdn.net")):(h.equals("instagram.com")||h.endsWith(".instagram.com"));
            if(!ok||!"https".equals(u.getProtocol())||u.getUserInfo()!=null||(u.getPort()!=-1&&u.getPort()!=443))throw new IOException("رابط الصورة غير مدعوم");
            if(embedPath!=null){
                if(!h.equals("www.instagram.com")&&!h.equals("instagram.com"))throw new IOException("رابط تضمين غير مدعوم");
                if(!embedPath.equals(u.getPath()))throw new IOException("رابط تضمين غير متاح");
            }else if(!photo){
                String path=u.getPath().toLowerCase(Locale.ROOT);
                if(path.startsWith("/accounts/")||path.startsWith("/challenge/")||path.startsWith("/checkpoint/"))throw new IOException("login required");
                if(InstagramPublicPolicy.canonicalMediaPath(u.toString())==null&&!path.startsWith("/share/"))throw new IOException("رابط المنشور غير مدعوم");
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
        final boolean photo,videoAdvertised,advertisedImageFallback,publicImageCard,identifiedPost,carousel;
        final int requestedIndex,itemCount,videoCount;
        final List<String> images;
        String caption="",owner="";
        InstagramEmbed.Media media;
        boolean isClip(int i){return media!=null&&media.slots.get(i)==null;}
        String thumbnail(int i){return media==null?images.get(i):isClip(i)?media.covers.get(i):media.slots.get(i);}
        String slot(int i){return media==null?images.get(i):isClip(i)?media.clips.get(i):media.slots.get(i);}
        String folder(String url){
            String path=InstagramPublicPolicy.canonicalMediaPath(url);
            return (owner.matches("[A-Za-z0-9._]{1,30}")?owner:"Instagram")+"-"+(path==null?Integer.toHexString(url.hashCode()):path.split("/")[2]);
        }
        Info(String i,String t,boolean p,String v,boolean advertised,List<String> candidates,boolean fallback,boolean card,
             boolean identified,boolean carousel,int requested,int count,int videos){
            image=i;title=t;photo=p;videoUrl=v;videoAdvertised=advertised;images=PublicImageSelection.album(candidates);
            advertisedImageFallback=fallback;publicImageCard=card;identifiedPost=identified;this.carousel=carousel;
            requestedIndex=requested;itemCount=count;videoCount=videos;
        }
        InstagramRoute.Kind route(int height,boolean audio){
            if(carousel){
                if(height==InstagramRoute.ALL_IMAGES)return !audio&&!images.isEmpty()?InstagramRoute.Kind.ALBUM:InstagramRoute.Kind.UNAVAILABLE;
                if(height==-2&&!audio&&requestedIndex==1&&!images.isEmpty())return InstagramRoute.Kind.ALBUM;
                if(height==-1&&!audio)return image!=null?InstagramRoute.Kind.IMAGE:InstagramRoute.Kind.UNAVAILABLE;
                if(height==-2&&!audio&&image!=null)return InstagramRoute.Kind.IMAGE;
                return videoAdvertised?InstagramRoute.Kind.FORMATS:InstagramRoute.Kind.UNAVAILABLE;
            }
            if(height==InstagramRoute.ALL_IMAGES)return InstagramRoute.Kind.UNAVAILABLE;
            if(height==-2&&!audio&&publicImageCard)return InstagramRoute.Kind.IMAGE;
            return InstagramRoute.select(height,audio,photo,image!=null,videoUrl!=null,videoAdvertised);
        }
        boolean canFallback(int height,boolean audio,Throwable error,String detail){
            return height==-2&&!audio&&advertisedImageFallback&&!InstagramEmbed.cropped(image)&&InstagramPublicPolicy.formatUnavailable(error,detail);
        }
    }
    private static String readHtml(HttpURLConnection c)throws Exception{
        try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
            byte[] b=new byte[8192];int n;
            while((n=in.read(b))!=-1){if(out.size()+n>2_000_000)throw new IOException("بيانات المنشور كبيرة جداً");out.write(b,0,n);}
            return out.toString("UTF-8");
        }finally{c.disconnect();}
    }
    static Info inspect(String post)throws Exception{
        HttpURLConnection c=connect(post,false);
        String resolved=c.getURL().toString(),html=readHtml(c);
        String path=InstagramPublicPolicy.canonicalMediaPath(resolved);
        // Examine the accessible normal public page first. Never use an embed to work
        // around login walls, denied requests, or conflicting post identities.
        if(path!=null&&path.startsWith("/p/")){
            String canonical="https://www.instagram.com"+path;
            Info first=parsePublicHtml(canonical,resolved,html);
            if(first.identifiedPost){
                String embedHtml=null;
                String embedPath=path+"embed/";
                try{embedHtml=readHtml(connect("https://www.instagram.com"+embedPath,false,embedPath));}
                catch(IOException unavailable){/* The normal page may independently advertise full images. */}
                if(embedHtml!=null){
                    InstagramEmbed.Media media=InstagramEmbed.parse(canonical,embedHtml);
                    if(media!=null)return mergeEmbed(first,post,media);
                }
                // OG/Twitter cards are often square crops. If the full image or album
                // was not independently published, do not silently substitute the card.
                if(!first.videoAdvertised&&(!first.photo||first.images.stream().anyMatch(InstagramEmbed::cropped)))
                    throw new IOException("الصورة الكاملة أو صور الكاروسيل غير متاحة من البيانات العامة للمنشور");
            }
        }
        return parsePublicHtml(post,resolved,html);
    }
    static Info mergeEmbed(Info base,String post,InstagramEmbed.Media media)throws IOException{
        int requested=PublicImageSelection.fromPost(post);
        if(requested>media.slots.size())throw new IOException("الصورة المحددة غير موجودة في المنشور");
        String selected=media.selected(requested);
        Info result=new Info(selected,base.title,!media.images.isEmpty(),base.videoUrl,media.videos>0,media.images,false,false,
            true,media.carousel,requested,media.slots.size(),media.videos);
        result.media=media;result.caption=media.caption.isEmpty()?base.caption:media.caption;
        result.owner=media.owner.isEmpty()?base.owner:media.owner;return result;
    }
    static Info parsePublicHtml(String post,String resolved,String html)throws IOException{
        String description="",title="منشور إنستغرام",kind="",videoType="",secureImage=null,twitterImage=null,twitterCard="",advertisedPost=null,canonicalPost=null;
        ArrayList<String> publicImages=new ArrayList<>(),videoUrls=new ArrayList<>();
        boolean video=false;
        Matcher tags=META.matcher(html);
        while(tags.find()){
            String property=null,content=null;Matcher attrs=ATTR.matcher(tags.group());
            while(attrs.find()){
                String k=attrs.group(1).toLowerCase(Locale.ROOT);
                if(k.equals("property")||k.equals("name"))property=attrs.group(3);
                if(k.equals("content"))content=attrs.group(3);
            }
            if(property==null||content==null)continue;
            String value=decodeAttribute(content);
            String key=property.toLowerCase(Locale.ROOT);
            if(key.equals("og:image")&&publicMediaUrl(value))publicImages.add(value);
            else if(key.equals("og:image:secure_url")&&secureImage==null&&publicMediaUrl(value))secureImage=value;
            else if(key.equals("og:title"))title=value;
            else if(key.equals("og:description"))description=value;
            else if(key.equals("og:url"))advertisedPost=value;
            else if(key.equals("og:type"))kind=value.toLowerCase(Locale.ROOT);
            else if(key.equals("twitter:card"))twitterCard=value.toLowerCase(Locale.ROOT);
            else if((key.equals("twitter:image")||key.equals("twitter:image:src"))&&twitterImage==null&&publicMediaUrl(value))twitterImage=value;
            else if(key.equals("og:video:type")&&!value.isEmpty()){
                videoType=value.toLowerCase(Locale.ROOT);
                if(videoType.startsWith("video/"))video=true;
            }else if((key.equals("og:video")||key.equals("og:video:url")||key.equals("og:video:secure_url"))&&!value.isEmpty()){
                video=true;
                if(publicMediaUrl(value))videoUrls.add(value);
            }
        }
        {
            Matcher links=LINK.matcher(html);
            while(links.find()){
                String rel=null,href=null;Matcher attrs=ATTR.matcher(links.group());
                while(attrs.find()){
                    String key=attrs.group(1).toLowerCase(Locale.ROOT);
                    if(key.equals("rel"))rel=attrs.group(3);
                    if(key.equals("href"))href=attrs.group(3);
                }
                if("canonical".equalsIgnoreCase(rel)&&href!=null){
                    canonicalPost=decodeAttribute(href);
                    break;
                }
            }
        }
        Structured structured=structuredData(html);
        // Prefer an explicitly ordered album instead of appending OG thumbnails
        // (which can duplicate a carousel item at a different resolution).
        if(!structured.images.isEmpty()&&(publicImages.size()<=1||structured.images.size()>1)){
            publicImages.clear();publicImages.addAll(structured.images);
        }
        if(publicImages.isEmpty()&&secureImage!=null)publicImages.add(secureImage);
        if(publicImages.isEmpty()&&twitterImage!=null&&InstagramPublicPolicy.identifiedPhotoPost(resolved,advertisedPost,canonicalPost))publicImages.add(twitterImage);
        int requested=PublicImageSelection.fromPost(post);
        String image=PublicImageSelection.select(publicImages,requested);
        String videoUrl=null;
        for(String candidate:videoUrls)if(mp4Url(candidate,videoType)){videoUrl=candidate;break;}
        if(videoUrl==null)videoUrl=structured.videoUrl;
        boolean videoAdvertised=video||structured.video||kind.equals("instapp:video")||kind.equals("video")||kind.startsWith("video.")||isVideoPath(resolved);
        boolean declaredPhoto=kind.equals("instapp:photo")||kind.equals("photo")||kind.equals("image");
        boolean photo=image!=null&&!videoAdvertised&&(declaredPhoto||structured.photo);
        if(requested>1&&!photo)throw new IOException("الصورة المحددة غير متاحة من البيانات العامة للمنشور");
        boolean fallback=InstagramPublicPolicy.allowAdvertisedImage(resolved,advertisedPost,canonicalPost,videoAdvertised,image!=null,requested);
        boolean publicImageCard=fallback&&kind.equals("article")&&twitterCard.equals("summary_large_image");
        boolean identified=InstagramPublicPolicy.identifiedPhotoPost(resolved,advertisedPost,canonicalPost);
        int count=PublicImageSelection.album(publicImages).size();
        Info result=new Info(image,title,photo,videoUrl,videoAdvertised,publicImages,fallback,publicImageCard,identified,photo&&count>1,requested,count,0);
        int quote=description.indexOf('"'),last=description.lastIndexOf('"');
        result.caption=quote>=0&&last>quote?description.substring(quote+1,last):description;
        if(identified&&advertisedPost!=null)try{
            String[] parts=new URL(advertisedPost).getPath().split("/");
            if(parts.length==4&&parts[2].equals("p"))result.owner=parts[1];
        }catch(Exception ignored){}
        return result;
    }
    private static boolean isVideoPath(String address){
        String path=InstagramPublicPolicy.canonicalMediaPath(address);
        return path!=null&&(path.startsWith("/reel/")||path.startsWith("/tv/"));
    }
    static boolean publicMediaUrl(String address){
        try{
            URL u=new URL(address);String h=u.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(u.getProtocol())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)
                &&(h.endsWith(".cdninstagram.com")||h.endsWith(".fbcdn.net"));
        }catch(Exception e){return false;}
    }
    /** Only a public MP4 explicitly offered by the post metadata; no authentication or private requests. */
    interface ByteProgress extends java.util.function.IntConsumer {
        void bytes(long count,long expected);
    }
    private static void sendProgress(java.util.function.IntConsumer progress,long count,long expected){
        if(progress instanceof ByteProgress) ((ByteProgress)progress).bytes(count,expected);
        else progress.accept(expected>0?(int)Math.min(99,count*100/expected):-1);
    }
    static File downloadPublicVideo(Info info,File dir,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        return video(info.videoUrl,dir,"Instagram-"+System.currentTimeMillis(),stopped,progress);
    }
    static File video(String clip,File dir,String name,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        if(!publicMediaUrl(clip))throw new IOException("لا يوجد فيديو عام متاح");
        if(stopped.getAsBoolean())throw new IOException("Cancelled");
        HttpURLConnection c=connect(clip,true);
        File file=new File(dir,name+".mp4");
        boolean complete=false;
        try{
            String mime=c.getContentType();
            if(mime==null||!mime.split(";")[0].trim().equalsIgnoreCase("video/mp4"))throw new IOException("صيغة الفيديو غير متاحة");
            long expected=c.getContentLengthLong(),limit=500_000_000;
            try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(file)){
                TransferIntegrity.copy(in,out,expected,limit,stopped,total->sendProgress(progress,total,expected));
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
            downloadImageUrl(info.images.get(i),dir,prefix+"-"+String.format(Locale.ROOT,"%02d",i+1),stopped,n->progress.accept(Math.min(99,(index*100+Math.max(0,n))/count)));
            progress.accept(Math.min(99,(i+1)*100/count));
        }
    }
    static File downloadImageUrl(String image,File dir,String name,java.util.function.BooleanSupplier stopped,java.util.function.IntConsumer progress)throws Exception{
        if(!publicMediaUrl(image)||InstagramEmbed.cropped(image))throw new IOException("الصورة الكاملة غير متاحة من المنشور");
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
                TransferIntegrity.copy(in,out,expected,25_000_000,stopped,total->sendProgress(progress,total,expected));
            }
            complete=true;return file;
        }finally{c.disconnect();if(!complete&&file!=null)file.delete();}
    }
}
