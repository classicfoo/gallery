package com.classicfoo.gallery;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
public final class GalleryLogic {
    public static final class Photo {
        public final String uri,name,albumKey,album,path,mime; public final long date,size,modified; public final int width,height;
        public Photo(String uri,String name,String albumKey,String album,String path,String mime,long date,long size,long modified,int width,int height) {
            this.uri=uri;this.name=name;this.albumKey=albumKey;this.album=album;this.path=path;this.mime=mime;this.date=date;this.size=size;this.modified=modified;this.width=width;this.height=height;
        }
    }
    public static String day(Photo p, ZoneId zone, LocalDate now) {
        LocalDate date=Instant.ofEpochMilli(p.date).atZone(zone).toLocalDate();
        if(p.date<=0)return "Unknown date";
        if(date.equals(now))return "Today";
        if(date.equals(now.minusDays(1)))return "Yesterday";
        return date.format(DateTimeFormatter.ofPattern("EEE, d MMM uuuu",Locale.getDefault()));
    }
    public static List<Photo> filtered(List<Photo> source,String album,boolean fav,Set<String> favourites,String query,ZoneId zone,LocalDate now) {
        List<Photo> out=new ArrayList<>();
        String q=query.trim().toLowerCase(Locale.ROOT);
        for(Photo p:source) {
            if(!album.isEmpty()&&!album.equals(p.albumKey))continue;
            if(fav&&!favourites.contains(p.uri))continue;
            if(q.isEmpty()){out.add(p);continue;}
            String hay=(p.name+" "+p.album+" "+p.path+" "+day(p,zone,now)).toLowerCase(Locale.ROOT);
            if(hay.contains(q))out.add(p);
        }
        return out;
    }
    // Keep pending items out of every gallery view without modifying the source list.
    public static List<Photo> without(List<Photo> photos,Set<String> hidden){
        if(hidden.isEmpty())return photos;
        ArrayList<Photo> result=new ArrayList<>(Math.max(0,photos.size()-hidden.size()));
        for(Photo photo:photos)if(!hidden.contains(photo.uri))result.add(photo);
        return result;
    }
    public static LinkedHashMap<String,List<Photo>> group(List<Photo> photos,boolean albums,ZoneId zone,LocalDate now) {
        LinkedHashMap<String,List<Photo>> out=new LinkedHashMap<>();
        Map<LocalDate,String> labels=new HashMap<>();
        for(Photo p:photos){
            String label;
            if(albums)label=p.albumKey;
            else if(p.date<=0)label="Unknown date";
            else{LocalDate date=Instant.ofEpochMilli(p.date).atZone(zone).toLocalDate();label=labels.computeIfAbsent(date,key->day(p,zone,now));}
            out.computeIfAbsent(label,k->new ArrayList<>()).add(p);
        }
        return out;
    }
    // Preserve the current photo if it survives; otherwise prefer the next
    // surviving photo in viewing order, falling back to the previous one.
    public static int viewerIndexAfterRemoval(List<Photo> ordered,String current,Set<String> removed){
        int old=-1;for(int i=0;i<ordered.size();i++)if(ordered.get(i).uri.equals(current)){old=i;break;}
        if(old<0)return -1;
        int chosen=old;while(chosen<ordered.size()&&removed.contains(ordered.get(chosen).uri))chosen++;
        if(chosen==ordered.size()){chosen=old-1;while(chosen>=0&&removed.contains(ordered.get(chosen).uri))chosen--;}
        if(chosen<0)return -1;
        int index=0;for(int i=0;i<chosen;i++)if(!removed.contains(ordered.get(i).uri))index++;
        return index;
    }
    public static List<Photo> sorted(List<Photo> photos){
        List<Photo> out=new ArrayList<>(photos);out.sort(Comparator.comparingLong((Photo p)->p.date).reversed().thenComparing(p->p.uri));return out;
    }
}
