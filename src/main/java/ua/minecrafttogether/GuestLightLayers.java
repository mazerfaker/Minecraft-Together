package ua.minecrafttogether;

import java.util.*;

/** Own copies of sky/block nibble arrays, including explicit empty layers. */
final class GuestLightLayers {
    private final int count;
    private final byte[][] layers;
    GuestLightLayers(int count){if(count<1||count>66)throw new IllegalArgumentException("light count");this.count=count;layers=new byte[count][];}
    boolean valid(BitSet populated,BitSet empty,List<byte[]> updates){
        if(populated.length()>count||empty.length()>count||populated.intersects(empty)||populated.cardinality()!=updates.size())return false;
        for(byte[] bytes:updates)if(bytes==null||bytes.length!=2048)return false;
        return true;
    }
    boolean apply(BitSet populated,BitSet empty,List<byte[]> updates){
        if(!valid(populated,empty,updates))return false;
        int i=0;
        for(int bit=populated.nextSetBit(0);bit>=0;bit=populated.nextSetBit(bit+1))layers[bit]=updates.get(i++).clone();
        for(int bit=empty.nextSetBit(0);bit>=0;bit=empty.nextSetBit(bit+1))layers[bit]=new byte[2048];
        return true;
    }
    int value(int layer,int x,int y,int z){
        if(layer<0||layer>=count||x<0||x>15||y<0||y>15||z<0||z>15||layers[layer]==null)return -1;
        int index=(y<<8)|(z<<4)|x;
        return (layers[layer][index>>1]>>((index&1)*4))&15;
    }
}
