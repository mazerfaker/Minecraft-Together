package ua.minecrafttogether;

import java.util.UUID;

/** Client-thread state machine. Results from older worlds or requests cannot reopen a seat. */
final class LocalSeatLifecycle {
    enum Phase { EMPTY, READY, CHECKING, DETACHED_VERIFIED, FAILED }
    record Request(long generation,UUID worldToken,LocalGuestProfile profile){}
    private long generation;
    private UUID worldToken;
    private LocalGuestProfile profile;
    private Phase phase=Phase.EMPTY;
    Phase phase(){return phase;}
    void bind(UUID world,LocalGuestProfile selected){
        if(!java.util.Objects.equals(worldToken,world)||!java.util.Objects.equals(profile,selected)){
            generation++;worldToken=world;profile=selected;
            phase=world!=null&&selected!=null?Phase.READY:Phase.EMPTY;
        }
    }
    Request begin(){
        if(worldToken==null||profile==null||phase==Phase.CHECKING)throw new IllegalStateException("Seat unavailable");
        phase=Phase.CHECKING;return new Request(++generation,worldToken,profile);
    }
    boolean complete(Request request,boolean success){
        if(phase!=Phase.CHECKING||request.generation()!=generation||!java.util.Objects.equals(worldToken,request.worldToken())||!java.util.Objects.equals(profile,request.profile()))return false;
        phase=success?Phase.DETACHED_VERIFIED:Phase.FAILED;return true;
    }
    void reset(){generation++;worldToken=null;profile=null;phase=Phase.EMPTY;}
}
