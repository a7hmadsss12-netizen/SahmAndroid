package com.sahm.download;

import android.content.ClipData;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import java.util.ArrayList;

final class MediaImport {
    static ArrayList<Uri> selected(Intent incoming){ArrayList<Uri> list=new ArrayList<>();if(incoming==null)return list;ClipData clip=incoming.getClipData();if(clip!=null)for(int i=0;i<clip.getItemCount()&&list.size()<20;i++)add(list,clip.getItemAt(i).getUri());if(Intent.ACTION_SEND.equals(incoming.getAction())){try{add(list,incoming.getParcelableExtra(Intent.EXTRA_STREAM));}catch(Exception ignored){}}else if(Intent.ACTION_SEND_MULTIPLE.equals(incoming.getAction())){try{ArrayList<Uri> all=incoming.getParcelableArrayListExtra(Intent.EXTRA_STREAM);if(all!=null)for(Uri u:all)add(list,u);}catch(Exception ignored){}}else add(list,incoming.getData());return list;}
    private static void add(ArrayList<Uri> list,Uri u){if(u!=null&&"content".equals(u.getScheme())&&list.size()<20&&!list.contains(u))list.add(u);}
    static boolean begin(Context context,ArrayList<Uri> files){if(files.isEmpty()||DownloadService.snapshot().active)return false;ClipData clip=ClipData.newRawUri("ملفات مختارة",files.get(0));for(int i=1;i<files.size();i++)clip.addItem(new ClipData.Item(files.get(i)));Intent request=new Intent(context,DownloadService.class).setAction(DownloadService.ACTION_IMPORT);request.setClipData(clip);request.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);context.startForegroundService(request);return true;}
}
