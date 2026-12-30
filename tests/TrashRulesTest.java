package com.classicfoo.gallery;
import java.io.*;
public class TrashRulesTest {
 public static void main(String[] args)throws Exception{
  long start=1700000000000L,t=TrashRules.RETENTION_MS;
  if(TrashRules.expired(0,start+t,false)||TrashRules.expired(start,start+t-1,false)||!TrashRules.expired(start,start+t,false)||TrashRules.expired(start,start+t,true)||TrashRules.expired(start,start-1,false))throw new AssertionError("Expiry boundary or unsafe unfinished deletion");
  if(TrashRules.daysLeft(start,start)!=10||TrashRules.daysLeft(start,start+86400000)!=9||TrashRules.daysLeft(start,start+t)!=0||TrashRules.daysLeft(0,start)!=-1)throw new AssertionError("Remaining days");
  byte[] data={0,12,100,-1,0};ByteArrayOutputStream copy=new ByteArrayOutputStream();
  String a=TrashRules.digest(new ByteArrayInputStream(data),copy),b=TrashRules.digest(new ByteArrayInputStream(copy.toByteArray()),null);
  if(!a.equals(b)||!java.util.Arrays.equals(data,copy.toByteArray())||a.equals(TrashRules.digest(new ByteArrayInputStream(new byte[]{0,12,100,-1}),null)))throw new AssertionError("Byte verification");
  System.out.println("Trash expiry and integrity tests passed");
 }
}
