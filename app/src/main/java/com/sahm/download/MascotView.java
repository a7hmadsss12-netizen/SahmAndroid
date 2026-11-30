package com.sahm.download;

import android.content.Context;
import android.graphics.*;
import android.os.SystemClock;
import android.view.View;

public final class MascotView extends View {
    public static final int IDLE=0, CHECKING=1, WORKING=2, SUCCESS=3, ERROR=4;
    private final Bitmap[] poses=new Bitmap[5];
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF bounds=new RectF();
    private int current=IDLE, previous=IDLE;
    private long changed=SystemClock.uptimeMillis();
    private final float density;
    public MascotView(Context context){super(context);density=getResources().getDisplayMetrics().density;
        int[] ids={R.drawable.mascot_idle,R.drawable.mascot_phone,R.drawable.mascot_work,R.drawable.mascot_success,R.drawable.mascot_error};
        for(int i=0;i<ids.length;i++)poses[i]=BitmapFactory.decodeResource(getResources(),ids[i]);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    public void show(int state){if(state==current)return;previous=current;current=state;changed=SystemClock.uptimeMillis();invalidate();}
    private void pose(Canvas c,Bitmap bitmap,float x,float y,float w,float h,int alpha){if(bitmap==null||alpha<=0)return;
        float scale=Math.min(w/bitmap.getWidth(),h/bitmap.getHeight());float bw=bitmap.getWidth()*scale,bh=bitmap.getHeight()*scale;
        bounds.set(x+(w-bw)/2,y+(h-bh)/2,x+(w+bw)/2,y+(h+bh)/2);brush.setAlpha(alpha);c.drawBitmap(bitmap,null,bounds,brush);brush.setAlpha(255);}
    @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);float w=getWidth(),h=getHeight();if(w<=0||h<=0)return;
        double t=SystemClock.uptimeMillis()/1000.0;float mix=Math.min(1f,(SystemClock.uptimeMillis()-changed)/320f);
        int glow=current==ERROR||current==WORKING?0xff8092eb:0xffb8ff18;
        brush.setShader(new RadialGradient(w*.52f,h*.60f,Math.max(w,h)*.62f,new int[]{(glow&0x00ffffff)|0x26000000,0xff14191e,0xff0d1015},null,Shader.TileMode.CLAMP));
        canvas.drawRoundRect(0,0,w,h,16*density,16*density,brush);brush.setShader(null);
        float offset=(float)Math.sin(t*(current==WORKING?3.5:2.1))*3*density;
        float inset=9*density;canvas.save();canvas.clipRect(inset,inset,w-inset,h-inset);
        if(mix<1f)pose(canvas,poses[previous],inset,inset+offset,w-2*inset,h-2*inset,(int)(255*(1-mix)));
        pose(canvas,poses[current],inset,inset+offset,w-2*inset,h-2*inset,(int)(255*mix));canvas.restore();
        for(int i=0;i<8;i++){float phase=(float)(t*(current==WORKING?1.7:0.65)+i*.83);float f=(float)Math.sin(phase);float size=(3+(i%3)*2)*density;
            float x=(i%2==0?0.09f:0.87f)*w+(float)Math.sin(phase*.8)*7*density;float y=h*(.1f+.11f*i)+f*6*density;
            brush.setColor(i%3==0?0xff8092eb:glow);brush.setAlpha(70+(int)(100*(1+f)/2));canvas.drawRect(x,y,x+size,y+size,brush);}
        brush.setAlpha(255);brush.setColor(glow);brush.setStyle(Paint.Style.STROKE);brush.setStrokeWidth(density);canvas.drawRoundRect(density,density,w-density,h-density,16*density,16*density,brush);brush.setStyle(Paint.Style.FILL);
        if(isShown())postInvalidateDelayed(33);
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();invalidate();}
}
