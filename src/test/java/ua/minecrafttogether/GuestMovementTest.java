package ua.minecrafttogether;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
public final class GuestMovementTest {
    private static int n;
    private static void check(boolean ok){n++;if(!ok)throw new AssertionError("Guest motion "+n);}
    public static void main(String[] args){
        var base=new PositionMoveRotation(new Vec3(0,64,0),Vec3.ZERO,0,0);
        java.util.function.Predicate<AABB> floor=b->b.minY>=64;
        var neutral=new GuestMovement.Input(0,0,0,0,false);
        var idle=GuestMovement.step(base,neutral,floor);check(idle!=null&&idle.ground());check(idle.next().position().equals(base.position()));
        var f=GuestMovement.step(base,new GuestMovement.Input(0,1,0,0,false),floor);check(f.valid()&&f.next().position().z>.19);
        check(f.packet().getZ(0)>.19&&f.packet().isOnGround());
        var diag=GuestMovement.step(base,new GuestMovement.Input(1,1,0,0,false),floor);
        check(Math.hypot(diag.next().position().x,diag.next().position().z)<=.201);
        var wall=GuestMovement.step(base,new GuestMovement.Input(1,0,0,0,false),b->b.minY>=64&&b.maxX<=.4);
        check(wall.horizontalCollision()&&wall.next().position().x<=.100001);
        var jump=GuestMovement.step(base,new GuestMovement.Input(0,0,0,0,true),floor);check(jump.next().position().y>64.4&&!jump.ground());
        var turn=GuestMovement.step(base,new GuestMovement.Input(0,0,1,1,false),floor);check(turn.next().yRot()==7&&turn.next().xRot()==7);
        check(GuestMovement.Input.pad(.1f,.1f,Float.NaN,0,false).neutral());
        check(GuestMovement.step(base,neutral,b->false)==null);
        check(!new GuestMovement.Step(base,new PositionMoveRotation(new Vec3(10,64,0),Vec3.ZERO,0,0),true,false).valid());
        check(GuestMovement.wrap(181)==-179);
        System.out.println("PASS: "+n+" independent guest movement assertions");
    }
}
