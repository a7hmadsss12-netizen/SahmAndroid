package com.sahm.download;

/** Chooses advertised formats even when the platform does not publish a height. */
final class FormatPolicy {
    static final int AUTO_VIDEO=-3;
    static String selector(){return "bv*+ba/b/bv*";}
    static String sort(int height){return height>0?"res:"+Math.max(144,Math.min(2160,height))+",ext":"res,ext";}
}
