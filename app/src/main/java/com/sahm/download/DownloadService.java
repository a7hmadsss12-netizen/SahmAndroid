package com.sahm.download;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;

/** User-initiated downloads live in this foreground service, not the Activity. */
public final class DownloadService extends Service {
    static final String ACTION_START="com.sahm.download.START",ACTION_CANCEL="com.sahm.download.CANCEL",ACTION_STATUS="com.sahm.download.STATUS";
    static final String EXTRA_URL="url",EXTRA_HEIGHT="height",EXTRA_AUDIO="audio";
    private static final int LIVE_ID=601,DONE_ID=602;
    private static final String CHANNEL="sahm_downloads",RESULT_CHANNEL="sahm_results";
    static final class State {final boolean active;final int progress;final String message;State(boolean a,int p,String m){active=a;progress=p;message=m;}}
    private static volatile State state=new State(false,0,"");
    static State snapshot(){return state;}
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile boolean cancelled,timedOut,hasProgress,running;
    private volatile String process;
    private final Runnable watchdog=()->{if(running&&!hasProgress){timedOut=true;cancelProcess();}};
    private NotificationManager notifications;
    @Override public void onCreate(){super.onCreate();notifications=getSystemService(NotificationManager.class);notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"تحميل سهم",NotificationManager.IMPORTANCE_LOW));notifications.createNotificationChannel(new NotificationChannel(RESULT_CHANNEL,"نتائج التحميل",NotificationManager.IMPORTANCE_DEFAULT));}
    @Override public IBinder onBind(Intent i){return null;}
    private PendingIntent open(){Intent i=new Intent(this,MainActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);return PendingIntent.getActivity(this,600,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification ongoing(String message,int progress){PendingIntent cancel=PendingIntent.getService(this,603,new Intent(this,DownloadService.class).setAction(ACTION_CANCEL),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.icon).setContentTitle("سهم • جاري التحميل").setContentText(message).setContentIntent(open()).setOngoing(true).setOnlyAlertOnce(true).setProgress(100,Math.max(0,progress),progress<0).addAction(new Notification.Action.Builder(null,"إلغاء",cancel).build()).build();}
    private void publish(boolean active,int p,String message){state=new State(active,p,message);sendBroadcast(new Intent(ACTION_STATUS).setPackage(getPackageName()));if(active)try{notifications.notify(LIVE_ID,ongoing(message,p));}catch(SecurityException ignored){}}
    private void result(String message,boolean success){try{notifications.notify(DONE_ID,new Notification.Builder(this,RESULT_CHANNEL).setSmallIcon(R.drawable.icon).setContentTitle(success?"اكتمل تحميل سهم":"سهم • نتيجة التحميل").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(open()).setAutoCancel(true).build());}catch(SecurityException ignored){}}
    @Override public int onStartCommand(Intent intent,int flags,int startId){if(intent==null){stopSelf();return START_NOT_STICKY;}if(ACTION_CANCEL.equals(intent.getAction())){if(running){cancelled=true;cancelProcess();}else stopSelf();return START_NOT_STICKY;}if(!ACTION_START.equals(intent.getAction())||running)return START_NOT_STICKY;
        String url=intent.getStringExtra(EXTRA_URL);int height=intent.getIntExtra(EXTRA_HEIGHT,720);boolean audio=intent.getBooleanExtra(EXTRA_AUDIO,false);if(url==null||!SharedLinks.valid(url)){stopSelf();return START_NOT_STICKY;}
        cancelled=false;timedOut=false;hasProgress=false;running=true;process=UUID.randomUUID().toString();startForeground(LIVE_ID,ongoing("جارٍ الاتصال بالمنصة…",-1),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);publish(true,-1,"جارٍ الاتصال بالمنصة…");main.postDelayed(watchdog,90000);worker.execute(()->download(url,height,audio));return START_NOT_STICKY;
    }
    private void cancelProcess(){String id=process;publish(true,-1,timedOut?"انتهت مهلة الاتصال، جارٍ الإيقاف…":"جارٍ الإلغاء…");if(id!=null)new Thread(()->{try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}}).start();}
    private void download(String url,int height,boolean audio){File dir=new File(getCacheDir(),UUID.randomUUID().toString());AtomicReference<String> lastError=new AtomicReference<>("");String message;boolean success=false;try{if(!dir.mkdirs())throw new IOException("تعذر إنشاء مجلد مؤقت");InstagramPhoto.Info info=null;if(height==-2&&SharedLinks.instagram(url)){info=InstagramPhoto.inspect(url);if(info.photo)height=-1;else height=720;}if(height==-1&&SharedLinks.instagram(url)){if(cancelled||timedOut)throw new IOException("Cancelled");if(info==null)InstagramPhoto.download(url,dir);else InstagramPhoto.downloadImage(info,dir);}else{
            YoutubeDL.getInstance().init(getApplicationContext());FFmpeg.getInstance().init(getApplicationContext());YoutubeDLRequest req=new YoutubeDLRequest(url);req.addOption("--no-playlist");req.addOption("--no-mtime");req.addOption("--newline");req.addOption("--socket-timeout","15");req.addOption("--retries","2");req.addOption("--extractor-retries","1");req.addOption("--fragment-retries","2");req.addOption("-o",new File(dir,"%(title).100s [%(id)s].%(ext)s").getAbsolutePath());
            if(audio){req.addOption("-x");req.addOption("--audio-format","mp3");}else{int h=Math.max(144,Math.min(2160,height));req.addOption("-f","bv[height<="+h+"][ext=mp4]+ba[ext=m4a]/b[height<="+h+"][ext=mp4]/bv[height<="+h+"]+ba/b[height<="+h+"]");req.addOption("--merge-output-format","mp4");req.addOption("--remux-video","mp4");}
            if(cancelled||timedOut)throw new IOException("Cancelled");final AtomicReference<Integer> shown=new AtomicReference<>(-2);YoutubeDL.getInstance().execute(req,process,true,(p,eta,line)->{if(line!=null&&line.startsWith("ERROR:"))lastError.set(line);if(p>=0)hasProgress=true;if(cancelled||timedOut)return Unit.INSTANCE;if(line!=null&&(line.contains("[Merger]")||line.contains("[ExtractAudio]")||line.contains("[VideoRemuxer]"))){hasProgress=true;main.post(()->{if(running)publish(true,99,"جارٍ تجهيز الملف…");});}else if(p>=0){int n=Math.min(99,Math.max(0,p.intValue()));if(shown.getAndSet(n)!=n)main.post(()->{if(running)publish(true,n,"جارٍ التحميل… "+n+"%");});}return Unit.INSTANCE;});}
        if(cancelled||timedOut)throw new IOException("Cancelled");File[] files=dir.listFiles(f->f.isFile()&&mime(f.getName())!=null);if(files==null||files.length==0)throw new IOException("لا توجد ملفات متاحة");for(File f:files)save(f);message="تم الحفظ في Downloads/Sahm";success=true;
    }catch(Exception e){message=error(e,lastError.get());}finally{File[] temp=dir.listFiles();if(temp!=null)for(File f:temp)f.delete();dir.delete();}final String done=message;final boolean ok=success;main.post(()->{if(!running)return;main.removeCallbacks(watchdog);running=false;process=null;publish(false,ok?100:0,done);stopForeground(STOP_FOREGROUND_REMOVE);result(done,ok);stopSelf();});}
    private static String mime(String n){n=n.toLowerCase(Locale.ROOT);if(n.endsWith(".mp4"))return "video/mp4";if(n.endsWith(".mp3"))return "audio/mpeg";if(n.endsWith(".jpg")||n.endsWith(".jpeg"))return "image/jpeg";if(n.endsWith(".png"))return "image/png";if(n.endsWith(".webp"))return "image/webp";return null;}
    private void save(File f)throws IOException{ContentValues values=new ContentValues();values.put(MediaStore.Downloads.DISPLAY_NAME,f.getName());values.put(MediaStore.Downloads.MIME_TYPE,mime(f.getName()));values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Sahm");values.put(MediaStore.Downloads.IS_PENDING,1);ContentResolver resolver=getContentResolver();Uri uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException("تعذر حفظ الملف");try{try(InputStream in=new FileInputStream(f);OutputStream out=resolver.openOutputStream(uri)){if(out==null)throw new IOException();byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);resolver.update(uri,values,null,null);}catch(IOException|RuntimeException e){resolver.delete(uri,null,null);throw e;}}
    private String error(Exception e,String last){if(cancelled)return "تم إلغاء التحميل.";if(timedOut)return "انتهت مهلة الاتصال. تحقق من الشبكة.";String raw=(e.getMessage()==null?"":e.getMessage())+" "+last,low=raw.toLowerCase(Locale.ROOT);if(low.contains("403")||low.contains("forbidden"))return "المنصة رفضت الطلب (403). لا يمكن تنزيل هذا الرابط حالياً؛ جرّب رابطاً عاماً مصرحاً بتنزيله.";if(low.contains("sign in")||low.contains("login")||low.contains("private")||low.contains("not a bot"))return "المحتوى يتطلب تسجيل الدخول أو التحقق على المنصة ولا يمكن تنزيله هنا.";if(low.contains("format"))return "لا تتوفر الصيغة المختارة. اختر جودة أخرى أو صورة المنشور إن كانت متاحة.";if(low.contains("timeout")||low.contains("timed out")||low.contains("network"))return "تعذر الاتصال بالمنصة. تحقق من الشبكة.";String text=raw.replaceAll("https?://\\S+","[رابط]").replaceAll("\\s+"," ").trim();return "تعذر التحميل. "+text.substring(0,Math.min(200,text.length()));}
    @Override public void onTimeout(int startId,int fgsType){timedOut=true;cancelProcess();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onDestroy(){main.removeCallbacks(watchdog);if(running){running=false;cancelled=true;String id=process;if(id!=null)new Thread(()->{try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}}).start();publish(false,0,"توقف التحميل.");}worker.shutdownNow();super.onDestroy();}
}
