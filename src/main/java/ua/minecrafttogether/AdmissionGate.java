package ua.minecrafttogether;

/** Explicit, fail-closed gates for a future real local player. No bypass of vanilla admission. */
final class AdmissionGate {
    enum Step { PROFILE, DETACHED_PLAYER, MEMORY_CONNECTION, LOGIN_CONFIGURATION, PLAY_PACKET_ROUTER, CLIENT_WORLD, WORLD_REGISTRATION }
    private final java.util.EnumSet<Step> verified=java.util.EnumSet.noneOf(Step.class);
    void reset(){verified.clear();}
    void verify(Step step){
        for(var earlier:Step.values()){
            if(earlier==step)break;
            if(!verified.contains(earlier))throw new IllegalStateException("Prerequisite not verified: "+earlier);
        }
        verified.add(step);
    }
    boolean verified(Step step){return verified.contains(step);}
    Step next(){for(var step:Step.values())if(!verified.contains(step))return step;return null;}
    boolean canRegister(){return next()==Step.WORLD_REGISTRATION;}
    boolean admitted(){return verified.contains(Step.WORLD_REGISTRATION);}
}
