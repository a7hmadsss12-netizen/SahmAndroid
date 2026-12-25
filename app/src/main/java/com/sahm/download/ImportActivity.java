package com.sahm.download;

import android.app.Activity;
import android.content.Intent;
import android.content.ClipData;
import android.net.Uri;
import android.os.Bundle;
import android.widget.Toast;
import java.util.ArrayList;

/** Accepts actual user-shared media files, not credentials or private platform data. */
public final class ImportActivity extends Activity {
    @Override protected void onCreate(Bundle saved){super.onCreate(saved);try{ArrayList<Uri> files=MediaImport.selected(getIntent());if(!files.isEmpty()){ClipData clip=ClipData.newRawUri("ملفات مختارة",files.get(0));for(int i=1;i<files.size();i++)clip.addItem(new ClipData.Item(files.get(i)));Intent open=new Intent(this,MainActivity.class).setAction(DownloadService.ACTION_IMPORT);open.setClipData(clip);open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP|Intent.FLAG_GRANT_READ_URI_PERMISSION);startActivity(open);}else Toast.makeText(this,"شارك ملفاً من الصور أو الفيديو",Toast.LENGTH_LONG).show();}catch(Exception e){Toast.makeText(this,"تعذر الوصول للملف المشترك",Toast.LENGTH_LONG).show();}finally{finish();}}
}
