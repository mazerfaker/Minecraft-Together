package ua.minecrafttogether;

/** Locks to the assigned GLFW index and observed model GUID. Re-arm only on neutral input. */
final class DeviceGuard {
    enum State { WAITING, ACTIVE, DISCONNECTED, MISMATCH }
    private int id=-1;
    private String guid;
    private State state=State.WAITING;
    State sample(int assigned,String observed,boolean neutral){
        if(id!=assigned){reset();id=assigned;}
        if(observed==null||observed.isBlank()){state=State.DISCONNECTED;return state;}
        if(guid==null)guid=observed;
        if(!guid.equals(observed)){state=State.MISMATCH;return state;}
        if(state!=State.ACTIVE)state=neutral?State.ACTIVE:State.WAITING;
        return state;
    }
    void reset(){id=-1;guid=null;state=State.WAITING;}
}
