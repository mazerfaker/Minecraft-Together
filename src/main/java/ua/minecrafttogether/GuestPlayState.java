package ua.minecrafttogether;

import java.util.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.item.ItemStack;

/** Worker-owned diagnostic world projection, not a renderable ClientLevel. */
final class GuestPlayState {
    record Chunk(int x,int z){}
    record Snapshot(int entityId,String dimension,PositionMoveRotation pose,float health,int food,int slot,int chunks,int inventorySlots,int ignored,boolean ready){}
    private int entityId=-1,food,slot,ignored;
    private String dimension="";
    private PositionMoveRotation pose=new PositionMoveRotation(Vec3.ZERO,Vec3.ZERO,0,0);
    private float health;
    private float eyeHeight=1.62f;
    float eyeHeight(){return eyeHeight;}
    void releaseEye(){eyeHeight=1.62f;}
    private boolean positioned,healthReceived;
    private final Set<Chunk> chunks=new HashSet<>();
    private final Map<Integer,ItemStack> inventory=new HashMap<>();
    private long inventoryRevision;
    long inventoryRevision(){return inventoryRevision;}
    GuestLiveSession.InventoryStacks nativeStacks(){var result=new ArrayList<ItemStack>(36);for(int i=0;i<36;i++)result.add(inventory.getOrDefault(i,ItemStack.EMPTY));return new GuestLiveSession.InventoryStacks(inventoryRevision,result);}
    boolean login(int id,String dimension){
        if(entityId!=-1||id<0||dimension==null||dimension.isBlank())return false;
        entityId=id;this.dimension=dimension;return true;
    }
    boolean position(ClientboundPlayerPositionPacket packet){
        if(entityId<0)return false;
        var next=PositionMoveRotation.calculateAbsolute(pose,packet.change(),packet.relatives());
        var p=next.position();
        if(!Double.isFinite(p.x)||!Double.isFinite(p.y)||!Double.isFinite(p.z)||!Float.isFinite(next.yRot())||!Float.isFinite(next.xRot()))return false;
        pose=next;positioned=true;return true;
    }
    boolean predict(GuestMovement.Step step){
        if(!positioned||step==null||!step.valid()||!pose.equals(step.base()))return false;
        pose=step.next();if(step.controls()!=null)eyeHeight=step.controls().eyeHeight();return true;
    }
    boolean health(float value,int hunger){
        if(!Float.isFinite(value)||value<0||hunger<0||hunger>20)return false;
        health=value;food=hunger;healthReceived=true;return true;
    }
    boolean slot(int next){if(next<0||next>8)return false;slot=next;return true;}
    boolean inventory(int index,ItemStack stack){
        if(index<0||index>255||stack==null)return false;
        var old=inventory.getOrDefault(index,ItemStack.EMPTY);
        if(!ItemStack.matches(old,stack)){if(stack.isEmpty())inventory.remove(index);else inventory.put(index,stack.copy());if(index<36)inventoryRevision++;}
        return true;
    }
    boolean menuHotbar(int index,ItemStack stack){int mapped=GuestInventory.inventoryIndex(index);return mapped<0||inventory(mapped,stack);}
    GuestInventory.Snapshot inventoryView(){var counts=new ArrayList<Integer>(36);for(int i=0;i<36;i++){var stack=inventory.get(i);counts.add(stack==null?0:Math.min(999,stack.getCount()));}return new GuestInventory.Snapshot(counts);}
    GuestActions.Hotbar hotbar(){
        var counts=new ArrayList<Integer>(9);
        for(int i=0;i<9;i++){var stack=inventory.get(i);counts.add(stack==null?0:Math.min(999,stack.getCount()));}
        return new GuestActions.Hotbar(slot,counts,health,food);
    }
    boolean chunk(int x,int z){
        if(entityId<0)return false;
        var c=new Chunk(x,z);
        if(chunks.size()>=1024&&!chunks.contains(c))return false;
        chunks.add(c);return true;
    }
    void forget(int x,int z){chunks.remove(new Chunk(x,z));}
    void ignored(){ignored++;}
    boolean ready(){return entityId>=0&&positioned&&healthReceived&&!chunks.isEmpty();}
    Snapshot snapshot(){return new Snapshot(entityId,dimension,pose,health,food,slot,chunks.size(),inventory.size(),ignored,ready());}
}
