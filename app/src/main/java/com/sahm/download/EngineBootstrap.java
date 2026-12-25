package com.sahm.download;

import android.content.Context;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.nio.file.*;
import java.security.MessageDigest;
import java.util.Locale;

/** The official pinned release is verified at build time and again before use. */
final class EngineBootstrap {
    static final String VERSION="2026.11.23";
    private static final String SHA256="e8665ed64d6b9172773e812f891fb707a0cb1ee8d9ef4fc1acb00cabee4c5256";
    private static boolean verified;
    private static String hash(File f)throws Exception {MessageDigest d=MessageDigest.getInstance("SHA-256");try(InputStream in=new FileInputStream(f)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)d.update(b,0,n);}StringBuilder hex=new StringBuilder();for(byte x:d.digest())hex.append(String.format(Locale.US,"%02x",x&255));return hex.toString();}
    static synchronized void initialize(Context context)throws Exception {if(verified)return;File dir=new File(context.getNoBackupFilesDir(),"youtubedl-android/yt-dlp");if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException("تعذر تجهيز المحرك");File engine=new File(dir,"yt-dlp");if(!engine.isFile()||!SHA256.equals(hash(engine))){File temp=File.createTempFile("engine-",".tmp",dir);try{try(InputStream in=context.getResources().openRawResource(R.raw.sahm_engine);FileOutputStream out=new FileOutputStream(temp)){byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);out.getFD().sync();}if(!SHA256.equals(hash(temp)))throw new IOException("فشل التحقق من سلامة المحرك");Files.move(temp.toPath(),engine.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}finally{temp.delete();}}
        YoutubeDL.getInstance().init(context.getApplicationContext());FFmpeg.getInstance().init(context.getApplicationContext());
        YoutubeDLRequest check=new YoutubeDLRequest(java.util.Collections.emptyList());check.addOption("--version");String detected=YoutubeDL.getInstance().execute(check,"sahm-engine-version",(p,eta,line)->kotlin.Unit.INSTANCE).getOut().trim();if(!VERSION.equals(detected))throw new IOException("إصدار المحرك لا يطابق النسخة المعتمدة");verified=true;
    }
}
