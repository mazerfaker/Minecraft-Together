package ua.minecrafttogether;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
public final class GuestLiveSessionTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Live session check "+count);}
    private static GuestPlayState.Snapshot snapshot(int id){
        var s=new GuestPlayState();s.login(id,"minecraft:overworld");
        s.position(new ClientboundPlayerPositionPacket(1,new PositionMoveRotation(Vec3.ZERO,Vec3.ZERO,0,0),java.util.Set.of()));s.health(20,20);s.chunk(0,0);
        return s.snapshot();
    }
    public static void main(String[] args)throws Exception{
        var a=new GuestLiveSession(UUID.randomUUID(),UUID.randomUUID());
        var b=new GuestLiveSession(UUID.randomUUID(),UUID.randomUUID());
        var frame=GuestTerrainPreview.capture((x,y,z)->GuestTerrainPreview.AIR,0,64,0,0,0);
        var state=snapshot(42);
        check(a.view()==null&&!a.publish(state,frame));
        check(!a.activate(new GuestPlayState().snapshot(),frame));
        check(a.activate(state,frame)&&a.phase()==GuestLiveSession.Phase.LIVE);
        check(!a.activate(state,frame)&&a.view().sequence()==1);
        check(!a.publish(snapshot(43),frame)&&a.view().sequence()==1);
        check(a.publish(state,frame)&&a.view().sequence()==2&&b.view()==null);
        var thread=Thread.ofVirtual().start(()->{for(int i=0;i<32;i++)a.publish(state,frame);});
        thread.join();check(a.view().sequence()==34);
        a.stop();check(a.phase()==GuestLiveSession.Phase.STOPPING&&a.view()==null);
        check(!a.publish(state,frame)&&!a.activate(state,frame));
        a.finish(true);check(a.phase()==GuestLiveSession.Phase.CLOSED&&a.view()==null);
        b.finish(false);check(b.phase()==GuestLiveSession.Phase.FAILED&&!b.activate(state,frame));
        System.out.println("PASS: "+count+" sustained guest session publication assertions");
    }
}
