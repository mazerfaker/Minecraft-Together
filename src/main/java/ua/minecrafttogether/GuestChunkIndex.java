package ua.minecrafttogether;

import java.util.*;

/** Bounded worker-owned chunk table, independent of Minecraft's primary cache. */
final class GuestChunkIndex<T> {
    record Key(int x,int z){}
    private final int limit;
    private final LinkedHashMap<Key,T> data=new LinkedHashMap<>(16,.75f,true);
    GuestChunkIndex(int limit){if(limit<1||limit>1024)throw new IllegalArgumentException("limit");this.limit=limit;}
    void put(int x,int z,T chunk){
        data.put(new Key(x,z),Objects.requireNonNull(chunk));
        if(data.size()>limit)data.remove(data.keySet().iterator().next());
    }
    T get(int x,int z){return data.get(new Key(x,z));}
    void forget(int x,int z){data.remove(new Key(x,z));}
    int size(){return data.size();}
    void clear(){data.clear();}
    static int sectionIndex(int blockY,int minY,int count){
        long offset=(long)Math.floorDiv(blockY,16)-Math.floorDiv(minY,16);
        return offset>=0&&offset<count?(int)offset:-1;
    }
}
