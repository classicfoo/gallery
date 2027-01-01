package com.classicfoo.gallery;
import java.time.*;import java.util.*;
public class GalleryLogicTest {
 public static void main(String[] args) {
  ZoneId z=ZoneId.of("Australia/Sydney");LocalDate now=LocalDate.of(2026,12,30);
  long morning=now.atStartOfDay(z).plusHours(8).toInstant().toEpochMilli();
  GalleryLogic.Photo a=new GalleryLogic.Photo("a","IMG_001","cam","Camera","DCIM/Camera","image/jpeg",morning,10,1,100,100);
  GalleryLogic.Photo b=new GalleryLogic.Photo("b","IMG_002","cam2","Camera","Other/Camera","image/jpeg",morning-86400000,10,1,100,100);
  GalleryLogic.Photo c=new GalleryLogic.Photo("c","IMG_003","cam","Camera","DCIM/Camera","image/jpeg",morning+1000,10,1,100,100);
  List<GalleryLogic.Photo> data=GalleryLogic.sorted(Arrays.asList(a,b,c));
  if(!data.get(0).uri.equals("c")||GalleryLogic.group(data,false,z,now).size()!=2||GalleryLogic.group(data,true,z,now).size()!=2)throw new AssertionError("grouping or sort");
  if(GalleryLogic.filtered(data,"cam",false,Set.of(),"",z,now).size()!=2)throw new AssertionError("album filter");
  if(GalleryLogic.filtered(data,"",true,Set.of("b"),"yesterday",z,now).size()!=1)throw new AssertionError("favourite + search");
  if(GalleryLogic.filtered(data,"",false,Set.of(),"IMG_002",z,now).size()!=1)throw new AssertionError("filename search");
  List<GalleryLogic.Photo> order=List.of(a,b,c);
  if(GalleryLogic.viewerIndexAfterRemoval(order,"a",Set.of("a"))!=0)throw new AssertionError("first -> next");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"b",Set.of("b"))!=1)throw new AssertionError("middle -> next");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"c",Set.of("c"))!=1)throw new AssertionError("last -> previous");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"c",Set.of("a","c"))!=0)throw new AssertionError("last -> surviving previous");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"c",Set.of("a"))!=1)throw new AssertionError("current survives");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"a",Set.of("a","b","c"))!=-1)throw new AssertionError("empty viewer");
  if(GalleryLogic.viewerIndexAfterRemoval(order,"a",Set.of())!=0)throw new AssertionError("cancelled deletion");
  Set<String> pending=new HashSet<>(Set.of("a","b"));
  if(GalleryLogic.without(order,pending).size()!=1||order.size()!=3)throw new AssertionError("pending hidden without mutating original");
  // Only a is verified moved; b must reappear when queued move fails.
  List<GalleryLogic.Photo> verified=GalleryLogic.without(order,Set.of("a"));
  pending.clear();if(GalleryLogic.without(verified,pending).size()!=2||!verified.get(0).uri.equals("b"))throw new AssertionError("failure rollback keeps original");
  System.out.println("Gallery logic tests passed");
 }
}
