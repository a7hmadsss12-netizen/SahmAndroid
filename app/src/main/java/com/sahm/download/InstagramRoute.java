package com.sahm.download;

/** A route is available only after the public post has been successfully inspected. */
final class InstagramRoute {
    enum Kind { IMAGE, VIDEO, FORMATS, UNAVAILABLE }
    static Kind select(int height,boolean audio,boolean photo,boolean image,boolean directVideo,boolean videoAdvertised){
        if(height==-1&&!audio)return image?Kind.IMAGE:Kind.UNAVAILABLE;
        if(photo){
            return height==-2&&!audio&&image?Kind.IMAGE:Kind.UNAVAILABLE;
        }
        if(height==-2&&!audio&&directVideo)return Kind.VIDEO;
        if(videoAdvertised||directVideo)return Kind.FORMATS;
        // A page with an explicitly advertised image, but no declared media type,
        // may still expose public format metadata to the existing public extractor.
        if(image)return Kind.FORMATS;
        return Kind.UNAVAILABLE;
    }
}
