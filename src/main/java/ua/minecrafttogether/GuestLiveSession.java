package ua.minecrafttogether;

import java.util.UUID;
import java.util.Objects;

/** Thread-safe ownership and publication boundary. Never publishes mutable world objects. */
final class GuestLiveSession {
    enum Phase { CONNECTING, LIVE, STOPPING, CLOSED, FAILED }
    record Identity(UUID world,UUID seat){Identity{Objects.requireNonNull(world);Objects.requireNonNull(seat);}}
    record View(long sequence,GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){}
    private final Identity identity;
    private Phase phase=Phase.CONNECTING;
    private View view;
    private long sequence;
    private GuestNativeSeed nativeSeed;
    private GuestMovement.Step motion;
    private long combatUntil;
    private GuestCombat.Target combatTarget;
    synchronized void holdCombat(boolean held){if(!held){combatUntil=0;combatTarget=null;}else if(phase==Phase.LIVE)combatUntil=System.nanoTime()+1_000_000_000L;}
    synchronized boolean combatHeld(){return phase==Phase.LIVE&&System.nanoTime()<combatUntil;}
    synchronized void publishCombat(GuestCombat.Target value){if(combatHeld())combatTarget=value;}
    synchronized GuestCombat.Target combatTarget(){return combatHeld()?combatTarget:null;}
    private GuestActions.Hotbar hotbar;
    private GuestInventory.Snapshot inventory;
    // ItemStack is mutable: copies cross the worker/render boundary in both directions.
    static final class InventoryStacks {
        private final long revision;
        private final java.util.List<net.minecraft.world.item.ItemStack> stacks;
        InventoryStacks(long revision,java.util.List<net.minecraft.world.item.ItemStack> source){this.revision=revision;stacks=source.stream().map(net.minecraft.world.item.ItemStack::copy).toList();}
        long revision(){return revision;}
        java.util.List<net.minecraft.world.item.ItemStack> copyStacks(){return stacks.stream().map(net.minecraft.world.item.ItemStack::copy).toList();}
    }
    private InventoryStacks nativeStacks;
    synchronized void publishNativeStacks(InventoryStacks value){if(phase==Phase.LIVE||phase==Phase.CONNECTING)nativeStacks=value;}
    synchronized InventoryStacks nativeStacks(){return phase==Phase.LIVE?nativeStacks:null;}
    private int inventoryCursor=-1;
    private GuestInventory.Menu personalMenu;
    synchronized void publishPersonalMenu(GuestInventory.Menu menu){if(phase==Phase.CONNECTING||phase==Phase.LIVE)personalMenu=menu;}
    synchronized GuestInventory.Menu personalMenu(){return phase==Phase.LIVE?personalMenu:null;}
    private GuestChest.Snapshot chest;
    private int chestCursor;
    synchronized void publishChest(GuestChest.Snapshot value){if(phase==Phase.LIVE||phase==Phase.CONNECTING){if(value==null||chest==null||value.id!=chest.id)chestCursor=value!=null&&value.crafting()?1:0;chest=value;if(value!=null){inventoryCursor=-1;motion=null;holdCombat(false);}}}
    synchronized GuestChest.Panel chestPanel(){return phase==Phase.LIVE&&chest!=null?new GuestChest.Panel(chest,chestCursor):null;}
    synchronized void chestNavigate(int dx,int dy){if(chest!=null)chestCursor=GuestChest.navigate(chestCursor,dx,dy,chest.rows);}
    synchronized void publishInventory(GuestInventory.Snapshot value){if(phase==Phase.LIVE||phase==Phase.CONNECTING)inventory=value;}
    synchronized GuestInventory.Snapshot inventory(){return phase==Phase.LIVE?inventory:null;}
    synchronized void inventoryCursor(int slot){inventoryCursor=phase==Phase.LIVE&&slot>=0&&slot<46?slot:-1;}
    synchronized GuestInventory.Panel inventoryPanel(){return phase==Phase.LIVE&&inventory!=null&&inventoryCursor>=0?new GuestInventory.Panel(inventory,inventoryCursor):null;}
    synchronized void suspendLocomotion(){motion=null;holdCombat(false);}
    record PendingAction(GuestActions.Request request,long queuedAt,java.util.concurrent.CompletableFuture<Boolean> sent){}
    private PendingAction action;
    synchronized void publishHotbar(GuestActions.Hotbar value){if(phase==Phase.LIVE||phase==Phase.CONNECTING)hotbar=value;}
    synchronized GuestActions.Hotbar hotbar(){return phase==Phase.LIVE?hotbar:null;}
    synchronized boolean offerAction(GuestActions.Request value){
        if(phase!=Phase.LIVE||view==null||action!=null||value==null||!value.valid(view.state().pose()))return false;
        action=new PendingAction(value,System.nanoTime(),new java.util.concurrent.CompletableFuture<>());return true;
    }
    synchronized java.util.concurrent.CompletableFuture<Boolean> offerTrackedAction(GuestActions.Request value){
        return offerAction(value)?action.sent():null;
    }
    synchronized PendingAction takeAction(){
        var pending=action;action=null;
        if(pending==null)return null;
        if(phase!=Phase.LIVE||System.nanoTime()-pending.queuedAt()>2_000_000_000L){pending.sent().complete(false);return null;}
        return pending;
    }
    private void cancelAction(){if(action!=null){action.sent().complete(false);action=null;}}
    private long motionAt;
    synchronized boolean offerMotion(GuestMovement.Step step){
        if(phase!=Phase.LIVE||view==null||step==null||!step.valid()||motion!=null||!view.state().pose().equals(step.base()))return false;
        motion=step;motionAt=System.nanoTime();return true;
    }
    synchronized GuestMovement.Step takeMotion(){
        var step=motion;motion=null;
        return phase==Phase.LIVE&&System.nanoTime()-motionAt<=250_000_000L?step:null;
    }
    synchronized void clearMotion(){motion=null;cancelAction();holdCombat(false);}
    private final NativeTerrainBridge bridge=new NativeTerrainBridge();
    NativeTerrainBridge bridge(){return bridge;}
    synchronized void nativeSeed(GuestNativeSeed seed){if(phase==Phase.CONNECTING&&nativeSeed==null)nativeSeed=seed;}
    synchronized GuestNativeSeed nativeSeed(){return phase==Phase.LIVE?nativeSeed:null;}
    GuestLiveSession(UUID world,UUID seat){identity=new Identity(world,seat);}
    Identity identity(){return identity;}
    synchronized Phase phase(){return phase;}
    synchronized boolean activate(GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){
        if(phase!=Phase.CONNECTING||state==null||!state.ready()||frame==null)return false;
        phase=Phase.LIVE;
        view=new View(++sequence,state,frame);return true;
    }
    synchronized boolean publish(GuestPlayState.Snapshot state,GuestTerrainPreview.Capture frame){
        if(phase!=Phase.LIVE||state==null||!state.ready()||frame==null||state.entityId()!=view.state().entityId()||!state.dimension().equals(view.state().dimension()))return false;
        view=new View(++sequence,state,frame);return true;
    }
    synchronized View view(){return phase==Phase.LIVE?view:null;}
    synchronized void stop(){if(phase==Phase.CONNECTING||phase==Phase.LIVE){phase=Phase.STOPPING;view=null;nativeSeed=null;motion=null;cancelAction();holdCombat(false);hotbar=null;inventory=null;nativeStacks=null;personalMenu=null;inventoryCursor=-1;chest=null;chestCursor=0;bridge.close();}}
    synchronized void finish(boolean clean){view=null;nativeSeed=null;motion=null;cancelAction();holdCombat(false);hotbar=null;inventory=null;nativeStacks=null;personalMenu=null;inventoryCursor=-1;chest=null;chestCursor=0;bridge.close();phase=clean?Phase.CLOSED:Phase.FAILED;}
}
