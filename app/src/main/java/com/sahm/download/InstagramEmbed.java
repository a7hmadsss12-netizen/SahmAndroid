package com.sahm.download;

import org.json.*;
import java.io.IOException;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Reads the official, publicly accessible embed document. Never modifies signed CDN URLs. */
final class InstagramEmbed {
    private static final Pattern TAG=Pattern.compile("<(?:div|img)\\s+[^>]+>",Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTR=Pattern.compile("([a-zA-Z:_-]+)\\s*=\\s*(['\"])(.*?)\\2",Pattern.DOTALL);
    private static final Pattern CONTEXT=Pattern.compile("\"contextJSON\"\\s*:\\s*");
    private static final Pattern CROP=Pattern.compile("(?:^|_)c[0-9]+\\.[0-9]+\\.[0-9]+\\.[0-9]+[a-z]?(?:_|$)",Pattern.CASE_INSENSITIVE);
    static final class Media {
        final boolean carousel;
        final List<String> slots,images;
        final int videos;
        final Map<Integer,String> clips=new HashMap<>(),covers=new HashMap<>(),ids=new HashMap<>();
        String owner="",caption="";
        Media(boolean carousel,List<String> slots,int videos){
            this.carousel=carousel;this.slots=Collections.unmodifiableList(new ArrayList<>(slots));
            this.images=PublicImageSelection.album(slots);this.videos=videos;
        }
        String selected(int requested){
            return requested>0&&requested<=slots.size()?slots.get(requested-1):null;
        }
    }
    private static Map<String,String> attributes(String tag){
        Map<String,String> out=new HashMap<>();Matcher m=ATTR.matcher(tag);
        while(m.find())out.put(m.group(1).toLowerCase(Locale.ROOT),InstagramPhoto.decodeAttribute(m.group(3)));
        return out;
    }
    private static boolean hasClass(Map<String,String> a,String name){
        return Arrays.asList(a.getOrDefault("class","").split("\\s+")).contains(name);
    }
    /** Instagram specifies a crop region in stp on cropped variants. Do not guess or rewrite it. */
    static boolean cropped(String url){
        if(url==null)return false;
        try{
            String q=new URI(url).getRawQuery();
            if(q!=null)for(String part:q.split("&"))if(part.startsWith("stp=")){
                String transform=URLDecoder.decode(part.substring(4),StandardCharsets.UTF_8.name());
                if(CROP.matcher(transform).find())return true;
            }
        }catch(Exception ignored){}
        return false;
    }
    private static boolean usable(String url){return InstagramPhoto.publicMediaUrl(url)&&!cropped(url);}
    private static String largestSrcset(String src,String srcset){
        String best=usable(src)?src:null;int width=0;
        if(srcset!=null)for(String candidate:srcset.split(",\\s*")){
            String[] parts=candidate.trim().split("\\s+");if(parts.length!=2||!parts[1].matches("[0-9]+w")||!usable(parts[0]))continue;
            try{int w=Integer.parseInt(parts[1].substring(0,parts[1].length()-1));if(w>width){width=w;best=parts[0];}}catch(NumberFormatException ignored){}
        }
        return best;
    }
    private static String bestResource(JSONObject node){
        String direct=node.optString("display_url",null),best=usable(direct)?direct:null;
        JSONObject dims=node.optJSONObject("dimensions");
        int dw=dims==null?0:dims.optInt("width"),dh=dims==null?0:dims.optInt("height");
        // display_url is the provided full image; compare alternatives by dimensions when available.
        long area=best!=null&&dw>0&&dh>0?(long)dw*dh:0;
        JSONArray resources=node.optJSONArray("display_resources");
        if(resources!=null)for(int i=0;i<resources.length();i++){
            JSONObject r=resources.optJSONObject(i);if(r==null)continue;
            String url=r.optString("src",null);int w=r.optInt("config_width"),h=r.optInt("config_height");
            if(!usable(url)||w<=0||h<=0)continue;
            if(dw>0&&dh>0&&Math.abs((double)w/h-(double)dw/dh)>.025)continue;
            long a=(long)w*h;if(a>area){best=url;area=a;}
        }
        return best;
    }
    /** Returns null if the document does not publish a verified embed for this exact post. */
    static Media parse(String post,String html)throws IOException{
        String path=InstagramPublicPolicy.canonicalMediaPath(post);
        if(path==null||!path.startsWith("/p/"))return null;
        String shortcode=path.split("/")[2],type=null,mediaId=null,primary=null;
        Matcher tags=TAG.matcher(html);
        while(tags.find()){
            Map<String,String> a=attributes(tags.group());
            if(hasClass(a,"Embed")&&a.containsKey("data-media-type")){
                if(!InstagramPublicPolicy.samePhotoPost(post,a.get("data-permalink")))return null;
                type=a.get("data-media-type");mediaId=a.get("data-media-id");
            }
            if(hasClass(a,"EmbeddedMediaImage")&&primary==null)primary=largestSrcset(a.get("src"),a.get("srcset"));
        }
        if("GraphImage".equals(type)){
            if(primary==null)throw new IOException("الصورة الكاملة غير متاحة من المنشور");
            return new Media(false,Arrays.asList(primary),0);
        }
        if("GraphVideo".equals(type))return new Media(false,Arrays.asList((String)null),1);
        if(!"GraphSidecar".equals(type))return null;
        Matcher contexts=CONTEXT.matcher(html);
        while(contexts.find()){
            try{
                Object raw=new JSONTokener(html.substring(contexts.end())).nextValue();
                if(!(raw instanceof String))continue;
                JSONObject context=new JSONObject((String)raw);
                JSONObject identity=context.optJSONObject("context");
                if(identity==null||!shortcode.equals(identity.optString("shortcode"))||!"GraphSidecar".equals(identity.optString("type")))continue;
                if(identity.optBoolean("copyright_blocked",false))throw new IOException("المحتوى غير متاح للتنزيل بسبب حقوق النشر");
                JSONObject gql=context.optJSONObject("gql_data"),root=gql==null?null:gql.optJSONObject("shortcode_media");
                if(root==null||!shortcode.equals(root.optString("shortcode"))||!"GraphSidecar".equals(root.optString("__typename")))continue;
                if(mediaId!=null&&!mediaId.equals(root.optString("id")))continue;
                JSONObject children=root.optJSONObject("edge_sidecar_to_children");
                JSONArray edges=children==null?null:children.optJSONArray("edges");
                if(edges==null||edges.length()<2||edges.length()>PublicImageSelection.MAX_IMAGES)continue;
                ArrayList<String> slots=new ArrayList<>();int videos=0;
                Map<Integer,String> clips=new HashMap<>(),covers=new HashMap<>(),ids=new HashMap<>();
                for(int i=0;i<edges.length();i++){
                    JSONObject edge=edges.optJSONObject(i),node=edge==null?null:edge.optJSONObject("node");
                    if(node==null||!(node.opt("is_video") instanceof Boolean))throw new IOException("لم تتوفر بيانات جميع عناصر الكاروسيل");
                    if(node.optBoolean("is_video")){
                        String clip=node.optString("video_url","");
                        if(InstagramPhoto.publicMediaUrl(clip))clips.put(i,clip);
                        String poster=bestResource(node);if(poster!=null)covers.put(i,poster);
                        String id=node.optString("shortcode","");if(id.matches("[a-zA-Z0-9_-]+"))ids.put(i,id);
                        slots.add(null);videos++;continue;
                    }
                    String image=bestResource(node);
                    if(image==null)throw new IOException("لم تتوفر الصورة الكاملة لكل عناصر الكاروسيل");
                    slots.add(image);
                }
                Media result=new Media(true,slots,videos);result.clips.putAll(clips);result.covers.putAll(covers);result.ids.putAll(ids);
                JSONObject author=root.optJSONObject("owner");if(author!=null)result.owner=author.optString("username","");
                JSONObject captions=root.optJSONObject("edge_media_to_caption");
                if(captions!=null)try{result.caption=captions.getJSONArray("edges").getJSONObject(0).getJSONObject("node").getString("text");}catch(JSONException ignored){}
                return result;
            }catch(JSONException ignored){}
        }
        // A verified sidecar must not be presented or saved as one cover image.
        throw new IOException("تعذر قراءة صور الكاروسيل الكامل من المنشور العام");
    }
}
