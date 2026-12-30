package com.classicfoo.gallery;

import android.Manifest;
import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.net.Uri;
import android.os.*;
import android.provider.MediaStore;
import android.view.Gravity;
import android.widget.*;
import java.util.concurrent.*;
import com.classicfoo.gallery.GalleryLogic.Photo;

/** Single-photo Android 10 recovery-bin handoff. Only the signed Classicfoo
 * Camera can invoke this operation, and only for a photo it owns in its folder.
 * It uses the same verified, ten-day recovery store as Gallery itself. */
public final class CameraTrashActivity extends Activity {
    private static final String CAMERA=CameraTrashGuard.CAMERA;
    private static final String SIGNER="b136fd5ecf51567b8fb111f1c1858bf8104a578329d69ae6a4c930ae300c9baf";
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private Uri requested;
    private LocalTrash.Entry pending;
    private boolean busy;
    private static byte[] cert(){byte[] b=new byte[32];for(int i=0;i<b.length;i++)b[i]=(byte)Integer.parseInt(SIGNER.substring(i*2,i*2+2),16);return b;}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);
        // A recreated/interrupted request must not issue a fresh delete.
        if(state!=null||Build.VERSION.SDK_INT!=29||!CameraTrashGuard.authorized(getCallingPackage(),
                getPackageManager().hasSigningCertificate(CAMERA,cert(),PackageManager.CERT_INPUT_SHA256),getIntent().getAction())){finish();return;}
        requested=getIntent().getData();
        if(requested==null||!CameraTrashGuard.uri(requested.getScheme(),requested.getAuthority(),requested.getPath())){finish();return;}
        TextView t=new TextView(this);t.setText("Moving photo to Trash…");t.setGravity(Gravity.CENTER);
        t.setTextSize(16);t.setTextColor(Color.WHITE);t.setBackgroundColor(0xff101010);setContentView(t);
        getWindow().setStatusBarColor(0xff101010);getWindow().setNavigationBarColor(0xff101010);
        getWindow().getDecorView().setSystemUiVisibility(0);
        if(checkSelfPermission(Manifest.permission.ACCESS_MEDIA_LOCATION)!=PackageManager.PERMISSION_GRANTED){
            requestPermissions(new String[]{Manifest.permission.ACCESS_MEDIA_LOCATION},1);
        }else stage();
    }
    private Photo readPhoto(){
        String[] cols={"_id","_display_name","bucket_id","bucket_display_name","relative_path","mime_type","datetaken","date_added","_size","date_modified","width","height","volume_name","owner_package_name","is_pending"};
        try(Cursor c=getContentResolver().query(requested,cols,null,null,null)){
            if(c==null||!c.moveToFirst())throw new SecurityException("Not an owned camera photo");
            String path=c.getString(4),volume=c.getString(12),mime=c.getString(5);
            if(!CameraTrashGuard.photo(c.getString(13),path,volume,mime,c.getInt(14)))throw new SecurityException("Not an owned camera photo");
            Uri uri=ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume),c.getLong(0));
            long date=c.getLong(6);if(date<=0)date=c.getLong(7)*1000L;
            return new Photo(uri.toString(),c.getString(1),volume+"|"+c.getString(2),c.getString(3),path,mime,date,c.getLong(8),c.getLong(9),c.getInt(10),c.getInt(11));
        }
    }
    private void stage(){
        if(busy)return;busy=true;
        io.execute(()->{
            LocalTrash.Entry staged=null;
            try{staged=LocalTrash.stage(this,readPhoto());LocalTrash.deleteOriginal(this,staged);done(true,null);}
            catch(RecoverableSecurityException ask){
                LocalTrash.Entry e=staged;
                runOnUiThread(()->{
                    if(e==null||isFinishing()||isDestroyed()){if(e==null)done(false,"Could not prepare recovery copy");return;}
                    pending=e;try{startIntentSenderForResult(ask.getUserAction().getActionIntent().getIntentSender(),2,null,0,0,0);}
                    catch(Exception err){io.execute(()->{LocalTrash.cancel(this,e);done(false,"Android could not approve trash");});}
                });
            }catch(Exception error){if(staged!=null)LocalTrash.cancel(this,staged);done(false,"Could not safely move photo to Trash");}
        });
    }
    private void done(boolean ok,String message){
        runOnUiThread(()->{if(isFinishing()||isDestroyed())return;busy=false;
            if(ok){try{TrashExpiryJob.schedule(this);}catch(RuntimeException ignored){}setResult(RESULT_OK);}
            else if(message!=null)Toast.makeText(this,message,Toast.LENGTH_LONG).show();
            finish();
        });
    }
    @Override public void onRequestPermissionsResult(int request,String[] permissions,int[] results){
        super.onRequestPermissionsResult(request,permissions,results);
        if(request==1){if(results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)stage();else done(false,"Photo location permission is required to preserve the original.");}
    }
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);
        if(request!=2)return;
        LocalTrash.Entry e=pending;pending=null;
        if(e==null){done(false,null);return;}
        io.execute(()->{if(result!=RESULT_OK){LocalTrash.cancel(this,e);done(false,null);return;}
            try{LocalTrash.deleteOriginal(this,e);done(true,null);}
            catch(Exception err){LocalTrash.cancel(this,e);done(false,"Could not safely move photo to Trash");}
        });
    }
    @Override public void onBackPressed(){if(!busy)super.onBackPressed();}
    @Override protected void onDestroy(){io.shutdown();super.onDestroy();}
}
