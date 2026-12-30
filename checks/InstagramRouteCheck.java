package com.sahm.download;

import static com.sahm.download.InstagramRoute.Kind.*;

public class InstagramRouteCheck {
    private static void check(InstagramRoute.Kind expected,int height,boolean audio,boolean photo,boolean image,boolean direct,boolean video){
        if(InstagramRoute.select(height,audio,photo,image,direct,video)!=expected)throw new AssertionError("Unexpected Instagram route");
    }
    public static void main(String[] args){
        check(IMAGE,-2,false,true,true,false,false);
        check(VIDEO,-2,false,false,true,true,true);
        check(VIDEO,-3,false,false,true,true,true);
        check(FORMATS,1080,false,false,true,true,true);
        check(FORMATS,0,true,false,true,true,true);
        check(FORMATS,-2,false,false,true,false,true);
        check(IMAGE,-1,false,false,true,true,true);
        check(UNAVAILABLE,-2,false,false,false,false,false);
        check(UNAVAILABLE,-1,false,false,false,true,true);
        check(UNAVAILABLE,720,false,true,true,false,false);
        check(UNAVAILABLE,0,true,true,true,false,false);
        if(InstagramRoute.albumRoute(false,true,3)!=ALBUM)throw new AssertionError("album route");
        if(InstagramRoute.albumRoute(false,true,1)!=UNAVAILABLE)throw new AssertionError("single image");
        if(InstagramRoute.albumRoute(false,false,3)!=UNAVAILABLE)throw new AssertionError("not a photo post");
    }
}
