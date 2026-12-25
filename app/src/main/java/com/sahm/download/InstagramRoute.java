package com.sahm.download;

/** A route is available only after the public post has been successfully inspected. */
final class InstagramRoute {
    static final int ALL_IMAGES=-4;
    enum Kind { IMAGE, ALBUM, VIDEO, FORMATS, UNAVAILABLE }
    static Kind albumRoute(boolean audio,boolean photo,int count){return !audio&&photo&&count>1?Kind.ALBUM:Kind.UNAVAILABLE;}
    static Kind select(int height,boolean audio,boolean photo,boolean image,boolean directVideo,boolean videoAdvertised){
        if(height==-1&&!audio)return image?Kind.IMAGE:Kind.UNAVAILABLE;
        if(photo){
            return height==-2&&!audio&&image?Kind.IMAGE:Kind.UNAVAILABLE;
        }
        if((height==-2||height==-3)&&!audio&&directVideo)return Kind.VIDEO;
        if(videoAdvertised||directVideo)return Kind.FORMATS;
        // A page with an explicitly advertised image, but no declared media type,
        // may still expose public format metadata to the existing public extractor.
        if(image)return Kind.FORMATS;
        return Kind.UNAVAILABLE;
    }
}
