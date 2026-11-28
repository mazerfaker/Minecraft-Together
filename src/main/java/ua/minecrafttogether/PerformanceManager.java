package ua.minecrafttogether;
import net.minecraft.client.Minecraft;

/** Caps live client options only while a managed or manually split session is active. */
final class PerformanceManager {
    private PerformancePreset preset=PerformancePreset.OFF,applied=PerformancePreset.OFF;
    private int originalFps,originalChunks,cappedFps,cappedChunks;
    private final FrameStats frames=new FrameStats(240);
    private FrameStats.Snapshot stats=frames.snapshot();
    private long nextSample;
    private boolean measuring;
    PerformancePreset preset(){return preset;}
    void configure(PerformancePreset value){preset=value;}
    void frame(){if(measuring)frames.mark(System.nanoTime());}
    FrameStats.Snapshot stats(){return stats;}
    void tick(Minecraft c,boolean active){
        var desired=active?preset:PerformancePreset.OFF;
        if(applied!=desired){
            restore(c);
            if(desired!=PerformancePreset.OFF){
                originalFps=c.options.framerateLimit().get();
                originalChunks=c.options.renderDistance().get();
                cappedFps=desired.capFps(originalFps);cappedChunks=desired.capChunks(originalChunks);
                applied=desired;
                c.options.framerateLimit().set(cappedFps);
                c.options.renderDistance().set(cappedChunks);
            }
        }
        boolean next=c.level!=null;
        if(next!=measuring){frames.reset();stats=frames.snapshot();nextSample=0;measuring=next;}
        long now=System.nanoTime();
        if(measuring&&now>=nextSample){stats=frames.snapshot();nextSample=now+1_000_000_000L;}
    }
    void restore(Minecraft c){
        if(applied==PerformancePreset.OFF)return;
        if(c.options.framerateLimit().get()==cappedFps)c.options.framerateLimit().set(originalFps);
        if(c.options.renderDistance().get()==cappedChunks)c.options.renderDistance().set(originalChunks);
        applied=PerformancePreset.OFF;
    }
}
