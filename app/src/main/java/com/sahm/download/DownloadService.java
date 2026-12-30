package com.sahm.download;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.Uri;
import android.os.*;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import java.io.*;
import java.lang.Process;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import kotlin.Unit;

/** Local imports and conversions run separately from network workers. */
public final class DownloadService extends Service {
    static final String ACTION_START="com.sahm.download.START",ACTION_IMPORT="com.sahm.download.IMPORT",ACTION_CONVERT="com.sahm.download.CONVERT",ACTION_CANCEL="com.sahm.download.CANCEL",ACTION_STATUS="com.sahm.download.STATUS";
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
    private volatile Process conversionProcess;
    private DownloadLocation destination;
    private volatile long lastProgressMs,stallLimitMs=90000;
    private void markProgress(long limit){hasProgress=true;lastProgressMs=SystemClock.elapsedRealtime();stallLimitMs=limit;}
    private final Runnable watchdog=new Runnable(){public void run(){
        if(!running||cancelled||timedOut)return;
        if(SystemClock.elapsedRealtime()-lastProgressMs>=stallLimitMs){timedOut=true;cancelProcess();}
        else main.postDelayed(this,15000);
    }};
    private NotificationManager notifications;
    @Override public void onCreate(){super.onCreate();notifications=getSystemService(NotificationManager.class);notifications.createNotificationChannel(new NotificationChannel(CHANNEL,"تحميل سهم",NotificationManager.IMPORTANCE_LOW));notifications.createNotificationChannel(new NotificationChannel(RESULT_CHANNEL,"نتائج التحميل",NotificationManager.IMPORTANCE_DEFAULT));}
    @Override public IBinder onBind(Intent i){return null;}
    private PendingIntent open(){Intent i=new Intent(this,MainActivity.class);i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);return PendingIntent.getActivity(this,600,i,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    private Notification ongoing(String message,int progress){PendingIntent cancel=PendingIntent.getService(this,603,new Intent(this,DownloadService.class).setAction(ACTION_CANCEL),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);return new Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.notification_icon).setContentTitle("سهم • جاري التحميل").setContentText(message).setContentIntent(open()).setOngoing(true).setOnlyAlertOnce(true).setProgress(100,Math.max(0,progress),progress<0).addAction(new Notification.Action.Builder(null,"إلغاء",cancel).build()).build();}
    private void publish(boolean active,int p,String message){state=new State(active,p,message);sendBroadcast(new Intent(ACTION_STATUS).setPackage(getPackageName()));if(active)try{notifications.notify(LIVE_ID,ongoing(message,p));}catch(SecurityException ignored){}}
    private void result(String message,boolean success){try{notifications.notify(DONE_ID,new Notification.Builder(this,RESULT_CHANNEL).setSmallIcon(R.drawable.notification_icon).setContentTitle(success?"اكتمل تحميل سهم":"سهم • نتيجة التحميل").setContentText(message).setStyle(new Notification.BigTextStyle().bigText(message)).setContentIntent(open()).setAutoCancel(true).build());}catch(SecurityException ignored){}}
    @Override public int onStartCommand(Intent intent,int flags,int startId){if(intent==null){stopSelf();return START_NOT_STICKY;}if(ACTION_CANCEL.equals(intent.getAction())){if(running){cancelled=true;cancelProcess();}else stopSelf();return START_NOT_STICKY;}if(running)return START_NOT_STICKY;destination=DownloadLocation.current(this);if(ACTION_CONVERT.equals(intent.getAction())){Uri source=intent.getData();if(source==null||!"content".equals(source.getScheme())){stopSelf();return START_NOT_STICKY;}cancelled=false;timedOut=false;hasProgress=true;running=true;process=null;startForeground(LIVE_ID,ongoing("جارٍ تحويل الفيديو إلى MP3…",-1),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);publish(true,-1,"جارٍ تحويل الفيديو إلى MP3…");worker.execute(()->convert(source));return START_NOT_STICKY;}if(ACTION_IMPORT.equals(intent.getAction())){ArrayList<Uri> files=MediaImport.selected(intent);if(files.isEmpty()){stopSelf();return START_NOT_STICKY;}cancelled=false;timedOut=false;hasProgress=true;running=true;process=null;startForeground(LIVE_ID,ongoing("جارٍ استيراد الملفات…",-1),ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);publish(true,-1,"جارٍ استيراد الملفات…");worker.execute(()->importFiles(files));return START_NOT_STICKY;}stopSelf();return START_NOT_STICKY;}
    private void cancelProcess(){String id=process;publish(true,-1,timedOut?"انتهت مهلة الاتصال، جارٍ الإيقاف…":"جارٍ الإلغاء…");Process active=conversionProcess;if(active!=null)active.destroy();if(id!=null)new Thread(()->{try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}}).start();}
    private void convert(Uri uri){File dir=new File(getCacheDir(),UUID.randomUUID().toString());String message;boolean success=false;try{destination.requireWritable(this);ContentResolver resolver=getContentResolver();String kind=resolver.getType(uri);if(kind==null||!kind.startsWith("video/"))throw new IOException("اختر ملف فيديو");if(!dir.mkdirs())throw new IOException("تعذر تجهيز الملفات");File input=new File(dir,"input.media");String name="Sahm-Audio-"+System.currentTimeMillis();try(android.database.Cursor c=resolver.query(uri,new String[]{android.provider.OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst()&&c.getString(0)!=null){String candidate=c.getString(0).replaceAll("[^\\p{L}\\p{N}._ -]","_");int dot=candidate.lastIndexOf('.');if(dot>0)candidate=candidate.substring(0,dot);if(!candidate.trim().isEmpty())name=candidate.substring(0,Math.min(90,candidate.length()));}}catch(Exception ignored){}File output=new File(dir,name+".mp3");try(InputStream in=resolver.openInputStream(uri);OutputStream out=new FileOutputStream(input)){if(in==null)throw new IOException("تعذر قراءة الفيديو");byte[] buf=new byte[65536];int n;while((n=in.read(buf))!=-1){if(cancelled)throw new IOException("Cancelled");out.write(buf,0,n);}}
        long duration=0;android.media.MediaMetadataRetriever retriever=new android.media.MediaMetadataRetriever();try{retriever.setDataSource(input.getAbsolutePath());duration=Long.parseLong(retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION));}catch(Exception ignored){}finally{retriever.release();}final long total=duration;
        YoutubeDL.getInstance().init(getApplicationContext());FFmpeg.getInstance().init(getApplicationContext());File bin=new File(getApplicationInfo().nativeLibraryDir,"libffmpeg.so");File packages=new File(getNoBackupFilesDir(),"youtubedl-android/packages");ProcessBuilder pb=new ProcessBuilder(bin.getAbsolutePath(),"-nostdin","-y","-i",input.getAbsolutePath(),"-vn","-codec:a","libmp3lame","-b:a","192k","-progress","pipe:1","-nostats",output.getAbsolutePath()).redirectErrorStream(true);pb.environment().put("LD_LIBRARY_PATH",new File(packages,"python/usr/lib").getAbsolutePath()+":"+new File(packages,"ffmpeg/usr/lib").getAbsolutePath()+":"+new File(packages,"aria2c/usr/lib").getAbsolutePath());pb.environment().put("TMPDIR",getCacheDir().getAbsolutePath());if(cancelled)throw new IOException("Cancelled");conversionProcess=pb.start();try(BufferedReader log=new BufferedReader(new InputStreamReader(conversionProcess.getInputStream()))){String line;while((line=log.readLine())!=null){if(cancelled){conversionProcess.destroy();throw new IOException("Cancelled");}if(line.startsWith("out_time_us=")&&total>0){try{int percent=(int)Math.min(99,Long.parseLong(line.substring(12))*100/(total*1000));main.post(()->{if(running)publish(true,percent,"جارٍ تحويل الفيديو إلى MP3… "+percent+"%");});}catch(NumberFormatException ignored){}}}}int exit=conversionProcess.waitFor();if(cancelled||exit!=0||!output.isFile()||output.length()==0)throw new IOException(cancelled?"Cancelled":"تعذر استخراج الصوت؛ قد لا يحتوي الفيديو على مسار صوتي");save(output);message="تم الحفظ في "+destination.label+" — MP3";success=true;
    }catch(Exception e){message=error(e,"");}finally{Process active=conversionProcess;if(active!=null&&active.isAlive())active.destroy();conversionProcess=null;File[] temp=dir.listFiles();if(temp!=null)for(File f:temp)f.delete();dir.delete();}final String done=message;final boolean ok=success;main.post(()->{if(!running)return;running=false;publish(false,ok?100:0,done);stopForeground(STOP_FOREGROUND_REMOVE);result(done,ok);stopSelf();});}
    private static String extension(String mime){if(mime==null)return null;switch(mime.toLowerCase(Locale.ROOT)){case "image/jpeg":return ".jpg";case "image/png":return ".png";case "image/webp":return ".webp";case "image/gif":return ".gif";case "image/heic":return ".heic";case "image/heif":return ".heif";case "video/mp4":return ".mp4";case "video/webm":return ".webm";case "video/quicktime":return ".mov";case "video/3gpp":return ".3gp";case "video/mpeg":return ".mpeg";default:return null;}}
    private void importFiles(ArrayList<Uri> files){
        int imported=0;String message;boolean success=false;
        try{
            destination.requireWritable(this);
            ContentResolver resolver=getContentResolver();
            for(Uri source:files){
                if(cancelled||!running)throw new IOException("Cancelled");
                String type=resolver.getType(source),ext=extension(type);
                if(ext==null)throw new IOException("نوع الملف غير مدعوم");
                String name="Sahm-"+System.currentTimeMillis()+"-"+imported;
                long expected=-1;
                try(android.database.Cursor cursor=resolver.query(source,new String[]{android.provider.OpenableColumns.DISPLAY_NAME,android.provider.OpenableColumns.SIZE},null,null,null)){
                    if(cursor!=null&&cursor.moveToFirst()){
                        if(!cursor.isNull(1))expected=cursor.getLong(1);
                        if(cursor.getString(0)!=null){
                            String candidate=cursor.getString(0).replaceAll("[^\\p{L}\\p{N}._ -]","_");
                            int dot=candidate.lastIndexOf('.');if(dot>0)candidate=candidate.substring(0,dot);
                            candidate=candidate.trim();if(!candidate.isEmpty())name=candidate.substring(0,Math.min(90,candidate.length()));
                        }
                    }
                }catch(Exception ignored){}
                try(InputStream in=resolver.openInputStream(source)){
                    DownloadStorage.save(this,destination,name+ext,type,in,expected,Long.MAX_VALUE,()->cancelled||timedOut||!running,n->{});
                }
                imported++;int count=imported;
                main.post(()->{if(running)publish(true,Math.min(99,100*count/files.size()),"جارٍ استيراد الملفات… "+count+"/"+files.size());});
            }
            message="تم الحفظ في "+destination.label+" — "+imported+" ملف";success=true;
        }catch(Exception e){message=error(e,"")+(imported>0?" — تم حفظ "+imported+" ملف":"");}
        final String done=message;final boolean ok=success;
        main.post(()->{if(!running)return;running=false;publish(false,ok?100:0,done);stopForeground(STOP_FOREGROUND_REMOVE);result(done,ok);stopSelf();});
    }
    private static String mime(String n){n=n.toLowerCase(Locale.ROOT);if(n.endsWith(".mp4"))return "video/mp4";if(n.endsWith(".mp3"))return "audio/mpeg";if(n.endsWith(".jpg")||n.endsWith(".jpeg"))return "image/jpeg";if(n.endsWith(".png"))return "image/png";if(n.endsWith(".webp"))return "image/webp";return null;}
    private void save(File f)throws IOException{
        if(cancelled||timedOut||!running)throw new IOException("Cancelled");
        long expected=f.length();if(expected<=0)throw new IOException("Incomplete transfer");
        markProgress(120000);
        try(InputStream in=new FileInputStream(f)){
            DownloadStorage.save(this,destination,f.getName(),mime(f.getName()),in,expected,expected,()->cancelled||timedOut||!running,n->markProgress(120000));
        }
    }
    private String error(Exception e,String last){if(!cancelled&&!timedOut&&e instanceof DownloadLocation.AccessException)return e.getMessage();return DownloadErrors.describe(e,last,cancelled,timedOut);}
    @Override public void onTimeout(int startId,int fgsType){timedOut=true;cancelProcess();stopForeground(STOP_FOREGROUND_REMOVE);stopSelf();}
    @Override public void onDestroy(){main.removeCallbacks(watchdog);if(running){running=false;cancelled=true;Process active=conversionProcess;if(active!=null)active.destroy();String id=process;if(id!=null)new Thread(()->{try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}}).start();publish(false,0,"توقف التحميل.");}worker.shutdownNow();super.onDestroy();}
}
