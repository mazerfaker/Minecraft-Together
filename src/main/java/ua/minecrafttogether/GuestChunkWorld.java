package ua.minecrafttogether;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainerFactory;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.EntityType;

/** Actual decoded terrain in private sections. Not a ClientLevel, renderer or simulated world. */
final class GuestChunkWorld {
    private static final int MAX_CHUNKS=64,MAX_ENTITIES=2048;
    record EntityView(UUID uuid,EntityType<?> type,PositionMoveRotation pose){}
    record Stats(int chunks,int sections,int entities,int blockUpdates,int lightUpdates){}
    private static final class Chunk {
        final LevelChunkSection[] sections;
        final GuestLightLayers sky,block;
        Chunk(LevelChunkSection[] sections){
            this.sections=sections;
            sky=new GuestLightLayers(sections.length+2);block=new GuestLightLayers(sections.length+2);
        }
        boolean light(ClientboundLightUpdatePacketData p){
            if(!sky.valid(p.getSkyYMask(),p.getEmptySkyYMask(),p.getSkyUpdates())||
                !block.valid(p.getBlockYMask(),p.getEmptyBlockYMask(),p.getBlockUpdates()))return false;
            return sky.apply(p.getSkyYMask(),p.getEmptySkyYMask(),p.getSkyUpdates())&&block.apply(p.getBlockYMask(),p.getEmptyBlockYMask(),p.getBlockUpdates());
        }
    }
    private final int minY,sectionCount;
    private final PalettedContainerFactory factory;
    private final GuestChunkIndex<Chunk> chunks=new GuestChunkIndex<>(MAX_CHUNKS);
    private final Map<Integer,EntityView> entities=new HashMap<>();
    private int blockUpdates,lightUpdates;
    GuestChunkWorld(RegistryAccess registries,int minY,int height){
        if(minY%16!=0||height%16!=0||height<16||height>1024)throw new IllegalArgumentException("Unsupported dimension height");
        this.minY=minY;sectionCount=height/16;factory=PalettedContainerFactory.create(registries);
    }
    boolean load(ClientboundLevelChunkWithLightPacket p){
        var buffer=p.getChunkData().getReadBuffer();
        try{
            if(buffer.readableBytes()>2*1024*1024)return false;
            var sections=new LevelChunkSection[sectionCount];
            for(int i=0;i<sectionCount;i++){sections[i]=new LevelChunkSection(factory);sections[i].read(buffer);}
            if(buffer.isReadable())return false;
            var chunk=new Chunk(sections);
            if(!chunk.light(p.getLightData()))return false;
            chunks.put(p.getX(),p.getZ(),chunk);lightUpdates++;return true;
        }finally{buffer.release();}
    }
    void forget(int x,int z){chunks.forget(x,z);}
    boolean light(ClientboundLightUpdatePacket p){
        var chunk=chunks.get(p.getX(),p.getZ());
        // Unloaded chunks are not fabricated from deltas.
        if(chunk==null)return true;
        if(!chunk.light(p.getLightData()))return false;
        lightUpdates++;return true;
    }
    private LevelChunkSection section(BlockPos p){
        var chunk=chunks.get(p.getX()>>4,p.getZ()>>4);
        int index=GuestChunkIndex.sectionIndex(p.getY(),minY,sectionCount);
        return chunk==null||index<0?null:chunk.sections[index];
    }
    void block(BlockPos p,BlockState state){
        var section=section(p);
        if(section!=null){section.setBlockState(p.getX()&15,p.getY()&15,p.getZ()&15,state);blockUpdates++;}
    }
    BlockState blockAt(BlockPos p){
        var section=section(p);
        return section==null?null:section.getBlockState(p.getX()&15,p.getY()&15,p.getZ()&15);
    }
    int previewColor(int x,int y,int z){
        var p=new BlockPos(x,y,z);
        var state=blockAt(p);
        if(state==null)return GuestTerrainPreview.UNKNOWN;
        if(state.isAir())return GuestTerrainPreview.AIR;
        var color=state.getMapColor(net.minecraft.world.level.EmptyBlockGetter.INSTANCE,p);
        if(color==net.minecraft.world.level.material.MapColor.NONE)return 0x777777;
        return color.col;
    }
    boolean hasTerrainAt(Vec3 p){return blockAt(BlockPos.containing(p))!=null;}
    boolean add(ClientboundAddEntityPacket p){
        if(p.getId()<0||(!entities.containsKey(p.getId())&&entities.size()>=MAX_ENTITIES))return false;
        var position=new Vec3(p.getX(),p.getY(),p.getZ());
        if(!finite(position))return false;
        entities.put(p.getId(),new EntityView(p.getUUID(),p.getType(),new PositionMoveRotation(position,p.getMovement(),p.getYRot(),p.getXRot())));
        return true;
    }
    boolean sync(ClientboundEntityPositionSyncPacket p){
        var old=entities.get(p.id());
        if(old==null)return true;
        if(!finite(p.values().position()))return false;
        entities.put(p.id(),new EntityView(old.uuid(),old.type(),p.values()));return true;
    }
    void remove(ClientboundRemoveEntitiesPacket p){for(int id:p.getEntityIds())entities.remove(id);}
    private static boolean finite(Vec3 p){return Double.isFinite(p.x)&&Double.isFinite(p.y)&&Double.isFinite(p.z);}
    Stats stats(){return new Stats(chunks.size(),chunks.size()*sectionCount,entities.size(),blockUpdates,lightUpdates);}
    void clear(){chunks.clear();entities.clear();}
}
