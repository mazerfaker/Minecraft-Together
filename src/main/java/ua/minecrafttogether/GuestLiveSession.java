package ua.minecrafttogether;

import java.util.UUID;
import java.util.Objects;

/** Thread-safe ownership and publication boundary. Never publishes mutable world objects. */
final class GuestLiveSession {
    enum Phase { CONNECTING, LIVE, STOPPING, CLOSED, FAILED }
    record Identity(UUID world,UUID seat){Identity{Objects.requireNonNull(world);Objects.requireNonNull(seat);}}
    record View(long sequence,GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){}
    private final Identity identity;
    private Phase phase=Phase.CONNECTING;
    private View view;
    private long sequence;
    private GuestNativeSeed nativeSeed;
    private final NativeTerrainBridge bridge=new NativeTerrainBridge();
    NativeTerrainBridge bridge(){return bridge;}
    synchronized void nativeSeed(GuestNativeSeed seed){if(phase==Phase.CONNECTING&&nativeSeed==null)nativeSeed=seed;}
    synchronized GuestNativeSeed nativeSeed(){return phase==Phase.LIVE?nativeSeed:null;}
    GuestLiveSession(UUID world,UUID seat){identity=new Identity(world,seat);}
    Identity identity(){return identity;}
    synchronized Phase phase(){return phase;}
    synchronized boolean activate(GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){
        if(phase!=Phase.CONNECTING||state==null||!state.ready()||frame==null)return false;
        phase=Phase.LIVE;
        view=new View(++sequence,state,frame);return true;
    }
    synchronized boolean publish(GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){
        if(phase!=Phase.LIVE||state==null||!state.ready()||frame==null||state.entityId()!=view.state().entityId()||!state.dimension().equals(view.state().dimension()))return false;
        view=new View(++sequence,state,frame);return true;
    }
    synchronized View view(){return phase==Phase.LIVE?view:null;}
    synchronized void stop(){if(phase==Phase.CONNECTING||phase==Phase.LIVE){phase=Phase.STOPPING;view=null;nativeSeed=null;bridge.close();}}
    synchronized void finish(boolean clean){view=null;nativeSeed=null;bridge.close();phase=clean?Phase.CLOSED:Phase.FAILED;}
}
