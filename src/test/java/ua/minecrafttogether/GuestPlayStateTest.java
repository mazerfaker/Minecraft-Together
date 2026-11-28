package ua.minecrafttogether;

import java.util.Set;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

public final class GuestPlayStateTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Play state check "+count);}
    public static void main(String[] args){
        var a=new GuestPlayState();var b=new GuestPlayState();
        var pose=new PositionMoveRotation(new Vec3(12,64,-4),Vec3.ZERO,45,5);
        var packet=new ClientboundPlayerPositionPacket(1,pose,Set.of());
        check(!a.ready()&&!a.position(packet)&&!a.chunk(0,0));
        check(a.login(123,"minecraft:overworld"));
        check(!a.login(124,"minecraft:the_nether"));
        check(a.position(packet));check(a.snapshot().pose().position().equals(pose.position()));
        var rel=new ClientboundPlayerPositionPacket(2,new PositionMoveRotation(new Vec3(2,0,0),Vec3.ZERO,0,0),Set.of(Relative.X,Relative.Y,Relative.Z));
        check(a.position(rel));check(a.snapshot().pose().position().equals(new Vec3(14,64,-4)));
        check(!a.health(Float.NaN,20)&&!a.health(20,21));
        check(a.health(18,16));check(!a.slot(9)&&a.slot(4));
        check(!a.ready()&&a.chunk(1,2)&&a.ready());
        check(a.snapshot().chunks()==1&&a.chunk(1,2)&&a.snapshot().chunks()==1);
        check(!b.ready()&&b.snapshot().chunks()==0&&b.snapshot().slot()==0);
        a.forget(1,2);check(!a.ready());
        for(int i=0;i<1024;i++)check(a.chunk(i,0));
        check(!a.chunk(1024,0));a.forget(0,0);check(a.chunk(1024,0));
        check(a.snapshot().entityId()==123&&a.snapshot().health()==18&&a.snapshot().slot()==4);
        System.out.println("PASS: "+count+" guest play projection assertions");
    }
}
