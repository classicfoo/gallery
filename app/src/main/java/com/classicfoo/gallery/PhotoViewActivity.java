package com.classicfoo.gallery;

import android.app.Activity;
import android.content.*;
import android.content.res.ColorStateList;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.File;
import java.util.concurrent.*;

/** Open exactly the image requested by another app. No library permission
 * prompt or mutation is needed for a content URI the caller grants access to. */
public final class PhotoViewActivity extends Activity {
    private final ExecutorService io=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean destroyed;
    private static final int BG=0xff101010, FG=0xffffffff;
    private int dp(int x){return Math.round(x*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state);
        getWindow().setStatusBarColor(BG);getWindow().setNavigationBarColor(BG);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(BG);
        if(Build.VERSION.SDK_INT>=30){root.setOnApplyWindowInsetsListener((v,i)->{Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(in.left,in.top,in.right,in.bottom);return i;});if(getWindow().getInsetsController()!=null)getWindow().getInsetsController().setSystemBarsAppearance(0,WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS|WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS);}
        LinearLayout bar=new LinearLayout(this);bar.setGravity(Gravity.CENTER_VERTICAL);bar.setPadding(dp(8),dp(4),dp(8),dp(4));
        ImageButton back=new ImageButton(this);back.setImageResource(R.drawable.ic_back);back.setImageTintList(ColorStateList.valueOf(FG));back.setBackgroundColor(Color.TRANSPARENT);GalleryMotion.ripple(back,true);back.setContentDescription("Back");back.setOnClickListener(v->finish());bar.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=new TextView(this);title.setText("Photo");title.setTextColor(FG);title.setTextSize(18);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton library=new ImageButton(this);library.setImageResource(R.drawable.ic_grid);library.setImageTintList(ColorStateList.valueOf(FG));library.setBackgroundColor(Color.TRANSPARENT);GalleryMotion.ripple(library,true);library.setContentDescription("Open gallery");library.setOnClickListener(v->startActivity(new Intent(this,MainActivity.class)));bar.addView(library,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(bar);
        FrameLayout stage=new FrameLayout(this);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));ZoomPhotoView image=new ZoomPhotoView(this);stage.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView status=new TextView(this);status.setGravity(Gravity.CENTER);status.setText("");status.setVisibility(View.GONE);status.setTextColor(0xffaaaaaa);status.setTextSize(15);stage.addView(status,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);root.requestApplyInsets();
        Intent intent=getIntent();Uri uri=intent.getData();String type=intent.getType();
        if(!Intent.ACTION_VIEW.equals(intent.getAction())||uri==null||(type!=null&&!type.startsWith("image/"))){status.setText("No image was supplied");status.setVisibility(View.VISIBLE);return;}
        io.execute(()->{Bitmap bitmap=null;
            try{
                ImageDecoder.Source source;
                if("content".equals(uri.getScheme()))source=ImageDecoder.createSource(getContentResolver(),uri);
                else if("file".equals(uri.getScheme())){
                    // Legacy file intents are limited to public shared storage.
                    File f=new File(uri.getPath()).getCanonicalFile();String path=f.getPath();
                    if(!path.startsWith("/storage/")||path.contains("/Android/data/")||path.contains("/Android/obb/")||!f.isFile())throw new SecurityException("Not a shared image");
                    source=ImageDecoder.createSource(f);
                }else throw new SecurityException("Only local images supported");
                try{
                    Bitmap preview=MainActivity.decodeFrame(source,640);
                    if(preview!=null)main.post(()->{if(!destroyed){image.setImageBitmap(preview);image.animateArrival(GalleryMotion.OPEN);}});
                }catch(Exception|OutOfMemoryError ignored){}
                bitmap=MainActivity.decodeFrame(source,2560);
            }catch(Exception|OutOfMemoryError ignored){}
            final Bitmap result=bitmap;main.post(()->{if(destroyed)return;if(result==null){if(image.hasImage())Toast.makeText(this,"Couldn't load a sharper preview",Toast.LENGTH_SHORT).show();else{status.setText("Unable to open this image");status.setVisibility(View.VISIBLE);}}else{boolean had=image.hasImage();image.upgradeImageBitmap(result);if(!had)image.animateArrival(GalleryMotion.OPEN);}});
        });
    }
    @Override protected void onDestroy(){destroyed=true;main.removeCallbacksAndMessages(null);io.shutdownNow();super.onDestroy();}
}
