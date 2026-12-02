package com.sahm.download;

import java.util.Locale;

final class DownloadErrors {
    static String describe(Throwable e,String detail,boolean cancelled,boolean timedOut){if(cancelled)return "تم إلغاء العملية.";if(timedOut)return "انتهت مهلة الاتصال. تحقق من الشبكة ثم أعد المحاولة.";String raw=(e.getMessage()==null?"":e.getMessage())+" "+(detail==null?"":detail),s=raw.toLowerCase(Locale.ROOT);
        if(s.contains("403")||s.contains("forbidden"))return "المنصة رفضت الوصول (403). قد يكون التنزيل غير متاح لهذا المحتوى.";
        if(s.contains("sign in")||s.contains("login")||s.contains("private")||s.contains("not a bot")||s.contains("401"))return "المحتوى يتطلب تسجيل الدخول أو التحقق لدى المنصة. لا يمكن الوصول إليه من سهم.";
        if(s.contains("429")||s.contains("too many requests"))return "المنصة حدّت الطلبات مؤقتاً (429). انتظر قليلاً ثم جرّب.";
        if(s.contains("404")||s.contains("not found")||s.contains("deleted"))return "المنشور غير موجود أو لم يعد متاحاً (404).";
        if(s.contains("500")||s.contains("502")||s.contains("503")||s.contains("504")||s.contains("service unavailable"))return "خادم المنصة يواجه خطأ مؤقتاً. حاول لاحقاً.";
        if(s.contains("certificate")||s.contains("ssl")||s.contains("tls"))return "تعذر التحقق من الاتصال الآمن بالمنصة. تحقق من الوقت والتاريخ والشبكة.";
        if(s.contains("timed out")||s.contains("timeout")||s.contains("network")||s.contains("name resolution")||s.contains("unable to download webpage")||s.contains("connection"))return "تعذر الاتصال بالمنصة. تحقق من الإنترنت ثم أعد المحاولة.";
        if(s.contains("incomplete transfer"))return "لم يكتمل الملف، ولم يتم حفظ نسخة ناقصة. أعد المحاولة.";
        if(s.contains("format")||s.contains("no video"))return "الصيغة المختارة غير متاحة. جرّب الجودة التلقائية أو استخدم المعاينة لاختيار صيغة متوفرة.";
        if(s.contains("unavailable")||s.contains("not available")||s.contains("unsupported"))return "المحتوى غير متاح للتنزيل أو الرابط غير مدعوم.";
        String m=raw.replaceAll("https?://\\S+","[رابط]").replaceAll("\\s+"," ").trim();return "تعذر إتمام العملية."+(m.isEmpty()?"":"\n"+m.substring(0,Math.min(180,m.length())));}
}
