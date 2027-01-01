package com.classicfoo.gallery;
import java.util.*;
public final class SelectionRangeTest {
    static void assertSet(Set<String> actual,String... expected){
        if(!actual.equals(new HashSet<>(Arrays.asList(expected))))throw new AssertionError(actual+" differs from "+Arrays.toString(expected));
    }
    public static void main(String[] args){
        List<String> shown=Arrays.asList("a","b","c","d","e","f","g");
        Set<String> prior=new HashSet<>(Arrays.asList("a","e","g"));
        Set<String> selected=new HashSet<>(prior);selected.add("c");
        SelectionRange.adjust(shown,selected,prior,2,2,5);
        assertSet(selected,"a","c","d","e","f","g");
        SelectionRange.adjust(shown,selected,prior,2,5,3);
        assertSet(selected,"a","c","d","e","g");
        SelectionRange.adjust(shown,selected,prior,2,3,1);
        assertSet(selected,"a","b","c","e","g");
        SelectionRange.adjust(shown,selected,prior,2,1,2);
        assertSet(selected,"a","c","e","g");
        System.out.println("Selection range checks passed.");
    }
}
