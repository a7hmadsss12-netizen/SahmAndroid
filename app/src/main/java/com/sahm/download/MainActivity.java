package com.sahm.download;

import android.app.Activity;
import android.app.AlertDialog;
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
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ExecutorService;

public class MainActivity extends Activity {
    static final String SHARED_LINK="com.sahm.download.SHARED_LINK";
    private final int bg=0xff0d1015, card=0xff181d25, accent=0xffb8ff18, muted=0xffa7aab5;
    private EditText link; private Spinner quality; private TextView status; private ProgressBar progress;
    private MascotView mascot; private TextView mascotMessage;
    private Button download, cancel, previewButton; private LinearLayout list, home, downloadsPane, settingsPane, previewCard;
    private TextView previewTitle, previewMeta; private ImageView thumbnail; private ScrollView scroll;
    private final Button[] tabs=new Button[3]; private int mediaFilter=0;
    private final ArrayList<VideoPreview.Choice> choices=new ArrayList<>();
    private final ArrayDeque<String> sharedQueue=new ArrayDeque<>();
    private final ArrayList<Uri> pendingImport=new ArrayList<>();
    private boolean sharingDialog=false;
    private static final String[] SHARE_QUALITIES={"فيديو MP4 — 720p","فيديو MP4 — 1080p","فيديو MP4 — 360p","صوت MP3"};
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler timer=new Handler(Looper.getMainLooper());
    private boolean ready=false, busy=false, serviceBusy=false, visible=false;
    private final BroadcastReceiver serviceEvents=new BroadcastReceiver(){@Override public void onReceive(Context c,Intent i){syncService();}};
    private volatile boolean cancelled=false, timedOut=false, hasProgress=false;
    private volatile String activeProcess;
    private final Runnable checkTimeout=()->{if(busy&&!hasProgress){timedOut=true;stopProcess();}};
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private GradientDrawable rounded(int c){GradientDrawable g=new GradientDrawable();g.setColor(c);g.setCornerRadius(dp(14));if(c==card)g.setStroke(dp(1),0xff303642);return g;}
    private TextView label(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private void add(LinearLayout p, View v,int top){LinearLayout.LayoutParams l=new LinearLayout.LayoutParams(-1,-2);l.topMargin=dp(top);p.addView(v,l);}
    private Button button(String s,int color,int text){Button b=new Button(this);b.setAllCaps(false);b.setText(s);b.setTextColor(text);b.setTextSize(17);b.setBackground(rounded(color));b.setMinHeight(dp(54));return b;}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        LinearLayout shell=new LinearLayout(this);shell.setOrientation(1);shell.setBackgroundColor(bg);setContentView(shell);
        shell.setOnApplyWindowInsetsListener((v,insets)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets safe=insets.getInsets(WindowInsets.Type.systemBars());v.setPadding(safe.left,safe.top,safe.right,safe.bottom);}else v.setPadding(0,insets.getSystemWindowInsetTop(),0,insets.getSystemWindowInsetBottom());return insets;});
        scroll=new ScrollView(this);scroll.setFillViewport(true);scroll.setBackgroundColor(bg);shell.addView(scroll,new LinearLayout.LayoutParams(-1,0,1));
        LinearLayout root=new LinearLayout(this);root.setOrientation(1);root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);root.setPadding(dp(18),dp(14),dp(18),dp(18));scroll.addView(root);
        home=new LinearLayout(this);home.setOrientation(1);add(root,home,0);
        LinearLayout hero=new LinearLayout(this);hero.setOrientation(LinearLayout.HORIZONTAL);hero.setGravity(Gravity.CENTER_VERTICAL);hero.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);add(home,hero,0);
        LinearLayout words=new LinearLayout(this);words.setOrientation(1);words.setPadding(dp(12),dp(8),0,dp(8));hero.addView(words,new LinearLayout.LayoutParams(0,-2,1));
        TextView eyebrow=label("▪  SAHM / V6",12,0xff8092eb);eyebrow.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);add(words,eyebrow,0);
        TextView title=label("سهم ↓",38,accent);title.setTypeface(null,Typeface.BOLD);add(words,title,4);
        add(words,label("حمّلها بطريقتك",20,0xfff5f5f4),4);
        mascotMessage=label("جاهز لمساعدتك",13,muted);add(words,mascotMessage,5);
        mascot=new MascotView(this);hero.addView(mascot,new LinearLayout.LayoutParams(dp(130),dp(156)));
        TextView platforms=label("YOUTUBE  ▪  FACEBOOK  ▪  INSTAGRAM",11,0xff8092eb);platforms.setTypeface(Typeface.MONOSPACE,Typeface.BOLD);add(home,platforms,14);
        LinearLayout panel=new LinearLayout(this);panel.setOrientation(1);panel.setPadding(dp(18),dp(18),dp(18),dp(18));panel.setBackground(rounded(card));add(home,panel,14);
        add(panel,label("رابط الفيديو أو المنشور",17,Color.WHITE),0);
        link=new EditText(this);link.setSingleLine(true);link.setTextSize(14);link.setHint("https://...");link.setTextDirection(View.TEXT_DIRECTION_LTR);link.setInputType(17);link.setTextColor(Color.WHITE);add(panel,link,6);
        LinearLayout actions=new LinearLayout(this);actions.setOrientation(0);add(panel,actions,10);
        Button paste=button("لصق الرابط",0xff252d39,Color.WHITE);actions.addView(paste,new LinearLayout.LayoutParams(0,-2,1));paste.setOnClickListener(v->{ClipboardManager cm=(ClipboardManager)getSystemService(CLIPBOARD_SERVICE);if(!busy&&cm.hasPrimaryClip())link.setText(extractLink(cm.getPrimaryClip().getItemAt(0).coerceToText(this).toString()));});
        previewButton=button("معاينة ▸",0xff8092eb,bg);LinearLayout.LayoutParams pv=new LinearLayout.LayoutParams(0,-2,1);pv.setMarginStart(dp(8));actions.addView(previewButton,pv);previewButton.setEnabled(false);previewButton.setOnClickListener(v->preview());
        previewCard=new LinearLayout(this);previewCard.setOrientation(1);previewCard.setPadding(dp(12),dp(12),dp(12),dp(12));previewCard.setBackground(rounded(0xff252d39));add(panel,previewCard,12);previewCard.setVisibility(View.GONE);
        thumbnail=new ImageView(this);thumbnail.setScaleType(ImageView.ScaleType.CENTER_CROP);thumbnail.setAdjustViewBounds(true);previewCard.addView(thumbnail,new LinearLayout.LayoutParams(-1,dp(145)));thumbnail.setVisibility(View.GONE);
        previewTitle=label("",16,Color.WHITE);previewTitle.setTypeface(null,Typeface.BOLD);previewTitle.setMaxLines(3);add(previewCard,previewTitle,8);previewMeta=label("",12,muted);add(previewCard,previewMeta,5);
        add(panel,label("الجودة والصيغة",17,Color.WHITE),18);
        quality=new Spinner(this);resetChoices();add(panel,quality,8);
        link.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){previewCard.setVisibility(View.GONE);resetChoices();}public void afterTextChanged(android.text.Editable e){}});
        download=button("تحميل الآن ↓",accent,bg);add(panel,download,12);download.setEnabled(false);download.setOnClickListener(v->start());
        cancel=button("إلغاء التحميل",0xff252d39,Color.WHITE);add(panel,cancel,8);cancel.setVisibility(View.GONE);cancel.setOnClickListener(v->{if(serviceBusy){startService(new Intent(this,DownloadService.class).setAction(DownloadService.ACTION_CANCEL));cancel.setEnabled(false);}else{cancelled=true;stopProcess();}});
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);add(panel,progress,16);
        status=label("جارٍ تهيئة التطبيق…",14,muted);add(panel,status,6);
        status.addTextChangedListener(new android.text.TextWatcher(){public void beforeTextChanged(CharSequence s,int start,int count,int after){}public void onTextChanged(CharSequence s,int start,int before,int count){animateState(s.toString());}public void afterTextChanged(android.text.Editable e){}});
        downloadsPane=new LinearLayout(this);downloadsPane.setOrientation(1);add(root,downloadsPane,0);TextView heading=label("▪  تحميلاتي",28,accent);heading.setTypeface(null,Typeface.BOLD);add(downloadsPane,heading,8);
        LinearLayout filters=new LinearLayout(this);filters.setOrientation(0);add(downloadsPane,filters,14);String[] fs={"الكل","فيديو","صوت","صور"};for(int i=0;i<4;i++){final int f=i;Button b=button(fs[i],0xff252d39,Color.WHITE);b.setTextSize(13);filters.addView(b,new LinearLayout.LayoutParams(0,-2,1));b.setOnClickListener(v->{mediaFilter=f;refresh();});}
        Button importLocal=button("استيراد صور أو فيديوهات +",0xff252d39,Color.WHITE);add(downloadsPane,importLocal,12);importLocal.setOnClickListener(v->{if(busy){Toast.makeText(this,"انتظر اكتمال العملية الحالية",Toast.LENGTH_SHORT).show();return;}Intent picker=new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"image/*","video/*"}).putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addCategory(Intent.CATEGORY_OPENABLE);startActivityForResult(picker,701);});
        list=new LinearLayout(this);list.setOrientation(1);add(downloadsPane,list,12);refresh();
        settingsPane=new LinearLayout(this);settingsPane.setOrientation(1);add(root,settingsPane,0);TextView settingsTitle=label("▪  الإعدادات",28,accent);settingsTitle.setTypeface(null,Typeface.BOLD);add(settingsPane,settingsTitle,8);
        SharedPreferences prefs=getSharedPreferences("sahm",MODE_PRIVATE);Switch animation=new Switch(this);animation.setText("حركة الشخصية");animation.setTextColor(Color.WHITE);animation.setChecked(prefs.getBoolean("motion",true));mascot.setMotion(animation.isChecked());add(settingsPane,animation,20);animation.setOnCheckedChangeListener((b,checked)->{prefs.edit().putBoolean("motion",checked).apply();mascot.setMotion(checked);});
        Switch direct=new Switch(this);direct.setText("تحميل مباشر عند المشاركة");direct.setTextColor(Color.WHITE);direct.setChecked(prefs.getBoolean("direct_share",true));add(settingsPane,direct,20);
        add(settingsPane,label("عند اختيار تحميل عبر سهم من أي منصة مدعومة، يبدأ التحميل بالجودة الافتراضية.",13,muted),4);
        direct.setOnCheckedChangeListener((b,checked)->{if(!checked){prefs.edit().putBoolean("direct_share",false).apply();return;}new AlertDialog.Builder(this).setTitle("تفعيل التحميل المباشر").setMessage("عند اختيار تحميل عبر سهم، سيبدأ تنزيل الرابط مباشرة بالجودة الافتراضية. استخدمه فقط للمحتوى الذي يحق لك تنزيله.").setPositiveButton("تفعيل",(d,w)->prefs.edit().putBoolean("direct_share",true).apply()).setNegativeButton("إلغاء",(d,w)->direct.setChecked(false)).setOnCancelListener(d->direct.setChecked(false)).show();});
        add(settingsPane,label("الجودة الافتراضية للمشاركة",15,Color.WHITE),18);Spinner defaultShare=new Spinner(this);ArrayAdapter<String> sa=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,SHARE_QUALITIES);sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);defaultShare.setAdapter(sa);defaultShare.setSelection(Math.max(0,Math.min(3,prefs.getInt("share_quality",0))));add(settingsPane,defaultShare,6);defaultShare.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int pos,long id){prefs.edit().putInt("share_quality",pos).apply();}public void onNothingSelected(AdapterView<?> p){}});
        Button notif=button("إعدادات الإشعارات",0xff252d39,Color.WHITE);add(settingsPane,notif,16);notif.setOnClickListener(v->{Intent i=new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE,getPackageName());startActivity(i);});
        LinearLayout support=new LinearLayout(this);support.setOrientation(1);support.setPadding(dp(14),dp(14),dp(14),dp(14));support.setBackground(rounded(card));add(settingsPane,support,18);TextView supportTitle=label("▪  الدعم الفني",20,accent);supportTitle.setTypeface(null,Typeface.BOLD);add(support,supportTitle,0);add(support,label("تواصل معنا عبر واتساب",14,muted),6);Button whatsapp=button("واتساب  •  +963 968 071 675",accent,bg);add(support,whatsapp,10);whatsapp.setOnClickListener(v->{try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse("https://wa.me/963968071675")));}catch(ActivityNotFoundException e){Toast.makeText(this,"لم يتم العثور على تطبيق لفتح واتساب",Toast.LENGTH_SHORT).show();}});
        add(settingsPane,label("مكان الحفظ: Downloads / Sahm",15,muted),20);add(settingsPane,label("الإصدار 6.3 • Android ARM64",14,0xff8092eb),12);add(settingsPane,label("نزّل المحتوى المصرّح لك بحفظه فقط.",14,muted),12);
        LinearLayout nav=new LinearLayout(this);nav.setOrientation(0);nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);nav.setPadding(dp(8),dp(6),dp(8),dp(6));nav.setBackgroundColor(0xff181d25);shell.addView(nav,new LinearLayout.LayoutParams(-1,-2));String[] names={"↓  تحميل","▦  ملفاتي","⚙  إعدادات"};for(int i=0;i<3;i++){final int t=i;tabs[i]=button(names[i],card,muted);tabs[i].setTextSize(13);tabs[i].setMinHeight(dp(48));nav.addView(tabs[i],new LinearLayout.LayoutParams(0,-2,1));tabs[i].setOnClickListener(v->selectTab(t));}selectTab(0);
        handleShared(getIntent());
        worker.execute(()->{try{YoutubeDL.getInstance().init(getApplicationContext());FFmpeg.getInstance().init(getApplicationContext());runOnUiThread(()->{ready=true;if(!DownloadService.snapshot().active&&!busy){download.setEnabled(true);previewButton.setEnabled(true);status.setText("جاهز للتحميل");}syncService();drainShared();});}catch(Exception e){runOnUiThread(()->status.setText("تعذر تهيئة محرك التحميل"));}});
    }
    @Override protected void onStart(){super.onStart();visible=true;IntentFilter filter=new IntentFilter(DownloadService.ACTION_STATUS);if(Build.VERSION.SDK_INT>=33)registerReceiver(serviceEvents,filter,Context.RECEIVER_NOT_EXPORTED);else registerReceiver(serviceEvents,filter);syncService();drainImports();drainShared();}
    @Override protected void onStop(){visible=false;unregisterReceiver(serviceEvents);super.onStop();}
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){super.onActivityResult(requestCode,resultCode,data);if(requestCode!=701||resultCode!=RESULT_OK||data==null)return;queueImport(MediaImport.selected(data));}
    private void queueImport(ArrayList<Uri> files){for(Uri u:files)if(pendingImport.size()<20&&!pendingImport.contains(u))pendingImport.add(u);drainImports();}
    private void drainImports(){if(!visible||busy||sharingDialog||pendingImport.isEmpty()||DownloadService.snapshot().active)return;ArrayList<Uri> files=new ArrayList<>(pendingImport);pendingImport.clear();try{if(MediaImport.begin(this,files)){selectTab(0);busy=true;serviceBusy=true;download.setEnabled(false);previewButton.setEnabled(false);link.setEnabled(false);quality.setEnabled(false);cancel.setVisibility(View.VISIBLE);cancel.setEnabled(true);progress.setIndeterminate(true);status.setText("جارٍ استيراد الملفات…");mascot.setProgress(-1);}}catch(Exception e){Toast.makeText(this,"تعذر استيراد الملفات",Toast.LENGTH_SHORT).show();}}
    private void syncService(){DownloadService.State s=DownloadService.snapshot();if(s.active){serviceBusy=true;busy=true;download.setEnabled(false);previewButton.setEnabled(false);link.setEnabled(false);quality.setEnabled(false);cancel.setVisibility(View.VISIBLE);cancel.setEnabled(!s.message.contains("الإلغاء")&&!s.message.contains("الإيقاف"));progress.setIndeterminate(s.progress<0);if(s.progress>=0)progress.setProgress(s.progress);mascot.setProgress(s.progress);status.setText(s.message);}else if(serviceBusy){serviceBusy=false;progress.setIndeterminate(false);progress.setProgress(s.progress);status.setText(s.message);if(s.progress==100)refresh();endWork();}else if(!busy&&!s.message.isEmpty()){status.setText(s.message);progress.setProgress(s.progress);mascot.setProgress(s.progress);}}
    private void selectTab(int position){home.setVisibility(position==0?View.VISIBLE:View.GONE);downloadsPane.setVisibility(position==1?View.VISIBLE:View.GONE);settingsPane.setVisibility(position==2?View.VISIBLE:View.GONE);for(int i=0;i<tabs.length;i++){tabs[i].setBackground(rounded(i==position?accent:card));tabs[i].setTextColor(i==position?bg:muted);}if(position==1)refresh();scroll.smoothScrollTo(0,0);}
    private String extractLink(String text){String extracted=SharedLinks.extract(text);return extracted.isEmpty()?text.trim():extracted;}
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);handleShared(intent);}
    private void handleShared(Intent intent){if(DownloadService.ACTION_IMPORT.equals(intent.getAction())){ArrayList<Uri> files=MediaImport.selected(intent);intent.setAction(null);queueImport(files);return;}String raw=intent.getStringExtra(SHARED_LINK);if(raw==null)return;intent.removeExtra(SHARED_LINK);String url=SharedLinks.extract(raw);if(url.isEmpty())return;if(sharedQueue.size()>=5){Toast.makeText(this,"قائمة الانتظار ممتلئة",Toast.LENGTH_SHORT).show();return;}sharedQueue.addLast(url);if(busy||sharingDialog)Toast.makeText(this,"أضيف الرابط إلى قائمة الانتظار",Toast.LENGTH_SHORT).show();drainShared();}
    private void drainShared(){if(!visible||!ready||busy||sharingDialog||sharedQueue.isEmpty())return;String url=sharedQueue.removeFirst();selectTab(0);link.setText(url);resetChoices();SharedPreferences p=getSharedPreferences("sahm",MODE_PRIVATE);int preferred=SharedLinks.instagram(url)?quality.getSelectedItemPosition():Math.max(0,Math.min(3,p.getInt("share_quality",0)));quality.setSelection(preferred);
        if(p.getBoolean("direct_share",true)){start();return;}
        String[] opts=choices.stream().map(VideoPreview.Choice::display).toArray(String[]::new);sharingDialog=true;final int[] selected={preferred};AlertDialog dialog=new AlertDialog.Builder(this).setTitle("تحميل عبر سهم").setSingleChoiceItems(opts,preferred,(d,w)->selected[0]=w).setPositiveButton("تحميل الآن",(d,w)->{quality.setSelection(selected[0]);start();}).setNeutralButton("معاينة",(d,w)->preview()).setNegativeButton("إلغاء",null).create();dialog.setOnDismissListener(d->{sharingDialog=false;drainShared();});dialog.show();
    }
    private void setChoices(ArrayList<VideoPreview.Choice> values){choices.clear();choices.addAll(values);boolean ig=link!=null&&SharedLinks.instagram(extractLink(link.getText().toString()));if(ig){if(!choices.stream().anyMatch(c->c.height==-2))choices.add(new VideoPreview.Choice(-2,false,0));if(!choices.stream().anyMatch(c->c.height==-1))choices.add(new VideoPreview.Choice(-1,false,0));}ArrayList<String> labels=new ArrayList<>();for(VideoPreview.Choice choice:choices)labels.add(choice.display());ArrayAdapter<String> a=new ArrayAdapter<>(this,android.R.layout.simple_spinner_item,labels);a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);quality.setAdapter(a);int preferred=0;for(int i=0;i<choices.size();i++)if(choices.get(i).height==(ig?-2:720)){preferred=i;break;}quality.setSelection(preferred);}
    private void resetChoices(){ArrayList<VideoPreview.Choice> defaults=new ArrayList<>();defaults.add(new VideoPreview.Choice(720,false,0));defaults.add(new VideoPreview.Choice(1080,false,0));defaults.add(new VideoPreview.Choice(360,false,0));defaults.add(new VideoPreview.Choice(0,true,0));setChoices(defaults);}
    private String beginWork(String message){busy=true;cancelled=false;timedOut=false;hasProgress=false;activeProcess=UUID.randomUUID().toString();download.setEnabled(false);previewButton.setEnabled(false);link.setEnabled(false);quality.setEnabled(false);cancel.setEnabled(true);cancel.setVisibility(View.VISIBLE);progress.setProgress(0);progress.setIndeterminate(true);status.setText(message);timer.postDelayed(checkTimeout,90000);mascot.setProgress(-1);return activeProcess;}
    private void endWork(){timer.removeCallbacks(checkTimeout);progress.setIndeterminate(false);busy=false;activeProcess=null;cancel.setVisibility(View.GONE);download.setEnabled(ready);previewButton.setEnabled(ready);link.setEnabled(true);quality.setEnabled(true);mascot.setProgress(progress.getProgress()==100?100:0);drainImports();drainShared();}
    private VideoPreview readPreview(String url,String process)throws Exception{if(SharedLinks.instagram(url)){InstagramPhoto.Info publicInfo=InstagramPhoto.inspect(url);if(publicInfo.photo)return VideoPreview.fromPhoto(publicInfo);}YoutubeDLRequest req=new YoutubeDLRequest(url);req.addOption("--no-playlist");req.addOption("--dump-single-json");req.addOption("--skip-download");req.addOption("--no-warnings");req.addOption("--socket-timeout","15");req.addOption("--retries","1");if(cancelled||timedOut)throw new IOException("Cancelled");return VideoPreview.parse(YoutubeDL.getInstance().execute(req,process,(p,eta,line)->Unit.INSTANCE).getOut());}
    private void preview(){if(!ready||busy)return;String url=extractLink(link.getText().toString());if(!valid(url)){link.setError("أدخل رابطاً صحيحاً من منصة مدعومة");return;}final String process=beginWork("جارٍ قراءة معلومات المنشور…");worker.execute(()->{try{VideoPreview info=readPreview(url,process);if(cancelled||timedOut)throw new IOException("Cancelled");runOnUiThread(()->{previewTitle.setText(info.title);previewMeta.setText(info.author+(info.duration.isEmpty()?"":"  •  "+info.duration));thumbnail.setImageBitmap(info.thumbnail);thumbnail.setVisibility(info.thumbnail!=null?View.VISIBLE:View.GONE);previewCard.setVisibility(View.VISIBLE);setChoices(info.choices);status.setText("المعاينة جاهزة — اختر الصيغة");});}catch(Exception e){runOnUiThread(()->status.setText(errorText(e,"")));}finally{runOnUiThread(this::endWork);}});}
    private void animateState(String message){int state=MascotView.IDLE;String phrase="جاهز لمساعدتك";
        if(message.contains("تم الحفظ")){state=MascotView.SUCCESS;phrase="تمّ التحميل!";}
        else if(message.contains("تعذر")||message.contains("انتهت")||message.contains("غير متاح")||message.contains("رفضت")||message.contains("يتطلب")){state=MascotView.ERROR;phrase="خلينا نجرب تاني";}
        else if(message.contains("التحميل…")||message.contains("تجهيز الملف")){state=MascotView.WORKING;phrase="عم جهز ملفك";}
        else if(message.contains("الاتصال")||message.contains("قراءة معلومات")){state=MascotView.CHECKING;phrase="عم إفحص الرابط";}
        mascot.show(state);mascotMessage.setText(phrase);
    }
    private boolean valid(String raw){return SharedLinks.valid(raw);}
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
    private void start(){if(!ready||busy)return;String url=extractLink(link.getText().toString());if(!valid(url)){link.setError("أدخل رابطاً صحيحاً من منصة مدعومة");return;}
        int index=quality.getSelectedItemPosition();if(index<0||index>=choices.size())return;VideoPreview.Choice choice=choices.get(index);busy=true;serviceBusy=true;download.setEnabled(false);previewButton.setEnabled(false);link.setEnabled(false);quality.setEnabled(false);cancel.setVisibility(View.VISIBLE);cancel.setEnabled(true);progress.setIndeterminate(true);status.setText("جارٍ الاتصال بالمنصة…");mascot.setProgress(-1);
        try{Intent i=new Intent(this,DownloadService.class).setAction(DownloadService.ACTION_START).putExtra(DownloadService.EXTRA_URL,url).putExtra(DownloadService.EXTRA_HEIGHT,choice.height).putExtra(DownloadService.EXTRA_AUDIO,choice.audio);startForegroundService(i);if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED){SharedPreferences p=getSharedPreferences("sahm",MODE_PRIVATE);if(!p.getBoolean("notification_asked",false)){p.edit().putBoolean("notification_asked",true).apply();requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},601);}}}catch(Exception e){serviceBusy=false;status.setText("تعذر بدء التحميل بالخلفية");endWork();}
    }
    private void refresh(){list.removeAllViews();String[] cols={MediaStore.Downloads._ID,MediaStore.Downloads.DISPLAY_NAME,MediaStore.Downloads.MIME_TYPE,MediaStore.Downloads.SIZE};try(Cursor c=getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cols,MediaStore.Downloads.RELATIVE_PATH+"=? AND "+MediaStore.Downloads.IS_PENDING+"=0",new String[]{"Download/Sahm/"},MediaStore.Downloads.DATE_ADDED+" DESC")){if(c!=null)while(c.moveToNext()){Uri u=ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));String type=c.getString(2);if(type==null)continue;boolean audio=type.startsWith("audio/"),photo=type.startsWith("image/"),video=type.startsWith("video/");if(mediaFilter==1&&!video||mediaFilter==2&&!audio||mediaFilter==3&&!photo)continue;LinearLayout row=new LinearLayout(this);row.setOrientation(1);row.setPadding(dp(12),dp(12),dp(12),dp(12));row.setBackground(rounded(card));add(list,row,8);TextView name=label(c.getString(1),16,Color.WHITE);name.setMaxLines(3);add(row,name,0);add(row,label((audio?"MP3":photo?"IMAGE":"MP4")+String.format(java.util.Locale.US,"   •   %.1f MB",c.getLong(3)/1048576.0),12,0xff8092eb),4);LinearLayout actions=new LinearLayout(this);actions.setOrientation(0);add(row,actions,8);Button open=button("فتح",0xff252d39,Color.WHITE);Button share=button("مشاركة",0xff252d39,Color.WHITE);open.setTextSize(13);share.setTextSize(13);actions.addView(open,new LinearLayout.LayoutParams(0,-2,1));actions.addView(share,new LinearLayout.LayoutParams(0,-2,1));open.setOnClickListener(v->{try{Intent i=new Intent(Intent.ACTION_VIEW);i.setDataAndType(u,type);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(i);}catch(ActivityNotFoundException e){Toast.makeText(this,"لا يوجد تطبيق لفتح الملف",Toast.LENGTH_SHORT).show();}});share.setOnClickListener(v->{Intent i=new Intent(Intent.ACTION_SEND);i.setType(type);i.putExtra(Intent.EXTRA_STREAM,u);i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(Intent.createChooser(i,"مشاركة الملف"));});}}catch(Exception ignored){}if(list.getChildCount()==0)add(list,label("لا توجد تحميلات هنا بعد",15,muted),0);}
}

