package ua.minecrafttogether;

import java.util.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Immutable terrain handoff: packet metadata plus owned chunk section bytes and heightmaps.
 * Block entities intentionally excluded until their lifecycle is isolated.
 */
record GuestNativeSeed(ClientboundLoginPacket login,int x,int z,byte[] sections,Map<Heightmap.Types,long[]> heightmaps,BlockPos sample,BlockState expected){
    GuestNativeSeed{
        Objects.requireNonNull(login);Objects.requireNonNull(sample);Objects.requireNonNull(expected);
        if(sections==null||sections.length==0||sections.length>2*1024*1024)throw new IllegalArgumentException("Chunk bytes");
        sections=sections.clone();heightmaps=copy(heightmaps);
    }
    private static Map<Heightmap.Types,long[]> copy(Map<Heightmap.Types,long[]> source){
        var out=new EnumMap<Heightmap.Types,long[]>(Heightmap.Types.class);
        source.forEach((k,v)->out.put(k,v.clone()));return Collections.unmodifiableMap(out);
    }
    @Override public byte[] sections(){return sections.clone();}
    @Override public Map<Heightmap.Types,long[]> heightmaps(){return copy(heightmaps);}
    static GuestNativeSeed from(ClientboundLoginPacket login,ClientboundLevelChunkWithLightPacket packet,GuestChunkWorld world){
        var data=packet.getChunkData();var buf=data.getReadBuffer();
        try{
            if(buf.readableBytes()==0||buf.readableBytes()>2*1024*1024)return null;
            byte[] bytes=new byte[buf.readableBytes()];buf.readBytes(bytes);
            int y=login.commonPlayerSpawnInfo().dimensionType().value().minY();
            var sample=new BlockPos(packet.getX()*16+8,y,packet.getZ()*16+8);
            var block=world.blockAt(sample);
            if(block==null)return null;
            return new GuestNativeSeed(login,packet.getX(),packet.getZ(),bytes,data.getHeightmaps(),sample,block);
        }finally{buf.release();}
    }
}
