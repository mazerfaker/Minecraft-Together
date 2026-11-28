package ua.minecrafttogether;

import java.util.*;
public final class GuestWorldCacheTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Guest world cache check "+count);}
    public static void main(String[] args){
        var a=new GuestChunkIndex<String>(2);var b=new GuestChunkIndex<String>(2);
        a.put(-1,2,"first");a.put(0,0,"second");
        check(a.get(-1,2).equals("first")&&b.get(-1,2)==null);
        a.put(3,4,"third");check(a.get(0,0)==null&&a.size()==2);
        a.put(-1,2,"replacement");check(a.size()==2&&a.get(-1,2).equals("replacement"));
        a.forget(-1,2);check(a.size()==1&&a.get(-1,2)==null);
        a.clear();check(a.size()==0&&b.size()==0);
        check(GuestChunkIndex.sectionIndex(-64,-64,24)==0);
        check(GuestChunkIndex.sectionIndex(-65,-64,24)==-1);
        check(GuestChunkIndex.sectionIndex(-1,-64,24)==3);
        check(GuestChunkIndex.sectionIndex(319,-64,24)==23);
        check(GuestChunkIndex.sectionIndex(320,-64,24)==-1);
        check(GuestChunkIndex.sectionIndex(Integer.MIN_VALUE,-64,24)==-1);
        var light=new GuestLightLayers(26);var other=new GuestLightLayers(26);
        var mask=new BitSet();mask.set(2);var empty=new BitSet();
        byte[] bytes=new byte[2048];bytes[0]=(byte)0xA3;
        check(light.apply(mask,empty,List.of(bytes)));
        check(light.value(2,0,0,0)==3&&light.value(2,1,0,0)==10);
        bytes[0]=0;check(light.value(2,1,0,0)==10&&other.value(2,1,0,0)==-1);
        check(!light.apply(mask,mask,List.of(bytes)));
        check(!light.apply(mask,empty,List.of(new byte[7])));
        check(!light.apply(mask,empty,List.of()));
        check(light.value(2,1,0,0)==10);
        empty.set(2);mask.clear();check(light.apply(mask,empty,List.of()));
        check(light.value(2,1,0,0)==0);
        check(light.value(-1,0,0,0)==-1&&light.value(2,16,0,0)==-1);
        empty.set(26);check(!light.apply(mask,empty,List.of()));
        System.out.println("PASS: "+count+" guest chunk index and light layer assertions");
    }
}
