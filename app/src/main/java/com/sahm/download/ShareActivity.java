package com.sahm.download;

import android.app.Activity;
import android.content.ClipData;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

/** Android's public sharesheet entry. It never reads shared files or content URIs. */
public final class ShareActivity extends Activity {
    @Override protected void onCreate(Bundle saved){super.onCreate(saved);Intent incoming=getIntent();String link="";
        if(Intent.ACTION_SEND.equals(incoming.getAction())){
            CharSequence text=incoming.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if(text!=null)link=SharedLinks.extract(text.toString());
            if(link.isEmpty()){ClipData clip=incoming.getClipData();if(clip!=null)for(int i=0;i<clip.getItemCount();i++){CharSequence value=clip.getItemAt(i).getText();if(value!=null){link=SharedLinks.extract(value.toString());if(!link.isEmpty())break;}}}
        }
        if(link.isEmpty()){Toast.makeText(this,"شارك رابط منصة مدعومة أو ملف PDF أو ZIP أو APK",Toast.LENGTH_LONG).show();finish();return;}
        Intent open=new Intent(this,MainActivity.class).putExtra(MainActivity.SHARED_LINK,link);open.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP|Intent.FLAG_ACTIVITY_SINGLE_TOP);startActivity(open);finish();
    }
}
