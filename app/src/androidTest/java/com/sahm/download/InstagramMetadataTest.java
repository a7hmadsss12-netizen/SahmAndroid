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
        assertEquals(InstagramRoute.Kind.IMAGE,result.route(-2,false));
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
}
