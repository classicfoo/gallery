package com.classicfoo.gallery;

import java.util.List;
import java.util.Set;

/** Applies only the delta between two contiguous ranges with a fixed anchor. */
final class SelectionRange {
    static void adjust(List<String> ordered,Set<String> selected,Set<String> prior,int anchor,int oldEnd,int newEnd){
        int oldMin=Math.min(anchor,oldEnd),oldMax=Math.max(anchor,oldEnd);
        int newMin=Math.min(anchor,newEnd),newMax=Math.max(anchor,newEnd);
        for(int i=oldMin;i<newMin;i++)remove(ordered,selected,prior,i);
        for(int i=newMax+1;i<=oldMax;i++)remove(ordered,selected,prior,i);
        for(int i=newMin;i<oldMin;i++)selected.add(ordered.get(i));
        for(int i=oldMax+1;i<=newMax;i++)selected.add(ordered.get(i));
    }
    private static void remove(List<String> ordered,Set<String> selected,Set<String> prior,int i){
        String uri=ordered.get(i);if(!prior.contains(uri))selected.remove(uri);
    }
}
