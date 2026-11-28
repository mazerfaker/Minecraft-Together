package ua.minecrafttogether;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** State belongs exclusively to a single, closed-world guest attempt. */
final class LocalConfigurationState {
    enum Phase { LOGIN, CONFIGURATION, SERVER_READY, REJECTED }
    private Phase phase=Phase.LOGIN;
    private int registryPackets,entries;
    private boolean packsRequested,featuresReceived;
    static UUID localNameId(String name){return UUID.nameUUIDFromBytes(("OfflinePlayer:"+name).getBytes(StandardCharsets.UTF_8));}
    boolean acceptProfile(LocalGuestProfile requested,UUID host,UUID id,String name){
        if(phase!=Phase.LOGIN||id==null||id.equals(host)||!requested.name().equals(name)
            ||(!id.equals(requested.localId())&&!id.equals(localNameId(requested.name())))){reject();return false;}
        phase=Phase.CONFIGURATION;return true;
    }
    boolean selectPacks(){
        if(phase!=Phase.CONFIGURATION||packsRequested){reject();return false;}
        packsRequested=true;return true;
    }
    boolean registry(int count){
        if(phase!=Phase.CONFIGURATION||!packsRequested||count<0||registryPackets>=512||count>1_000_000-entries){reject();return false;}
        registryPackets++;entries+=count;return true;
    }
    void features(){if(phase==Phase.CONFIGURATION)featuresReceived=true;}
    boolean serverReady(){
        if(phase!=Phase.CONFIGURATION||!packsRequested||!featuresReceived){reject();return false;}
        phase=Phase.SERVER_READY;return true;
    }
    void reject(){phase=Phase.REJECTED;}
    Phase phase(){return phase;}
    int registryPackets(){return registryPackets;}
    int entries(){return entries;}
    // The ready packet is not a PLAY admission. This stage never sends the final configuration ACK.
    boolean mayEnterWorld(){return false;}
}
