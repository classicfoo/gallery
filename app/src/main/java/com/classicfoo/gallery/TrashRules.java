package com.classicfoo.gallery;
import java.io.*;
import java.security.*;
public final class TrashRules {
    public static final long RETENTION_MS=10L*24*60*60*1000;
    public static boolean expired(long confirmedAt,long now,boolean restoring){
        return !restoring&&confirmedAt>0&&now>=confirmedAt&&now-confirmedAt>=RETENTION_MS;
    }
    public static long daysLeft(long confirmedAt,long now){
        if(confirmedAt<=0)return -1;
        return Math.max(0,(RETENTION_MS-Math.max(0,now-confirmedAt)+86400000-1)/86400000);
    }
    public static String digest(InputStream in,OutputStream out)throws IOException{
        MessageDigest md;
        try{md=MessageDigest.getInstance("SHA-256");}catch(NoSuchAlgorithmException impossible){throw new IOException(impossible);}
        byte[] buf=new byte[64*1024];int n;
        while((n=in.read(buf))!=-1){if(n==0)continue;md.update(buf,0,n);if(out!=null)out.write(buf,0,n);}
        StringBuilder s=new StringBuilder(64);for(byte b:md.digest())s.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return s.toString();
    }
}
