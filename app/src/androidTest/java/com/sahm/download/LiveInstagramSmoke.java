package com.sahm.download;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.MediaStore;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.Assert.*;

/** One ordinary user-authorized live request. No account or alternate access route. */
@RunWith(AndroidJUnit4.class)
public class LiveInstagramSmoke {
    private static final String POST="https://www.instagram.com/p/DgMoEtaD3cB/";

    private static <T extends View> T find(View root,Class<T> type,java.util.function.Predicate<T> match){
        if(type.isInstance(root)&&match.test(type.cast(root)))return type.cast(root);
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;
            for(int i=0;i<group.getChildCount();i++){
                T found=find(group.getChildAt(i),type,match);if(found!=null)return found;
            }
        }
        return null;
    }
    private static int savedFiles(Context context){
        int count=0;
        try(Cursor cursor=context.getContentResolver().query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                new String[]{MediaStore.Downloads.SIZE,MediaStore.Downloads.RELATIVE_PATH,MediaStore.Downloads.IS_PENDING,MediaStore.Downloads.MIME_TYPE,MediaStore.Downloads._ID},
                null,null,null)){
            if(cursor!=null)while(cursor.moveToNext()){
                String path=cursor.getString(1);
                String mime=cursor.getString(3);
                if(cursor.getLong(0)>0&&path!=null&&path.contains("/Sahm/")&&cursor.getInt(2)==0&&mime!=null&&mime.startsWith("image/")){
                    android.net.Uri uri=android.content.ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cursor.getLong(4));
                    try(java.io.InputStream in=context.getContentResolver().openInputStream(uri)){
                        android.graphics.BitmapFactory.Options opts=new android.graphics.BitmapFactory.Options();opts.inJustDecodeBounds=true;
                        android.graphics.BitmapFactory.decodeStream(in,null,opts);
                        if(opts.outWidth==1080&&opts.outHeight==1350)count++;
                    }catch(java.io.IOException ignored){}
                }
            }
        }
        return count;
    }
    private static void report(Instrumentation instrumentation,String stage,String outcome,String detail,int count){
        Bundle result=new Bundle();
        result.putString("sahm_stage",stage);result.putString("sahm_outcome",outcome);
        result.putString("sahm_message",detail);result.putInt("sahm_new_files",count);
        instrumentation.sendStatus(2,result);
    }
    @Test public void downloadWithNormalAppUi() throws Exception{
        Instrumentation instrumentation=InstrumentationRegistry.getInstrumentation();
        Context context=instrumentation.getTargetContext();
        Intent launch=new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        MainActivity activity=(MainActivity)instrumentation.startActivitySync(launch);
        AtomicBoolean ready=new AtomicBoolean(false);
        AtomicReference<String> initializationError=new AtomicReference<>("");
        long limit=SystemClock.elapsedRealtime()+150_000;
        while(SystemClock.elapsedRealtime()<limit){
            instrumentation.runOnMainSync(()->{
                View root=activity.getWindow().getDecorView();
                Button button=find(root,Button.class,b->"تحميل الآن ↓".contentEquals(b.getText()));
                ready.set(button!=null&&button.isEnabled());
                TextView error=find(root,TextView.class,t->t.getText().toString().contains("تعذر تهيئة محرك التحميل"));
                if(error!=null)initializationError.set(error.getText().toString());
            });
            if(ready.get()||!initializationError.get().isEmpty())break;
            SystemClock.sleep(500);
        }
        report(instrumentation,"startup",ready.get()?"PASS":"FAIL",ready.get()?"Sahm ready":initializationError.get(),0);
        assertTrue("Download button did not become ready: "+initializationError.get(),ready.get());
        final int before=savedFiles(context);
        instrumentation.runOnMainSync(()->{
            View root=activity.getWindow().getDecorView();
            EditText link=find(root,EditText.class,e->"https://...".contentEquals(e.getHint()));
            Button button=find(root,Button.class,b->"تحميل الآن ↓".contentEquals(b.getText()));
            assertNotNull("URL input missing",link);
            assertNotNull("Download button missing",button);
            link.setText(POST);
            assertTrue("Download click did not start",button.performClick());
        });
        Jobs terminal=null;
        limit=SystemClock.elapsedRealtime()+180_000;
        while(SystemClock.elapsedRealtime()<limit){
            Jobs current=Jobs.list(context).stream().filter(job->job.link.equals(POST)).findFirst().orElse(null);
            if(current!=null&&(Jobs.DONE.equals(current.state)||Jobs.ERROR.equals(current.state))){terminal=current;break;}
            SystemClock.sleep(500);
        }
        if(terminal==null){
            report(instrumentation,"download","TIMEOUT","No terminal state from download service",0);
            fail("No terminal state from download service");
        }
        int newFiles=Math.max(0,savedFiles(context)-before);
        boolean success=terminal.progress==100&&newFiles==7;
        report(instrumentation,"download",success?"PASS":"FAIL",terminal.detail,newFiles);
        assertTrue("Actual download result: "+terminal.detail+"; new files: "+newFiles,success);
    }
}
