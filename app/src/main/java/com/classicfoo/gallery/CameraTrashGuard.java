package com.classicfoo.gallery;
final class CameraTrashGuard {
    static final String CAMERA="com.classicfoo.camera";
    static final String ACTION="com.classicfoo.gallery.TRASH_CAMERA_PHOTO";
    static boolean authorized(String caller,boolean signed,String action){
        return CAMERA.equals(caller)&&signed&&ACTION.equals(action);
    }
    static boolean uri(String scheme,String authority,String path){
        return "content".equals(scheme)&&"media".equals(authority)&&path!=null&&path.matches("/external(_primary)?/images/media/[0-9]+");
    }
    static boolean photo(String owner,String path,String volume,String mime,int pending){
        return CAMERA.equals(owner)&&("DCIM/Classicfoo Camera/".equals(path)||"DCIM/Classicfoo Camera".equals(path))&&
            "external_primary".equals(volume)&&mime!=null&&mime.startsWith("image/")&&pending==0;
    }
}
