package com.classicfoo.gallery;

import android.content.*;
import android.database.Cursor;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import java.util.*;
import com.classicfoo.gallery.GalleryLogic.Photo;

final class MediaLibrary {
    static final Uri IMAGES=MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL);
    static List<Photo> read(ContentResolver resolver,boolean trash) {
        if(trash&&Build.VERSION.SDK_INT<30)return Collections.emptyList();
        String[] cols={"_id","_display_name","bucket_id","bucket_display_name","relative_path","mime_type","datetaken","date_added","_size","date_modified","width","height","volume_name"};
        List<Photo> result=new ArrayList<>();
        Bundle opts=new Bundle();
        if(Build.VERSION.SDK_INT>=30)opts.putInt(MediaStore.QUERY_ARG_MATCH_TRASHED,trash?MediaStore.MATCH_ONLY:MediaStore.MATCH_EXCLUDE);
        try(Cursor c=resolver.query(IMAGES,cols,opts,null)) {
            if(c==null)throw new IllegalStateException("Photo library unavailable");
            while(c.moveToNext()) {
                String volume=str(c,12,"external_primary"), name=str(c,1,"Photo"), album=str(c,3,"Other photos"), path=str(c,4,"");
                Uri uri=ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume),c.getLong(0));
                long date=c.getLong(6);if(date<=0)date=c.getLong(7)*1000L;
                result.add(new Photo(uri.toString(),name,volume+"|"+str(c,2,path),album,path,str(c,5,"image/*"),date,c.getLong(8),c.getLong(9),c.getInt(10),c.getInt(11)));
            }
        }
        return GalleryLogic.sorted(result);
    }
    private static String str(Cursor c,int i,String fallback){String s=c.getString(i);return s==null||s.isEmpty()?fallback:s;}
}
