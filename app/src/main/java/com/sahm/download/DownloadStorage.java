package com.sahm.download;

import android.content.*;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.net.Uri;
import android.os.Environment;
import android.provider.DocumentsContract;
import android.provider.MediaStore;
import android.provider.OpenableColumns;
import java.io.*;
import java.util.*;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/** One save path for downloads, imports and conversions. Only files made by Sahm
 * are indexed in custom folders; existing files in the selected folder are untouched. */
final class DownloadStorage {
    static final class Entry {
        final Uri uri;
        final String name,mime,location;
        final long size,created;
        final boolean custom;
        Entry(Uri uri,String name,String mime,long size,long created,String location,boolean custom){
            this.uri=uri;this.name=name;this.mime=mime;this.size=size;this.created=created;this.location=location;this.custom=custom;
        }
    }
    private static final class Catalog extends SQLiteOpenHelper {
        Catalog(Context context){super(context.getApplicationContext(),"sahm_saved_documents.db",null,1);}
        @Override public void onCreate(SQLiteDatabase db){
            db.execSQL("CREATE TABLE saved (uri TEXT PRIMARY KEY, name TEXT NOT NULL, mime TEXT NOT NULL, size INTEGER NOT NULL, created INTEGER NOT NULL, location TEXT NOT NULL)");
        }
        @Override public void onUpgrade(SQLiteDatabase db,int oldVersion,int newVersion){}
    }
    private static Catalog catalog;
    private static synchronized Catalog catalog(Context context){
        if(catalog==null)catalog=new Catalog(context);
        return catalog;
    }
    private static ContentValues row(Entry entry){
        ContentValues values=new ContentValues();
        values.put("uri",entry.uri.toString());values.put("name",entry.name);values.put("mime",entry.mime);
        values.put("size",entry.size);values.put("created",entry.created);values.put("location",entry.location);
        return values;
    }
    private static String actualName(ContentResolver resolver,Uri uri,String fallback){
        try(Cursor c=resolver.query(uri,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){
            if(c!=null&&c.moveToFirst()&&c.getString(0)!=null)return c.getString(0);
        }catch(Exception ignored){}
        return fallback;
    }
    static Uri save(Context context,DownloadLocation location,String name,String mime,InputStream in,long expected,long limit,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        if(stopped.getAsBoolean())throw new IOException("Cancelled");
        if(name==null||name.isEmpty()||mime==null||mime.isEmpty())throw new IOException("نوع الملف غير مدعوم");
        if(location.isCustom())return saveDocument(context,location,name,mime,in,expected,limit,stopped,progress);
        return saveDefault(context,location,name,mime,in,expected,limit,stopped,progress);
    }
    private static Uri saveDefault(Context context,DownloadLocation location,String name,String mime,InputStream in,long expected,long limit,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        ContentResolver resolver=context.getContentResolver();ContentValues values=new ContentValues();
        values.put(MediaStore.Downloads.DISPLAY_NAME,name);values.put(MediaStore.Downloads.MIME_TYPE,mime);
        values.put(MediaStore.Downloads.RELATIVE_PATH,Environment.DIRECTORY_DOWNLOADS+"/Sahm"+location.relative);values.put(MediaStore.Downloads.IS_PENDING,1);
        Uri uri=resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI,values);
        if(uri==null)throw new IOException("تعذر حفظ الملف");
        boolean complete=false;
        try{
            try(OutputStream out=resolver.openOutputStream(uri)){
                TransferIntegrity.copy(in,out,expected,limit,stopped,progress);
            }
            if(stopped.getAsBoolean())throw new IOException("Cancelled");
            values.clear();values.put(MediaStore.Downloads.IS_PENDING,0);
            if(resolver.update(uri,values,null,null)<1)throw new IOException("تعذر إتمام حفظ الملف");
            complete=true;return uri;
        }finally{
            if(!complete)try{resolver.delete(uri,null,null);}catch(Exception ignored){}
        }
    }
    private static Uri saveDocument(Context context,DownloadLocation location,String name,String mime,InputStream in,long expected,long limit,BooleanSupplier stopped,LongConsumer progress)throws IOException{
        location.requireWritable(context);
        ContentResolver resolver=context.getContentResolver();Uri uri=null;boolean complete=false;
        try{
            // createDocument creates a new document; the provider resolves duplicate names.
            uri=DocumentsContract.createDocument(resolver,location.directory(),mime,name);
            if(uri==null)throw new IOException("تعذر إنشاء الملف في مجلد الحفظ المحدد");
            long size;
            try(OutputStream out=resolver.openOutputStream(uri,"w")){
                size=TransferIntegrity.copy(in,out,expected,limit,stopped,progress);
            }
            if(stopped.getAsBoolean())throw new IOException("Cancelled");
            Entry entry=new Entry(uri,actualName(resolver,uri,name),mime,size,System.currentTimeMillis(),location.label,true);
            catalog(context).getWritableDatabase().insertOrThrow("saved",null,row(entry));
            complete=true;return uri;
        }catch(SecurityException e){
            throw new DownloadLocation.AccessException(e);
        }finally{
            if(!complete&&uri!=null)try{DocumentsContract.deleteDocument(resolver,uri);}catch(Exception ignored){}
        }
    }
    static ArrayList<Entry> list(Context context){
        ArrayList<Entry> result=new ArrayList<>();
        ContentResolver resolver=context.getContentResolver();
        String[] cols={MediaStore.Downloads._ID,MediaStore.Downloads.DISPLAY_NAME,MediaStore.Downloads.MIME_TYPE,MediaStore.Downloads.SIZE,MediaStore.Downloads.DATE_ADDED,MediaStore.Downloads.RELATIVE_PATH};
        try(Cursor c=resolver.query(MediaStore.Downloads.EXTERNAL_CONTENT_URI,cols,MediaStore.Downloads.RELATIVE_PATH+" LIKE ? AND "+MediaStore.Downloads.IS_PENDING+"=0",new String[]{Environment.DIRECTORY_DOWNLOADS+"/Sahm/%"},null)){
            if(c!=null)while(c.moveToNext()){
                String name=c.getString(1),mime=c.getString(2);if(name==null||mime==null)continue;
                Uri uri=ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI,c.getLong(0));
                result.add(new Entry(uri,name,mime,Math.max(0,c.getLong(3)),c.getLong(4)*1000,c.getString(5),false));
            }
        }catch(Exception ignored){}
        try(Cursor c=catalog(context).getReadableDatabase().query("saved",null,null,null,null,null,"created DESC")){
            if(c!=null)while(c.moveToNext()){
                Uri uri=Uri.parse(c.getString(0));String name=c.getString(1),mime=c.getString(2),location=c.getString(5);
                long size=c.getLong(3),created=c.getLong(4);
                // A document chosen through SAF in the original default folder can
                // also be indexed by MediaStore; keep just the app-owned SAF record.
                boolean sameDefault=false;
                try{sameDefault="com.android.externalstorage.documents".equals(uri.getAuthority())&&"primary:Download/Sahm".equals(DocumentsContract.getTreeDocumentId(uri));}catch(Exception ignored){}
                if(sameDefault)result.removeIf(e->!e.custom&&name.equals(e.name)&&size==e.size);
                result.add(new Entry(uri,name,mime,size,created,location,true));
            }
        }catch(Exception ignored){}
        result.sort(Comparator.comparingLong((Entry entry)->entry.created).reversed());
        return result;
    }
    static boolean rename(Context context,Entry entry,String newName)throws IOException{
        ContentResolver resolver=context.getContentResolver();
        if(!entry.custom){
            ContentValues values=new ContentValues();values.put(MediaStore.Downloads.DISPLAY_NAME,newName);
            return resolver.update(entry.uri,values,null,null)>0;
        }
        Uri renamed=DocumentsContract.renameDocument(resolver,entry.uri,newName);
        if(renamed==null)return false;
        Entry updated=new Entry(renamed,actualName(resolver,renamed,newName),entry.mime,entry.size,entry.created,entry.location,true);
        SQLiteDatabase db=catalog(context).getWritableDatabase();
        return db.update("saved",row(updated),"uri=?",new String[]{entry.uri.toString()})>0;
    }
    static boolean delete(Context context,Entry entry)throws IOException{
        ContentResolver resolver=context.getContentResolver();
        if(!entry.custom)return resolver.delete(entry.uri,null,null)>0;
        if(!DocumentsContract.deleteDocument(resolver,entry.uri))return false;
        catalog(context).getWritableDatabase().delete("saved","uri=?",new String[]{entry.uri.toString()});
        return true;
    }
}
