package com.sahm.download;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.provider.DocumentsContract;
import android.provider.DocumentsContract.Document;
import java.io.IOException;

/** A user-selected folder and the persistent, scoped Android permission to it. */
final class DownloadLocation {
    static final String DEFAULT_LABEL="Downloads/Sahm";
    private static final String PREFS="sahm", TREE="download_tree_uri", LABEL="download_tree_label";
    static final int ACCESS=Intent.FLAG_GRANT_READ_URI_PERMISSION|Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
    final Uri tree;
    final String label;
    private final Uri child;
    final String relative;
    private DownloadLocation(Uri tree,String label){this(tree,label,null,"");}
    private DownloadLocation(Uri tree,String label,Uri child,String relative){this.tree=tree;this.label=label;this.child=child;this.relative=relative;}
    static DownloadLocation platform(Context c,String key){
        SharedPreferences prefs=c.getSharedPreferences(PREFS,0);String tree=prefs.getString(TREE+key,null);
        return tree==null?current(c):new DownloadLocation(Uri.parse(tree),prefs.getString(LABEL+key,key));
    }
    static boolean overridden(Context c,String key){return c.getSharedPreferences(PREFS,0).contains(TREE+key);}
    static void inherit(Context c,String key){if(!key.isEmpty())c.getSharedPreferences(PREFS,0).edit().remove(TREE+key).remove(LABEL+key).apply();}
    synchronized DownloadLocation album(Context c,String name)throws IOException{
        if(!name.matches("[A-Za-z0-9._-]{1,100}")||name.startsWith("."))name="Album-"+Integer.toHexString(name.hashCode());
        if(!isCustom())return new DownloadLocation(null,label+"/"+name,null,"/"+name);
        requireWritable(c);
        ContentResolver resolver=c.getContentResolver();Uri dir=directory();
        Uri children=DocumentsContract.buildChildDocumentsUriUsingTree(tree,DocumentsContract.getDocumentId(dir)),found=null;
        try(Cursor rows=resolver.query(children,new String[]{Document.COLUMN_DOCUMENT_ID,Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE},null,null,null)){
            if(rows!=null)while(rows.moveToNext())if(name.equals(rows.getString(1))&&Document.MIME_TYPE_DIR.equals(rows.getString(2))){
                found=DocumentsContract.buildDocumentUriUsingTree(tree,rows.getString(0));break;
            }
        }
        if(found==null)found=DocumentsContract.createDocument(resolver,dir,Document.MIME_TYPE_DIR,name);
        if(found==null)throw new IOException("تعذر إنشاء مجلد الكاروسيل");
        validateDirectory(c,found);return new DownloadLocation(tree,label+"/"+name,found,"");
    }
    static final class AccessException extends IOException {
        AccessException(){super("تعذر الوصول إلى مجلد الحفظ المحدد. أعد اختياره من الإعدادات.");}
        AccessException(Throwable cause){this();initCause(cause);}
    }
    static DownloadLocation current(Context context){
        SharedPreferences prefs=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE);
        String value=prefs.getString(TREE,null);
        if(value==null)return new DownloadLocation(null,DEFAULT_LABEL);
        return new DownloadLocation(Uri.parse(value),prefs.getString(LABEL,"المجلد المحدد"));
    }
    static Intent picker(Context context){
        DownloadLocation current=current(context);
        Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(ACCESS|Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION|Intent.FLAG_GRANT_PREFIX_URI_PERMISSION);
        Uri initial=current.tree!=null?current.directory():DocumentsContract.buildDocumentUri("com.android.externalstorage.documents","primary:Documents");
        intent.putExtra(DocumentsContract.EXTRA_INITIAL_URI,initial);
        return intent;
    }
    boolean isCustom(){return tree!=null;}
    Uri directory(){return child!=null?child:DocumentsContract.buildDocumentUriUsingTree(tree,DocumentsContract.getTreeDocumentId(tree));}
    private static int permissionFlags(Context context,Uri tree){
        int flags=0;
        for(UriPermission p:context.getContentResolver().getPersistedUriPermissions()){
            if(!tree.equals(p.getUri()))continue;
            if(p.isReadPermission())flags|=Intent.FLAG_GRANT_READ_URI_PERMISSION;
            if(p.isWritePermission())flags|=Intent.FLAG_GRANT_WRITE_URI_PERMISSION;
        }
        return flags;
    }
    private static boolean hasAccess(Context context,Uri tree,boolean write){
        if(tree==null)return true;
        int required=write?ACCESS:Intent.FLAG_GRANT_READ_URI_PERMISSION;
        return (permissionFlags(context,tree)&required)==required;
    }
    boolean hasWritePermission(Context context){return !isCustom()||hasAccess(context,tree,true);}
    void requireWritable(Context context)throws AccessException{
        if(!isCustom())return;
        if(!hasWritePermission(context))throw new AccessException();
        try{validateDirectory(context,directory());}catch(Exception e){throw new AccessException(e);}
    }
    private static String validateDirectory(Context context,Uri directory)throws IOException{
        String[] columns={Document.COLUMN_DISPLAY_NAME,Document.COLUMN_MIME_TYPE,Document.COLUMN_FLAGS};
        try(Cursor cursor=context.getContentResolver().query(directory,columns,null,null,null)){
            if(cursor==null||!cursor.moveToFirst()||!Document.MIME_TYPE_DIR.equals(cursor.getString(1))
               ||(cursor.getLong(2)&Document.FLAG_DIR_SUPPORTS_CREATE)==0)throw new AccessException();
            String name=cursor.getString(0);
            return name==null||name.trim().isEmpty()?"المجلد المحدد":name;
        }
    }
    private static String label(Uri tree,String name){
        if("com.android.externalstorage.documents".equals(tree.getAuthority())){
            String id=DocumentsContract.getTreeDocumentId(tree);int colon=id.indexOf(':');
            if(colon>=0&&colon+1<id.length()){
                String path=id.substring(colon+1);
                return ("primary".equals(id.substring(0,colon))?"الذاكرة الداخلية / ":"وحدة تخزين خارجية / ")+path;
            }
        }
        return name;
    }
    static void select(Context context,Uri tree,int grantedFlags)throws IOException{select(context,tree,grantedFlags,"");}
    static void select(Context context,Uri tree,int grantedFlags,String platform)throws IOException{
        if(tree==null||!"content".equals(tree.getScheme())||!DocumentsContract.isTreeUri(tree)||(grantedFlags&ACCESS)!=ACCESS)throw new AccessException();
        ContentResolver resolver=context.getContentResolver();
        int oldFlags=permissionFlags(context,tree);
        try{
            resolver.takePersistableUriPermission(tree,grantedFlags&ACCESS);
            if(!hasAccess(context,tree,true))throw new AccessException();
            DownloadLocation candidate=new DownloadLocation(tree,"");
            String name=validateDirectory(context,candidate.directory());
            if(!context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().putString(TREE+platform,tree.toString()).putString(LABEL+platform,label(tree,name)).commit())
                throw new IOException("تعذر حفظ إعدادات مجلد التنزيلات");
        }catch(Exception e){
            int acquired=permissionFlags(context,tree)&~oldFlags;
            if(acquired!=0)try{resolver.releasePersistableUriPermission(tree,acquired);}catch(Exception ignored){}
            if(e instanceof AccessException)throw (AccessException)e;
            throw new AccessException(e);
        }
    }
    static boolean reset(Context context){
        // Keep grants to older folders because their files still appear in My Files.
        return context.getSharedPreferences(PREFS,Context.MODE_PRIVATE).edit().remove(TREE).remove(LABEL).commit();
    }
}
