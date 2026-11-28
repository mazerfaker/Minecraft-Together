package ua.minecrafttogether;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.login.*;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraftforge.common.ForgeHooks;

/**
 * Real vanilla login/configuration exchange over an already checked memory channel.
 * No vanilla client singleton listener, external authentication, login credentials,
 * registry replacement or resource download. Explicit PLAY test only after server ready.
 */
final class LocalConfigurationExchange {
    enum Result { SERVER_READY, PLAY_OBSERVED, PLAY_INCOMPLETE, REJECTED, UNSUPPORTED, TIMEOUT, CANCELLED }
    private final Connection guest;
    private final LocalGuestProfile profile;
    private final UUID hostId;
    private final BooleanSupplier valid;
    private final net.minecraft.core.RegistryAccess registries;
    private final boolean testPlay;
    private final GuestLiveSession live;
    @FunctionalInterface interface Verify { boolean verify(UUID id,int entityId) throws Exception; }
    private final Verify verify;
    private UUID acceptedId;
    private GuestPlayState.Snapshot playSnapshot;
    private GuestTerrainPreview.Capture capture;
    GuestTerrainPreview.Capture capture(){return capture;}
    UUID acceptedId(){return acceptedId;}
    GuestPlayState.Snapshot playSnapshot(){return playSnapshot;}
    private final LocalConfigurationState state=new LocalConfigurationState();
    private final CompletableFuture<ClientboundLoginFinishedPacket> login=new CompletableFuture<>();
    private final ArrayBlockingQueue<Packet<?>> incoming=new ArrayBlockingQueue<>(256);
    private volatile boolean failed;
    LocalConfigurationExchange(Connection guest,LocalGuestProfile profile,UUID hostId,BooleanSupplier valid,net.minecraft.core.RegistryAccess registries,boolean testPlay,GuestLiveSession live,Verify verify){
        this.guest=guest;this.profile=profile;this.hostId=hostId;this.valid=valid;this.registries=registries;this.testPlay=testPlay;this.live=live;this.verify=verify;
    }
    private void fail(){failed=true;login.completeExceptionally(new IllegalStateException("Guest protocol rejected"));}
    private boolean accepting(){return !failed&&guest.isConnected()&&guest.isMemoryConnection()&&valid.getAsBoolean();}
    private void enqueue(Packet<?> p){if(!incoming.offer(p))fail();}
    Result run()throws Exception{
        if(!accepting())return Result.CANCELLED;
        guest.initiateServerboundPlayConnection("localhost",0,new LoginListener());
        guest.send(new ServerboundHelloPacket(profile.name(),profile.localId()));
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(15);
        while(!login.isDone()&&accepting()&&System.nanoTime()<end)Thread.sleep(20);
        if(!accepting())return failed?Result.REJECTED:Result.CANCELLED;
        if(!login.isDone())return Result.TIMEOUT;
        ClientboundLoginFinishedPacket accepted;
        try{accepted=login.getNow(null);}catch(CompletionException e){return Result.REJECTED;}
        if(accepted==null||!state.acceptProfile(profile,hostId,accepted.gameProfile().id(),accepted.gameProfile().name()))return Result.REJECTED;
        acceptedId=accepted.gameProfile().id();
        guest.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND,new ConfigurationListener());
        guest.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        guest.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
        guest.send(new ServerboundClientInformationPacket(ClientInformation.createDefault()));
        while(accepting()&&System.nanoTime()<end){
            Packet<?> packet=incoming.poll(50,TimeUnit.MILLISECONDS);
            if(packet==null)continue;
            if(packet instanceof ClientboundSelectKnownPacks){
                if(!state.selectPacks())return Result.REJECTED;
                // Do not claim cached packs. Server sends its registry data.
                guest.send(new ServerboundSelectKnownPacks(List.of()));
            }else if(packet instanceof ClientboundRegistryDataPacket p){
                if(!state.registry(p.entries().size()))return Result.REJECTED;
            }else if(packet instanceof ClientboundUpdateEnabledFeaturesPacket){
                state.features();
            }else if(packet instanceof ClientboundKeepAlivePacket p){
                guest.send(new ServerboundKeepAlivePacket(p.getId()));
            }else if(packet instanceof ClientboundPingPacket p){
                guest.send(new ServerboundPongPacket(p.getId()));
            }else if(packet instanceof ClientboundCustomPayloadPacket p){
                String channel=p.payload().type().id().toString();
                if(channel.equals("minecraft:brand"))continue;
                // Forge 64.1.6 uses connection-local negotiation; its memory path
                // skips registry replacement and config application. No third-party payloads.
                if(!guest.isMemoryConnection()||!List.of("forge:handshake","minecraft:register","minecraft:unregister").contains(channel)
                    ||!ForgeHooks.onCustomPayload(p.payload(),guest)){
                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Unsupported configuration channel: {}",channel);return Result.UNSUPPORTED;
                }
            }else if(packet instanceof ClientboundFinishConfigurationPacket){
                if(!state.serverReady())return Result.REJECTED;
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest configuration ready; registry packets={}, entries={}; server ready",state.registryPackets(),state.entries());
                if(!testPlay)return Result.SERVER_READY;
                if(!accepting())return Result.CANCELLED;
                // Explicit diagnostic only; vanilla performs the actual admission.
                var play=new GuestPlayProbe(guest,valid,live,entityId->verify.verify(acceptedId,entityId));
                playSnapshot=play.run(registries);capture=play.capture();
                return playSnapshot==null?Result.PLAY_INCOMPLETE:Result.PLAY_OBSERVED;
            }else if(packet instanceof ClientboundUpdateTagsPacket||packet instanceof ClientboundServerLinksPacket
                ||packet instanceof ClientboundCustomReportDetailsPacket||packet instanceof ClientboundResetChatPacket){
                // Observe but never apply configuration to P1.
            }else {org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Unsupported configuration packet: {}",packet.getClass().getSimpleName());return Result.UNSUPPORTED;}
        }
        return failed?Result.REJECTED:!accepting()?Result.CANCELLED:Result.TIMEOUT;
    }
    private final class LoginListener implements ClientLoginPacketListener {
        @Override public boolean isAcceptingMessages(){return accepting();}
        @Override public void onDisconnect(DisconnectionDetails details){fail();}
        @Override public void handleHello(ClientboundHelloPacket p){fail();}
        @Override public void handleCompression(ClientboundLoginCompressionPacket p){fail();}
        @Override public void handleCustomQuery(ClientboundCustomQueryPacket p){fail();}
        @Override public void handleRequestCookie(ClientboundCookieRequestPacket p){fail();}
        @Override public void handleDisconnect(ClientboundLoginDisconnectPacket p){fail();}
        @Override public void handleLoginFinished(ClientboundLoginFinishedPacket p){if(!login.complete(p))fail();}
    }
    private final class ConfigurationListener implements ClientConfigurationPacketListener {
        @Override public boolean isAcceptingMessages(){return accepting();}
        @Override public void onDisconnect(DisconnectionDetails details){fail();}
        @Override public void handleDisconnect(ClientboundDisconnectPacket p){fail();}
        @Override public void handleCodeOfConduct(ClientboundCodeOfConductPacket p){enqueue(p);}
        @Override public void handleConfigurationFinished(ClientboundFinishConfigurationPacket p){enqueue(p);}
        @Override public void handleEnabledFeatures(ClientboundUpdateEnabledFeaturesPacket p){enqueue(p);}
        @Override public void handleRegistryData(ClientboundRegistryDataPacket p){enqueue(p);}
        @Override public void handleResetChat(ClientboundResetChatPacket p){enqueue(p);}
        @Override public void handleSelectKnownPacks(ClientboundSelectKnownPacks p){enqueue(p);}
        @Override public void handleClearDialog(ClientboundClearDialogPacket p){enqueue(p);}
        @Override public void handleCustomPayload(ClientboundCustomPayloadPacket p){enqueue(p);}
        @Override public void handleCustomReportDetails(ClientboundCustomReportDetailsPacket p){enqueue(p);}
        @Override public void handleKeepAlive(ClientboundKeepAlivePacket p){enqueue(p);}
        @Override public void handlePing(ClientboundPingPacket p){enqueue(p);}
        @Override public void handleResourcePackPop(ClientboundResourcePackPopPacket p){enqueue(p);}
        @Override public void handleResourcePackPush(ClientboundResourcePackPushPacket p){enqueue(p);}
        @Override public void handleServerLinks(ClientboundServerLinksPacket p){enqueue(p);}
        @Override public void handleShowDialog(ClientboundShowDialogPacket p){enqueue(p);}
        @Override public void handleStoreCookie(ClientboundStoreCookiePacket p){enqueue(p);}
        @Override public void handleTransfer(ClientboundTransferPacket p){enqueue(p);}
        @Override public void handleUpdateTags(ClientboundUpdateTagsPacket p){enqueue(p);}
        @Override public void handleRequestCookie(ClientboundCookieRequestPacket p){enqueue(p);}
    }
}
