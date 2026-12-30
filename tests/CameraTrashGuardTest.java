package com.classicfoo.gallery;
public final class CameraTrashGuardTest {
    static void check(boolean test){if(!test)throw new AssertionError("Trash guard");}
    public static void main(String[] args){
        String c=CameraTrashGuard.CAMERA,a=CameraTrashGuard.ACTION,p="DCIM/Classicfoo Camera/";
        check(CameraTrashGuard.authorized(c,true,a));
        check(!CameraTrashGuard.authorized(c,false,a));
        check(!CameraTrashGuard.authorized("another.app",true,a));
        check(!CameraTrashGuard.authorized(null,true,a));
        check(!CameraTrashGuard.authorized(c,true,"android.intent.action.VIEW"));
        check(CameraTrashGuard.uri("content","media","/external/images/media/123"));
        check(CameraTrashGuard.uri("content","media","/external_primary/images/media/123"));
        check(!CameraTrashGuard.uri("file","media","/external/images/media/123"));
        check(!CameraTrashGuard.uri("content","media","/external/images/media"));
        check(!CameraTrashGuard.uri("content","other","/external/images/media/123"));
        check(!CameraTrashGuard.uri("content","media","/external/images/media/123/"));
        check(CameraTrashGuard.photo(c,p,"external_primary","image/jpeg",0));
        check(!CameraTrashGuard.photo(c,p,"external_primary","image/jpeg",1));
        check(!CameraTrashGuard.photo("other.app",p,"external_primary","image/jpeg",0));
        check(!CameraTrashGuard.photo(c,"DCIM/Other/","external_primary","image/jpeg",0));
        check(!CameraTrashGuard.photo(c,p,"external_primary","video/mp4",0));
        check(!CameraTrashGuard.photo(c,p,"external","image/jpeg",0));
        System.out.println("Camera trash caller and item guard tests passed");
    }
}
