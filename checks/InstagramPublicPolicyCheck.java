package com.sahm.download;

public class InstagramPublicPolicyCheck {
    private static void check(boolean value){if(!value)throw new AssertionError("Instagram public fallback policy");}
    public static void main(String[] args){
        String post="https://www.instagram.com/p/Example_1/";
        String same="https://instagram.com/p/Example_1?igsh=abc";
        check(InstagramPublicPolicy.samePhotoPost(post,same));
        check(!InstagramPublicPolicy.samePhotoPost(post,"https://www.instagram.com/p/Another/"));
        check(!InstagramPublicPolicy.samePhotoPost(post,"https://www.instagram.com/accounts/login/"));
        check(!InstagramPublicPolicy.samePhotoPost(post,"https://www.instagram.com.evil.example/p/Example_1/"));
        check(!InstagramPublicPolicy.samePhotoPost(post,"https://www.instagram.com/reel/Example_1/"));
        check(InstagramPublicPolicy.allowAdvertisedImage(post,same,false,true,1));
        check(!InstagramPublicPolicy.allowAdvertisedImage(post,same,true,true,1));
        check(!InstagramPublicPolicy.allowAdvertisedImage(post,same,false,false,1));
        check(!InstagramPublicPolicy.allowAdvertisedImage(post,same,false,true,2));
        check(!InstagramPublicPolicy.allowAdvertisedImage(post,null,false,true,1));
        String format="ERROR: Requested format is not available";
        check(InstagramPublicPolicy.formatUnavailable(new Exception(format),""));
        check(InstagramPublicPolicy.formatUnavailable(new Exception("no video formats found"),""));
        check(InstagramPublicPolicy.formatUnavailable(new Exception("لا توجد صيغ تنزيل متاحة"),""));
        for(String denial:new String[]{"401","403","404","429","500","login required","private","DRM","rate limit","timeout","connection failed","not a bot","access denied"})
            check(!InstagramPublicPolicy.formatUnavailable(new Exception(format),denial));
        check(!InstagramPublicPolicy.formatUnavailable(new Exception("Cancelled"),""));
        check(!InstagramPublicPolicy.formatUnavailable(new Exception("connection refused"),""));
    }
}
