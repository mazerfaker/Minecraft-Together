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
        var e=new GuestRemotePlayer(info);e.recreateFromPacket(p);pose(e,e.position(),e.getYRot(),e.getXRot());entities.put(p.getId(),e);
    }
    private final ProjectionMatrixBuffer projection=new ProjectionMatrixBuffer("MCT P2 entities");
    private final FogRenderer fog=new FogRenderer();
    private final java.lang.reflect.Field moveId,headId,lightmapField,uiLightField;
    NativeGuestEntities(Minecraft c,ClientLevel level,RenderBuffers buffers,FeatureRenderDispatcher features){
        this.client=c;this.level=level;this.buffers=buffers;this.features=features;
        try{
            moveId=ClientboundMoveEntityPacket.class.getDeclaredField("entityId");moveId.setAccessible(true);
            headId=ClientboundRotateHeadPacket.class.getDeclaredField("entityId");headId.setAccessible(true);
            lightmapField=GameRenderer.class.getDeclaredField("lightmap");lightmapField.setAccessible(true);
            uiLightField=GameRenderer.class.getDeclaredField("useUiLightmap");uiLightField.setAccessible(true);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 native entity adapter",e);}
    }
    static boolean supported(EntityType<?> t){return t==EntityType.PLAYER||t==EntityType.COW||t==EntityType.PIG||t==EntityType.SHEEP||t==EntityType.CHICKEN||t==EntityType.ITEM||t==EntityType.ZOMBIE||t==EntityType.SKELETON||t==EntityType.CREEPER||t==EntityType.SPIDER;}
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
                if(e!=null){e.recreateFromPacket(p);pose(e,e.position(),e.getYRot(),e.getXRot());entities.put(p.getId(),e);}
            }else if(packet instanceof ClientboundEntityPositionSyncPacket p){
                var e=entities.get(p.id());if(e==null)return;var v=p.values();e.getPositionCodec().setBase(v.position());pose(e,v.position(),v.yRot(),v.xRot());
            }else if(packet instanceof ClientboundMoveEntityPacket p){
                var e=entities.get(moveId.getInt(p));if(e==null)return;
                var pos=e.position();if(p.hasPosition()){pos=e.getPositionCodec().decode(p.getXa(),p.getYa(),p.getZa());e.getPositionCodec().setBase(pos);}
                pose(e,pos,p.hasRotation()?p.getYRot():e.getYRot(),p.hasRotation()?p.getXRot():e.getXRot());e.setOnGround(p.isOnGround());
            }else if(packet instanceof ClientboundSetEntityMotionPacket p){
                var e=entities.get(p.id());if(e!=null)e.setDeltaMovement(p.movement());
            }else if(packet instanceof ClientboundRotateHeadPacket p){
                var e=entities.get(headId.getInt(p));if(e!=null)e.setYHeadRot(p.getYHeadRot());
            }else if(packet instanceof ClientboundSetEquipmentPacket p){
                var e=entities.get(p.getEntity());if(e instanceof LivingEntity living)for(var item:p.getSlots())living.setItemSlot(item.getFirst(),item.getSecond().copy());
            }else if(packet instanceof ClientboundSetEntityDataPacket p){
                var e=entities.get(p.id());if(e!=null)e.getEntityData().assignValues(p.packedItems());
            }else if(packet instanceof ClientboundRemoveEntitiesPacket p){for(int id:p.getEntityIds()){entities.remove(id);pendingPlayers.values().removeIf(v->v.getId()==id);}}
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
            var proj=new Matrix4f().setPerspective((float)Math.toRadians(70),(float)target.width/target.height,.05f,96f,RenderSystem.getDevice().isZZeroToOne());
            RenderSystem.setProjectionMatrix(projection.getBuffer(proj),ProjectionType.PERSPECTIVE);RenderSystem.setShaderFog(fog.getBuffer(FogRenderer.FogMode.NONE));stack.set(view);
            dispatcher.prepare(null,null);
            var camera=new CameraRenderState();camera.pos=eye;camera.blockPos=net.minecraft.core.BlockPos.containing(eye);camera.initialized=true;
            camera.orientation.setFromNormalized(new Matrix4f(view).invert());
            camera.projectionMatrix.set(proj);camera.viewRotationMatrix.set(view);
            for(var e:entities.values()){
                if((only>=0&&e.getId()!=only)||e.position().distanceToSqr(eye)>48*48)continue;
                if(e instanceof net.minecraft.world.entity.item.ItemEntity item&&item.getItem().isEmpty())continue;
                var state=dispatcher.extractEntity(e,1);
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
    int verify(int id,Lightmap lightmap){
        var e=entities.get(id);if(e==null)return 0;
        boolean item=e instanceof net.minecraft.world.entity.item.ItemEntity;
        var eye=e.position().add(0,item?.15:1.0,item?-1.5:-3.0);
        var target=new TextureTarget("MCT animal model smoke",128,128,true);var enc=RenderSystem.getDevice().createCommandEncoder();
        try(var read=RenderSystem.getDevice().createBuffer(()->"MCT animal GPU",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L)){
            enc.clearColorTexture(target.getColorTexture(),0xFFFF00FF);enc.clearDepthTexture(target.getDepthTexture(),1);
            if(draw(target,eye,new Matrix4f().lookAt(0,0,0,0,0,1,0,1,0),lightmap,id)!=1)throw new IllegalStateException("Animal model not submitted");
            enc.copyTextureToBuffer(target.getColorTexture(),read,0,()->{},0);
            try(var fence=enc.createFence()){if(!fence.awaitCompletion(5000))throw new IllegalStateException("Animal GPU timeout");}
            int changed=0;try(var map=enc.mapBuffer(read,true,false)){var b=map.data();for(int i=0;i<65536;i+=4)if((b.get(i)&255)!=255||(b.get(i+1)&255)!=0||(b.get(i+2)&255)!=255)changed++;}
            return changed;
        }finally{target.destroyBuffers();}
    }
    @Override public void close(){entities.clear();profiles.clear();modes.clear();pendingPlayers.clear();try{projection.close();}finally{fog.close();}}
}
