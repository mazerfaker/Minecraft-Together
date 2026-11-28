package ua.minecrafttogether;

import java.net.SocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;
import net.minecraft.client.server.IntegratedServer;

/**
 * Opens a real vanilla memory connection to the existing integrated server.
 * Explicit diagnostic mode retains guest until requested stop or failure.
 * Never creates a port, server or process. Closes guest and checks server cleanup.
 * All server list inspection is scheduled on the owning server thread.
 */
final class LocalConnectionProbe {
    enum Result { VERIFIED, CONFIGURATION_READY, PLAY_VERIFIED, PLAY_INCOMPLETE, CONFIGURATION_REJECTED, CONFIGURATION_UNSUPPORTED, CONFIGURATION_TIMEOUT, INVALID_ENDPOINT, HOST_CHANGED, PEER_NOT_SEEN, CLOSE_NOT_CONFIRMED, FAILED, CANCELLED }
    private record Observation(boolean hostOK,boolean guestSeen) {}
    private final IntegratedServer server;
    private final Connection host;
    private final UUID hostId;
    private final LocalGuestProfile profile;
    private final boolean testPlay;
    private final LocalEndpointPolicy.Target target;
    private final CompletableFuture<Result> result=new CompletableFuture<>();
    private volatile boolean cancelled;
    private final GuestLiveSession live;
    GuestLiveSession live(){return live;}
    private volatile Connection guest;
    private volatile GuestTerrainPreview.Capture capture;
    // Server-thread-only snapshots; each seat owns its own cache.
    private final net.minecraft.world.item.ItemStack[] sentHotbar=new net.minecraft.world.item.ItemStack[36];
    private long lastFullHotbar;
    private boolean firstMenuSnapshot=true;
    private void syncGuestHotbar(net.minecraft.server.level.ServerPlayer player){
        long now=System.nanoTime();boolean full=now-lastFullHotbar>=3_000_000_000L||lastFullHotbar==0;
        for(int slot=0;slot<sentHotbar.length;slot++){
            var actual=player.getInventory().getItem(slot);
            if(full||sentHotbar[slot]==null||!net.minecraft.world.item.ItemStack.matches(sentHotbar[slot],actual)){
                var copy=actual.copy();
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket(slot,copy));
                sentHotbar[slot]=copy.copy();
            }
        }
        if(full){
            lastFullHotbar=now;
            // A player-inventory slot packet has no menu state ID. Supply the
            // real vanilla menu snapshot as well, only for the admitted guest.
            // This is read-only except the normal server menu revision counter.
            var menu=player.inventoryMenu;
            if(player.containerMenu==menu){
                var items=menu.getItems().stream().map(net.minecraft.world.item.ItemStack::copy).toList();
                int stateId=menu.incrementStateId();
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket(menu.containerId,stateId,items,menu.getCarried().copy()));
                if(firstMenuSnapshot){
                    firstMenuSnapshot=false;
                    org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] P2 authoritative vanilla InventoryMenu snapshot: state={}, slots={}",stateId,items.size());
                }
            }
        }
    }
    GuestTerrainPreview.Capture capture(){return capture;}
    LocalConnectionProbe(IntegratedServer server,Connection host,UUID hostId,LocalEndpointPolicy.Target target,LocalGuestProfile profile,boolean testPlay){
        this.server=server;this.host=host;this.hostId=hostId;this.target=target;this.profile=profile;this.testPlay=testPlay;this.live=new GuestLiveSession(target.world(),target.seat());
    }
    CompletableFuture<Result> result(){return result;}
    void start(){Thread.ofVirtual().name("MCT-local-connection-probe").start(this::run);}
    void stop(){live.stop();}
    void cancel(){
        live.stop();cancelled=true;
        Connection opened=guest;
        if(opened!=null&&opened!=host&&opened.channel()!=null)opened.channel().close();
    }
    private Observation observe(SocketAddress peer)throws Exception{
        var snapshot=new CompletableFuture<Observation>();
        server.execute(()->{
            try{
                var list=server.getPlayerList();
                var owner=list.getPlayer(hostId);
                boolean ok=LocalEndpointPolicy.unchanged(hostId,owner==null?null:owner.getUUID(),list.getPlayers().size(),server.isPublished(),host.isConnected());
                boolean seen=false;
                var connections=server.getConnection().getConnections();
                synchronized(connections){
                    for(var c:connections){
                        if(peer!=null&&c.isMemoryConnection()&&c.isConnected()&&peer.equals(c.getRemoteAddress())){seen=true;break;}
                    }
                }
                snapshot.complete(new Observation(ok,seen));
            }catch(RuntimeException e){snapshot.completeExceptionally(e);}
        });
        return snapshot.get(2,TimeUnit.SECONDS);
    }
    private boolean verifyAdmitted(UUID id,int entityId,SocketAddress peer)throws Exception{
        var answer=new CompletableFuture<Boolean>();
        server.execute(()->{
            try{
                var list=server.getPlayerList();
                var p1=list.getPlayer(hostId);var p2=id==null?null:list.getPlayer(id);
                boolean admitted=!cancelled&&!server.isPublished()&&host.isConnected()&&p1!=null&&p2!=null&&p1!=p2
                    &&list.getPlayers().size()==2&&p2.getId()==entityId&&p2.connection!=null
                    &&p2.connection.getConnection().isMemoryConnection()
                    &&peer.equals(p2.connection.getConnection().getRemoteAddress())
                    &&p2.getInventory()!=p1.getInventory();
                // Vanilla may suppress a slot echo after a predicted client-side action.
                // Our guest does not mutate its inventory predictively, so send the
                // actual server stack through the standard guest-only PLAY packet.
                if(admitted&&live.phase()!=GuestLiveSession.Phase.STOPPING){syncGuestHotbar(p2);if(live.combatHeld())live.publishCombat(GuestCombat.sample(p2,server.getTickCount()));}
                answer.complete(admitted);
            }catch(RuntimeException ex){answer.completeExceptionally(ex);}
        });
        return answer.get(2,TimeUnit.SECONDS);
    }
    private boolean hostEndpointStillValid(){
        return host.isConnected()&&host.isMemoryConnection()&&host.channel()!=null
            &&target.address().equals(host.channel().remoteAddress())&&target.hostPeer().equals(host.channel().localAddress());
    }
    private Result exchange()throws Exception{
        if(cancelled)return Result.CANCELLED;
        if(!hostEndpointStillValid()||!observe(null).hostOK())return Result.HOST_CHANGED;
        if(cancelled)return Result.CANCELLED;
        // Uses Minecraft's existing Netty local transport (no socket, no auth changes).
        Connection opened=Connection.connectToLocalServer(target.address());
        guest=opened;
        if(cancelled)return Result.CANCELLED;
        // The local connect future can complete before channelActive/address
        // publication is observable on this worker. Do not admit an incomplete
        // endpoint, but distinguish a transient setup state from a wrong peer.
        var logger=org.slf4j.LoggerFactory.getLogger("Minecraft Together");
        long readyDeadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        SocketAddress readyPeer=null;
        LocalEndpointPolicy.Readiness readiness=LocalEndpointPolicy.Readiness.PENDING;
        while(!cancelled&&System.nanoTime()<readyDeadline){
            if(!hostEndpointStillValid()||server.isPublished())return Result.HOST_CHANGED;
            var channel=opened.channel();
            if(opened==host){logger.warn("[MCT-SC] Guest endpoint rejected: host alias");return Result.INVALID_ENDPOINT;}
            if(channel!=null){
                readiness=target.readiness(true,opened.isMemoryConnection(),opened.isConnected()&&channel.isActive(),channel.remoteAddress(),channel.localAddress());
                if(readiness==LocalEndpointPolicy.Readiness.REJECTED||!channel.isOpen()){
                    logger.warn("[MCT-SC] Guest endpoint rejected: state={}, memory={}, active={}, open={}, remoteMatches={}, distinctPeer={}",readiness,opened.isMemoryConnection(),channel.isActive(),channel.isOpen(),target.address().equals(channel.remoteAddress()),target.isNewPeer(channel.localAddress()));
                    return Result.INVALID_ENDPOINT;
                }
                if(readiness==LocalEndpointPolicy.Readiness.READY){readyPeer=channel.localAddress();break;}
            }
            Thread.sleep(20);
        }
        if(cancelled)return Result.CANCELLED;
        if(readyPeer==null){
            var channel=opened.channel();
            logger.warn("[MCT-SC] Guest endpoint readiness timed out: channelPresent={}, state={}, connected={}",channel!=null,readiness,opened.isConnected());
            return Result.INVALID_ENDPOINT;
        }
        final SocketAddress peer=readyPeer;
        logger.info("[MCT-SC] Guest local endpoint ready; distinct active memory peer verified");
        long end=System.nanoTime()+3_000_000_000L;
        boolean observed=false;
        while(!cancelled&&System.nanoTime()<end){
            var observation=observe(peer);
            if(!observation.hostOK())return Result.HOST_CHANGED;
            if(observation.guestSeen()){observed=true;break;}
            Thread.sleep(25);
        }
        if(cancelled)return Result.CANCELLED;
        if(!observed)return Result.PEER_NOT_SEEN;
        var protocol=new LocalConfigurationExchange(opened,profile,hostId,()->!cancelled&&live.phase()!=GuestLiveSession.Phase.STOPPING&&!server.isPublished()&&hostEndpointStillValid(),server.registryAccess(),testPlay,live,(id,entity)->verifyAdmitted(id,entity,peer));
        var stage=protocol.run();
        boolean admitted=stage==LocalConfigurationExchange.Result.PLAY_OBSERVED;
        if(!opened.channel().close().await(2,TimeUnit.SECONDS)||opened.isConnected())return Result.CLOSE_NOT_CONFIRMED;
        var after=observe(peer);
        long cleanupEnd=System.nanoTime()+TimeUnit.SECONDS.toNanos(4);
        while((!after.hostOK()||after.guestSeen())&&!cancelled&&System.nanoTime()<cleanupEnd){
            Thread.sleep(50);after=observe(peer);
        }
        if(!after.hostOK()||after.guestSeen()||!hostEndpointStillValid())return Result.CLOSE_NOT_CONFIRMED;
        if(admitted&&!cancelled){capture=protocol.capture();org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Real guest admission observed; separate inventory; guest removed; host retained; terrain preview captured");}
        return switch(stage){
            case SERVER_READY -> Result.CONFIGURATION_READY;
            case PLAY_OBSERVED -> admitted?Result.PLAY_VERIFIED:Result.PLAY_INCOMPLETE;
            case PLAY_INCOMPLETE -> Result.PLAY_INCOMPLETE;
            case REJECTED -> Result.CONFIGURATION_REJECTED;
            case UNSUPPORTED -> Result.CONFIGURATION_UNSUPPORTED;
            case TIMEOUT -> Result.CONFIGURATION_TIMEOUT;
            case CANCELLED -> Result.CANCELLED;
        };
    }
    private void run(){
        Result finalResult;
        try{finalResult=exchange();}
        catch(Exception e){
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("[MCT-SC] Memory connection probe failed: {}",e.getClass().getSimpleName());
            finalResult=Result.FAILED;
        }finally{
            var opened=guest;
            if(opened!=null&&opened!=host&&opened.channel()!=null)opened.channel().close();
            guest=null;
        }
        live.finish(finalResult==Result.PLAY_VERIFIED||finalResult==Result.CONFIGURATION_READY);
        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest attempt final result: {}",finalResult);
        result.complete(cancelled?Result.CANCELLED:finalResult);
    }
}
