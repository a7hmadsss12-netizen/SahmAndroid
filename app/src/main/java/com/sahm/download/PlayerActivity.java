package com.sahm.download;

import android.app.Activity;
import android.app.PendingIntent;
import android.app.PictureInPictureParams;
import android.app.RemoteAction;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.graphics.drawable.Icon;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Rational;
import android.view.Gravity;
import android.view.View;
import android.widget.*;
import android.widget.LinearLayout;
import java.util.Locale;

/** Local playback only: uses the user's saved MediaStore URI. */
public final class PlayerActivity extends Activity {
  private LinearLayout root;
  private boolean audioOnly, entering;
  private TextView audioLabel;
  private String toggle;
  private final BroadcastReceiver toggleReceiver =
      new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
          if (toggle.equals(i.getAction()) && prepared && isInPictureInPictureMode()) {
            play.performClick();
            setPictureInPictureParams(pip());
          }
        }
      };

  private PictureInPictureParams pip() {
    boolean playing = video.isPlaying();
    String label = playing ? "إيقاف مؤقت" : "تشغيل";
    PendingIntent pi =
        PendingIntent.getBroadcast(
            this,
            90,
            new Intent(toggle).setPackage(getPackageName()),
            PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    RemoteAction action =
        new RemoteAction(
            Icon.createWithResource(
                this,
                playing ? android.R.drawable.ic_media_pause : android.R.drawable.ic_media_play),
            label,
            label,
            pi);
    int w = video.getWidth(), h = video.getHeight();
    Rational ratio =
        audioOnly || w <= 0 || h <= 0
            ? new Rational(16, 9)
            : new Rational(Math.max(48, Math.min(220, Math.round(w * 100f / h))), 100);
    return new PictureInPictureParams.Builder()
        .setAspectRatio(ratio)
        .setActions(java.util.Collections.singletonList(action))
        .build();
  }

  @Override
  public void onPictureInPictureModeChanged(boolean small, Configuration config) {
    super.onPictureInPictureModeChanged(small, config);
    entering = false;
    if (root == null) return;
    for (int i = 0; i < root.getChildCount(); i++) {
      View child = root.getChildAt(i);
      if (child != video && child != audioLabel)
        child.setVisibility(small ? View.GONE : View.VISIBLE);
    }
    if (!small) root.setPadding(dp(16), dp(26), dp(16), dp(24));
    else root.setPadding(0, 0, 0, 0);
    root.requestApplyInsets();
  }

  private final Handler handler = new Handler(Looper.getMainLooper());
  private VideoView video;
  private SeekBar seek;
  private TextView elapsed;
  private Button play;
  private boolean prepared = false, dragging = false;
  private int duration = 0;
  private final Runnable update =
      new Runnable() {
        public void run() {
          if (prepared && video != null) {
            int pos = video.getCurrentPosition();
            if (!dragging) seek.setProgress(pos);
            elapsed.setText(time(pos) + " / " + time(duration));
            play.setText(video.isPlaying() ? "إيقاف مؤقت" : "تشغيل");
            handler.postDelayed(this, 400);
          }
        }
      };

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private TextView text(String s, int size, int color) {
    TextView t = new TextView(this);
    t.setText(s);
    t.setTextColor(color);
    t.setTextSize(size);
    return t;
  }

  private static String time(int ms) {
    int s = Math.max(0, ms / 1000);
    return String.format(Locale.US, "%02d:%02d", s / 60, s % 60);
  }

  @Override
  protected void onCreate(Bundle saved) {
    super.onCreate(saved);
    Uri uri = getIntent().getData();
    if (uri == null || !"content".equals(uri.getScheme())) {
      finish();
      return;
    }
    String type = getIntent().getType();
    if (type == null) {
      finish();
      return;
    }
    root = new LinearLayout(this);
    root.setOrientation(1);
    root.setBackgroundColor(0xff0d1015);
    root.setPadding(dp(16), dp(26), dp(16), dp(24));
    root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
    setContentView(root);
    root.setOnApplyWindowInsetsListener(
        (v, i) -> {
          if (isInPictureInPictureMode()) {
            v.setPadding(0, 0, 0, 0);
            return i;
          }
          if (android.os.Build.VERSION.SDK_INT >= 30) {
            android.graphics.Insets safe = i.getInsets(android.view.WindowInsets.Type.systemBars());
            v.setPadding(
                dp(16) + safe.left, dp(12) + safe.top, dp(16) + safe.right, dp(12) + safe.bottom);
          }
          return i;
        });
    Button back = new Button(this);
    back.setText("رجوع ←");
    back.setTextColor(0xffb8ff18);
    back.setOnClickListener(v -> finish());
    root.addView(back, new LinearLayout.LayoutParams(-1, -2));
    TextView title = text(getIntent().getStringExtra("title"), 18, Color.WHITE);
    title.setMaxLines(3);
    root.addView(title, new LinearLayout.LayoutParams(-1, -2));
    if (type.startsWith("image/")) {
      ImageView image = new ImageView(this);
      image.setScaleType(ImageView.ScaleType.FIT_CENTER);
      root.addView(image, new LinearLayout.LayoutParams(-1, 0, 1));
      new Thread(
              () -> {
                try {
                  android.graphics.Bitmap b =
                      ImageDecoder.decodeBitmap(
                          ImageDecoder.createSource(getContentResolver(), uri),
                          (decoder, info, src) -> {
                            int w = info.getSize().getWidth(), h = info.getSize().getHeight();
                            float scale = Math.min(1f, 2048f / Math.max(w, h));
                            decoder.setTargetSize(
                                Math.max(1, Math.round(w * scale)),
                                Math.max(1, Math.round(h * scale)));
                          });
                  runOnUiThread(() -> image.setImageBitmap(b));
                } catch (Exception e) {
                  runOnUiThread(
                      () -> Toast.makeText(this, "تعذر عرض الصورة", Toast.LENGTH_LONG).show());
                }
              })
          .start();
      return;
    }
    if (!type.startsWith("video/") && !type.startsWith("audio/")) {
      finish();
      return;
    }
    audioOnly = type.startsWith("audio/");
    toggle = getPackageName() + ".PIP." + java.util.UUID.randomUUID();
    if (Build.VERSION.SDK_INT >= 33)
      registerReceiver(toggleReceiver, new IntentFilter(toggle), Context.RECEIVER_NOT_EXPORTED);
    else registerReceiver(toggleReceiver, new IntentFilter(toggle));
    video = new VideoView(this);
    root.addView(video, new LinearLayout.LayoutParams(-1, 0, 1));
    if (type.startsWith("audio/")) {
      TextView audio = text("♫  مشغل الصوت", 30, 0xff8092eb);
      audioLabel = audio;
      audio.setGravity(Gravity.CENTER);
      root.addView(audio, new LinearLayout.LayoutParams(-1, dp(80)));
    }
    if (getPackageManager()
        .hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
      Button floating = new Button(this);
      floating.setText("مشغّل عائم");
      root.addView(floating, new LinearLayout.LayoutParams(-1, -2));
      floating.setOnClickListener(
          v -> {
            if (!prepared) return;
            try {
              entering = true;
              if (!enterPictureInPictureMode(pip())) entering = false;
            } catch (Exception e) {
              entering = false;
              Toast.makeText(this, "تحقق من صلاحية صورة داخل صورة", 0).show();
            }
          });
    }
    elapsed = text("00:00 / 00:00", 15, 0xffa7aab5);
    elapsed.setGravity(Gravity.CENTER);
    root.addView(elapsed);
    seek = new SeekBar(this);
    root.addView(seek, new LinearLayout.LayoutParams(-1, -2));
    play = new Button(this);
    play.setText("تشغيل");
    play.setEnabled(false);
    root.addView(play, new LinearLayout.LayoutParams(-1, -2));
    play.setOnClickListener(
        v -> {
          if (prepared) {
            if (video.isPlaying()) video.pause();
            else video.start();
          }
        });
    seek.setOnSeekBarChangeListener(
        new SeekBar.OnSeekBarChangeListener() {
          public void onProgressChanged(SeekBar bar, int p, boolean user) {
            if (user) elapsed.setText(time(p) + " / " + time(duration));
          }

          public void onStartTrackingTouch(SeekBar b) {
            dragging = true;
          }

          public void onStopTrackingTouch(SeekBar b) {
            if (prepared) video.seekTo(b.getProgress());
            dragging = false;
          }
        });
    video.setOnPreparedListener(
        mp -> {
          prepared = true;
          duration = Math.max(0, video.getDuration());
          seek.setMax(duration);
          play.setEnabled(true);
          video.start();
          handler.removeCallbacks(update);
          handler.post(update);
        });
    video.setOnErrorListener(
        (mp, what, extra) -> {
          prepared = false;
          Toast.makeText(this, "تعذر تشغيل هذه الصيغة", Toast.LENGTH_LONG).show();
          return true;
        });
    video.setVideoURI(uri);
  }

  @Override
  protected void onPause() {
    if (video != null && !entering && !isInPictureInPictureMode() && video.isPlaying())
      video.pause();
    super.onPause();
  }

  @Override
  protected void onDestroy() {
    handler.removeCallbacks(update);
    if (toggle != null) unregisterReceiver(toggleReceiver);
    if (video != null) video.stopPlayback();
    super.onDestroy();
  }
}
