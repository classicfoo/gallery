package com.classicfoo.gallery;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

/** C Fast: short, interruptible visual transitions, never delaying data access or actions. */
final class GalleryMotion {
    static final long DURATION=120;
    static final int NONE=0, NEXT=1, PREVIOUS=-1, OPEN=2, DELETE=3;

    private GalleryMotion(){}
    static boolean enabled(){return ValueAnimator.areAnimatorsEnabled();}
    static void ripple(View v, boolean dark){
        GradientDrawable mask=new GradientDrawable();
        mask.setColor(Color.WHITE);mask.setCornerRadius(32*v.getResources().getDisplayMetrics().density);
        v.setForeground(new RippleDrawable(ColorStateList.valueOf(dark?0x33ffffff:0x20171717),null,mask));
    }
    static void reset(View v){v.animate().cancel();v.setAlpha(1f);v.setScaleX(1f);v.setScaleY(1f);v.setTranslationX(0f);v.setTranslationY(0f);}
    static void reveal(View v,float y){
        if(v==null||!enabled())return;
        v.animate().cancel();v.setAlpha(.72f);v.setTranslationY(y);
        v.animate().alpha(1f).translationY(0f).setDuration(DURATION).setInterpolator(new DecelerateInterpolator()).start();
    }
    static void tile(View v,boolean checked){
        v.animate().cancel();float scale=checked?.95f:1f, alpha=checked?.88f:1f;
        if(!enabled()){v.setAlpha(alpha);v.setScaleX(scale);v.setScaleY(scale);return;}
        v.animate().alpha(alpha).scaleX(scale).scaleY(scale).setDuration(DURATION).setInterpolator(new DecelerateInterpolator()).start();
    }
    static void pulse(View v){
        if(!enabled())return;
        v.animate().cancel();v.setScaleX(.88f);v.setScaleY(.88f);
        v.animate().scaleX(1f).scaleY(1f).setDuration(DURATION).setInterpolator(new DecelerateInterpolator()).start();
    }
    static void reflow(View v,int x,int y){
        if(!enabled()||(x==0&&y==0))return;
        // Limit travel to the size of one row/column so bulk removal cannot fly
        // tiles in from far off screen. The cell and its touch bounds stay put.
        float dx=Math.max(-v.getWidth(),Math.min(v.getWidth(),x));
        float dy=Math.max(-v.getHeight(),Math.min(v.getHeight(),y));
        v.animate().cancel();v.setTranslationX(dx);v.setTranslationY(dy);
        v.animate().translationX(0).translationY(0).setDuration(DURATION).setInterpolator(new DecelerateInterpolator()).start();
    }
}
