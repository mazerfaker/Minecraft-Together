package ua.minecrafttogether;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.*;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.GameRenderState;
import net.minecraft.client.telemetry.TelemetryEventSender;
import net.minecraft.client.telemetry.WorldSessionTelemetryManager;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.ServerLinks;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** CI-only detached vanilla ClientLevel. No handleLogin, no host state swap, no new network connection. */
final class NativeClientLevelProbe {
    private static CommonListenerCookie cookie(Minecraft c,GameProfile profile)throws Exception{
        var type=CommonListenerCookie.class;
        var parts=type.getRecordComponents();
        var types=new Class<?>[parts.length];var args=new Object[parts.length];
        var host=c.getConnection();
        for(int i=0;i<parts.length;i++){
            types[i]=parts[i].getType();
            args[i]=switch(parts[i].getName()){
                case "levelLoadTracker" -> new LevelLoadTracker();
                case "localGameProfile" -> profile;
                case "telemetryManager" -> new WorldSessionTelemetryManager(TelemetryEventSender.DISABLED,false,null,null);
                case "receivedRegistries" -> host.registryAccess();
                case "enabledFeatures" -> host.enabledFeatures();
                case "serverBrand" -> "MCT detached client world";
                case "serverData","postDisconnectScreen","chatState" -> null;
                case "serverCookies","customReportDetails","seenPlayers" -> new HashMap<>();
                case "serverLinks" -> ServerLinks.EMPTY;
                case "seenInsecureChatWarning" -> false;
                default -> throw new IllegalStateException("Unknown Forge cookie component: "+parts[i].getName());
            };
        }
        return type.getDeclaredConstructor(types).newInstance(args);
    }
    static void run(Minecraft c,GuestNativeSeed seed,LocalGuestProfile profile)throws Exception{
        if(!c.isSameThread()||seed==null||c.getConnection()==null)throw new IllegalStateException("Native seed missing");
        var host=c.level;var hostPlayer=c.player;var hostListener=c.getConnection();var hostRenderer=c.levelRenderer;
        var spawn=seed.login().commonPlayerSpawnInfo();
        var guestListener=new ClientPacketListener(c,new Connection(PacketFlow.CLIENTBOUND),cookie(c,new GameProfile(profile.localId(),profile.name())));
        var buffers=new RenderBuffers(1);
        var renderState=new GameRenderState();
        var features=new FeatureRenderDispatcher(new SubmitNodeStorage(),c.getModelManager(),buffers.bufferSource(),c.getAtlasManager(),buffers.outlineBufferSource(),buffers.crumblingBufferSource(),c.font,renderState);
        LevelRenderer renderer=null;
        ClientLevel guest=null;
        try{
            // Dispatcher objects are shared for construction only; no extract/render calls in this milestone.
            renderer=new LevelRenderer(c,c.getEntityRenderDispatcher(),c.getBlockEntityRenderDispatcher(),buffers,renderState,features);
            guest=new ClientLevel(guestListener,new ClientLevel.ClientLevelData(Difficulty.NORMAL,seed.login().hardcore(),spawn.isFlat()),spawn.dimension(),spawn.dimensionType(),4,4,renderer,spawn.isDebug(),spawn.seed(),spawn.seaLevel());
            if(guest==host||guest.getChunkSource()==host.getChunkSource())throw new IllegalStateException("Client world aliases host");
            var cache=guest.getChunkSource();
            cache.updateViewCenter(seed.x(),seed.z());
            var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(seed.sections()));
            try{
                var chunk=cache.replaceWithPacketData(seed.x(),seed.z(),buf,seed.heightmaps(),output->{});
                if(chunk==null||buf.isReadable()||cache.getLoadedChunksCount()!=1||cache.getChunk(seed.x(),seed.z(),ChunkStatus.FULL,false)!=chunk)
                    throw new IllegalStateException("Native chunk import failed");
            }finally{buf.release();}
            if(!guest.getBlockState(seed.sample()).equals(seed.expected()))throw new IllegalStateException("Native block mismatch");
            // Local mutation proves independent storage. Never calls host or sends a server packet.
            var replacement=seed.expected().isAir()?net.minecraft.world.level.block.Blocks.STONE.defaultBlockState():net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
            var hostBefore=host.getBlockState(seed.sample());
            var chunk=cache.getChunk(seed.x(),seed.z(),ChunkStatus.FULL,false);
            int idx=guest.getSectionIndex(seed.sample().getY());
            chunk.getSection(idx).setBlockState(seed.sample().getX()&15,seed.sample().getY()&15,seed.sample().getZ()&15,replacement);
            if(!guest.getBlockState(seed.sample()).equals(replacement)||!host.getBlockState(seed.sample()).equals(hostBefore))
                throw new IllegalStateException("Chunk mutation leaked to host");
            cache.drop(new net.minecraft.world.level.ChunkPos(seed.x(),seed.z()));
            if(cache.getLoadedChunksCount()!=0)throw new IllegalStateException("Guest chunk cleanup failed");
        }finally{
            if(guest!=null)net.minecraftforge.event.ForgeEventFactory.onLevelUnload(guest);
            if(renderer!=null)renderer.close();
            features.close();
        }
        if(c.level!=host||c.player!=hostPlayer||c.getConnection()!=hostListener||c.levelRenderer!=hostRenderer)
            throw new IllegalStateException("Host context changed");
        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native ClientLevel and LevelRenderer constructed; real P2 chunk imported, independent block mutation and cleanup verified");
    }
}
