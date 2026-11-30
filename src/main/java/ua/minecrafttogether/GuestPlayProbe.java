package ua.minecrafttogether;

import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;

/**
 * Sustained, explicit diagnostic PLAY listener for a disposable local world.
 * Never invokes Minecraft's P1 ClientPacketListener or swaps singleton state.
 * Only bounded P2 motion from the live seat uses vanilla serverbound movement packets.
 */
final class GuestPlayProbe {
    private final Connection guest;
    private final BooleanSupplier valid;
    private final GuestPlayState state=new GuestPlayState();
    private final ArrayBlockingQueue<Packet<?>> queue=new ArrayBlockingQueue<>(512);
    private volatile boolean failed;
    private RegistryAccess registries;
    private GuestChunkWorld world;
    private ClientboundLoginPacket nativeLogin;
    private boolean nativeSeedCaptured;
    private int actionSequence;
    private long nativeInventoryPublished=-1;
    private int inventoryStateId=-1;
    private boolean cursorEmpty=true,awaitingPersonalSnapshot;
    private long personalRevision;
    private java.util.ArrayList<net.minecraft.world.item.ItemStack> personalItems;
    private net.minecraft.world.item.ItemStack personalCarried=net.minecraft.world.item.ItemStack.EMPTY;
    private void publishPersonal(){if(personalItems!=null)live.publishPersonalMenu(new GuestInventory.Menu(inventoryStateId,++personalRevision,personalItems,personalCarried));}
    private long lastSwapRejectLog;
    private boolean firstMenuReceived=true;
    private int chestId=-1,chestRows,chestState=-1;
    private long chestRevision;
    private boolean awaitingMenuSnapshot;
    private final int[] chestData=new int[4];
    private net.minecraft.network.chat.Component chestTitle;
    private java.util.ArrayList<net.minecraft.world.item.ItemStack> chestItems;
    private net.minecraft.world.item.ItemStack chestCarried=net.minecraft.world.item.ItemStack.EMPTY;
    private void publishChest(){if(chestId>0&&chestItems!=null)live.publishChest(new GuestChest.Snapshot(chestId,chestRows,chestState,++chestRevision,chestTitle,chestItems,chestCarried,chestData));}
    private void clearChest(){chestId=-1;chestState=-1;chestItems=null;awaitingMenuSnapshot=false;java.util.Arrays.fill(chestData,0);chestCarried=net.minecraft.world.item.ItemStack.EMPTY;live.publishChest(null);}
    private final GuestCombat combat=new GuestCombat();
    private boolean act(GuestActions.Request request){
        var pose=state.snapshot().pose();if(!request.valid(pose))return false;
        var hand=net.minecraft.world.InteractionHand.MAIN_HAND;
        boolean advanced=request.kind()==GuestActions.Kind.MENU_PICKUP||request.kind()==GuestActions.Kind.MENU_HALF||request.kind()==GuestActions.Kind.MENU_QUICK||request.kind()==GuestActions.Kind.MENU_HOTBAR;
        if(chestId>0&&!advanced&&request.kind()!=GuestActions.Kind.CHEST_SWAP&&request.kind()!=GuestActions.Kind.CHEST_CLOSE&&request.kind()!=GuestActions.Kind.SELECT)return false;
        switch(request.kind()){
            case SELECT -> {guest.send(new ServerboundSetCarriedItemPacket(request.slot()));state.slot(request.slot());}
            case DROP -> guest.send(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.DROP_ITEM,net.minecraft.core.BlockPos.ZERO,net.minecraft.core.Direction.DOWN));
            case MENU_PICKUP,MENU_HALF,MENU_QUICK,MENU_HOTBAR -> {
                boolean personal=request.menuId()==0;
                if(personal){if(chestId>0||inventoryStateId<0||personalItems==null||awaitingPersonalSnapshot||request.slot()>=46)return false;}
                else if(chestId<=0||request.menuId()!=chestId||chestState<0||chestItems==null||awaitingMenuSnapshot||request.slot()>=chestItems.size())return false;
                var input=switch(request.kind()){case MENU_QUICK->net.minecraft.world.inventory.ContainerInput.QUICK_MOVE;case MENU_HOTBAR->net.minecraft.world.inventory.ContainerInput.SWAP;default->net.minecraft.world.inventory.ContainerInput.PICKUP;};
                if(input!=net.minecraft.world.inventory.ContainerInput.PICKUP&&!(personal?personalCarried:chestCarried).isEmpty())return false;
                byte button=(byte)(request.kind()==GuestActions.Kind.MENU_HALF?1:request.kind()==GuestActions.Kind.MENU_HOTBAR?state.snapshot().slot():0);
                // No local click prediction or fake stack hashes. Vanilla's stale-state path
                // applies the click server-side and returns a complete authoritative snapshot.
                // -1 cannot equal a real 15-bit menu revision. Await that snapshot before another click.
                if(personal)awaitingPersonalSnapshot=true;else awaitingMenuSnapshot=true;
                guest.send(new ServerboundContainerClickPacket(request.menuId(),-1,(short)request.slot(),button,input,new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<net.minecraft.network.HashedStack>(),net.minecraft.network.HashedStack.EMPTY));
            }
            case CHEST_SWAP -> {
                if(chestId<=0||chestState<0||chestItems==null||awaitingMenuSnapshot||request.slot()>=GuestChest.menuSlots(chestRows)||!chestCarried.isEmpty())return false;
                var input=(chestRows==0&&request.slot()==0||chestRows==7&&request.slot()==2)?net.minecraft.world.inventory.ContainerInput.QUICK_MOVE:net.minecraft.world.inventory.ContainerInput.SWAP;
                byte button=input==net.minecraft.world.inventory.ContainerInput.QUICK_MOVE?0:(byte)state.snapshot().slot();
                guest.send(new ServerboundContainerClickPacket(chestId,chestState,(short)request.slot(),button,input,new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<net.minecraft.network.HashedStack>(),net.minecraft.network.HashedStack.EMPTY));
            }
            case INVENTORY_CLOSE -> {if(chestId>0)return false;guest.send(new ServerboundContainerClosePacket(0));awaitingPersonalSnapshot=false;}
            case CHEST_CLOSE -> {if(chestId<=0)return false;guest.send(new ServerboundContainerClosePacket(chestId));clearChest();}
            case SWAP_STORAGE -> {
                if(inventoryStateId<0||!cursorEmpty){
                    long now=System.nanoTime();
                    if(now-lastSwapRejectLog>=2_000_000_000L){
                        lastSwapRejectLog=now;
                        org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Guest swap not sent: menuState={}, cursorEmpty={}",inventoryStateId,cursorEmpty);
                    }
                    return false;
                }
                // No speculative inventory write. The server performs the ordinary
                // number-key swap and the guest receives authoritative updates.
                guest.send(new ServerboundContainerClickPacket(0,inventoryStateId,(short)request.slot(),(byte)state.snapshot().slot(),net.minecraft.world.inventory.ContainerInput.SWAP,new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<net.minecraft.network.HashedStack>(),net.minecraft.network.HashedStack.EMPTY));
            }
            case SWING -> guest.send(new ServerboundSwingPacket(hand));
            case USE_BLOCK -> {guest.send(new ServerboundUseItemOnPacket(hand,request.hit(),++actionSequence));guest.send(new ServerboundSwingPacket(hand));}
            case USE_AIR -> guest.send(new ServerboundUseItemPacket(hand,++actionSequence,pose.yRot(),pose.xRot()));
        }
        return true;
    }
    private GuestTerrainPreview.Capture capture;
    @FunctionalInterface interface AdmissionCheck { boolean verify(int entityId) throws Exception; }
    private final GuestLiveSession live;
    private final AdmissionCheck check;
    GuestTerrainPreview.Capture capture(){return capture;}
    GuestPlayProbe(Connection guest,BooleanSupplier valid,GuestLiveSession live,AdmissionCheck check){this.guest=guest;this.valid=valid;this.live=live;this.check=check;}
    private boolean active(){return !failed&&live.phase()!=GuestLiveSession.Phase.STOPPING&&valid.getAsBoolean()&&guest.isMemoryConnection()&&guest.isConnected();}
    private Object dispatch(Object proxy,Method method,Object[] args)throws Throwable{
        String name=method.getName();
        switch(name){
            case "flow": return PacketFlow.CLIENTBOUND;
            case "protocol": return ConnectionProtocol.PLAY;
            case "isAcceptingMessages","shouldHandleMessage": return active();
            case "onDisconnect","onPacketError": failed=true;return null;
            case "toString": return "MCT diagnostic PLAY listener";
            case "hashCode": return System.identityHashCode(proxy);
            case "equals": return proxy==args[0];
            default:
                if(args!=null&&args.length==1&&args[0] instanceof Packet<?> packet){
                    if(!queue.offer(packet))failed=true;
                    return null;
                }
                if(method.isDefault())return InvocationHandler.invokeDefault(proxy,method,args);
                failed=true;throw new UnsupportedOperationException(name);
        }
    }
    private boolean handle(Packet<?> packet,int depth){
        if(depth>4)return false;
        if(packet instanceof ClientboundBundlePacket bundle){
            int count=0;
            for(var p:bundle.subPackets())if(++count>512||!handle(p,depth+1))return false;
        }else if(packet instanceof ClientboundLoginPacket p){
            if(!state.login(p.playerId(),p.commonPlayerSpawnInfo().dimension().identifier().toString()))return false;
            nativeLogin=p;
            var dimension=p.commonPlayerSpawnInfo().dimensionType().value();
            world=new GuestChunkWorld(registries,dimension.minY(),dimension.height());
            return true;
        }else if(packet instanceof ClientboundPlayerPositionPacket p){
            if(!state.position(p))return false;
            guest.send(new ServerboundAcceptTeleportationPacket(p.id()));
        }else if(packet instanceof ClientboundChunksBiomesPacket p){
            if(p.chunkBiomeData().size()>128)return false;
            for(var biome:p.chunkBiomeData()){
                var buf=biome.getReadBuffer();
                try{byte[] data=new byte[buf.readableBytes()];buf.readBytes(data);
                    if(!live.bridge().offer(new NativeTerrainBridge.Biomes(biome.pos().x(),biome.pos().z(),data)))return false;
                }finally{buf.release();}
            }
        }else if(packet instanceof ClientboundSoundPacket p){
            if(p.getSource()==net.minecraft.sounds.SoundSource.WEATHER){
                if(!Double.isFinite(p.getX())||!Double.isFinite(p.getY())||!Double.isFinite(p.getZ())||!Float.isFinite(p.getVolume())||!Float.isFinite(p.getPitch()))return false;
                return live.bridge().offer(new NativeTerrainBridge.WeatherSound(p));
            }
        }else if(packet instanceof ClientboundGameEventPacket p){
            var e=p.getEvent();
            if(e==ClientboundGameEventPacket.START_RAINING)return live.bridge().offer(new NativeTerrainBridge.Weather(false,0,true));
            if(e==ClientboundGameEventPacket.STOP_RAINING)return live.bridge().offer(new NativeTerrainBridge.Weather(false,1,false));
            if(e==ClientboundGameEventPacket.RAIN_LEVEL_CHANGE||e==ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE){
                if(!Float.isFinite(p.getParam())||p.getParam()<0||p.getParam()>1)return false;
                return live.bridge().offer(new NativeTerrainBridge.Weather(e==ClientboundGameEventPacket.THUNDER_LEVEL_CHANGE,p.getParam()));
            }
        }else if(packet instanceof ClientboundSetTimePacket p){
            return live.bridge().offer(new NativeTerrainBridge.Time(p.gameTime(),p.clockUpdates()));
        }else if(packet instanceof ClientboundSetHealthPacket p){
            return state.health(p.getHealth(),p.getFood());
        }else if(packet instanceof ClientboundSetHeldSlotPacket p){
            return state.slot(p.slot());
        }else if(packet instanceof ClientboundSetPlayerInventoryPacket p){
            return state.inventory(p.slot(),p.contents());
        }else if(packet instanceof ClientboundContainerSetContentPacket p){
            if(p.containerId()==0){
                if(p.items().size()!=46)return false;
                inventoryStateId=p.stateId();cursorEmpty=p.carriedItem().isEmpty();awaitingPersonalSnapshot=false;
                personalItems=new java.util.ArrayList<>();for(var stack:p.items())personalItems.add(stack.copy());personalCarried=p.carriedItem().copy();publishPersonal();
                if(firstMenuReceived){
                    firstMenuReceived=false;
                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest received vanilla inventory menu: state={}, slots={}, cursorEmpty={}",inventoryStateId,p.items().size(),cursorEmpty);
                }
                for(int i=9;i<=44&&i<p.items().size();i++)if(!state.menuHotbar(i,p.items().get(i)))return false;
            }else if(p.containerId()==chestId){
                if(p.items().size()!=GuestChest.menuSlots(chestRows)+36)return false;
                awaitingMenuSnapshot=false;chestState=p.stateId();chestCarried=p.carriedItem().copy();chestItems=new java.util.ArrayList<>();for(var stack:p.items())chestItems.add(stack.copy());
                for(int i=0;i<36;i++)if(!state.inventory(i<27?i+9:i-27,chestItems.get(GuestChest.menuSlots(chestRows)+i)))return false;
                publishChest();
            }
        }else if(packet instanceof ClientboundContainerSetSlotPacket p){
            if(p.getContainerId()==0){inventoryStateId=p.getStateId();int i=p.getSlot();if(i<0||i>=46||!state.menuHotbar(i,p.getItem()))return false;if(personalItems!=null){personalItems.set(i,p.getItem().copy());publishPersonal();}}
            else if(p.getContainerId()==chestId&&chestItems!=null){int i=p.getSlot();if(i<0||i>=chestItems.size())return false;chestState=p.getStateId();chestItems.set(i,p.getItem().copy());int n=i-GuestChest.menuSlots(chestRows);if(n>=0&&!state.inventory(n<27?n+9:n-27,p.getItem()))return false;publishChest();}
        }else if(packet instanceof ClientboundContainerSetDataPacket p){
            if(p.getContainerId()==chestId&&chestRows==7&&p.getId()>=0&&p.getId()<4){chestData[p.getId()]=p.getValue();publishChest();}
        }else if(packet instanceof ClientboundSetCursorItemPacket p){
            cursorEmpty=p.contents().isEmpty();if(chestId>0){chestCarried=p.contents().copy();publishChest();}else{personalCarried=p.contents().copy();publishPersonal();}
        }else if(packet instanceof ClientboundOpenScreenPacket p){
            clearChest();int rows=GuestChest.rows(p.getType());
            if(rows<0)guest.send(new ServerboundContainerClosePacket(p.getContainerId()));
            else{chestId=p.getContainerId();chestRows=rows;chestTitle=p.getTitle().copy();live.suspendLocomotion();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 vanilla {} opened id={}, rows={}",rows==0?"crafting table":rows==7?"furnace":"chest",chestId,rows);}
        }else if(packet instanceof ClientboundContainerClosePacket p){
            if(p.getContainerId()==chestId)clearChest();
        }else if(packet instanceof ClientboundLevelChunkWithLightPacket p){
            if(world==null||!world.load(p)||!state.chunk(p.getX(),p.getZ()))return false;
            if(nativeLogin==null)return false;
            var seed=GuestNativeSeed.from(nativeLogin,p,world);
            if(seed==null)return false;
            if(!nativeSeedCaptured){live.nativeSeed(seed);nativeSeedCaptured=true;}
            return live.bridge().offer(new NativeTerrainBridge.Chunk(seed,NativeTerrainBridge.Light.from(p.getX(),p.getZ(),p.getLightData())));
        }else if(packet instanceof ClientboundForgetLevelChunkPacket p){
            state.forget(p.pos().x(),p.pos().z());
            if(world!=null)world.forget(p.pos().x(),p.pos().z());
            if(!live.bridge().offer(new NativeTerrainBridge.Forget(p.pos().x(),p.pos().z())))return false;
        }else if(packet instanceof ClientboundLightUpdatePacket p){
            if(world!=null&&!world.light(p))return false;
            if(!live.bridge().offer(NativeTerrainBridge.Light.from(p.getX(),p.getZ(),p.getLightData())))return false;
        }else if(packet instanceof ClientboundBlockUpdatePacket p){
            if(world!=null)world.block(p.getPos(),p.getBlockState());
            if(!live.bridge().offer(new NativeTerrainBridge.Block(p.getPos(),p.getBlockState())))return false;
        }else if(packet instanceof ClientboundSectionBlocksUpdatePacket p){
            var ok=new boolean[]{true};
            p.runUpdates((pos,block)->{if(world!=null)world.block(pos,block);if(!live.bridge().offer(new NativeTerrainBridge.Block(pos,block)))ok[0]=false;});
            if(!ok[0])return false;
        }else if(packet instanceof ClientboundPlayerInfoUpdatePacket||packet instanceof ClientboundPlayerInfoRemovePacket||packet instanceof ClientboundSetEquipmentPacket){
            if(!live.bridge().offer(new NativeTerrainBridge.EntityPacket(packet)))return false;
        }else if(packet instanceof ClientboundAddEntityPacket p){
            if(world!=null&&!world.add(p))return false;
            if(NativeGuestEntities.supported(p.getType())&&!live.bridge().offer(new NativeTerrainBridge.EntityPacket(p)))return false;
        }else if(packet instanceof ClientboundEntityPositionSyncPacket p){
            if(world!=null&&!world.sync(p))return false;
            if(!live.bridge().offer(new NativeTerrainBridge.EntityPacket(p)))return false;
        }else if(packet instanceof ClientboundMoveEntityPacket||packet instanceof ClientboundSetEntityDataPacket||packet instanceof ClientboundRotateHeadPacket||packet instanceof ClientboundSetEntityMotionPacket||packet instanceof ClientboundAnimatePacket||packet instanceof ClientboundHurtAnimationPacket){
            if(!live.bridge().offer(new NativeTerrainBridge.EntityPacket(packet)))return false;
        }else if(packet instanceof ClientboundRemoveEntitiesPacket p){
            if(world!=null)world.remove(p);
            if(!live.bridge().offer(new NativeTerrainBridge.EntityPacket(p)))return false;
        }else if(packet instanceof ClientboundChunkBatchFinishedPacket){
            guest.send(new ServerboundChunkBatchReceivedPacket(4.0f));
        }else if(packet instanceof ClientboundKeepAlivePacket p){
            guest.send(new ServerboundKeepAlivePacket(p.getId()));
        }else if(packet instanceof ClientboundPingPacket p){
            guest.send(new ServerboundPongPacket(p.getId()));
        }else if(packet instanceof ClientboundDisconnectPacket||packet instanceof ClientboundStartConfigurationPacket
            ||packet instanceof ClientboundTransferPacket||packet instanceof ClientboundRespawnPacket
            ||packet instanceof ClientboundResourcePackPushPacket){
            return false;
        }else{
            // Observation only. No unknown/mod packet is forwarded to the P1 singleton.
            state.ignored();
        }
        return true;
    }
    GuestPlayState.Snapshot run(RegistryAccess registries)throws Exception{
        if(!active())return null;
        this.registries=registries;
        var listener=(ClientGamePacketListener)Proxy.newProxyInstance(ClientGamePacketListener.class.getClassLoader(),new Class<?>[]{ClientGamePacketListener.class},this::dispatch);
        var decorator=RegistryFriendlyByteBuf.decorator(registries);
        guest.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(decorator),listener);
        guest.send(ServerboundFinishConfigurationPacket.INSTANCE);
        guest.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(decorator,()->false));
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        long nextFrame=0,nextCheck=0,nextMove=0,nextAction=0;
        GuestPlayState.Snapshot last=null;
        var lastKeys=net.minecraft.world.entity.player.Input.EMPTY;
        boolean sprintSent=false;long lastAcceptedMove=0;ServerboundPlayerCommandPacket stopSprint=null;
        try{
            while(active()){
                if(last==null&&System.nanoTime()>=end)return null;
                var p=queue.poll(25,TimeUnit.MILLISECONDS);
                if(p!=null&&!handle(p,0)){org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] PLAY packet rejected: {}",p.getClass().getSimpleName());return null;}
                // Drain in bounded batches; control traffic must not starve rendering.
                for(int i=0;i<127;i++){
                    p=queue.poll();if(p==null)break;
                    if(!handle(p,0)){org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] PLAY packet rejected: {}",p.getClass().getSimpleName());return null;}
                }
                long now=System.nanoTime();
                if(last!=null&&now>=nextCheck){
                    if(!check.verify(last.entityId()))return null;
                    nextCheck=now+TimeUnit.MILLISECONDS.toNanos(live.combatHeld()?200:750);
                }
                if(last!=null&&now>=nextMove&&active()){
                    var motion=live.takeMotion();
                    if(motion!=null&&state.predict(motion)){
                        var controls=motion.controls();
                        if(controls!=null){
                            if(!controls.keys().equals(lastKeys)){guest.send(new ServerboundPlayerInputPacket(controls.keys()));lastKeys=controls.keys();}
                            if(controls.sprinting()!=sprintSent){guest.send(controls.sprinting()?controls.startSprint():controls.stopSprint());sprintSent=controls.sprinting();}
                            stopSprint=controls.stopSprint();lastAcceptedMove=now;
                        }
                        guest.send(motion.packet());
                        nextMove=now+TimeUnit.MILLISECONDS.toNanos(50);
                    }
                }
                if(last!=null&&active()&&now-lastAcceptedMove>350_000_000L){
                    if(!lastKeys.equals(net.minecraft.world.entity.player.Input.EMPTY)){guest.send(new ServerboundPlayerInputPacket(net.minecraft.world.entity.player.Input.EMPTY));lastKeys=net.minecraft.world.entity.player.Input.EMPTY;state.releaseEye();}
                    if(sprintSent&&stopSprint!=null){guest.send(stopSprint);sprintSent=false;}
                }
                if(last!=null&&now>=nextAction&&active()){
                    var action=live.takeAction();if(action!=null){
                        try{action.sent().complete(act(action.request()));}catch(RuntimeException|Error e){action.sent().completeExceptionally(e);throw e;}
                        nextAction=now+TimeUnit.MILLISECONDS.toNanos(100);
                    }
                }
                if(last!=null&&active())combat.tick(live.combatHeld(),live.combatTarget(),packet->guest.send(packet),()->++actionSequence);
                if(state.ready()){live.publishHotbar(state.hotbar());live.publishInventory(state.inventoryView());if(nativeInventoryPublished!=state.inventoryRevision()){live.publishNativeStacks(state.nativeStacks());nativeInventoryPublished=state.inventoryRevision();}}
                // Publish predicted pose and any server correction promptly; expensive preview stays throttled.
                if(last!=null&&active()&&state.ready()&&(!state.snapshot().pose().equals(last.pose())||Math.abs(capture.y()-state.snapshot().pose().position().y-state.eyeHeight())>1e-5)){
                    var snapshot=state.snapshot();var pose=snapshot.pose();var pos=pose.position();
                    capture=new GuestTerrainPreview.Capture(capture.horizontal(),capture.vertical(),pos.x,pos.y+state.eyeHeight(),pos.z,pose.yRot(),pose.xRot());
                    if(!live.publish(snapshot,capture))return null;
                    last=snapshot;
                }
                if(now>=nextFrame&&state.ready()&&active()&&world!=null&&world.hasTerrainAt(state.snapshot().pose().position())){
                    var snapshot=state.snapshot();
                    if(last==null&&!check.verify(snapshot.entityId()))return null;
                    var pose=snapshot.pose();var pos=pose.position();
                    capture=GuestTerrainPreview.capture(world::previewColor,pos.x,pos.y+state.eyeHeight(),pos.z,pose.yRot(),pose.xRot());
                    if(!active())break;
                    if(last==null){
                        guest.send(new ServerboundPlayerLoadedPacket());
                        if(!live.activate(snapshot,capture))break;
                        nextCheck=now+TimeUnit.MILLISECONDS.toNanos(live.combatHeld()?200:750);
                        var stats=world.stats();
                        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] LIVE guest admitted: entity={}, chunks={}, sections={}",snapshot.entityId(),stats.chunks(),stats.sections());
                    }else if(!live.publish(snapshot,capture))return null;
                    last=snapshot;
                    // Diagnostic CPU preview only, not the vanilla renderer.
                    nextFrame=System.nanoTime()+TimeUnit.MILLISECONDS.toNanos(750);
                }
            }
            return live.phase()==GuestLiveSession.Phase.STOPPING?last:null;
        }finally{if(world!=null)world.clear();}
    }
}
