package com.classicfoo.gallery;

/** Only use thumbnails that represent the entire photo, not cropped squares. */
final class PreviewPolicy {
    static boolean sameAspect(int photoWidth,int photoHeight,int previewWidth,int previewHeight){
        if(photoWidth<=0||photoHeight<=0||previewWidth<=0||previewHeight<=0)return false;
        double original=(double)photoWidth/photoHeight, preview=(double)previewWidth/previewHeight;
        // Allow thumbnail rounding, but do not stretch a centre-cropped grid tile.
        return Math.abs(Math.log(original/preview))<=0.025;
    }
}
