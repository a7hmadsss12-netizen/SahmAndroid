package com.sahm.download;

import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import java.io.*;
import java.util.ArrayList;
import java.util.regex.Pattern;
import static org.junit.Assert.*;

/** Exercises a real Android document-tree permission and writes only synthetic test files. */
@RunWith(AndroidJUnit4.class)
public class StorageDestinationTest {
    private static Button button(View root,String label){
        if(root instanceof Button&&label.contentEquals(((Button)root).getText()))return (Button)root;
        if(root instanceof ViewGroup){
            ViewGroup group=(ViewGroup)root;for(int i=0;i<group.getChildCount();i++){Button match=button(group.getChildAt(i),label);if(match!=null)return match;}
        }
        return null;
    }
    private static void click(Instrumentation inst,MainActivity activity,String label){
        inst.runOnMainSync(()->{Button b=button(activity.getWindow().getDecorView(),label);assertNotNull(label,b);assertTrue(b.performClick());});
    }
    private static MainActivity launch(Instrumentation inst,Context context){
        return (MainActivity)inst.startActivitySync(new Intent(context,MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK));
    }
    private static byte[] png(){
        Bitmap bitmap=Bitmap.createBitmap(2,2,Bitmap.Config.ARGB_8888);bitmap.eraseColor(0xff123456);
        ByteArrayOutputStream bytes=new ByteArrayOutputStream();assertTrue(bitmap.compress(Bitmap.CompressFormat.PNG,100,bytes));bitmap.recycle();return bytes.toByteArray();
    }
    private static byte[] read(Context context,Uri uri)throws Exception{
        try(InputStream in=context.getContentResolver().openInputStream(uri);ByteArrayOutputStream out=new ByteArrayOutputStream()){
            assertNotNull(in);byte[] buffer=new byte[4096];int n;while((n=in.read(buffer))!=-1)out.write(buffer,0,n);return out.toByteArray();
        }
    }
    private static DownloadStorage.Entry entry(Context context,Uri uri){
        for(DownloadStorage.Entry e:DownloadStorage.list(context))if(e.uri.equals(uri))return e;
        return null;
    }
    private static Uri save(Context context,DownloadLocation location,String name,byte[] bytes)throws Exception{
        try(InputStream in=new ByteArrayInputStream(bytes)){
            return DownloadStorage.save(context,location,name,"image/png",in,bytes.length,bytes.length,()->false,n->{});
        }
    }
    private static void waitFor(java.util.function.BooleanSupplier condition,String description,long ms){
        long end=SystemClock.elapsedRealtime()+ms;
        while(SystemClock.elapsedRealtime()<end){if(condition.getAsBoolean())return;SystemClock.sleep(250);}
        assertTrue(description,condition.getAsBoolean());
    }
    private static void shell(Instrumentation inst,String cmd)throws Exception{
        ParcelFileDescriptor fd=inst.getUiAutomation().executeShellCommand(cmd);
        try(InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){byte[] bytes=new byte[1024];while(in.read(bytes)!=-1){}}
    }
    @Test public void selectedFolderSurvivesReopenAndHandlesRealWrites()throws Exception{
        Instrumentation inst=InstrumentationRegistry.getInstrumentation();Context context=inst.getTargetContext();
        UiDevice device=UiDevice.getInstance(inst);
        String folder="SahmStorageTest"+System.currentTimeMillis(),name=folder+".png";
        shell(inst,"mkdir -p /sdcard/Documents/"+folder);
        assertTrue(DownloadLocation.reset(context));
        assertFalse(DownloadLocation.current(context).isCustom());
        byte[] bytes=png();
        Uri original=save(context,DownloadLocation.current(context),name,bytes);
        assertArrayEquals(bytes,read(context,original));
        assertNotNull(entry(context,original));
        MainActivity activity=launch(inst,context);
        try{
            click(inst,activity,"⚙  إعدادات");
            click(inst,activity,"اختيار مجلد الحفظ");
            UiObject2 folderNode=device.wait(Until.findObject(By.text(folder)),25000);
            assertNotNull("Test folder not visible in system file picker",folderNode);
            folderNode.click();
            UiObject2 use=device.wait(Until.findObject(By.text(Pattern.compile("(?i)use this folder|استخدام هذا المجلد"))),15000);
            assertNotNull("System confirm folder button not available",use);use.click();
            UiObject2 confirm=device.wait(Until.findObject(By.text(Pattern.compile("(?i)allow|سماح"))),10000);
            if(confirm!=null)confirm.click();
            waitFor(()->DownloadLocation.current(context).isCustom(),"Folder not persisted",20000);
            DownloadLocation chosen=DownloadLocation.current(context);
            assertTrue(chosen.label.contains(folder));assertTrue(chosen.hasWritePermission(context));
            final MainActivity old=activity;inst.runOnMainSync(old::finish);inst.waitForIdleSync();
            activity=launch(inst,context);
            DownloadLocation after=DownloadLocation.current(context);
            assertEquals(chosen.tree,after.tree);assertEquals(chosen.label,after.label);assertTrue(after.hasWritePermission(context));

            Uri custom=save(context,after,name,bytes);
            assertArrayEquals(bytes,read(context,custom));
            assertTrue(entry(context,custom).custom);
            int before=0;for(DownloadStorage.Entry e:DownloadStorage.list(context))if(e.custom&&e.location.contains(folder))before++;

            // Import through the production foreground service, rather than a
            // test-only writer, using our own synthetic image as the source.
            final MainActivity foreground=activity;
            inst.runOnMainSync(()->{ArrayList<Uri> files=new ArrayList<>();files.add(original);assertTrue(MediaImport.begin(foreground,files));});
            waitFor(()->{DownloadService.State state=DownloadService.snapshot();return !state.active&&state.progress==100&&state.message.contains(folder);},"Import did not finish in selected folder",30000);
            int count=0;for(DownloadStorage.Entry e:DownloadStorage.list(context))if(e.custom&&e.location.contains(folder)){assertArrayEquals(bytes,read(context,e.uri));count++;}
            assertEquals(before+1,count);
            try(InputStream in=new ByteArrayInputStream(bytes)){
                DownloadStorage.save(context,after,"incomplete-"+name,"image/png",in,bytes.length+1,bytes.length+1,()->false,n->{});
                fail("Incomplete transfer must fail");
            }catch(IOException expected){}
            assertTrue(DownloadLocation.reset(context));assertFalse(DownloadLocation.current(context).isCustom());
            assertNotNull("Older custom file disappeared from My Files",entry(context,custom));
            assertNotNull("Default file disappeared from My Files",entry(context,original));
        }finally{
            for(DownloadStorage.Entry e:DownloadStorage.list(context))if(e.custom&&e.location.contains(folder))try{DownloadStorage.delete(context,e);}catch(Exception ignored){}
            DownloadStorage.Entry e=entry(context,original);if(e!=null)try{DownloadStorage.delete(context,e);}catch(Exception ignored){}
            DownloadLocation.reset(context);final MainActivity closing=activity;inst.runOnMainSync(closing::finish);
        }
    }
}
