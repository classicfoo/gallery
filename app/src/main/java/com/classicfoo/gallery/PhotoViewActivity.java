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
        ImageButton back=new ImageButton(this);back.setImageResource(R.drawable.ic_back);back.setImageTintList(ColorStateList.valueOf(FG));back.setBackgroundColor(Color.TRANSPARENT);back.setContentDescription("Back");back.setOnClickListener(v->finish());bar.addView(back,new LinearLayout.LayoutParams(dp(48),dp(48)));
        TextView title=new TextView(this);title.setText("Photo");title.setTextColor(FG);title.setTextSize(18);bar.addView(title,new LinearLayout.LayoutParams(0,-2,1));
        ImageButton library=new ImageButton(this);library.setImageResource(R.drawable.ic_grid);library.setImageTintList(ColorStateList.valueOf(FG));library.setBackgroundColor(Color.TRANSPARENT);library.setContentDescription("Open gallery");library.setOnClickListener(v->startActivity(new Intent(this,MainActivity.class)));bar.addView(library,new LinearLayout.LayoutParams(dp(48),dp(48)));
        root.addView(bar);
        FrameLayout stage=new FrameLayout(this);root.addView(stage,new LinearLayout.LayoutParams(-1,0,1));ZoomImage image=new ZoomImage();stage.addView(image,new FrameLayout.LayoutParams(-1,-1));
        TextView status=new TextView(this);status.setGravity(Gravity.CENTER);status.setText("Loading photo…");status.setTextColor(0xffaaaaaa);status.setTextSize(15);stage.addView(status,new FrameLayout.LayoutParams(-1,-1));
        setContentView(root);root.requestApplyInsets();
        Intent intent=getIntent();Uri uri=intent.getData();String type=intent.getType();
        if(!Intent.ACTION_VIEW.equals(intent.getAction())||uri==null||(type!=null&&!type.startsWith("image/"))){status.setText("No image was supplied");return;}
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
                bitmap=ImageDecoder.decodeBitmap(source,(d,i,s)->{int w=i.getSize().getWidth(),h=i.getSize().getHeight();float scale=Math.min(1f,2560f/Math.max(w,h));d.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);});
            }catch(Exception|OutOfMemoryError ignored){}
            final Bitmap result=bitmap;main.post(()->{if(destroyed)return;if(result==null)status.setText("Unable to open this image");else{image.setImageBitmap(result);status.setVisibility(View.GONE);}});
        });
    }
    @Override protected void onDestroy(){destroyed=true;main.removeCallbacksAndMessages(null);io.shutdownNow();super.onDestroy();}
    private final class ZoomImage extends ImageView{
        float zoom=1,x=0,y=0,lastX,lastY; boolean multi;
        final ScaleGestureDetector pinch;final GestureDetector doubleTap;
        ZoomImage(){super(PhotoViewActivity.this);setScaleType(ScaleType.FIT_CENTER);setContentDescription("Photo. Pinch or double tap to zoom.");
            pinch=new ScaleGestureDetector(PhotoViewActivity.this,new ScaleGestureDetector.SimpleOnScaleGestureListener(){@Override public boolean onScale(ScaleGestureDetector d){zoom=Math.max(1,Math.min(4,zoom*d.getScaleFactor()));apply();return true;}});
            doubleTap=new GestureDetector(PhotoViewActivity.this,new GestureDetector.SimpleOnGestureListener(){@Override public boolean onDown(MotionEvent e){return true;}@Override public boolean onDoubleTap(MotionEvent e){zoom=zoom>1?1:2.5f;apply();return true;}});
        }
        private void apply(){float mx=getWidth()*(zoom-1)/2f,my=getHeight()*(zoom-1)/2f;x=Math.max(-mx,Math.min(mx,x));y=Math.max(-my,Math.min(my,y));setScaleX(zoom);setScaleY(zoom);setTranslationX(x);setTranslationY(y);}
        @Override public boolean onTouchEvent(MotionEvent e){pinch.onTouchEvent(e);doubleTap.onTouchEvent(e);switch(e.getActionMasked()){
            case MotionEvent.ACTION_DOWN:multi=false;lastX=e.getRawX();lastY=e.getRawY();return true;
            case MotionEvent.ACTION_POINTER_DOWN:multi=true;return true;
            case MotionEvent.ACTION_MOVE:if(e.getPointerCount()>1){multi=true;return true;}if(zoom>1&&!multi){x+=e.getRawX()-lastX;y+=e.getRawY()-lastY;apply();}lastX=e.getRawX();lastY=e.getRawY();return true;
            case MotionEvent.ACTION_UP:performClick();return true;default:return true;
        }}
        @Override public boolean performClick(){super.performClick();return true;}
    }
}
