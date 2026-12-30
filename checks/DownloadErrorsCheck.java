package com.sahm.download;

final class DownloadErrorsCheck {
    private static void expect(String phrase,String input){String actual=DownloadErrors.describe(new RuntimeException(input),"",false,false);if(!actual.contains(phrase))throw new AssertionError(input+": "+actual);}
    public static void main(String[] args){expect("403","HTTP Error 403: Forbidden");expect("تسجيل الدخول","Sign in required");expect("429","HTTP 429");expect("404","HTTP 404");expect("خادم المنصة","HTTP 503");expect("الاتصال الآمن","SSL certificate error");expect("الصيغة","Requested format is not available");String safe=DownloadErrors.describe(new RuntimeException("unknown at https://example.test/private-token"),"",false,false);if(safe.contains("private-token"))throw new AssertionError("URL was not redacted");System.out.println("Error classification checks passed");}
}
