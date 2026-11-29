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
        if(!GuestActions.Request.swapStorage(9).valid(pose)||!GuestActions.Request.swapStorage(35).valid(pose)||GuestActions.Request.swapStorage(8).valid(pose)||GuestActions.Request.swapStorage(36).valid(pose))throw new AssertionError("storage bounds");
        if(GuestInventory.navigate(9,-1,0)!=17||GuestInventory.navigate(9,0,-1)!=27||GuestInventory.navigate(35,1,1)!=9)throw new AssertionError("storage navigation");
        if(GuestInventory.inventoryIndex(9)!=9||GuestInventory.inventoryIndex(36)!=0||GuestInventory.inventoryIndex(44)!=8||GuestInventory.inventoryIndex(45)!=-1)throw new AssertionError("slot mapping");
        var storage=new ArrayList<Integer>(Collections.nCopies(36,0));storage.set(9,4);var snap=new GuestInventory.Snapshot(storage);storage.set(9,0);
        if(snap.count(9)!=4)throw new AssertionError("storage snapshot");
        if(!GuestActions.Request.menu(GuestActions.Kind.MENU_HALF,1,89).valid(pose)||!GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,0,0).valid(pose)||GuestActions.Request.menu(GuestActions.Kind.MENU_PICKUP,0,46).valid(pose)||GuestActions.Request.menu(GuestActions.Kind.MENU_QUICK,1,90).valid(pose))throw new AssertionError("advanced menu bounds");
        if(GuestChest.navigate(26,1,0,3)!=27||GuestChest.navigate(27,0,-1,3)!=18||GuestChest.navigate(62,1,0,3)!=0||GuestChest.navigate(2,1,0,7)!=3||GuestChest.navigate(9,1,0,0)!=10)throw new AssertionError("full menu navigation");
        System.out.println("PASS: 28 guest action, hotbar and storage assertions");
    }
}
