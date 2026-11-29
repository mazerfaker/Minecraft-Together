package ua.minecrafttogether;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;

/** Narrow guest-only action vocabulary. No inventory mutation or server-side shortcuts. */
final class GuestActions {
    enum Kind { SELECT, DROP, SWING, USE_BLOCK, USE_AIR, SWAP_STORAGE, CHEST_SWAP, CHEST_CLOSE, MENU_PICKUP, MENU_HALF, MENU_QUICK, MENU_HOTBAR, INVENTORY_CLOSE }
    record Request(Kind kind,int slot,BlockHitResult hit,int menuId){
        Request(Kind kind,int slot,BlockHitResult hit){this(kind,slot,hit,-1);}
        static Request menu(Kind kind,int menuId,int slot){return new Request(kind,slot,null,menuId);}
        Request{java.util.Objects.requireNonNull(kind);}
        static Request chestSwap(int slot){return new Request(Kind.CHEST_SWAP,slot,null);}
        static Request swapStorage(int slot){return new Request(Kind.SWAP_STORAGE,slot,null);}
        static Request select(int slot){return new Request(Kind.SELECT,slot,null);}
        static Request simple(Kind kind){return new Request(kind,-1,null);}
        static Request use(BlockHitResult hit){return new Request(Kind.USE_BLOCK,-1,hit);}
        boolean valid(PositionMoveRotation pose){
            if(pose==null)return false;
            if(kind==Kind.MENU_PICKUP||kind==Kind.MENU_HALF||kind==Kind.MENU_QUICK||kind==Kind.MENU_HOTBAR)return menuId>=0&&slot>=0&&slot<(menuId==0?46:90)&&hit==null;
            if(menuId!=-1)return false;
            if(kind==Kind.CHEST_SWAP)return slot>=0&&slot<54&&hit==null;
            if(kind==Kind.SWAP_STORAGE)return slot>=9&&slot<36&&hit==null;
            if(kind==Kind.SELECT)return slot>=0&&slot<9&&hit==null;
            if(kind!=Kind.USE_BLOCK)return slot==-1&&hit==null;
            if(slot!=-1||hit==null||hit.getType()!=HitResult.Type.BLOCK)return false;
            var eye=pose.position().add(0,1.62,0);
            return eye.distanceToSqr(hit.getLocation())<=4.75*4.75;
        }
    }
    record Hotbar(int selected,java.util.List<Integer> counts,float health,int food){
        Hotbar{
            if(selected<0||selected>8||counts.size()!=9||!Float.isFinite(health)||food<0||food>20)throw new IllegalArgumentException("Hotbar");
            counts=java.util.List.copyOf(counts);
            if(counts.stream().anyMatch(n->n<0||n>999))throw new IllegalArgumentException("Stack count");
        }
        int count(int slot){return counts.get(slot);}
    }
}
