package ua.minecrafttogether;

import java.net.SocketAddress;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import net.minecraft.network.Connection;
import net.minecraft.client.server.IntegratedServer;

/**
 * Opens a real vanilla memory connection to the existing integrated server.
 * Runs guest login/configuration up to server ready; never sends final configuration ACK.
 * No new player, port, server or process is created.
 * All server list inspection is scheduled on the owning server thread.
 */
final class LocalConnectionProbe {
    enum Result { VERIFIED, CONFIGURATION_READY, CONFIGURATION_REJECTED, CONFIGURATION_UNSUPPORTED, CONFIGURATION_TIMEOUT, INVALID_ENDPOINT, HOST_CHANGED, PEER_NOT_SEEN, CLOSE_NOT_CONFIRMED, FAILED, CANCELLED }
    private record Observation(boolean hostOK,boolean guestSeen) {}
    private final IntegratedServer server;
    private final Connection host;
    private final UUID hostId;
    private final LocalGuestProfile profile;
    private final LocalEndpointPolicy.Target target;
    private final CompletableFuture<Result> result=new CompletableFuture<>();
    private volatile boolean cancelled;
    private volatile Connection guest;
    LocalConnectionProbe(IntegratedServer server,Connection host,UUID hostId,LocalEndpointPolicy.Target target,LocalGuestProfile profile){
        this.server=server;this.host=host;this.hostId=hostId;this.target=target;this.profile=profile;
    }
    CompletableFuture<Result> result(){return result;}
    void start(){Thread.ofVirtual().name("MCT-local-connection-probe").start(this::run);}
    void cancel(){
        cancelled=true;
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
        if(opened==host||!opened.isMemoryConnection()||!opened.isConnected()||opened.channel()==null)return Result.INVALID_ENDPOINT;
        SocketAddress peer=opened.channel().localAddress();
        if(!target.address().equals(opened.channel().remoteAddress())||!target.isNewPeer(peer))return Result.INVALID_ENDPOINT;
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
        var protocol=new LocalConfigurationExchange(opened,profile,hostId,()->!cancelled&&!server.isPublished()&&hostEndpointStillValid());
        var stage=protocol.run();
        if(!opened.channel().close().await(2,TimeUnit.SECONDS)||opened.isConnected())return Result.CLOSE_NOT_CONFIRMED;
        var after=observe(peer);
        if(!after.hostOK()||after.guestSeen()||!hostEndpointStillValid())return Result.CLOSE_NOT_CONFIRMED;
        return switch(stage){
            case SERVER_READY -> Result.CONFIGURATION_READY;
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
        result.complete(cancelled?Result.CANCELLED:finalResult);
    }
}
