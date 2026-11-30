package ua.minecrafttogether;

import java.util.*;
import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Real packet-backed native entity models; isolated from P1, no second client tick. */
final class NativeGuestEntities implements AutoCloseable {
    private final Minecraft client;
    private final ClientLevel level;
    private final RenderBuffers buffers;
    private final FeatureRenderDispatcher features;
    private final Map<Integer,Entity> entities=new LinkedHashMap<>();
    private static final long VISUAL_TICK=50_000_000L;
    private long nextVisualTick=System.nanoTime()+VISUAL_TICK;
    private static final class Motion {
        Vec3 target;float yaw,pitch,head;int remaining,intermediate;float peakWalk;
        Motion(Entity e){target=e.position();yaw=e.getYRot();pitch=e.getXRot();head=e.getYHeadRot();}
    }
    private final Map<Integer,Motion> motions=new HashMap<>();
    private int lightningRevision,lightningFlashTicks;
    int lightningRevision(){return lightningRevision;}
    boolean lightningFlash(){return lightningFlashTicks>0;}
    private int lastLightningId=-1;
    int lastLightningId(){return lastLightningId;}
    record AnimationSample(int ticks,int intermediate,float peakWalk,float walkPosition){}
    AnimationSample animation(int id){
        var e=entities.get(id);var m=motions.get(id);if(e==null||m==null)return null;
        return new AnimationSample(e.tickCount,m.intermediate,m.peakWalk,e instanceof LivingEntity living?living.walkAnimation.position():0);
    }
    private void register(Entity e){
        var previous=entities.put(e.getId(),e);motions.put(e.getId(),new Motion(e));
        if(e.getType()==EntityType.LIGHTNING_BOLT&&previous==null){lightningRevision++;lastLightningId=e.getId();lightningFlashTicks=3;}
    }
    private void target(Entity e,Vec3 pos,float yaw,float pitch){
        var m=motions.get(e.getId());if(m==null)return;
        if(!pos.isFinite()||!Float.isFinite(yaw)||!Float.isFinite(pitch))return;
        if(pos.distanceToSqr(e.position())>64){pose(e,pos,yaw,pitch);m.target=pos;m.yaw=yaw;m.pitch=pitch;m.head=yaw;m.remaining=0;return;}
        if(m.target.equals(pos)&&m.yaw==yaw&&m.pitch==pitch)return;
        m.target=pos;m.yaw=yaw;m.pitch=pitch;m.remaining=3;
    }
    void advanceAnimations(){
        long now=System.nanoTime();int steps=0;
        while(now>=nextVisualTick&&steps++<4){
            nextVisualTick+=VISUAL_TICK;
            if(lightningFlashTicks>0)lightningFlashTicks--;
            for(var e:entities.values()){
                var m=motions.get(e.getId());if(m==null)continue;
                var old=e.position();float yaw=e.getYRot(),pitch=e.getXRot();
                float head=e.getYHeadRot(),body=e instanceof LivingEntity living?living.yBodyRot:yaw;
                if(m.remaining>0){
                    double fraction=1.0/m.remaining;
                    var pos=old.lerp(m.target,fraction);
                    float ny=net.minecraft.util.Mth.rotLerp((float)fraction,yaw,m.yaw),np=net.minecraft.util.Mth.lerp((float)fraction,pitch,m.pitch);
                    e.snapTo(pos,ny,np);m.remaining--;
                    if(m.remaining>0&&pos.distanceToSqr(old)>1e-8)m.intermediate++;
                }
                e.setOldPosAndRot(old,yaw,pitch);
                e.setYHeadRot(net.minecraft.util.Mth.rotLerp(.5f,head,m.head));
                e.setYBodyRot(net.minecraft.util.Mth.rotLerp(.5f,body,e.getYRot()));
                e.tickCount++;
                // Lightning remains packet-owned; never run damaging/server or duplicate audio logic on the detached world.
                if(e instanceof LivingEntity living){
                    living.yHeadRotO=head;living.yBodyRotO=body;
                    living.calculateEntityAnimation(false);
                    m.peakWalk=Math.max(m.peakWalk,living.walkAnimation.speed());
                    living.oAttackAnim=living.attackAnim;
                    try{updateSwing.invoke(living);}catch(ReflectiveOperationException ex){throw new IllegalStateException("Native swing animation",ex);}
                    if(living.hurtTime>0)living.hurtTime--;
                }
            }
        }
        if(now>=nextVisualTick)nextVisualTick=now+VISUAL_TICK;
    }
    private float partial(){return Math.max(0,Math.min(1,1f-(nextVisualTick-System.nanoTime())/(float)VISUAL_TICK));}
    private final Map<UUID,net.minecraft.client.multiplayer.PlayerInfo> profiles=new HashMap<>();
    private final Map<UUID,net.minecraft.world.level.GameType> modes=new HashMap<>();
    private final Map<UUID,ClientboundAddEntityPacket> pendingPlayers=new HashMap<>();
    private final class GuestRemotePlayer extends net.minecraft.client.player.RemotePlayer {
        private final net.minecraft.client.multiplayer.PlayerInfo info;
        GuestRemotePlayer(net.minecraft.client.multiplayer.PlayerInfo info){super(NativeGuestEntities.this.level,info.getProfile());this.info=info;}
        @Override protected net.minecraft.client.multiplayer.PlayerInfo getPlayerInfo(){return info;}
        @Override public net.minecraft.world.level.GameType gameMode(){return modes.getOrDefault(getUUID(),net.minecraft.world.level.GameType.SURVIVAL);}
    }
    boolean remoteMatches(int id,UUID uuid){var e=entities.get(id);return e instanceof GuestRemotePlayer&&e.level()==level&&e.getUUID().equals(uuid)&&e!=client.player;}
    private void addPlayer(ClientboundAddEntityPacket p){
        var info=profiles.get(p.getUUID());if(info==null){if(pendingPlayers.size()<64)pendingPlayers.put(p.getUUID(),p);return;}
        if(entities.size()>=256&&!entities.containsKey(p.getId()))return;
        var e=new GuestRemotePlayer(info);e.recreateFromPacket(p);pose(e,e.position(),e.getYRot(),e.getXRot());register(e);
    }
    private final ProjectionMatrixBuffer projection=new ProjectionMatrixBuffer("MCT P2 entities");
    private final FogRenderer fog=new FogRenderer();
    private final java.lang.reflect.Field moveId,headId,lightmapField,uiLightField;
    private final java.lang.reflect.Method updateSwing;
    NativeGuestEntities(Minecraft c,ClientLevel level,RenderBuffers buffers,FeatureRenderDispatcher features){
        this.client=c;this.level=level;this.buffers=buffers;this.features=features;
        try{
            moveId=ClientboundMoveEntityPacket.class.getDeclaredField("entityId");moveId.setAccessible(true);
            headId=ClientboundRotateHeadPacket.class.getDeclaredField("entityId");headId.setAccessible(true);
            lightmapField=GameRenderer.class.getDeclaredField("lightmap");lightmapField.setAccessible(true);
            uiLightField=GameRenderer.class.getDeclaredField("useUiLightmap");uiLightField.setAccessible(true);
            updateSwing=LivingEntity.class.getDeclaredMethod("updateSwingTime");updateSwing.setAccessible(true);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 native entity adapter",e);}
    }
    static boolean supported(EntityType<?> t){return t==EntityType.PLAYER||t==EntityType.COW||t==EntityType.PIG||t==EntityType.SHEEP||t==EntityType.CHICKEN||t==EntityType.ITEM||t==EntityType.ZOMBIE||t==EntityType.SKELETON||t==EntityType.CREEPER||t==EntityType.SPIDER||t==EntityType.LIGHTNING_BOLT;}
    boolean itemMatches(int id,net.minecraft.world.item.Item item,int count){var e=entities.get(id);return e instanceof net.minecraft.world.entity.item.ItemEntity drop&&drop.getItem().is(item)&&drop.getItem().getCount()==count;}
    boolean typeMatches(int id,EntityType<?> type){var e=entities.get(id);return e!=null&&e.getType()==type&&e.level()==level;}
    Vec3 position(int id){var entity=entities.get(id);return entity==null?null:entity.position();}
    private void pose(Entity e,Vec3 pos,float yaw,float pitch){
        e.snapTo(pos,yaw,pitch);e.setYHeadRot(yaw);e.setYBodyRot(yaw);
    }
    void accept(Packet<?> packet,int guestId){
        try{
            if(packet instanceof ClientboundPlayerInfoUpdatePacket p){
                for(var entry:p.entries()){
                    var uuid=entry.profileId();
                    if(p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)&&entry.profile()!=null&&profiles.size()<128)profiles.putIfAbsent(uuid,new net.minecraft.client.multiplayer.PlayerInfo(entry.profile(),false));
                    if(p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_GAME_MODE)&&entry.gameMode()!=null&&profiles.containsKey(uuid))modes.put(uuid,entry.gameMode());
                    var pending=pendingPlayers.remove(uuid);if(pending!=null&&pending.getId()!=guestId)addPlayer(pending);
                }
            }else if(packet instanceof ClientboundPlayerInfoRemovePacket p){
                for(var uuid:p.profileIds()){profiles.remove(uuid);modes.remove(uuid);pendingPlayers.remove(uuid);}
            }else if(packet instanceof ClientboundAddEntityPacket p){
                if(p.getId()==guestId||!supported(p.getType()))return;
                if(entities.size()>=256&&!entities.containsKey(p.getId()))return;
                if(p.getType()==EntityType.PLAYER){addPlayer(p);return;}
                var e=p.getType().create(level,EntitySpawnReason.LOAD);
                if(e!=null){e.recreateFromPacket(p);pose(e,e.position(),e.getYRot(),e.getXRot());register(e);}
            }else if(packet instanceof ClientboundEntityPositionSyncPacket p){
                var e=entities.get(p.id());if(e==null)return;var v=p.values();e.getPositionCodec().setBase(v.position());target(e,v.position(),v.yRot(),v.xRot());
            }else if(packet instanceof ClientboundMoveEntityPacket p){
                var e=entities.get(moveId.getInt(p));if(e==null)return;
                var m=motions.get(e.getId());if(m==null)return;
                var pos=m.target;if(p.hasPosition()){pos=e.getPositionCodec().decode(p.getXa(),p.getYa(),p.getZa());e.getPositionCodec().setBase(pos);}
                target(e,pos,p.hasRotation()?p.getYRot():m.yaw,p.hasRotation()?p.getXRot():m.pitch);e.setOnGround(p.isOnGround());
            }else if(packet instanceof ClientboundSetEntityMotionPacket p){
                var e=entities.get(p.id());if(e!=null)e.setDeltaMovement(p.movement());
            }else if(packet instanceof ClientboundRotateHeadPacket p){
                var m=motions.get(headId.getInt(p));if(m!=null)m.head=p.getYHeadRot();
            }else if(packet instanceof ClientboundAnimatePacket p){
                if(entities.get(p.getId()) instanceof LivingEntity living){if(p.getAction()==ClientboundAnimatePacket.SWING_MAIN_HAND)living.swing(net.minecraft.world.InteractionHand.MAIN_HAND);else if(p.getAction()==ClientboundAnimatePacket.SWING_OFF_HAND)living.swing(net.minecraft.world.InteractionHand.OFF_HAND);}
            }else if(packet instanceof ClientboundHurtAnimationPacket p){
                if(entities.get(p.id()) instanceof LivingEntity living)living.animateHurt(p.yaw());
            }else if(packet instanceof ClientboundSetEquipmentPacket p){
                var e=entities.get(p.getEntity());if(e instanceof LivingEntity living)for(var item:p.getSlots())living.setItemSlot(item.getFirst(),item.getSecond().copy());
            }else if(packet instanceof ClientboundSetEntityDataPacket p){
                var e=entities.get(p.id());if(e!=null)e.getEntityData().assignValues(p.packedItems());
            }else if(packet instanceof ClientboundRemoveEntitiesPacket p){for(int id:p.getEntityIds()){entities.remove(id);motions.remove(id);pendingPlayers.values().removeIf(v->v.getId()==id);}}
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 entity packet adapter",e);}
    }
    int draw(RenderTarget target,Vec3 eye,Matrix4f view,Lightmap lightmap,int only){
        var dispatcher=client.getEntityRenderDispatcher();
        var oldCamera=dispatcher.camera;var oldPicked=dispatcher.crosshairPickEntity;
        var oldProjection=RenderSystem.getProjectionMatrixBuffer();var oldType=RenderSystem.getProjectionType();var oldFog=RenderSystem.getShaderFog();
        var oldColor=RenderSystem.outputColorTextureOverride;var oldDepth=RenderSystem.outputDepthTextureOverride;
        var stack=RenderSystem.getModelViewStack();var oldModel=new Matrix4f(stack);
        var hostLight=client.gameRenderer.levelLightmap();
        Object previous=null;boolean previousUi=false,captured=false;
        var nodes=features.getSubmitNodeStorage();int count=0;
        stack.pushMatrix();
        try{
            previous=lightmapField.get(client.gameRenderer);previousUi=uiLightField.getBoolean(client.gameRenderer);captured=true;
            lightmapField.set(client.gameRenderer,lightmap);uiLightField.setBoolean(client.gameRenderer,false);
            RenderSystem.outputColorTextureOverride=target.getColorTextureView();RenderSystem.outputDepthTextureOverride=target.getDepthTextureView();
            var proj=new Matrix4f().setPerspective((float)Math.toRadians(70),(float)target.width/target.height,.05f,1024f,RenderSystem.getDevice().isZZeroToOne());
            RenderSystem.setProjectionMatrix(projection.getBuffer(proj),ProjectionType.PERSPECTIVE);RenderSystem.setShaderFog(fog.getBuffer(FogRenderer.FogMode.NONE));stack.set(view);
            dispatcher.prepare(null,null);
            var camera=new CameraRenderState();camera.pos=eye;camera.blockPos=net.minecraft.core.BlockPos.containing(eye);camera.initialized=true;
            camera.orientation.setFromNormalized(new Matrix4f(view).invert());
            camera.projectionMatrix.set(proj);camera.viewRotationMatrix.set(view);
            for(var e:entities.values()){
                if((only>=0&&e.getId()!=only)||e.position().distanceToSqr(eye)>48*48)continue;
                if(e instanceof net.minecraft.world.entity.item.ItemEntity item&&item.getItem().isEmpty())continue;
                var state=dispatcher.extractEntity(e,partial());
                state.nameTag=null;state.scoreText=null;state.outlineColor=0;state.shadowPieces.clear();state.shadowRadius=0;
                state.distanceToCameraSq=e.position().distanceToSqr(eye);
                dispatcher.submit(state,camera,state.x-eye.x,state.y-eye.y,state.z-eye.z,new PoseStack(),nodes);count++;
            }
            features.renderAllFeatures();buffers.bufferSource().endBatch();features.endFrame();nodes.endFrame();
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 entity scope",e);}
        finally{
            nodes.clear();
            try{if(captured){lightmapField.set(client.gameRenderer,previous);uiLightField.setBoolean(client.gameRenderer,previousUi);}}
            catch(ReflectiveOperationException e){throw new IllegalStateException("Restore P1 lightmap",e);}
            finally{dispatcher.prepare(oldCamera,oldPicked);stack.popMatrix();RenderSystem.outputColorTextureOverride=oldColor;RenderSystem.outputDepthTextureOverride=oldDepth;if(oldProjection!=null)RenderSystem.setProjectionMatrix(oldProjection,oldType);RenderSystem.setShaderFog(oldFog);}
        }
        if(client.gameRenderer.levelLightmap()!=hostLight||dispatcher.camera!=oldCamera||dispatcher.crosshairPickEntity!=oldPicked||!oldModel.equals(stack)||RenderSystem.getProjectionMatrixBuffer()!=oldProjection||RenderSystem.getShaderFog()!=oldFog)throw new IllegalStateException("P1 entity render scope not restored");
        return count;
    }
    record ModelSample(int pixels,long hash){}
    int verify(int id,Lightmap lightmap){return sampleModel(id,lightmap).pixels();}
    ModelSample sampleModel(int id,Lightmap lightmap){
        var e=entities.get(id);if(e==null)return new ModelSample(0,0);
        boolean item=e instanceof net.minecraft.world.entity.item.ItemEntity;
        var eye=e.position().add(0,item?.15:1.0,item?-1.5:-3.0);
        var target=new TextureTarget("MCT animal model smoke",128,128,true);var enc=RenderSystem.getDevice().createCommandEncoder();
        try(var read=RenderSystem.getDevice().createBuffer(()->"MCT animal GPU",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L)){
            enc.clearColorTexture(target.getColorTexture(),0xFFFF00FF);enc.clearDepthTexture(target.getDepthTexture(),1);
            if(draw(target,eye,new Matrix4f().lookAt(0,0,0,0,0,1,0,1,0),lightmap,id)!=1)throw new IllegalStateException("Animal model not submitted");
            enc.copyTextureToBuffer(target.getColorTexture(),read,0,()->{},0);
            try(var fence=enc.createFence()){if(!fence.awaitCompletion(5000))throw new IllegalStateException("Animal GPU timeout");}
            int changed=0;long hash=0xcbf29ce484222325L;try(var map=enc.mapBuffer(read,true,false)){var b=map.data();for(int i=0;i<65536;i+=4){int rgb=(b.get(i)&255)<<16|(b.get(i+1)&255)<<8|(b.get(i+2)&255);if(rgb!=0xff00ff)changed++;hash=(hash^rgb)*0x100000001b3L;}}
            return new ModelSample(changed,hash);
        }finally{target.destroyBuffers();}
    }
    @Override public void close(){entities.clear();motions.clear();profiles.clear();modes.clear();pendingPlayers.clear();try{projection.close();}finally{fog.close();}}
}
