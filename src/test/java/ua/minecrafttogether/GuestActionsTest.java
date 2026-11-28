package ua.minecrafttogether;
import java.util.*;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
public final class GuestActionsTest{
    public static void main(String[] args){
        var pose=new PositionMoveRotation(Vec3.ZERO,Vec3.ZERO,0,0);
        for(int i=0;i<9;i++)if(!GuestActions.Request.select(i).valid(pose))throw new AssertionError("slot");
        if(GuestActions.Request.select(-1).valid(pose)||GuestActions.Request.select(9).valid(pose))throw new AssertionError("bad slot");
        var data=new ArrayList<Integer>(Collections.nCopies(9,0));data.set(3,3);
        var bar=new GuestActions.Hotbar(3,data,20,20);data.set(3,0);
        if(bar.count(3)!=3||bar.selected()!=3)throw new AssertionError("snapshot");
        if(!GuestActions.Request.simple(GuestActions.Kind.DROP).valid(pose)||GuestActions.Request.simple(GuestActions.Kind.USE_BLOCK).valid(pose))throw new AssertionError("action");
        System.out.println("PASS: 14 guest action and hotbar assertions");
    }
}
