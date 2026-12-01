package ua.minecrafttogether;

import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundLightUpdatePacketData;
import net.minecraft.world.level.block.state.BlockState;

/** Bounded ordered handoff from the guest packet worker to the owning client thread. */
final class NativeTerrainBridge {
    sealed interface Event permits Chunk,Forget,Block,Light,Time,Weather,Biomes,WeatherSound,EntityPacket {}
    record Weather(boolean thunder,float level,Boolean raining) implements Event {
        Weather(boolean thunder,float level){this(thunder,level,null);}
        Weather{if(!Float.isFinite(level)||level<0||level>1)throw new IllegalArgumentException("Invalid weather level");}
    }
    record Biomes(int x,int z,byte[] data) implements Event {
        Biomes{if(data.length>2_097_152)throw new IllegalArgumentException("Biome packet size");data=data.clone();}
        @Override public byte[] data(){return data.clone();}
    }
    record WeatherSound(net.minecraft.network.protocol.game.ClientboundSoundPacket packet) implements Event {}
    record EntityPacket(net.minecraft.network.protocol.Packet<?> packet) implements Event {}
    record Time(long gameTime,Map<net.minecraft.core.Holder<net.minecraft.world.clock.WorldClock>,net.minecraft.world.clock.ClockNetworkState> clocks) implements Event {Time{clocks=Map.copyOf(clocks);}}
    record Chunk(GuestNativeSeed seed,Light light) implements Event {}
    record Forget(int x,int z) implements Event {}
    record Block(BlockPos pos,BlockState state) implements Event {
        Block{pos=pos.immutable();Objects.requireNonNull(state);}
    }
    record Light(int x,int z,BitSet sky,BitSet emptySky,List<byte[]> skyData,BitSet block,BitSet emptyBlock,List<byte[]> blockData) implements Event {
        Light{
            sky=(BitSet)sky.clone();emptySky=(BitSet)emptySky.clone();
            block=(BitSet)block.clone();emptyBlock=(BitSet)emptyBlock.clone();
            skyData=copy(skyData);blockData=copy(blockData);
        }
        private static List<byte[]> copy(List<byte[]> src){return src.stream().map(byte[]::clone).toList();}
        static Light from(int x,int z,ClientboundLightUpdatePacketData p){
            return new Light(x,z,p.getSkyYMask(),p.getEmptySkyYMask(),p.getSkyUpdates(),p.getBlockYMask(),p.getEmptyBlockYMask(),p.getBlockUpdates());
        }
    }
    private final ArrayDeque<Event> queue=new ArrayDeque<>();
    private boolean closed;
    private int chunks;
    synchronized boolean offer(Event event){
        if(closed||queue.size()>=2048||(event instanceof Chunk&&chunks>=128))return false;
        queue.addLast(event);if(event instanceof Chunk)chunks++;return true;
    }
    synchronized Event poll(){
        var event=queue.pollFirst();if(event instanceof Chunk)chunks--;return event;
    }
    synchronized void close(){closed=true;queue.clear();chunks=0;}
    synchronized boolean isDrainedAndClosed(){return closed&&queue.isEmpty()&&chunks==0;}
}
