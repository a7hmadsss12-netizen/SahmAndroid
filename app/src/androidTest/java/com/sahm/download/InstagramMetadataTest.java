package com.sahm.download;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;

/** Synthetic metadata only: no network, credentials or copyrighted media. */
@RunWith(AndroidJUnit4.class)
public class InstagramMetadataTest {
    private static final String POST="https://www.instagram.com/p/Example_1/";
    private static final String IMAGE="https://scontent.example.cdninstagram.com/photo.jpg";
    private static final String IMAGE2="https://scontent.example.cdninstagram.com/photo2.jpg";
    private static final String VIDEO="https://scontent.example.cdninstagram.com/video.mp4";
    private static final String AVATAR="https://scontent.example.cdninstagram.com/avatar.jpg";
    private static String meta(String property,String content){return "<meta property='"+property+"' content='"+content+"'>";}
    private static String ld(String json){return "<script type='application/ld+json'>"+json+"</script>";}
    private static InstagramPhoto.Info info(String html)throws Exception{return InstagramPhoto.parsePublicHtml(POST,POST,html);}
    @Test public void ambiguousPostOnlyFallsBackToAdvertisedImageOnFormatError()throws Exception{
        InstagramPhoto.Info result=info(meta("og:url",POST)+meta("og:type","website")+meta("og:image",IMAGE));
        assertEquals(InstagramRoute.Kind.FORMATS,result.route(-2,false));
        assertTrue(result.canFallback(-2,false,new Exception("Requested format is not available"),""));
        assertFalse(result.canFallback(-2,false,new Exception("Requested format is not available"),"403"));
        assertFalse(result.canFallback(720,false,new Exception("Requested format is not available"),""));
        assertFalse(result.canFallback(-2,true,new Exception("Requested format is not available"),""));
    }
    @Test public void canonicalMismatchAndReelsNeverTriggerImageFallback()throws Exception{
        String html=meta("og:url","https://www.instagram.com/p/Other/")+meta("og:image",IMAGE);
        assertFalse(info(html).advertisedImageFallback);
        String reel="https://www.instagram.com/reel/Example_1/";
        assertFalse(InstagramPhoto.parsePublicHtml(reel,reel,meta("og:url",reel)+meta("og:image",IMAGE)).advertisedImageFallback);
    }
    @Test public void choosesExplicitPublicMp4InsteadOfInvalidVideoCandidate()throws Exception{
        InstagramPhoto.Info result=info(meta("og:url",POST)+meta("og:image",IMAGE)+meta("og:video","https://www.instagram.com/reel/Example_1/")+meta("og:video:secure_url",VIDEO));
        assertEquals(VIDEO,result.videoUrl);
        assertEquals(InstagramRoute.Kind.VIDEO,result.route(-2,false));
        assertEquals(InstagramRoute.Kind.VIDEO,result.route(-3,false));
        assertFalse(result.advertisedImageFallback);
    }
    @Test public void structuredAlbumUsesMediaOrderAndIgnoresAuthorAvatar()throws Exception{
        String html=meta("og:url",POST)+meta("og:image",IMAGE+"?preview=1")+
          ld("{\"@type\":\"SocialMediaPosting\",\"author\":{\"@type\":\"Person\",\"image\":{\"@type\":\"ImageObject\",\"contentUrl\":\""+AVATAR+"\"}},\"associatedMedia\":[{\"@type\":[\"ImageObject\"],\"contentUrl\":\""+IMAGE+"\"},{\"@type\":\"ImageObject\",\"contentUrl\":\""+IMAGE2+"\"}]}");
        InstagramPhoto.Info result=info(html);
        assertEquals(InstagramRoute.Kind.ALBUM,result.route(-2,false));
        assertEquals(InstagramRoute.Kind.ALBUM,result.route(InstagramRoute.ALL_IMAGES,false));
        assertEquals(2,result.images.size());
        assertEquals(IMAGE,result.image);
        assertEquals(IMAGE2,InstagramPhoto.parsePublicHtml(POST+"?img_index=2",POST,html).image);
    }
    @Test public void canonicalLinkWorksWithoutOpenGraphIdentity()throws Exception{
        InstagramPhoto.Info result=info("<link rel='canonical' href='"+POST+"'>"+meta("og:image",IMAGE));
        assertTrue(result.advertisedImageFallback);
    }
    @Test public void profileQualifiedArticleImageCardDownloadsDirectlyInAutoMode()throws Exception{
        // Shape of the public Instagram article metadata, with synthetic URLs.
        String html="<link rel='canonical' href='"+POST+"'>"+
            meta("og:url","https://www.instagram.com/public.author/p/Example_1/")+
            meta("og:type","article")+meta("twitter:card","summary_large_image")+
            meta("og:image",IMAGE+"?a=1&amp;b=2");
        InstagramPhoto.Info result=info(html);
        assertTrue(result.advertisedImageFallback);
        assertTrue(result.publicImageCard);
        assertFalse(result.photo); // Don't claim an entire carousel from a single public image.
        assertEquals(IMAGE+"?a=1&b=2",result.image);
        assertEquals(InstagramRoute.Kind.IMAGE,result.route(-2,false));
        assertEquals(InstagramRoute.Kind.IMAGE,result.route(-1,false));
        assertEquals(InstagramRoute.Kind.FORMATS,result.route(-3,false)); // explicit video remains available
        assertEquals(InstagramRoute.Kind.UNAVAILABLE,result.route(InstagramRoute.ALL_IMAGES,false));
    }
    @Test public void imageCardDoesNotReplaceAnAdvertisedVideoOrConflictingPost()throws Exception{
        String card="<link rel='canonical' href='"+POST+"'>"+meta("og:type","article")+meta("twitter:card","summary_large_image")+meta("og:image",IMAGE);
        InstagramPhoto.Info conflict=info(card+meta("og:url","https://www.instagram.com/author/p/Other/"));
        assertFalse(conflict.publicImageCard);
        InstagramPhoto.Info video=info(card+meta("og:url","https://www.instagram.com/author/p/Example_1/")+meta("og:video",VIDEO));
        assertFalse(video.publicImageCard);
        assertEquals(InstagramRoute.Kind.VIDEO,video.route(-2,false));
    }
    @Test public void sharedProfileLinkNormalizesWithoutLosingImageIndex()throws Exception{
        assertEquals(POST+"?img_index=2",SharedLinks.canonical("https://www.instagram.com/public.author/p/Example_1/?img_index=2&jplx=tracking"));
    }
    private static String embedRoot(String type,String post){
        return "<div class='Embed' data-media-type='"+type+"' data-media-id='parent' data-permalink='"+post+"'>";
    }
    private static InstagramPhoto.Info base()throws Exception{
        return info(meta("og:url",POST)+meta("og:type","article")+meta("twitter:card","summary_large_image")+meta("og:image",IMAGE+"?stp=c0.135.1080.1080a_dst-jpg_s640x640"));
    }
    private static final String CROP=IMAGE+"?stp=c0.135.1080.1080a_dst-jpg_s1080x1080";
    private static final String FULL=IMAGE+"?stp=dst-webp_sh2.08";
    private static org.json.JSONObject photoNode(String url)throws Exception{
        return new org.json.JSONObject().put("is_video",false).put("display_url",url)
            .put("dimensions",new org.json.JSONObject().put("width",1080).put("height",1350))
            .put("display_resources",new org.json.JSONArray()
                .put(new org.json.JSONObject().put("src",CROP).put("config_width",1080).put("config_height",1080))
                .put(new org.json.JSONObject().put("src",url).put("config_width",1080).put("config_height",1350)));
    }
    private static String sidecar(boolean blocked,org.json.JSONObject... nodes)throws Exception{
        org.json.JSONArray edges=new org.json.JSONArray();
        for(org.json.JSONObject node:nodes)edges.put(new org.json.JSONObject().put("node",node));
        org.json.JSONObject context=new org.json.JSONObject()
            .put("context",new org.json.JSONObject().put("type","GraphSidecar").put("shortcode","Example_1").put("copyright_blocked",blocked))
            .put("gql_data",new org.json.JSONObject().put("shortcode_media",new org.json.JSONObject()
                .put("__typename","GraphSidecar").put("shortcode","Example_1").put("id","parent")
                .put("edge_sidecar_to_children",new org.json.JSONObject().put("edges",edges))));
        return embedRoot("GraphSidecar",POST)+"<script type='application/json'>{\"contextJSON\":"+org.json.JSONObject.quote(context.toString())+"}</script></div>";
    }
    @Test public void singleEmbedPrefersUncroppedLargestImageAndIgnoresAvatar()throws Exception{
        String html=embedRoot("GraphImage",POST)+"<img src='"+AVATAR+"'><img class='EmbeddedMediaImage' src='"+FULL+"' srcset='"+CROP+" 1080w, "+FULL+" 1440w, "+IMAGE+"?stp=dst-webp_p720x720 720w'></div>";
        InstagramEmbed.Media media=InstagramEmbed.parse(POST,html);
        InstagramPhoto.Info result=InstagramPhoto.mergeEmbed(base(),POST,media);
        assertEquals(FULL,result.image);assertTrue(result.photo);assertFalse(result.carousel);
        assertEquals(1,result.images.size());assertEquals(InstagramRoute.Kind.IMAGE,result.route(-2,false));
        assertEquals(InstagramRoute.Kind.UNAVAILABLE,result.route(InstagramRoute.ALL_IMAGES,false));
    }
    @Test public void carouselUsesAllOrderedSlidesAndIndexedLinkStillSelectsSlide()throws Exception{
        InstagramEmbed.Media media=InstagramEmbed.parse(POST,sidecar(false,photoNode(FULL),photoNode(IMAGE2)));
        InstagramPhoto.Info result=InstagramPhoto.mergeEmbed(base(),POST,media);
        assertTrue(result.carousel);assertEquals(2,result.itemCount);assertEquals(2,result.images.size());
        assertEquals(FULL,result.images.get(0));assertEquals(IMAGE2,result.images.get(1));
        assertEquals(InstagramRoute.Kind.ALBUM,result.route(-2,false));
        InstagramPhoto.Info indexed=InstagramPhoto.mergeEmbed(base(),POST+"?img_index=2",media);
        assertEquals(IMAGE2,indexed.image);assertEquals(InstagramRoute.Kind.IMAGE,indexed.route(-2,false));
        assertEquals(InstagramRoute.Kind.ALBUM,indexed.route(InstagramRoute.ALL_IMAGES,false));
    }
    @Test public void mixedCarouselSkipsVideoThumbnailsAndKeepsOriginalPosition()throws Exception{
        org.json.JSONObject video=new org.json.JSONObject().put("is_video",true).put("display_url",AVATAR);
        InstagramEmbed.Media media=InstagramEmbed.parse(POST,sidecar(false,photoNode(FULL),video,photoNode(IMAGE2)));
        InstagramPhoto.Info result=InstagramPhoto.mergeEmbed(base(),POST,media);
        assertEquals(3,result.itemCount);assertEquals(1,result.videoCount);assertEquals(2,result.images.size());
        assertFalse(result.images.contains(AVATAR));assertEquals(InstagramRoute.Kind.ALBUM,result.route(-2,false));
        InstagramPhoto.Info indexed=InstagramPhoto.mergeEmbed(base(),POST+"?img_index=2",media);
        assertNull(indexed.image);assertEquals(InstagramRoute.Kind.FORMATS,indexed.route(-2,false));
    }
    @Test public void mixedSelectionKeepsVideoUrlAndSlideIndex()throws Exception{
        String mp4="https://scontent.cdninstagram.com/clip.mp4";
        org.json.JSONObject clip=new org.json.JSONObject().put("is_video",true).put("display_url",IMAGE).put("video_url",mp4);
        InstagramEmbed.Media media=InstagramEmbed.parse(POST,sidecar(false,photoNode(FULL),clip,photoNode(IMAGE2)));
        InstagramPhoto.Info result=InstagramPhoto.mergeEmbed(base(),POST,media);
        java.util.Set<String> selected=new java.util.HashSet<>(java.util.Arrays.asList("1","2"));
        assertFalse(TransferWorker.requested(result,0,-2,selected));
        assertTrue(TransferWorker.requested(result,1,-2,selected));
        assertTrue(TransferWorker.requested(result,2,-2,selected));
        assertEquals(mp4,result.slot(1));assertTrue(result.isClip(1));
        assertFalse(TransferWorker.requested(result,1,InstagramRoute.ALL_IMAGES,java.util.Collections.emptySet()));
        InstagramPhoto.Info indexed=InstagramPhoto.mergeEmbed(base(),POST+"?img_index=2",media);
        assertFalse(TransferWorker.requested(indexed,0,-2,java.util.Collections.emptySet()));
        assertTrue(TransferWorker.requested(indexed,1,-2,java.util.Collections.emptySet()));
    }
    @Test public void incompleteOrBlockedCarouselIsNotSavedAsSingleCover()throws Exception{
        assertNull(InstagramEmbed.parse(POST,embedRoot("GraphImage","https://www.instagram.com/p/Other/")));
        try{InstagramEmbed.parse(POST,embedRoot("GraphSidecar",POST));fail("cover-only sidecar");}catch(java.io.IOException expected){}
        try{InstagramEmbed.parse(POST,sidecar(true,photoNode(FULL),photoNode(IMAGE2)));fail("blocked sidecar");}catch(java.io.IOException expected){}
        try{InstagramEmbed.parse(POST,sidecar(false,photoNode(CROP),photoNode(IMAGE2)));fail("crop-only slide");}catch(java.io.IOException expected){}
    }
}
