package ua.minecrafttogether;
import java.util.UUID;
public final class LocalSeatTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Seat lifecycle check "+count);}
    public static void main(String[] args){
        var seat=new LocalSeatLifecycle();var world=UUID.randomUUID();var other=UUID.randomUUID();
        var guest=LocalGuestProfile.select("Player2","Player1",null);
        check(seat.phase()==LocalSeatLifecycle.Phase.EMPTY);
        seat.bind(world,guest);check(seat.phase()==LocalSeatLifecycle.Phase.READY);
        var request=seat.begin();check(seat.phase()==LocalSeatLifecycle.Phase.CHECKING);
        try{seat.begin();throw new AssertionError("Duplicate request accepted");}catch(IllegalStateException e){count++;}
        check(seat.complete(request,true));check(seat.phase()==LocalSeatLifecycle.Phase.DETACHED_VERIFIED);
        check(!seat.complete(request,false));
        var retry=seat.begin();seat.bind(other,guest);check(!seat.complete(retry,true));
        check(seat.phase()==LocalSeatLifecycle.Phase.READY);
        var fail=seat.begin();check(seat.complete(fail,false));check(seat.phase()==LocalSeatLifecycle.Phase.FAILED);
        var pending=seat.begin();seat.reset();check(!seat.complete(pending,true));check(seat.phase()==LocalSeatLifecycle.Phase.EMPTY);
        seat.bind(world,guest);var changed=seat.begin();seat.bind(world,LocalGuestProfile.select("Player3","Player1",guest));check(!seat.complete(changed,true));
        System.out.println("PASS: "+count+" local seat lifecycle assertions");
    }
}
