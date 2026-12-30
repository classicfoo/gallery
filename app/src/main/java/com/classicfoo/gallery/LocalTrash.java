package com.classicfoo.gallery;

import android.app.RecoverableSecurityException;
import android.content.*;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.provider.MediaStore;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.util.*;
import com.classicfoo.gallery.GalleryLogic.Photo;

/** Android 10 has no public media trash. Store exact originals privately,
 * never remove a source until its byte-identical recovery copy is committed.
 * Only confirmed removals may expire automatically. */
final class LocalTrash {
    private static final Object LOCK=new Object();
    static final class Entry {
        final File dir,data; final JSONObject meta;
        Entry(File d,JSONObject m){dir=d;data=new File(d,"photo");meta=m;}
        Uri original(){return Uri.parse(meta.optString("original"));}
        String hash(){return meta.optString("sha256");}
        long confirmed(){return meta.optLong("confirmedAt",0);}
        String restoreUri(){return meta.optString("restoreUri","");}
        Photo photo(){String album=meta.optString("album","Photo");return new Photo(Uri.fromFile(data).toString(),meta.optString("name","Photo"),meta.optString("albumKey",""),album,meta.optString("path",""),meta.optString("mime","image/jpeg"),meta.optLong("date"),data.length(),confirmed(),meta.optInt("width"),meta.optInt("height"));}
    }
    static File root(Context c)throws IOException{File d=new File(c.getFilesDir(),"recently-deleted-v1");if(!d.exists()&&!d.mkdirs())throw new IOException("Cannot create local bin");return d;}
    static Entry read(File dir)throws Exception{
        AtomicFile f=new AtomicFile(new File(dir,"meta.json"));JSONObject m=new JSONObject(new String(f.readFully(),java.nio.charset.StandardCharsets.UTF_8));Entry e=new Entry(dir,m);
        if(e.hash().length()!=64||!e.data.isFile()||e.data.length()!=m.optLong("length",-1))throw new IOException("Incomplete recovery copy");
        return e;
    }
    static void save(Entry e)throws Exception{AtomicFile a=new AtomicFile(new File(e.dir,"meta.json"));FileOutputStream out=a.startWrite();try{out.write(e.meta.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));a.finishWrite(out);}catch(Exception ex){a.failWrite(out);throw ex;}}
    static String digest(File f)throws IOException{try(InputStream in=new BufferedInputStream(new FileInputStream(f))){return TrashRules.digest(in,null);}}
    static InputStream originalStream(ContentResolver r,Uri uri)throws IOException{
        InputStream in=r.openInputStream(MediaStore.setRequireOriginal(uri));if(in==null)throw new IOException("Cannot open original photo");return in;
    }
    static String sourceHash(ContentResolver r,Uri uri)throws IOException{try(InputStream in=originalStream(r,uri)){return TrashRules.digest(in,null);}}
    static void remove(Entry e)throws IOException{
        // Remove bytes first; if interrupted the remaining metadata cannot
        // describe another source or trigger any media-store deletion.
        if(e.data.exists()&&!e.data.delete())throw new IOException("Could not remove local copy");
        new AtomicFile(new File(e.dir,"meta.json")).delete();
        e.dir.delete();
    }
    static List<Entry> entries(Context c)throws IOException{
        File[] dirs=root(c).listFiles(File::isDirectory);List<Entry> list=new ArrayList<>();
        if(dirs!=null)for(File d:dirs)try{list.add(read(d));}catch(Exception ignored){}
        return list;
    }
    static boolean isLocal(Photo p){return p.uri.startsWith("file:");}
    static Entry find(Context c,Photo p)throws Exception{
        if(!isLocal(p))throw new IOException("Not a local recovery copy");File f=new File(Uri.parse(p.uri).getPath()).getCanonicalFile();
        if(!"photo".equals(f.getName())||!f.getParentFile().getParentFile().equals(root(c).getCanonicalFile()))throw new IOException("Invalid recovery path");
        return read(f.getParentFile());
    }
    static ImageDecoder.Source source(Context c,Photo p)throws Exception{
        if(isLocal(p)){synchronized(LOCK){return ImageDecoder.createSource(find(c,p).data);}}
        return ImageDecoder.createSource(c.getContentResolver(),Uri.parse(p.uri));
    }
    static Entry stage(Context c,Photo p)throws Exception{synchronized(LOCK){
        ContentResolver r=c.getContentResolver();Uri original=Uri.parse(p.uri);
        if(!"content".equals(original.getScheme())||!"media".equals(original.getAuthority()))throw new IOException("Not a media-store image");
        // An interrupted earlier copy is never overwritten or duplicated.
        for(Entry existing:entries(c))if(existing.original().equals(original)&&existing.confirmed()==0)throw new IOException("Recovery copy already exists. Check Recently deleted.");
        File dir=new File(root(c),UUID.randomUUID().toString());if(!dir.mkdir())throw new IOException("No space for backup");
        File data=new File(dir,"photo");boolean saved=false;
        try{
            String hash;
            try(InputStream in=originalStream(r,original);FileOutputStream out=new FileOutputStream(data)){hash=TrashRules.digest(in,out);out.flush();out.getFD().sync();}
            if(data.length()<=0||!hash.equals(digest(data)))throw new IOException("Recovery copy verification failed");
            JSONObject m=new JSONObject();m.put("original",p.uri);m.put("name",p.name);m.put("albumKey",p.albumKey);m.put("album",p.album);m.put("path",p.path);m.put("mime",p.mime);m.put("date",p.date);m.put("width",p.width);m.put("height",p.height);m.put("length",data.length());m.put("sha256",hash);m.put("confirmedAt",0);m.put("restoreUri","");
            Entry e=new Entry(dir,m);save(e);saved=true;return e;
        }finally{if(!saved){data.delete();new AtomicFile(new File(dir,"meta.json")).delete();dir.delete();}}
    }}
    static void deleteOriginal(Context c,Entry staged)throws Exception{synchronized(LOCK){
        Entry e=read(staged.dir);if(e.confirmed()!=0)throw new IOException("Already trashed");
        // Recheck both copies after any system confirmation. If the photo
        // changed while waiting, leave the original untouched.
        if(!e.hash().equals(digest(e.data))||!e.hash().equals(sourceHash(c.getContentResolver(),e.original())))throw new IOException("Original or recovery copy changed");
        int n=c.getContentResolver().delete(e.original(),null,null);
        if(n!=1)throw new IOException("Original removal not confirmed; recovery copy retained");
        e.meta.put("confirmedAt",System.currentTimeMillis());save(e);
    }}
    static void cancel(Context c,Entry staged){synchronized(LOCK){try{Entry e=read(staged.dir);if(e.confirmed()==0&&e.hash().equals(sourceHash(c.getContentResolver(),e.original())))remove(e);}catch(Exception ignored){/* uncertainty: retain recovery copy */}}}
    static List<Photo> list(Context c)throws IOException{synchronized(LOCK){List<Photo> out=new ArrayList<>();for(Entry e:entries(c))out.add(e.photo());return GalleryLogic.sorted(out);}}
    static String retention(Context c,Photo p){synchronized(LOCK){try{Entry e=find(c,p);long days=TrashRules.daysLeft(e.confirmed(),System.currentTimeMillis());return days<0?"Recovery copy · expiry paused":days+" day"+(days==1?"":"s")+" remaining";}catch(Exception e){return "Recovery copy unavailable";}}}
    static void expire(Context c){synchronized(LOCK){try{long now=System.currentTimeMillis();for(Entry e:entries(c))if(TrashRules.expired(e.confirmed(),now,!e.restoreUri().isEmpty()))try{remove(e);}catch(IOException ignored){} }catch(IOException ignored){}}}
    static void restore(Context c,Photo photo)throws Exception{synchronized(LOCK){
        Entry e=find(c,photo);ContentResolver r=c.getContentResolver();if(!e.hash().equals(digest(e.data)))throw new IOException("Recovery copy integrity check failed");
        if(e.confirmed()==0){boolean same=false;try{same=e.hash().equals(sourceHash(r,e.original()));}catch(Exception ignored){/* original is absent or inaccessible */}if(same){remove(e);return;}}
        Uri dest=null;
        if(!e.restoreUri().isEmpty()){
            // If a previous restore was interrupted, first look for its exact
            // destination. Never insert another item blindly.
            dest=Uri.parse(e.restoreUri());boolean exists=false;
            try(android.database.Cursor cur=r.query(dest,new String[]{"_id","is_pending"},null,null,null)){
                if(cur!=null&&cur.moveToFirst()){exists=true;int pending=cur.getInt(1);
                    if(!e.hash().equals(sourceHash(r,dest)))throw new IOException("Interrupted restore needs review; recovery copy retained");
                    if(pending==1){ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.IS_PENDING,0);if(r.update(dest,v,null,null)!=1)throw new IOException("Cannot publish restored photo");}
                    if(!e.hash().equals(sourceHash(r,dest)))throw new IOException("Restored bytes could not be verified");
                    remove(e);return;
                }
            }catch(Exception failure){throw new IOException("Interrupted restore not verified; recovery copy retained",failure);}
            if(!exists){e.meta.put("restoreUri","");save(e);dest=null;}
        }
        String volume=e.original().getPathSegments().get(0);
        ContentValues v=new ContentValues();v.put(MediaStore.MediaColumns.DISPLAY_NAME,e.meta.optString("name","Photo"));v.put(MediaStore.MediaColumns.MIME_TYPE,e.meta.optString("mime","image/jpeg"));
        String path=e.meta.optString("path","");if(path.isEmpty())path="Pictures/Restored/";
        v.put(MediaStore.MediaColumns.RELATIVE_PATH,path);v.put(MediaStore.Images.ImageColumns.DATE_TAKEN,e.meta.optLong("date"));v.put(MediaStore.MediaColumns.IS_PENDING,1);
        // Do not silently change the original folder or volume on an error.
        dest=r.insert(MediaStore.Images.Media.getContentUri(volume),v);if(dest==null)throw new IOException("Original folder unavailable");
        boolean published=false,recorded=false;
        try{
            e.meta.put("restoreUri",dest.toString());save(e);recorded=true;
            try(InputStream in=new FileInputStream(e.data);OutputStream out=r.openOutputStream(dest,"w")){
                if(out==null)throw new IOException("Could not write restored photo");String h=TrashRules.digest(in,out);out.flush();if(!h.equals(e.hash()))throw new IOException("Restore copy changed");
            }
            if(!e.hash().equals(sourceHash(r,dest)))throw new IOException("Restored copy verification failed");
            ContentValues done=new ContentValues();done.put(MediaStore.MediaColumns.IS_PENDING,0);if(r.update(dest,done,null,null)!=1)throw new IOException("Cannot publish restored photo");published=true;
            if(!e.hash().equals(sourceHash(r,dest)))throw new IOException("Published photo verification failed");
            remove(e);
        }catch(Exception failure){
            if(!published){try{if(r.delete(dest,null,null)==1&&recorded){e.meta.put("restoreUri","");save(e);}}catch(Exception ignored){}}
            throw failure;
        }
    }}
}
