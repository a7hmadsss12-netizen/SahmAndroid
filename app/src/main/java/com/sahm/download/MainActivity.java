package com.sahm.download;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.content.*;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.yausername.youtubedl_android.YoutubeDL;
import com.yausername.youtubedl_android.YoutubeDLRequest;
import java.io.*;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import kotlin.Unit;

public class MainActivity extends Activity {
  static final String SHARED_LINK = "com.sahm.download.SHARED_LINK";
  private int bg, card, accent, muted;
  private EditText link;
  private Spinner quality;
  private TextView status;
  private ProgressBar progress;
  private MascotView mascot;
  private TextView mascotMessage;
  private Button download, cancel, previewButton;
  private LinearLayout list, home, downloadsPane, settingsPane, previewCard, instagramHelp;
  private TextView previewTitle, previewMeta;
  private ImageView thumbnail;
  private ScrollView scroll;
  private EditText fileSearch;
  private TextView fileStats, locationText, homeLocation;
  private Button chooseLocation, resetLocation;
  private boolean choosingFolder;
  private final ExecutorService filesWorker = Executors.newSingleThreadExecutor();
  private int refreshGeneration;
  private static final int FOLDER_REQUEST = 702;
  private final Button[] tabs = new Button[4];
  private int mediaFilter = 0;
  private final ArrayList<VideoPreview.Choice> choices = new ArrayList<>();
  private final ArrayDeque<String> sharedQueue = new ArrayDeque<>();
  private final ArrayList<Uri> pendingImport = new ArrayList<>();
  private boolean sharingDialog = false;
  private static final String[] SHARE_QUALITIES = {
    "فيديو MP4 — 720p", "فيديو MP4 — 1080p", "فيديو MP4 — 360p", "صوت MP3"
  };
  private final ExecutorService worker = Executors.newSingleThreadExecutor();
  private final Handler timer = new Handler(Looper.getMainLooper());
  private boolean ready = false, busy = false, serviceBusy = false, visible = false;
  private final BroadcastReceiver serviceEvents =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
          syncService();
        }
      };
  private volatile boolean cancelled = false, timedOut = false, hasProgress = false;
  private volatile String activeProcess;
  private final Runnable checkTimeout =
      () -> {
        if (busy && !hasProgress) {
          timedOut = true;
          stopProcess();
        }
      };

  private int dp(int v) {
    return Math.round(v * getResources().getDisplayMetrics().density);
  }

  private GradientDrawable rounded(int c) {
    GradientDrawable g = new GradientDrawable();
    g.setColor(c);
    g.setCornerRadius(dp(18));
    if (c == card) g.setStroke(dp(1), border);
    return g;
  }

  private TextView label(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextSize(size);
    t.setTextColor(color);
    return t;
  }

  private void add(LinearLayout p, View v, int top) {
    LinearLayout.LayoutParams l = new LinearLayout.LayoutParams(-1, -2);
    l.topMargin = dp(top);
    p.addView(v, l);
  }

  private Button button(String s, int color, int text) {
    Button b = new Button(this);
    b.setAllCaps(false);
    b.setText(s);
    b.setTextColor(text);
    b.setTextSize(16);
    b.setPadding(dp(6), dp(6), dp(6), dp(6));
    b.setBackground(
        new android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x335a97a3), rounded(color), null));
    b.setMinHeight(dp(54));
    return b;
  }

  @Override
  public void onCreate(Bundle state) {
    palette();
    super.onCreate(state);
    vault = new Vault(this);
    folderKey = state == null ? "" : state.getString("folderKey", "");
    choosingFolder = state != null && state.getBoolean("choosingFolder", false);
    LinearLayout shell = new LinearLayout(this);
    shell.setOrientation(1);
    shell.setBackgroundColor(bg);
    setContentView(shell);
    shell.setOnApplyWindowInsetsListener(
        (v, insets) -> {
          if (Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets safe = insets.getInsets(WindowInsets.Type.systemBars());
            v.setPadding(safe.left, safe.top, safe.right, safe.bottom);
          } else
            v.setPadding(
                0, insets.getSystemWindowInsetTop(), 0, insets.getSystemWindowInsetBottom());
          return insets;
        });
    scroll = new ScrollView(this);
    scroll.setFillViewport(true);
    scroll.setBackgroundColor(bg);
    shell.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout root = new LinearLayout(this);
    root.setOrientation(1);
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    root.setPadding(dp(18), dp(14), dp(18), dp(18));
    scroll.addView(root);
    home = new LinearLayout(this);
    home.setOrientation(1);
    add(root, home, 0);
    LinearLayout hero = new LinearLayout(this);
    hero.setOrientation(LinearLayout.HORIZONTAL);
    hero.setGravity(Gravity.CENTER_VERTICAL);
    hero.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    add(home, hero, 0);
    LinearLayout words = new LinearLayout(this);
    words.setOrientation(1);
    words.setPadding(dp(12), dp(8), 0, dp(8));
    hero.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
    TextView eyebrow = label("SAHM   /   8.0", 12, blue);
    eyebrow.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
    add(words, eyebrow, 0);
    TextView title = label("سهم", 34, accent);
    title.setTypeface(null, Typeface.BOLD);
    add(words, title, 4);

    mascotMessage = label("جاهز لمساعدتك", 13, muted);
    add(words, mascotMessage, 5);
    mascot = new MascotView(this);
    hero.addView(mascot, new LinearLayout.LayoutParams(dp(108), dp(108)));
    mascot.setContentDescription("حركة سهم");
    mascot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    mascot.setOnClickListener(
        v -> {
          if (prefs().getBoolean("motion", true)) {
            v.animate()
                .rotation(-7)
                .scaleX(1.08f)
                .scaleY(1.08f)
                .setDuration(130)
                .withEndAction(
                    () -> v.animate().rotation(0).scaleX(1).scaleY(1).setDuration(200).start())
                .start();
            mascot.show(MascotView.SUCCESS);
            timer.postDelayed(
                () -> {
                  if (!busy) mascot.show(MascotView.IDLE);
                },
                1200);
          }
        });
    LinearLayout panel = new LinearLayout(this);
    panel.setOrientation(1);
    panel.setPadding(dp(18), dp(18), dp(18), dp(18));
    panel.setBackground(rounded(card));
    add(home, panel, 14);
    add(panel, label("رابط المنشور أو الملف", 17, ink), 0);
    link = new EditText(this);
    link.setSingleLine(true);
    link.setTextSize(14);
    link.setHint("https://...");
    link.setTextDirection(View.TEXT_DIRECTION_LTR);
    link.setInputType(17);
    link.setHintTextColor(muted);
    link.setTextColor(ink);
    add(panel, link, 6);
    LinearLayout actions = new LinearLayout(this);
    actions.setOrientation(0);
    add(panel, actions, 10);
    Button paste = button("لصق الرابط", soft, ink);
    actions.addView(paste, new LinearLayout.LayoutParams(0, -2, 1));
    paste.setOnClickListener(
        v -> {
          ClipboardManager cm = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
          if (!busy && cm.hasPrimaryClip()) {
            String pasted = cm.getPrimaryClip().getItemAt(0).coerceToText(this).toString();
            java.util.List<String> urls = SharedLinks.links(pasted);
            if (urls.size() > 1)
              new AlertDialog.Builder(this)
                  .setMessage("إضافة " + urls.size() + " روابط للقائمة؟")
                  .setPositiveButton("إضافة", (d, w) -> enqueueMany(pasted))
                  .setNegativeButton("إلغاء", null)
                  .show();
            else link.setText(extractLink(pasted));
          }
        });
    previewButton = button("معاينة", soft, blue);
    LinearLayout.LayoutParams pv = new LinearLayout.LayoutParams(0, -2, 1);
    pv.setMarginStart(dp(8));
    actions.addView(previewButton, pv);
    previewButton.setEnabled(false);
    previewButton.setOnClickListener(v -> preview());
    previewCard = new LinearLayout(this);
    previewCard.setOrientation(1);
    previewCard.setPadding(dp(12), dp(12), dp(12), dp(12));
    previewCard.setBackground(rounded(soft));
    add(panel, previewCard, 12);
    previewCard.setVisibility(View.GONE);
    thumbnail = new ImageView(this);
    thumbnail.setScaleType(ImageView.ScaleType.FIT_CENTER);
    thumbnail.setAdjustViewBounds(true);
    previewCard.addView(thumbnail, new LinearLayout.LayoutParams(-1, dp(145)));
    thumbnail.setVisibility(View.GONE);
    previewTitle = label("", 16, ink);
    previewTitle.setTypeface(null, Typeface.BOLD);
    previewTitle.setMaxLines(3);
    add(previewCard, previewTitle, 8);
    previewMeta = label("", 12, muted);
    add(previewCard, previewMeta, 5);
    selectionPane = new LinearLayout(this);
    selectionPane.setOrientation(1);
    add(previewCard, selectionPane, 4);
    add(panel, label("الجودة والصيغة", 17, ink), 18);
    quality = new Spinner(this);
    resetChoices();
    add(panel, quality, 8);
    link.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            previewCard.setVisibility(View.GONE);
            showSelection(null);
            resetChoices();
            refreshLocation();
            updateInstagramHelp("");
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    LinearLayout extra = new LinearLayout(this);
    add(panel, extra, 8);
    Button many = compact("عدة روابط", soft, ink);
    scheduleButton = compact("جدولة", soft, ink);
    equal(extra, many);
    equal(extra, scheduleButton);
    many.setOnClickListener(v -> batch());
    scheduleButton.setOnClickListener(
        v -> {
          if (scheduled == 0) scheduleNext();
          else clearTime();
        });
    download = button("تحميل الآن ↓", accent, onAccent);
    add(panel, download, 12);
    download.setEnabled(false);
    download.setOnClickListener(v -> start());
    homeLocation = label("", 12, muted);
    add(panel, homeLocation, 6);
    homeLocation.setOnClickListener(v -> selectTab(2));
    cancel = button("إلغاء التحميل", soft, ink);
    add(panel, cancel, 8);
    cancel.setVisibility(View.GONE);
    cancel.setOnClickListener(
        v -> {
          if (serviceBusy) {
            startService(
                new Intent(this, DownloadService.class).setAction(DownloadService.ACTION_CANCEL));
            cancel.setEnabled(false);
          } else {
            cancelled = true;
            stopProcess();
          }
        });
    progress = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
    progress.setMax(100);
    add(panel, progress, 16);
    status = label("جارٍ تهيئة التطبيق…", 14, muted);
    add(panel, status, 6);
    instagramHelp = new LinearLayout(this);
    instagramHelp.setOrientation(1);
    instagramHelp.setPadding(dp(10), dp(10), dp(10), dp(10));
    instagramHelp.setBackground(rounded(soft));
    add(panel, instagramHelp, 10);
    instagramHelp.setVisibility(View.GONE);
    add(
        instagramHelp,
        label(
            "إذا كان المنشور لا يتيح التنزيل من الرابط، افتحه في إنستغرام واحفظ الوسائط المتاحة ثم"
                + " استوردها هنا.",
            13,
            muted),
        0);
    Button openInstagram = button("فتح المنشور في إنستغرام", soft, accent);
    openInstagram.setTextSize(14);
    add(instagramHelp, openInstagram, 7);
    openInstagram.setOnClickListener(
        v -> {
          String url = extractLink(link.getText().toString());
          if (SharedLinks.valid(url) && SharedLinks.instagram(url)) {
            try {
              startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
            } catch (Exception e) {
              Toast.makeText(this, "تعذر فتح المنشور", Toast.LENGTH_SHORT).show();
            }
          }
        });
    Button importInstagram = button("استيراد ملف من الهاتف", blue, bg);
    importInstagram.setTextSize(14);
    add(instagramHelp, importInstagram, 6);
    importInstagram.setOnClickListener(v -> pickMedia());
    add(
        home,
        label(
            "Instagram   •   YouTube   •   Facebook   •   TikTok   •   X   •   Pinterest",
            12,
            muted),
        14);
    add(home, label("روابط ملفات مباشرة   PDF   /   ZIP   /   APK", 13, muted), 5);
    jobsPane = new LinearLayout(this);
    jobsPane.setOrientation(1);
    add(root, jobsPane, 0);
    TextView tasksTitle = label("التنزيلات", 28, ink);
    tasksTitle.setTypeface(null, Typeface.BOLD);
    add(jobsPane, tasksTitle, 8);
    counts = label("", 14, muted);
    add(jobsPane, counts, 6);
    Button newLink = compact("إضافة تنزيل  +", soft, accent);
    add(jobsPane, newLink, 12);
    newLink.setOnClickListener(
        v -> {
          selectTab(0);
          link.setText("");
          link.requestFocus();
        });
    jobCards = new LinearLayout(this);
    jobCards.setOrientation(1);
    add(jobsPane, jobCards, 2);
    status.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            String value = s.toString();
            animateState(value);
            updateInstagramHelp(value);
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    downloadsPane = new LinearLayout(this);
    downloadsPane.setOrientation(1);
    add(root, downloadsPane, 0);
    TextView heading = label("ملفاتي", 28, accent);
    heading.setTypeface(null, Typeface.BOLD);
    add(downloadsPane, heading, 8);
    LinearLayout filters = new LinearLayout(this);
    filters.setOrientation(0);
    add(downloadsPane, filters, 14);
    String[] fs = {"الكل", "فيديو", "صوت", "صور", "ملفات"};
    for (int i = 0; i < fs.length; i++) {
      final int f = i;
      Button b = button(fs[i], soft, ink);
      b.setTextSize(13);
      filters.addView(b, new LinearLayout.LayoutParams(0, -2, 1));
      b.setOnClickListener(
          v -> {
            mediaFilter = f;
            refresh();
          });
    }
    Button locked = compact("الخزنة الخاصة", soft, accent);
    add(downloadsPane, locked, 10);
    locked.setOnClickListener(v -> vault.open(null));
    Button importLocal = button("استيراد صور أو فيديوهات +", soft, ink);
    add(downloadsPane, importLocal, 12);
    importLocal.setOnClickListener(v -> pickMedia());
    fileSearch = new EditText(this);
    fileSearch.setSingleLine(true);
    fileSearch.setHint("ابحث في ملفاتي…");
    fileSearch.setTextColor(ink);
    fileSearch.setTextSize(15);
    add(downloadsPane, fileSearch, 10);
    fileStats = label("", 13, muted);
    add(downloadsPane, fileStats, 6);
    list = new LinearLayout(this);
    list.setOrientation(1);
    add(downloadsPane, list, 12);
    fileSearch.addTextChangedListener(
        new android.text.TextWatcher() {
          public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

          public void onTextChanged(CharSequence s, int start, int before, int count) {
            refresh();
          }

          public void afterTextChanged(android.text.Editable e) {}
        });
    refresh();
    settingsPane = new LinearLayout(this);
    settingsPane.setOrientation(1);
    add(root, settingsPane, 0);
    TextView settingsTitle = label("الإعدادات", 28, accent);
    settingsTitle.setTypeface(null, Typeface.BOLD);
    add(settingsPane, settingsTitle, 8);
    setupExtras();
    SharedPreferences prefs = getSharedPreferences("sahm", MODE_PRIVATE);
    Switch animation = new Switch(this);
    animation.setText("حركة الشخصية");
    animation.setTextColor(ink);
    animation.setChecked(prefs.getBoolean("motion", true));
    mascot.setMotion(animation.isChecked());
    add(settingsPane, animation, 20);
    animation.setOnCheckedChangeListener(
        (b, checked) -> {
          prefs.edit().putBoolean("motion", checked).apply();
          mascot.setMotion(checked);
        });
    Switch direct = new Switch(this);
    direct.setText("تحميل مباشر عند المشاركة");
    direct.setTextColor(ink);
    direct.setChecked(prefs.getBoolean("direct_share", true));
    add(settingsPane, direct, 20);
    add(
        settingsPane,
        label(
            "عند اختيار تحميل عبر سهم من أي منصة مدعومة، يبدأ التحميل بالجودة الافتراضية.",
            13,
            muted),
        4);
    direct.setOnCheckedChangeListener(
        (b, checked) -> {
          if (!checked) {
            prefs.edit().putBoolean("direct_share", false).apply();
            return;
          }
          new AlertDialog.Builder(this)
              .setTitle("تفعيل التحميل المباشر")
              .setMessage(
                  "عند اختيار تحميل عبر سهم، سيبدأ تنزيل الرابط مباشرة بالجودة الافتراضية. استخدمه"
                      + " فقط للمحتوى الذي يحق لك تنزيله.")
              .setPositiveButton(
                  "تفعيل", (d, w) -> prefs.edit().putBoolean("direct_share", true).apply())
              .setNegativeButton("إلغاء", (d, w) -> direct.setChecked(false))
              .setOnCancelListener(d -> direct.setChecked(false))
              .show();
        });
    add(settingsPane, label("الجودة الافتراضية للمشاركة", 15, ink), 18);
    Spinner defaultShare = new Spinner(this);
    ArrayAdapter<String> sa =
        new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, SHARE_QUALITIES);
    sa.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    defaultShare.setAdapter(sa);
    defaultShare.setSelection(Math.max(0, Math.min(3, prefs.getInt("share_quality", 0))));
    add(settingsPane, defaultShare, 6);
    defaultShare.setOnItemSelectedListener(
        new AdapterView.OnItemSelectedListener() {
          public void onItemSelected(AdapterView<?> p, View v, int pos, long id) {
            prefs.edit().putInt("share_quality", pos).apply();
          }

          public void onNothingSelected(AdapterView<?> p) {}
        });
    Button notif = button("إعدادات الإشعارات", soft, ink);
    add(settingsPane, notif, 16);
    notif.setOnClickListener(
        v -> {
          Intent i = new Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS);
          i.putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, getPackageName());
          startActivity(i);
        });
    LinearLayout locationCard = new LinearLayout(this);
    locationCard.setOrientation(1);
    locationCard.setPadding(dp(14), dp(14), dp(14), dp(14));
    locationCard.setBackground(rounded(card));
    add(settingsPane, locationCard, 20);
    add(locationCard, label("مكان حفظ التنزيلات", 17, ink), 0);
    locationText = label("", 14, muted);
    locationText.setTextIsSelectable(true);
    add(locationCard, locationText, 7);
    chooseLocation = button("اختيار مجلد الحفظ", soft, accent);
    chooseLocation.setTextSize(15);
    add(locationCard, chooseLocation, 10);
    chooseLocation.setOnClickListener(
        v -> {
          folderKey = "";
          chooseDownloadFolder();
        });
    resetLocation = button("استعادة المكان الافتراضي", soft, ink);
    resetLocation.setTextSize(13);
    add(locationCard, resetLocation, 6);
    resetLocation.setOnClickListener(v -> restoreDefaultFolder());
    refreshLocation();
    add(settingsPane, label("الإصدار " + appVersion() + " • Android ARM64", 14, blue), 12);
    add(settingsPane, label("محرك التحميل: " + EngineBootstrap.VERSION, 13, muted), 5);
    add(settingsPane, label("نزّل المحتوى المصرّح لك بحفظه فقط.", 14, muted), 12);
    Button whatsapp = button("الدعم الفني", card, accent);
    whatsapp.setTextSize(13);
    whatsapp.setMinHeight(dp(42));
    whatsapp.setMinimumHeight(dp(42));
    LinearLayout.LayoutParams supportParams = new LinearLayout.LayoutParams(-1, -2);
    supportParams.setMargins(dp(8), 0, dp(8), dp(4));
    settingsPane.addView(whatsapp, supportParams);
    whatsapp.setOnClickListener(
        v -> {
          try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/963968071675")));
          } catch (ActivityNotFoundException e) {
            Toast.makeText(this, "لم يتم العثور على تطبيق لفتح واتساب", Toast.LENGTH_SHORT).show();
          }
        });
    LinearLayout nav = new LinearLayout(this);
    nav.setOrientation(0);
    nav.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    nav.setPadding(dp(8), dp(6), dp(8), dp(6));
    nav.setBackgroundColor(card);
    shell.addView(nav, new LinearLayout.LayoutParams(-1, -2));
    String[] names = {"تحميل", "ملفاتي", "⚙  إعدادات", "المهام"};
    for (int i : new int[] {0, 3, 1, 2}) {
      final int t = i;
      tabs[i] = button(names[i], card, muted);
      tabs[i].setTextSize(13);
      tabs[i].setMinHeight(dp(48));
      nav.addView(tabs[i], new LinearLayout.LayoutParams(0, -2, 1));
      tabs[i].setOnClickListener(v -> selectTab(t));
    }
    selectTab(state == null ? 0 : state.getInt("tab", 0));
    if (state != null) {
      String text = state.getString("pendingLink", "");
      if (!text.isEmpty()) link.setText(text);
      long time = state.getLong("scheduled", 0);
      if (time > System.currentTimeMillis()) applyTime(time);
    }
    handleShared(getIntent());
    worker.execute(
        () -> {
          try {
            EngineBootstrap.initialize(getApplicationContext());
            runOnUiThread(
                () -> {
                  if (isDestroyed() || isFinishing()) return;
                  ready = true;
                  if (!DownloadService.snapshot().active && !busy) {
                    download.setEnabled(true);
                    previewButton.setEnabled(true);
                    status.setText("جاهز للتحميل");
                  }
                  syncService();
                  drainShared();
                });
          } catch (Exception e) {
            runOnUiThread(
                () ->
                    status.setText(
                        "تعذر تهيئة محرك التحميل: "
                            + DownloadErrors.describe(e, "", false, false)));
          }
        });
  }

  @Override
  protected void onStart() {
    super.onStart();
    visible = true;
    IntentFilter jf = new IntentFilter(Jobs.CHANGED);
    if (Build.VERSION.SDK_INT >= 33) registerReceiver(changes, jf, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(changes, jf);
    renderJobs();
    IntentFilter filter = new IntentFilter(DownloadService.ACTION_STATUS);
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(serviceEvents, filter, Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(serviceEvents, filter);
    refreshLocation();
    syncService();
    drainImports();
    drainShared();
  }

  @Override
  protected void onStop() {
    visible = false;
    vault.lock();
    unregisterReceiver(changes);
    unregisterReceiver(serviceEvents);
    super.onStop();
  }

  private void pickMedia() {
    if (busy) {
      Toast.makeText(this, "انتظر اكتمال العملية الحالية", Toast.LENGTH_SHORT).show();
      return;
    }
    Intent picker =
        new Intent(Intent.ACTION_OPEN_DOCUMENT)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, new String[] {"image/*", "video/*"})
            .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            .addCategory(Intent.CATEGORY_OPENABLE);
    startActivityForResult(picker, 701);
  }

  private void updateInstagramHelp(String message) {
    if (instagramHelp == null) return;
    boolean restricted =
        message.contains("تسجيل الدخول")
            || message.contains("رفضت الوصول")
            || message.contains("غير متاح")
            || message.contains("تعذر");
    instagramHelp.setVisibility(
        SharedLinks.instagram(extractLink(link.getText().toString())) && restricted
            ? View.VISIBLE
            : View.GONE);
  }

  private String appVersion() {
    try {
      return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
    } catch (Exception ignored) {
      return "8.0.0";
    }
  }

  private void toast(String message) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }

  private void refreshLocation() {
    DownloadLocation current = DownloadLocation.current(this);
    String unavailable = current.hasWritePermission(this) ? "" : " — أعد اختيار المجلد";
    if (locationText != null) locationText.setText(current.label + unavailable);
    if (homeLocation != null) {
      DownloadLocation target =
          DownloadLocation.platform(
              this, SharedLinks.source(extractLink(link.getText().toString())));
      homeLocation.setText(
          "الحفظ في "
              + target.label
              + (target.hasWritePermission(this) ? "" : " — أعد اختيار المجلد"));
    }
    if (chooseLocation != null) chooseLocation.setEnabled(!choosingFolder);
    if (resetLocation != null)
      resetLocation.setVisibility(current.isCustom() ? View.VISIBLE : View.GONE);
  }

  private void chooseDownloadFolder() {
    if (busy || DownloadService.snapshot().active) {
      toast("انتظر اكتمال العملية الحالية");
      return;
    }
    if (choosingFolder) return;
    choosingFolder = true;
    refreshLocation();
    try {
      startActivityForResult(DownloadLocation.picker(this), FOLDER_REQUEST);
    } catch (Exception e) {
      choosingFolder = false;
      refreshLocation();
      toast("تعذر فتح مدير الملفات");
    }
  }

  private void restoreDefaultFolder() {
    if (busy || DownloadService.snapshot().active || choosingFolder) {
      toast("انتظر اكتمال العملية الحالية");
      return;
    }
    if (DownloadLocation.reset(this)) {
      refreshLocation();
      refresh();
      toast("تم استعادة مجلد الحفظ الافتراضي");
    } else toast("تعذر حفظ الإعدادات");
  }

  @Override
  protected void onSaveInstanceState(Bundle out) {
    out.putBoolean("choosingFolder", choosingFolder);
    out.putString("folderKey", folderKey);
    out.putInt("tab", currentTab);
    out.putString("pendingLink", link.getText().toString());
    out.putLong("scheduled", scheduled);
    super.onSaveInstanceState(out);
  }

  @Override
  protected void onActivityResult(int requestCode, int resultCode, Intent data) {
    super.onActivityResult(requestCode, resultCode, data);
    if (requestCode == FOLDER_REQUEST) {
      if (resultCode != RESULT_OK || data == null || data.getData() == null) {
        choosingFolder = false;
        refreshLocation();
        drainImports();
        drainShared();
        return;
      }
      Uri tree = data.getData();
      int granted = data.getFlags();
      filesWorker.execute(
          () -> {
            String error = null;
            try {
              DownloadLocation.select(getApplicationContext(), tree, granted, folderKey);
            } catch (Exception e) {
              error = "تعذر حفظ صلاحية هذا المجلد. اختر مجلداً آخر.";
            }
            final String message = error;
            runOnUiThread(
                () -> {
                  if (isDestroyed()) return;
                  choosingFolder = false;
                  refreshLocation();
                  refresh();
                  toast(message == null ? "تم حفظ مكان التنزيلات" : message);
                  drainImports();
                  drainShared();
                });
          });
      return;
    }
    if (requestCode == 701 && resultCode == RESULT_OK && data != null)
      queueImport(MediaImport.selected(data));
  }

  private void queueImport(ArrayList<Uri> files) {
    for (Uri u : files)
      if (pendingImport.size() < 20 && !pendingImport.contains(u)) pendingImport.add(u);
    drainImports();
  }

  private void drainImports() {
    if (!visible
        || busy
        || sharingDialog
        || choosingFolder
        || pendingImport.isEmpty()
        || DownloadService.snapshot().active) return;
    ArrayList<Uri> files = new ArrayList<>(pendingImport);
    pendingImport.clear();
    try {
      if (MediaImport.begin(this, files)) {
        selectTab(0);
        busy = true;
        serviceBusy = true;
        download.setEnabled(false);
        previewButton.setEnabled(false);
        link.setEnabled(false);
        quality.setEnabled(false);
        cancel.setVisibility(View.VISIBLE);
        cancel.setEnabled(true);
        progress.setIndeterminate(true);
        status.setText("جارٍ استيراد الملفات…");
        mascot.setProgress(-1);
      }
    } catch (Exception e) {
      Toast.makeText(this, "تعذر استيراد الملفات", Toast.LENGTH_SHORT).show();
    }
  }

  private void syncService() {
    DownloadService.State s = DownloadService.snapshot();
    if (s.active) {
      serviceBusy = true;
      busy = true;
      download.setEnabled(false);
      previewButton.setEnabled(false);
      link.setEnabled(false);
      quality.setEnabled(false);
      cancel.setVisibility(View.VISIBLE);
      cancel.setEnabled(!s.message.contains("الإلغاء") && !s.message.contains("الإيقاف"));
      progress.setIndeterminate(s.progress < 0);
      if (s.progress >= 0) progress.setProgress(s.progress);
      mascot.setProgress(s.progress);
      status.setText(s.message);
    } else if (serviceBusy) {
      serviceBusy = false;
      progress.setIndeterminate(false);
      progress.setProgress(s.progress);
      status.setText(s.message);
      if (s.progress == 100) refresh();
      endWork();
    } else if (!busy && !s.message.isEmpty()) {
      status.setText(s.message);
      progress.setProgress(s.progress);
      mascot.setProgress(s.progress);
    }
  }

  private void selectTab(int position) {
    currentTab = position;
    jobsPane.setVisibility(position == 3 ? View.VISIBLE : View.GONE);
    if (position == 3) renderJobs();
    home.setVisibility(position == 0 ? View.VISIBLE : View.GONE);
    downloadsPane.setVisibility(position == 1 ? View.VISIBLE : View.GONE);
    settingsPane.setVisibility(position == 2 ? View.VISIBLE : View.GONE);
    for (int i = 0; i < tabs.length; i++) {
      tabs[i].setBackground(rounded(i == position ? soft : card));
      tabs[i].setTextColor(i == position ? accent : muted);
      tabs[i].setTypeface(null, i == position ? Typeface.BOLD : Typeface.NORMAL);
    }
    if (position == 1) refresh();
    scroll.smoothScrollTo(0, 0);
  }

  private String extractLink(String text) {
    String extracted = SharedLinks.extract(text);
    return extracted.isEmpty() ? text.trim() : extracted;
  }

  @Override
  protected void onNewIntent(Intent intent) {
    super.onNewIntent(intent);
    setIntent(intent);
    handleShared(intent);
  }

  private void handleShared(Intent intent) {
    if (Jobs.CHANGED.equals(intent.getAction())) {
      intent.setAction(null);
      selectTab(3);
      return;
    }
    if (DownloadService.ACTION_IMPORT.equals(intent.getAction())) {
      ArrayList<Uri> files = MediaImport.selected(intent);
      intent.setAction(null);
      queueImport(files);
      return;
    }
    String raw = intent.getStringExtra(SHARED_LINK);
    if (raw == null) return;
    intent.removeExtra(SHARED_LINK);
    String url = SharedLinks.extract(raw);
    if (url.isEmpty()) return;
    if (sharedQueue.size() >= 5) {
      Toast.makeText(this, "قائمة الانتظار ممتلئة", Toast.LENGTH_SHORT).show();
      return;
    }
    sharedQueue.addLast(url);
    if (busy || sharingDialog)
      Toast.makeText(this, "أضيف الرابط إلى قائمة الانتظار", Toast.LENGTH_SHORT).show();
    drainShared();
  }

  private void drainShared() {
    if (!visible || !ready || busy || sharingDialog || choosingFolder || sharedQueue.isEmpty())
      return;
    String url = sharedQueue.removeFirst();
    selectTab(0);
    link.setText(url);
    resetChoices();
    SharedPreferences p = getSharedPreferences("sahm", MODE_PRIVATE);
    int preferred =
        SharedLinks.instagram(url) || SharedLinks.facebook(url) || SharedLinks.direct(url)
            ? quality.getSelectedItemPosition()
            : Math.max(0, Math.min(3, p.getInt("share_quality", 0)));
    quality.setSelection(preferred);
    if (p.getBoolean("direct_share", true) && !SharedLinks.direct(url)) {
      clearTime();
      start();
      return;
    }
    String[] opts = choices.stream().map(VideoPreview.Choice::display).toArray(String[]::new);
    sharingDialog = true;
    final int[] selected = {preferred};
    AlertDialog dialog =
        new AlertDialog.Builder(this)
            .setTitle("تحميل عبر سهم")
            .setSingleChoiceItems(opts, preferred, (d, w) -> selected[0] = w)
            .setPositiveButton(
                "تحميل الآن",
                (d, w) -> {
                  quality.setSelection(selected[0]);
                  start();
                })
            .setNeutralButton("معاينة", (d, w) -> preview())
            .setNegativeButton("إلغاء", null)
            .create();
    dialog.setOnDismissListener(
        d -> {
          sharingDialog = false;
          drainShared();
        });
    dialog.show();
  }

  private void setChoices(ArrayList<VideoPreview.Choice> values) {
    setChoices(values, false);
  }

  private void setChoices(ArrayList<VideoPreview.Choice> values, boolean resolved) {
    choices.clear();
    choices.addAll(values);
    String url = link == null ? "" : extractLink(link.getText().toString());
    boolean ig = SharedLinks.instagram(url), fb = SharedLinks.facebook(url);
    if (SharedLinks.direct(url)) {
      choices.clear();
      choices.add(new VideoPreview.Choice(-5, false, 0));
    }
    if (ig) {
      if (!choices.stream().anyMatch(c -> c.height == -2))
        choices.add(new VideoPreview.Choice(-2, false, 0));
      if (!resolved && !choices.stream().anyMatch(c -> c.height == -1))
        choices.add(new VideoPreview.Choice(-1, false, 0));
      if (!resolved && !choices.stream().anyMatch(c -> c.height == InstagramRoute.ALL_IMAGES))
        choices.add(new VideoPreview.Choice(InstagramRoute.ALL_IMAGES, false, 0));
      choices.sort(
          java.util.Comparator.comparingInt(
              c ->
                  c.height == -2
                      ? 0
                      : c.height == -1
                          ? 1
                          : c.height == InstagramRoute.ALL_IMAGES
                              ? 2
                              : c.height == FormatPolicy.AUTO_VIDEO ? 3 : 4));
    }
    ArrayList<String> labels = new ArrayList<>();
    for (VideoPreview.Choice choice : choices)
      labels.add(
          choice.height == -2 && resolved && !checked.isEmpty()
              ? "تنزيل العناصر المحددة"
              : choice.display());
    ArrayAdapter<String> a = new ArrayAdapter<>(this, android.R.layout.simple_spinner_item, labels);
    a.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
    quality.setAdapter(a);
    int preferred = 0;
    for (int i = 0; i < choices.size(); i++)
      if (choices.get(i).height == (ig ? -2 : fb ? FormatPolicy.AUTO_VIDEO : 720)) {
        preferred = i;
        break;
      }
    quality.setSelection(preferred);
  }

  private void resetChoices() {
    ArrayList<VideoPreview.Choice> defaults = new ArrayList<>();
    defaults.add(new VideoPreview.Choice(720, false, 0));
    defaults.add(new VideoPreview.Choice(1080, false, 0));
    defaults.add(new VideoPreview.Choice(360, false, 0));
    defaults.add(new VideoPreview.Choice(0, true, 0));
    defaults.add(new VideoPreview.Choice(FormatPolicy.AUTO_VIDEO, false, 0));
    setChoices(defaults);
  }

  private String beginWork(String message) {
    busy = true;
    cancelled = false;
    timedOut = false;
    hasProgress = false;
    activeProcess = UUID.randomUUID().toString();
    download.setEnabled(false);
    previewButton.setEnabled(false);
    link.setEnabled(false);
    quality.setEnabled(false);
    cancel.setEnabled(true);
    cancel.setVisibility(View.VISIBLE);
    progress.setProgress(0);
    progress.setIndeterminate(true);
    status.setText(message);
    timer.postDelayed(checkTimeout, 90000);
    mascot.setProgress(-1);
    return activeProcess;
  }

  private void endWork() {
    timer.removeCallbacks(checkTimeout);
    progress.setIndeterminate(false);
    busy = false;
    activeProcess = null;
    cancel.setVisibility(View.GONE);
    download.setEnabled(ready);
    previewButton.setEnabled(ready);
    link.setEnabled(true);
    quality.setEnabled(true);
    mascot.setProgress(progress.getProgress() == 100 ? 100 : 0);
    drainImports();
    drainShared();
  }

  private VideoPreview readPreview(String url, String process) throws Exception {
    if (SharedLinks.direct(url)) {
      ArrayList<VideoPreview.Choice> ch = new ArrayList<>();
      ch.add(new VideoPreview.Choice(-5, false, 0));
      return new VideoPreview(FileTransfer.fileName(url), Uri.parse(url).getHost(), "", null, ch);
    }
    InstagramPhoto.Info publicInfo = null;
    if (SharedLinks.instagram(url)) {
      publicInfo = InstagramPhoto.inspect(url);
      if (cancelled || timedOut) throw new IOException("Cancelled");
      InstagramRoute.Kind route = publicInfo.route(-2, false);
      if (publicInfo.carousel
          || route == InstagramRoute.Kind.IMAGE
          || route == InstagramRoute.Kind.ALBUM) {
        VideoPreview p = VideoPreview.fromPhoto(publicInfo);
        p.instagram = publicInfo;
        return p;
      }
      if (route == InstagramRoute.Kind.VIDEO) {
        VideoPreview p = VideoPreview.fromPublicVideo(publicInfo);
        p.instagram = publicInfo;
        return p;
      }
      if (route == InstagramRoute.Kind.UNAVAILABLE)
        throw new IOException("المحتوى العام المطلوب غير متاح");
    }
    YoutubeDLRequest req = new YoutubeDLRequest(url);
    req.addOption("--no-playlist");
    req.addOption("--dump-single-json");
    req.addOption("--skip-download");
    req.addOption("--no-warnings");
    req.addOption("--socket-timeout", "25");
    req.addOption("--retries", "1");
    if (cancelled || timedOut) throw new IOException("Cancelled");
    try {
      VideoPreview v =
          VideoPreview.parse(
              YoutubeDL.getInstance()
                  .execute(req, process, (p, eta, line) -> Unit.INSTANCE)
                  .getOut());
      v.instagram = publicInfo;
      return v;
    } catch (Exception error) {
      if (publicInfo != null
          && !cancelled
          && !timedOut
          && publicInfo.canFallback(-2, false, error, ""))
        return VideoPreview.fromPhoto(publicInfo);
      throw error;
    }
  }

  private void preview() {
    if (!ready || busy) return;
    String url = extractLink(link.getText().toString());
    if (!valid(url)) {
      link.setError("أدخل رابطاً صحيحاً من منصة مدعومة");
      return;
    }
    final String process = beginWork("جارٍ قراءة معلومات المنشور…");
    worker.execute(
        () -> {
          try {
            VideoPreview info = readPreview(url, process);
            if (cancelled || timedOut) throw new IOException("Cancelled");
            runOnUiThread(
                () -> {
                  if (isDestroyed() || isFinishing()) return;
                  previewTitle.setText(info.title);
                  previewMeta.setText(
                      info.author + (info.duration.isEmpty() ? "" : "  •  " + info.duration));
                  thumbnail.setImageBitmap(info.thumbnail);
                  thumbnail.setVisibility(info.thumbnail != null ? View.VISIBLE : View.GONE);
                  previewCard.setVisibility(View.VISIBLE);
                  showSelection(info.instagram);
                  setChoices(info.choices, true);
                  status.setText("المعاينة جاهزة — اختر الصيغة");
                });
          } catch (Exception e) {
            runOnUiThread(() -> status.setText(errorText(e, "")));
          } finally {
            runOnUiThread(this::endWork);
          }
        });
  }

  private void animateState(String message) {
    int state = MascotView.IDLE;
    String phrase = "جاهز لمساعدتك";
    if (message.contains("تم الحفظ")) {
      state = MascotView.SUCCESS;
      phrase = "تمّ التحميل!";
    } else if (message.contains("تعذر")
        || message.contains("انتهت")
        || message.contains("غير متاح")
        || message.contains("رفضت")
        || message.contains("يتطلب")) {
      state = MascotView.ERROR;
      phrase = "خلينا نجرب تاني";
    } else if (message.contains("التحميل…")
        || message.contains("تجهيز الملف")
        || message.contains("تحويل الفيديو")
        || message.contains("استيراد الملفات")) {
      state = MascotView.WORKING;
      phrase = "عم جهز ملفك";
    } else if (message.contains("الاتصال") || message.contains("قراءة معلومات")) {
      state = MascotView.CHECKING;
      phrase = "عم إفحص الرابط";
    }
    mascot.show(state);
    mascotMessage.setText(phrase);
  }

  private boolean valid(String raw) {
    return SharedLinks.valid(raw);
  }

  private void stopProcess() {
    String id = activeProcess;
    cancel.setEnabled(false);
    status.setText(timedOut ? "انتهت مهلة فحص الرابط، جارٍ الإيقاف…" : "جارٍ الإلغاء…");
    if (id != null)
      new Thread(
              () -> {
                try {
                  YoutubeDL.getInstance().destroyProcessById(id);
                } catch (Exception ignored) {
                }
              })
          .start();
  }

  private String errorText(Exception e, String lastError) {
    return DownloadErrors.describe(e, lastError, cancelled, timedOut);
  }

  private boolean light;
  private Vault vault;
  private int ink, soft, blue, border, onAccent;
  private LinearLayout jobsPane, jobCards, selectionPane;
  private Button scheduleButton;
  private TextView counts;
  private final java.util.Map<String, TaskCard> cards = new java.util.LinkedHashMap<>();
  private final java.util.ArrayList<CheckBox> checked = new java.util.ArrayList<>();
  private final ExecutorService thumbs = Executors.newFixedThreadPool(3);
  private int currentTab = 0;
  private volatile int previewGeneration;
  private long scheduled;
  private String folderKey = "";
  private final BroadcastReceiver changes =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent i) {
          if (visible) renderJobs();
        }
      };

  private SharedPreferences prefs() {
    return getSharedPreferences("sahm", MODE_PRIVATE);
  }

  private void palette() {
    light = prefs().getBoolean("light", false);
    if (light) setTheme(R.style.SahmLight);
    bg = light ? 0xfff0f4f3 : 0xff0c1118;
    card = light ? 0xffffffff : 0xff171e29;
    accent = light ? 0xff12634d : 0xffb7f94c;
    onAccent = light ? Color.WHITE : 0xff10190b;
    muted = light ? 0xff4c605e : 0xffb3c1d0;
    soft = light ? 0xffe3edeb : 0xff253143;
    ink = light ? 0xff132d2b : 0xfff6f9ff;
    blue = light ? 0xff3c50a8 : 0xffacb9ff;
    border = light ? 0xffd3e0df : 0xff2d3b50;
  }

  private Button compact(String name, int surface, int foreground) {
    Button b = button(name, surface, foreground);
    b.setMinHeight(dp(44));
    b.setMinimumHeight(dp(44));
    b.setTextSize(14);
    return b;
  }

  private void equal(LinearLayout box, View v) {
    LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
    if (box.getChildCount() > 0) params.setMarginStart(dp(6));
    box.addView(v, params);
  }

  private LinearLayout block(LinearLayout root) {
    LinearLayout box = new LinearLayout(this);
    box.setOrientation(1);
    box.setBackground(rounded(card));
    box.setPadding(dp(14), dp(14), dp(14), dp(14));
    add(root, box, 12);
    return box;
  }

  private void toggle(
      LinearLayout pane,
      String title,
      String key,
      boolean initial,
      java.util.function.Consumer<Boolean> change) {
    Switch s = new Switch(this);
    s.setText(title);
    s.setTextColor(ink);
    s.setMinHeight(dp(46));
    s.setChecked(prefs().getBoolean(key, initial));
    add(pane, s, 4);
    s.setOnCheckedChangeListener(
        (b, on) -> {
          prefs().edit().putBoolean(key, on).apply();
          change.accept(on);
        });
  }

  private void notifyPermission() {
    if (Build.VERSION.SDK_INT >= 33
        && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)
            != android.content.pm.PackageManager.PERMISSION_GRANTED
        && !prefs().getBoolean("notification_asked", false)) {
      prefs().edit().putBoolean("notification_asked", true).apply();
      requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 601);
    }
  }

  private void setupExtras() {
    LinearLayout options = block(settingsPane);
    toggle(options, "الوضع الفاتح", "light", false, on -> recreate());
    toggle(options, "التنزيل عبر Wi-Fi فقط للمهام الجديدة", "wifi", false, on -> {});
    toggle(
        options,
        "إشعارات تحديثات سهم",
        "updates",
        true,
        on -> {
          Updates.schedule(this, on);
          if (on) notifyPermission();
        });
    Button check = compact("التحقق من التحديثات", soft, ink);
    add(options, check, 6);
    check.setOnClickListener(v -> Updates.manual(this));
    Button bySource = compact("مجلد خاص لكل منصة", soft, ink);
    add(options, bySource, 8);
    bySource.setOnClickListener(
        v -> {
          String[] names = SharedLinks.SOURCES.clone();
          for (int i = 0; i < names.length; i++) {
            String k = names[i];
            names[i] =
                (k.equals("Files") ? "ملفات مباشرة" : k)
                    + " • "
                    + (DownloadLocation.overridden(this, k)
                        ? DownloadLocation.platform(this, k).label
                        : "المجلد العام");
          }
          new AlertDialog.Builder(this)
              .setTitle("اختيار المنصة")
              .setItems(
                  names,
                  (d, i) -> {
                    String k = SharedLinks.SOURCES[i];
                    new AlertDialog.Builder(this)
                        .setTitle(k)
                        .setMessage(DownloadLocation.platform(this, k).label)
                        .setPositiveButton(
                            "تغيير المجلد",
                            (v1, w) -> {
                              folderKey = k;
                              chooseDownloadFolder();
                            })
                        .setNeutralButton(
                            "استخدام العام",
                            (v1, w) -> {
                              DownloadLocation.inherit(this, k);
                              refreshLocation();
                            })
                        .setNegativeButton("إلغاء", null)
                        .show();
                  })
              .show();
        });
    Updates.schedule(this, prefs().getBoolean("updates", true));
  }

  private final class TaskCard {
    final LinearLayout box;
    final TextView title, info;
    final ProgressBar bar;
    final Button pause, remove;
    String state = "";

    TaskCard(Jobs j) {
      box = block(jobCards);
      title = label("", 16, ink);
      title.setTypeface(null, Typeface.BOLD);
      title.setMaxLines(2);
      title.setEllipsize(android.text.TextUtils.TruncateAt.END);
      add(box, title, 0);
      bar = new ProgressBar(MainActivity.this, null, android.R.attr.progressBarStyleHorizontal);
      bar.setMax(100);
      add(box, bar, 8);
      info = label("", 13, muted);
      info.setTextIsSelectable(true);
      add(box, info, 6);
      LinearLayout row = new LinearLayout(MainActivity.this);
      add(box, row, 10);
      pause = compact("", soft, ink);
      remove = compact("إلغاء", soft, ink);
      equal(row, pause);
      equal(row, remove);
      pause.setOnClickListener(
          v -> {
            if (Jobs.DONE.equals(state)) {
              selectTab(1);
              return;
            }
            Jobs.action(
                MainActivity.this,
                j.id,
                Jobs.ERROR.equals(state) || Jobs.PAUSE.equals(state) ? "resume" : "pause");
          });
      remove.setOnClickListener(
          v -> {
            if (Jobs.DONE.equals(state)) {
              Jobs.action(MainActivity.this, j.id, "remove");
              return;
            }
            new AlertDialog.Builder(MainActivity.this)
                .setTitle("إلغاء التنزيل؟")
                .setMessage("سيُحذف الجزء المؤقت من هذه المهمة فقط.")
                .setNegativeButton("رجوع", null)
                .setPositiveButton(
                    "إلغاء التنزيل", (d, w) -> Jobs.action(MainActivity.this, j.id, "remove"))
                .show();
          });
    }

    void update(Jobs j) {
      String name = Uri.parse(j.link).getLastPathSegment();
      if ("YouTube".equals(SharedLinks.source(j.link)) && "watch".equals(name))
        name = Uri.parse(j.link).getQueryParameter("v");
      title.setText(
          SharedLinks.source(j.link)
              + "  /  "
              + (name == null ? "" : name)
              + (j.wifi ? "   • Wi-Fi" : ""));
      state = j.state;
      boolean done = Jobs.DONE.equals(state),
          paused = Jobs.PAUSE.equals(state),
          failed = Jobs.ERROR.equals(state);
      bar.setIndeterminate(j.progress < 0 && Jobs.RUN.equals(state));
      bar.setProgress(Math.max(j.progress, 0));
      bar.setVisibility(done || failed ? View.GONE : View.VISIBLE);
      String detail = j.detail;
      if (Jobs.WAIT.equals(state)
          && j.when <= System.currentTimeMillis()
          && !Jobs.connected(MainActivity.this, j.wifi))
        detail = j.wifi ? "بانتظار Wi-Fi" : "بانتظار الإنترنت";
      info.setText(detail);
      info.setTextColor(done ? accent : failed ? (light ? 0xffad352a : 0xffffa5a0) : muted);
      pause.setText(
          done ? "ملفاتي" : paused ? "استئناف" : failed ? "إعادة المحاولة" : "إيقاف مؤقت");
      remove.setText(done ? "مسح من السجل" : "إلغاء");
      boolean saving = detail.startsWith("جارٍ الحفظ");
      pause.setEnabled(!saving);
      remove.setEnabled(!saving);
    }
  }

  private void renderJobs() {
    if (jobCards == null) return;
    java.util.List<Jobs> jobs = Jobs.list(this);
    int active = 0;
    boolean changed = false;
    java.util.HashSet<String> keys = new java.util.HashSet<>();
    for (Jobs j : jobs) {
      if (!Jobs.DONE.equals(j.state) && !Jobs.ERROR.equals(j.state)) active++;
      keys.add(j.id);
      TaskCard item = cards.get(j.id);
      if (item == null) {
        item = new TaskCard(j);
        cards.put(j.id, item);
      }
      if (!item.state.isEmpty() && !item.state.equals(j.state) && Jobs.DONE.equals(j.state))
        changed = true;
      item.update(j);
    }
    for (String key : new java.util.ArrayList<>(cards.keySet()))
      if (!keys.contains(key)) jobCards.removeView(cards.remove(key).box);
    jobs.sort(
        java.util.Comparator.comparingInt(
            j -> Jobs.RUN.equals(j.state) ? 0 : Jobs.DONE.equals(j.state) ? 2 : 1));
    for (int i = 0; i < jobs.size(); i++) {
      View v = cards.get(jobs.get(i).id).box;
      if (jobCards.indexOfChild(v) != i) {
        jobCards.removeView(v);
        jobCards.addView(v, i);
      }
    }
    counts.setText(
        jobs.isEmpty()
            ? "ما في تنزيلات بعد"
            : active + " قيد التنفيذ أو الانتظار • " + jobs.size() + " في السجل");
    tabs[3].setText(active > 0 ? "المهام (" + active + ")" : "المهام");
    if (changed && currentTab == 1) refresh();
    if (!busy && !jobs.isEmpty()) {
      Jobs top = jobs.get(0);
      if (Jobs.RUN.equals(top.state)) {
        mascot.show(MascotView.WORKING);
        mascot.setProgress(top.progress);
        mascotMessage.setText("جارٍ التنزيل • " + active);
      } else if (changed) {
        mascot.show(MascotView.SUCCESS);
        mascot.setProgress(100);
        mascotMessage.setText("تمّ الحفظ");
      } else if (Jobs.ERROR.equals(top.state)) {
        mascot.show(MascotView.ERROR);
        mascot.setProgress(0);
        mascotMessage.setText("راجع تفاصيل المهمة");
      }
    }
  }

  private void scheduleNext() {
    java.util.Calendar date = java.util.Calendar.getInstance();
    new TimePickerDialog(
            this,
            (v, h, m) -> {
              date.set(java.util.Calendar.HOUR_OF_DAY, h);
              date.set(java.util.Calendar.MINUTE, m);
              date.set(java.util.Calendar.SECOND, 0);
              date.set(java.util.Calendar.MILLISECOND, 0);
              if (date.getTimeInMillis() <= System.currentTimeMillis())
                date.add(java.util.Calendar.DAY_OF_MONTH, 1);
              applyTime(date.getTimeInMillis());
            },
            date.get(java.util.Calendar.HOUR_OF_DAY),
            date.get(java.util.Calendar.MINUTE),
            true)
        .show();
  }

  private void applyTime(long time) {
    scheduled = time;
    scheduleButton.setText(
        "إلغاء الجدولة • "
            + new java.text.SimpleDateFormat("dd/MM HH:mm", java.util.Locale.US)
                .format(new java.util.Date(time)));
    download.setText("جدولة التنزيل");
  }

  private void clearTime() {
    scheduled = 0;
    scheduleButton.setText("جدولة");
    download.setText("تحميل الآن ↓");
  }

  private void batch() {
    EditText urls = new EditText(this);
    urls.setHint("ألصق عدة روابط هنا");
    urls.setMinLines(4);
    urls.setMaxLines(9);
    urls.setTextDirection(View.TEXT_DIRECTION_LTR);
    new AlertDialog.Builder(this)
        .setTitle("تنزيل عدة روابط • تلقائي")
        .setView(urls)
        .setNegativeButton("إلغاء", null)
        .setPositiveButton(
            scheduled > 0 ? "جدولة الكل" : "إضافة الكل",
            (d, w) -> enqueueMany(urls.getText().toString()))
        .show();
  }

  private void enqueueMany(String input) {
    java.util.List<String> urls = SharedLinks.links(input);
    if (urls.isEmpty()) {
      toast("ما لقيت روابط مدعومة");
      return;
    }
    if (urls.size() > 50) {
      toast("أضف حتى 50 رابطاً في الدفعة");
      return;
    }
    int count = 0;
    for (String u : urls) {
      int h = SharedLinks.direct(u) ? -5 : SharedLinks.instagram(u) ? -2 : -3;
      if (Jobs.duplicate(this, u, h, false, "") != null) continue;
      try {
        Jobs.add(this, u, h, false, "", scheduled, prefs().getBoolean("wifi", false));
        count++;
      } catch (Exception ignored) {
      }
    }
    toast("أُضيف " + count + " • مكرر أو متعذر " + (urls.size() - count));
    afterEnqueue();
  }

  private void afterEnqueue() {
    clearTime();
    notifyPermission();
    selectTab(3);
    renderJobs();
    timer.post(this::drainShared);
  }

  private void enqueue(String url, VideoPreview.Choice choice, String selection) {
    try {
      Jobs.add(
          this,
          url,
          choice.height,
          choice.audio,
          selection,
          scheduled,
          prefs().getBoolean("wifi", false));
      afterEnqueue();
    } catch (Exception e) {
      toast("تعذر إضافة المهمة");
    }
  }

  private void start() {
    if (!ready || busy || choosingFolder) return;
    if (SharedLinks.links(link.getText().toString()).size() > 1) {
      enqueueMany(link.getText().toString());
      return;
    }
    String url = extractLink(link.getText().toString());
    if (!valid(url)) {
      link.setError("أدخل رابط منصة مدعومة أو رابط ملف PDF أو APK أو ZIP");
      return;
    }
    int index = quality.getSelectedItemPosition();
    if (index < 0 || index >= choices.size()) return;
    VideoPreview.Choice choice = choices.get(index);
    java.util.List<String> pick = new java.util.ArrayList<>();
    if (!checked.isEmpty() && choice.height == -2) {
      for (int i = 0; i < checked.size(); i++) if (checked.get(i).isChecked()) pick.add("" + i);
      if (pick.isEmpty()) {
        toast("حدّد صورة أو فيديو");
        return;
      }
    }
    final String selection =
        pick.size() == checked.size() && PublicImageSelection.fromPost(url) == 1
            ? ""
            : String.join(",", pick);
    Jobs duplicate = Jobs.duplicate(this, url, choice.height, choice.audio, selection);
    if (duplicate != null) {
      if (Jobs.DONE.equals(duplicate.state)) {
        new AlertDialog.Builder(this)
            .setTitle("تم تنزيله سابقاً")
            .setMessage("تريد تنزيل نسخة إضافية؟")
            .setPositiveButton("تنزيل نسخة", (d, w) -> enqueue(url, choice, selection))
            .setNegativeButton("ملفاتي", (d, w) -> selectTab(1))
            .show();
      } else {
        toast("موجود في قائمة المهام");
        selectTab(3);
      }
      return;
    }
    enqueue(url, choice, selection);
  }

  private void showSelection(InstagramPhoto.Info info) {
    selectionPane.removeAllViews();
    checked.clear();
    int gen = ++previewGeneration;
    if (info == null) return;
    if (!info.caption.isEmpty()) {
      Button copy = compact("نسخ الوصف والهاشتاغات", card, ink);
      add(selectionPane, copy, 8);
      copy.setOnClickListener(
          v -> {
            getSystemService(ClipboardManager.class)
                .setPrimaryClip(ClipData.newPlainText("Instagram", info.caption));
            toast("تم نسخ الوصف");
          });
    }
    if (!info.carousel) return;
    thumbnail.setVisibility(View.GONE);
    Button select = compact("تحديد الكل / إلغاء التحديد", card, ink);
    add(selectionPane, select, 8);
    select.setOnClickListener(
        v -> {
          boolean all = checked.stream().allMatch(CheckBox::isChecked);
          for (CheckBox b : checked) b.setChecked(!all);
          quality.setSelection(0);
        });
    LinearLayout row = null;
    for (int i = 0; i < info.itemCount; i++) {
      final int ix = i;
      boolean video = info.isClip(i);
      if (i % 2 == 0) {
        row = new LinearLayout(this);
        add(selectionPane, row, 8);
      }
      LinearLayout item = new LinearLayout(this);
      item.setOrientation(1);
      item.setBackground(rounded(card));
      equal(row, item);
      ImageView img = new ImageView(this);
      img.setScaleType(ImageView.ScaleType.FIT_CENTER);
      item.addView(img, new LinearLayout.LayoutParams(-1, dp(124)));
      CheckBox tick = new CheckBox(this);
      tick.setTextColor(ink);
      tick.setTextSize(13);
      tick.setText((video ? "فيديو " : "صورة ") + (i + 1));
      tick.setChecked(info.requestedIndex == 1 || info.requestedIndex == i + 1);
      checked.add(tick);
      add(item, tick, 1);
      tick.setOnCheckedChangeListener((v, on) -> quality.setSelection(0));
      img.setOnClickListener(v -> tick.toggle());
      String url = info.thumbnail(i);
      if (url != null)
        thumbs.execute(
            () -> {
              if (previewGeneration != gen || isDestroyed()) return;
              android.graphics.Bitmap b = VideoPreview.thumbnail(url);
              runOnUiThread(
                  () -> {
                    if (previewGeneration == gen && !isDestroyed() && b != null)
                      img.setImageBitmap(b);
                  });
            });
    }
    if (info.itemCount % 2 != 0) equal(row, new Space(this));
  }

  private void startConversion(Uri uri) {
    if (busy || choosingFolder || DownloadService.snapshot().active) {
      Toast.makeText(this, "انتظر اكتمال العملية الحالية", Toast.LENGTH_SHORT).show();
      return;
    }
    try {
      Intent i =
          new Intent(this, DownloadService.class)
              .setAction(DownloadService.ACTION_CONVERT)
              .setData(uri);
      i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
      startForegroundService(i);
      selectTab(0);
      busy = true;
      serviceBusy = true;
      download.setEnabled(false);
      previewButton.setEnabled(false);
      link.setEnabled(false);
      quality.setEnabled(false);
      cancel.setVisibility(View.VISIBLE);
      cancel.setEnabled(true);
      progress.setIndeterminate(true);
      status.setText("جارٍ تحويل الفيديو إلى MP3…");
      mascot.setProgress(-1);
    } catch (Exception e) {
      Toast.makeText(this, "تعذر بدء التحويل", Toast.LENGTH_SHORT).show();
    }
  }

  private void fileActions(DownloadStorage.Entry entry) {
    Uri u = entry.uri;
    String filename = entry.name, type = entry.mime;
    boolean video = type.startsWith("video/");
    String[] options =
        video
            ? new String[] {"تحويل إلى MP3", "إعادة تسمية", "حذف الملف", "قفل بالبصمة"}
            : new String[] {"إعادة تسمية", "حذف الملف", "قفل بالبصمة"};
    new AlertDialog.Builder(this)
        .setTitle(filename)
        .setItems(
            options,
            (d, index) -> {
              if (index == options.length - 1) {
                vault.open(entry);
                return;
              }
              if (video && index == 0) {
                new AlertDialog.Builder(this)
                    .setTitle("تحويل الفيديو إلى MP3")
                    .setMessage("سيتم حفظ نسخة صوتية جديدة دون تغيير الفيديو الأصلي.")
                    .setPositiveButton("تحويل", (a, b) -> startConversion(u))
                    .setNegativeButton("إلغاء", null)
                    .show();
                return;
              }
              if (index == (video ? 1 : 0)) {
                EditText input = new EditText(this);
                int dot = filename.lastIndexOf('.');
                String suffix = dot > 0 ? filename.substring(dot) : "";
                input.setText(dot > 0 ? filename.substring(0, dot) : filename);
                new AlertDialog.Builder(this)
                    .setTitle("إعادة تسمية الملف")
                    .setView(input)
                    .setPositiveButton(
                        "حفظ",
                        (a, b) -> {
                          String n =
                              input
                                  .getText()
                                  .toString()
                                  .trim()
                                  .replaceAll("[^\\p{L}\\p{N}._ -]", "_");
                          if (n.isEmpty() || n.startsWith(".")) return;
                          filesWorker.execute(
                              () -> {
                                boolean ok = false;
                                try {
                                  ok = DownloadStorage.rename(this, entry, n + suffix);
                                } catch (Exception ignored) {
                                }
                                final boolean renamed = ok;
                                runOnUiThread(
                                    () -> {
                                      if (isDestroyed()) return;
                                      if (renamed) refresh();
                                      else toast("تعذر إعادة التسمية");
                                    });
                              });
                        })
                    .setNegativeButton("إلغاء", null)
                    .show();
              } else
                new AlertDialog.Builder(this)
                    .setTitle("حذف الملف؟")
                    .setMessage("سيتم حذف " + filename + " من الهاتف نهائياً.")
                    .setPositiveButton(
                        "حذف",
                        (a, b) -> {
                          filesWorker.execute(
                              () -> {
                                boolean ok = false;
                                try {
                                  ok = DownloadStorage.delete(this, entry);
                                } catch (Exception ignored) {
                                }
                                final boolean removed = ok;
                                runOnUiThread(
                                    () -> {
                                      if (isDestroyed()) return;
                                      if (removed) refresh();
                                      else toast("تعذر الحذف");
                                    });
                              });
                        })
                    .setNegativeButton("إلغاء", null)
                    .show();
            })
        .show();
  }

  void refresh() {
    if (list == null) return;
    final int generation = ++refreshGeneration, filter = mediaFilter;
    final String query =
        fileSearch == null
            ? ""
            : fileSearch.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
    filesWorker.execute(
        () -> {
          ArrayList<DownloadStorage.Entry> entries = DownloadStorage.list(getApplicationContext());
          entries.removeIf(
              entry -> {
                String type = entry.mime;
                boolean video = type.startsWith("video/"),
                    audio = type.startsWith("audio/"),
                    photo = type.startsWith("image/");
                return filter == 1 && !video
                    || filter == 2 && !audio
                    || filter == 3 && !photo
                    || filter == 4 && !type.startsWith("application/")
                    || !entry.name.toLowerCase(java.util.Locale.ROOT).contains(query);
              });
          runOnUiThread(
              () -> {
                if (!isDestroyed() && generation == refreshGeneration) renderFiles(entries);
              });
        });
  }

  private void renderFiles(ArrayList<DownloadStorage.Entry> entries) {
    list.removeAllViews();
    long bytes = 0;
    for (DownloadStorage.Entry entry : entries) {
      Uri u = entry.uri;
      String type = entry.mime, filename = entry.name;
      boolean doc = type.startsWith("application/");
      boolean audio = type.startsWith("audio/"), photo = type.startsWith("image/");
      bytes += entry.size;
      LinearLayout row = new LinearLayout(this);
      row.setOrientation(1);
      row.setPadding(dp(12), dp(12), dp(12), dp(12));
      row.setBackground(rounded(card));
      add(list, row, 8);
      TextView name = label(filename, 16, ink);
      name.setMaxLines(3);
      add(row, name, 0);
      add(
          row,
          label(
              (doc ? "FILE" : audio ? "AUDIO" : photo ? "IMAGE" : "VIDEO")
                  + String.format(java.util.Locale.US, "   •   %.1f MB", entry.size / 1048576.0),
              12,
              blue),
          4);
      add(row, label(entry.location, 11, muted), 4);
      LinearLayout actions = new LinearLayout(this);
      actions.setOrientation(0);
      add(row, actions, 8);
      Button open = button(doc || photo ? "فتح" : "تشغيل ▸", soft, ink),
          share = button("مشاركة", soft, ink),
          more = button("⋮", soft, ink);
      open.setTextSize(13);
      share.setTextSize(13);
      more.setTextSize(20);
      actions.addView(open, new LinearLayout.LayoutParams(0, -2, 1));
      actions.addView(share, new LinearLayout.LayoutParams(0, -2, 1));
      actions.addView(more, new LinearLayout.LayoutParams(dp(58), -2));
      open.setOnClickListener(
          v -> {
            try {
              if (doc) {
                startActivity(
                    new Intent(Intent.ACTION_VIEW)
                        .setDataAndType(u, type)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                return;
              }
              Intent i =
                  new Intent(this, PlayerActivity.class)
                      .setDataAndType(u, type)
                      .putExtra("title", filename);
              i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
              startActivity(i);
            } catch (Exception e) {
              toast("تعذر فتح الملف");
            }
          });
      share.setOnClickListener(
          v -> {
            try {
              Intent i = new Intent(Intent.ACTION_SEND);
              i.setType(type);
              i.putExtra(Intent.EXTRA_STREAM, u);
              i.setClipData(ClipData.newUri(getContentResolver(), filename, u));
              i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
              startActivity(Intent.createChooser(i, "مشاركة الملف"));
            } catch (Exception e) {
              toast("تعذر مشاركة الملف");
            }
          });
      more.setOnClickListener(v -> fileActions(entry));
    }
    if (fileStats != null)
      fileStats.setText(
          entries.size()
              + " ملف"
              + String.format(java.util.Locale.US, "  •  %.1f MB", bytes / 1048576.0));
    if (list.getChildCount() == 0) add(list, label("لا توجد ملفات مطابقة", 15, muted), 0);
  }

  @Override
  protected void onDestroy() {
    timer.removeCallbacksAndMessages(null);
    thumbs.shutdownNow();
    worker.shutdownNow();
    filesWorker.shutdownNow();
    super.onDestroy();
  }
}
