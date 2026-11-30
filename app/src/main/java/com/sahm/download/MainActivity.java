package com.sahm.download;

import android.app.Activity;
import android.content.*;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.*;
import android.widget.*;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import com.yausername.ffmpeg.FFmpeg;
import kotlin.Unit;
import java.io.*;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class MainActivity extends Activity {
    private final int bg=0xff0d1015, card=0xff181d25, accent=0xffb8ff18, muted=0xffa7aab5;
    private EditText link; private Spinner quality; private TextView status; private ProgressBar progress;
    private MascotView mascot; private TextView mascotMessage;
    private Button download, cancel; private LinearLayout list; private CheckBox permission;
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private boolean ready=false, busy=false;
    private volatile boolean cancelled=false, timedOut=false, hasProgress=false;
    private volatile String activeProcess;
    private final Runnable checkTimeout=()->{if(busy&&!hasProgress){timedOut=true;stopProcess();}};
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int c){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(14));if(c==card)g.setStroke(dp(1),0xff303642);return g;}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void add(LinearLayout p, View v,int top){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(top);p.addView(v,l);}
    private Button button(String s,int color,int text){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextColor(text);b.setTextSize(17);b.setBackground(rounded(color));b.setMinHeight(dp(54));return b;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        ScrollView scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setPadding(dp(22),dp(32),dp(22),dp(30));scroll.addView(root);setContentView(scroll);
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.HORIZONTAL);hero.setGravity(Gravity.CENTER_VERTICAL);hero.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);add(root,hero,0);
        LinearLayout words=new LinearLayout(this);words.setOrientation(1);words.setPadding(dp(12),dp(8),0,dp(8));hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView eyebrow=label("▪  SAHM / V3",12,0xff8092eb);eyebrow.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);add(words,eyebrow,0);
        TextView title=label("سهم ↓",38,accent);title.setTypeface(null,Typeface.BOLD);add(words,title,4);
        add(words,label("حمّلها بطريقتك",20,0xfff5f5f4),4);
        mascotMessage=label("جاهز لمساعدتك",13,muted);add(words,mascotMessage,5);
        mascot=new MascotView(this);hero.addView(mascot,new LinearLayout.LayoutParams(dp(130),dp(156)));
        TextView platforms=label("YOUTUBE   ▪   FACEBOOK",12,0xff8092eb);platforms.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);add(root,platforms,14);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(18),dp(18),dp(18));panel.setBackground(rounded(card));add(root,panel,14);
        add(panel,label("رابط الفيديو",17,Color.WHITE),0);
        link=new EditText(this);link.setSingleLine(true);link.setTextSize(14);link.setHint("https://...");link.setTextDirection(View.TEXT_DIRECTION_LTR);link.setInputType(17);link.setTextColor(Color.WHITE);add(panel,link,6);
        Button paste=button("لصق الرابط",0xff252d39,Color.WHITE);add(panel,paste,10);paste.setOnClickListener(v->{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(cm.hasPrimaryClip())link.setText(cm.getPrimaryClip().getItemAt(0).coerceToText(this));});
        add(panel,label("الجودة والصيغة",17,Color.WHITE),18);
        quality=new Spinner(this);String[] options={"فيديو MP4 — 720p","فيديو MP4 — 1080p","فيديو MP4 — 360p","صوت MP3"};ArrayAdapter<String> adapter=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,options);quality.setAdapter(adapter);add(panel,quality,8);
        permission=new CheckBox(this);permission.setText("لدي إذن لتنزيل هذا المحتوى");permission.setTextColor(muted);add(panel,permission,12);
        download=button("تحميل الآن ↓",accent,bg);add(panel,download,12);download.setEnabled(false);download.setOnClickListener(v->start());
        cancel=button("إلغاء التحميل",0xff252d39,Color.WHITE);add(panel,cancel,8);cancel.setVisibility(View.GONE);cancel.setOnClickListener(v->{cancelled=true;stopProcess();});
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);add(panel,progress,16);
        status=label("جارٍ تهيئة التطبيق…",14,muted);add(panel,status,6);
        status.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){animateState(s.toString());}public void afterTextChanged(android.text.Editable e){}});
        TextView heading=label("▪  تحميلاتي",23,0xfff5f5f4);heading.setTypeface(null,Typeface.BOLD);add(root,heading,22);
        list=new LinearLayout(this);list.setOrientation(1);add(root,list,12);refresh();
        String sent=getIntent().getStringExtra(Intent.EXTRA_TEXT);if(sent!=null)link.setText(sent.trim());
        worker.execute(()->{try{YoutubeDL.getInstance().init(getApplicationContext());FFmpeg.getInstance().init(getApplicationContext());runOnUiThread(()->{ready=true;download.setEnabled(true);status.setText("جاهز للتحميل");});}catch(Exception e){runOnUiThread(()->status.setText("تعذر تهيئة محرك التحميل"));}});
    }
    private void animateState(String message){int state=MascotView.IDLE;String phrase="جاهز لمساعدتك";
        if(message.contains("تم الحفظ")){state=MascotView.SUCCESS;phrase="تمّ التحميل!";}
        else if(message.contains("تعذر")||message.contains("انتهت")||message.contains("غير متاح")||message.contains("رفضت")||message.contains("يتطلب")){state=MascotView.ERROR;phrase="خلينا نجرب تاني";}
        else if(message.contains("التحميل…")||message.contains("تجهيز الملف")){state=MascotView.WORKING;phrase="عم جهز ملفك";}
        else if(message.contains("الاتصال")||message.contains("قراءة معلومات")){state=MascotView.CHECKING;phrase="عم إفحص الرابط";}
        mascot.show(state);mascotMessage.setText(phrase);
    }
    private boolean valid(String raw){try{Uri u=Uri.parse(raw);String h=u.getHost();if(!"https".equalsIgnoreCase(u.getScheme())||h==null||u.getUserInfo()!=null)return false;h=h.toLowerCase(java.util.Locale.ROOT);return h.equals("youtu.be")||h.equals("youtube.com")||h.endsWith(".youtube.com")||h.equals("facebook.com")||h.endsWith(".facebook.com")||h.equals("fb.watch");}catch(Exception e){return false;}}
    private void stopProcess(){String id=activeProcess;cancel.setEnabled(false);status.setText(timedOut?"انتهت مهلة فحص الرابط، جارٍ الإيقاف…":"جارٍ الإلغاء…");if(id!=null)new Thread(()->{try{YoutubeDL.getInstance().destroyProcessById(id);}catch(Exception ignored){}}).start();}
    private String errorText(Exception e,String lastError){String raw=(e.getMessage()==null?"":e.getMessage())+" "+lastError;String low=raw.toLowerCase(java.util.Locale.ROOT);
        if(timedOut)return "انتهت مهلة الاتصال. تحقق من الإنترنت وجرب رابطاً آخر.";
        if(cancelled)return "تم إلغاء التحميل.";
        if(low.contains("sign in")||low.contains("login")||low.contains("private")||low.contains("not a bot"))return "الفيديو يتطلب تسجيل الدخول أو التحقق على المنصة. لا يمكن تنزيله بهذه النسخة.";
        if(low.contains("403")||low.contains("forbidden"))return "المنصة رفضت طلب التنزيل (403). جرب فيديو عاماً ومسموحاً آخر.";
        if(low.contains("timed out")||low.contains("timeout")||low.contains("network")||low.contains("unable to download webpage"))return "تعذر الاتصال بالمنصة. تحقق من الشبكة ثم أعد المحاولة.";
        if(low.contains("format")||low.contains("requested format"))return "الجودة غير متاحة لهذا الفيديو. جرب جودة أخرى.";
        if(low.contains("unavailable")||low.contains("unsupported"))return "الفيديو غير متاح للتنزيل أو الرابط غير مدعوم.";
        String detail=raw.replaceAll("https?://\\S+","[رابط]").replaceAll("\\s+"," ").trim();if(detail.length()>240)detail=detail.substring(0,240);return "تعذر التحميل."+(detail.isEmpty()?"": "\n"+detail);}
    private void start(){if(!ready||busy)return;String url=link.getText().toString().trim();if(!valid(url)){link.setError("أدخل رابط يوتيوب أو فيسبوك صحيحاً");return;}if(!permission.isChecked()){status.setText("أكد أن تنزيل المحتوى مسموح لك");return;}
        int choice=quality.getSelectedItemPosition();busy=true;cancelled=false;timedOut=false;hasProgress=false;activeProcess=UUID.randomUUID().toString();String process=activeProcess;download.setEnabled(false);cancel.setEnabled(true);cancel.setVisibility(View.VISIBLE);progress.setProgress(0);progress.setIndeterminate(true);status.setText("جارٍ الاتصال بالمنصة…");timer.postDelayed(checkTimeout,90000);
        worker.execute(()->{File dir=new File(getCacheDir(),UUID.randomUUID().toString());java.util.concurrent.atomic.AtomicReference<String> lastError=new java.util.concurrent.atomic.AtomicReference<>("");try{if(!dir.mkdirs())throw new IOException();YoutubeDLRequest req=new YoutubeDLRequest(url);req.addOption("--no-playlist");req.addOption("--no-mtime");req.addOption("--newline");req.addOption("--socket-timeout","15");req.addOption("--retries","2");req.addOption("--extractor-retries","1");req.addOption("--fragment-retries","2");req.addOption("-o",new File(dir,"%(title).100s [%(id)s].%(ext)s").getAbsolutePath());
            if(choice==3){req.addOption("-x");req.addOption("--audio-format","mp3");}else{int height=choice==0?720:choice==1?1080:360;req.addOption("-f","bv[height<="+height+"][ext=mp4]+ba[ext=m4a]/b[height<="+height+"][ext=mp4]/bv[height<="+height+"]+ba/b[height<="+height+"]");req.addOption("--merge-output-format","mp4");req.addOption("--remux-video","mp4");}
            if(cancelled||timedOut)throw new IOException("Cancelled");
            YoutubeDL.getInstance().execute(req,process,true,(p,eta,line)->{if(line!=null&&line.startsWith("ERROR:"))lastError.set(line);if(p>=0)hasProgress=true;runOnUiThread(()->{if(cancelled||timedOut)return;if(p>=0){timer.removeCallbacks(checkTimeout);progress.setIndeterminate(false);progress.setProgress(Math.min(99,Math.max(0,p.intValue())));status.setText("جارٍ التحميل… "+progress.getProgress()+"%");}else if(line!=null){if(line.contains("[Merger]")||line.contains("[ExtractAudio]")||line.contains("[VideoRemuxer]")){timer.removeCallbacks(checkTimeout);status.setText("جارٍ تجهيز الملف…");}else if(line.contains("Downloading")||line.contains("Extracting"))status.setText("جارٍ قراءة معلومات الفيديو…");}});return Unit.INSTANCE;});
            if(cancelled||timedOut)throw new IOException("Cancelled");File[] files=dir.listFiles((d,n)->n.endsWith(".mp4")||n.endsWith(".mp3"));if(files==null||files.length==0)throw new IOException("No media");for(File f:files)save(f);runOnUiThread(()->{progress.setIndeterminate(false);progress.setProgress(100);status.setText("تم الحفظ في Downloads/Sahm");refresh();});
        }catch(Exception e){runOnUiThread(()->status.setText(errorText(e,lastError.get())));}finally{File[] files=dir.listFiles();if(files!=null)for(File f:files)f.delete();dir.delete();runOnUiThread(()->{timer.removeCallbacks(checkTimeout);progress.setIndeterminate(false);busy=false;activeProcess=null;cancel.setVisibility(View.GONE);download.setEnabled(true);});}});
    }
    private void save(File f)throws IOException{ContentValues values=new ContentValues();values.put(MediaStore.Downloads.DISPLAY_NAME,f.getName());values.put(MediaStore.Downloads.MIME_TYPE,f.getName().endsWith(".mp3")?"audio/mpeg":"video/mp4");values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Sahm");values.put(MediaStore.Downloads.IS_PENDING,1);ContentResolver resolver=getContentResolver();Uri uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);if(uri==null)throw new IOException();try{try(InputStream in=new FileInputStream(f);OutputStream out=resolver.openOutputStream(uri)){if(out==null)throw new IOException();byte[] b=new byte[65536];int n;while((n=in.read(b))!=-1)out.write(b,0,n);}values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);resolver.update(uri,values,null,null);}catch(IOException|RuntimeException e){resolver.delete(uri,null,null);throw e;}}
    private void refresh(){list.removeAllViews();String[] cols={MediaStore.Downloads._ID,MediaStore.Downloads.DISPLAY_NAME,MediaStore.Downloads.MIME_TYPE};try(Cursor c=getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cols,MediaStore.Downloads.RELATIVE_PATH+"=? AND "+MediaStore.Downloads.IS_PENDING+"=0",new String[]{"Download/Sahm/"},MediaStore.Downloads.DATE_ADDED+" DESC")){if(c!=null)while(c.moveToNext()){Uri u=ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));String type=c.getString(2);Button item=button(c.getString(1),card,Color.WHITE);add(list,item,8);item.setOnClickListener(v->{try{Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(u,type);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"لا يوجد تطبيق لفتح الملف",Toast.LENGTH_SHORT).show();}});}}catch(Exception ignored){}if(list.getChildCount()==0)add(list,label("لا توجد تحميلات بعد",15,muted),0);}
}
