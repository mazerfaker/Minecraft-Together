package ua.minecrafttogether;

import java.net.SocketAddress;
import io.netty.channel.local.LocalAddress;
import java.util.Objects;
import java.util.UUID;

/** No new listener, TCP target or remote server. Only the running host's existing memory endpoint. */
final class LocalEndpointPolicy {
    record Target(UUID world,UUID seat,LocalAddress address,LocalAddress hostPeer) {
        Target {
            Objects.requireNonNull(world);Objects.requireNonNull(seat);Objects.requireNonNull(address);Objects.requireNonNull(hostPeer);
            if(address.equals(hostPeer)||LocalAddress.ANY.equals(address)||LocalAddress.ANY.equals(hostPeer))throw new IllegalArgumentException("Invalid local endpoint");
        }
        boolean isNewPeer(SocketAddress peer){return peer instanceof LocalAddress local&&!local.equals(address)&&!local.equals(hostPeer)&&!LocalAddress.ANY.equals(local);}
    }
    static Target target(UUID world,UUID seat,boolean closedWorld,boolean memory,SocketAddress address,SocketAddress hostPeer){
        if(!closedWorld||!memory||!(address instanceof LocalAddress endpoint)||!(hostPeer instanceof LocalAddress host))
            throw new IllegalArgumentException("Not a closed integrated memory connection");
        return new Target(world,seat,endpoint,host);
    }
    static boolean unchanged(UUID expectedHost,UUID observedHost,int playerCount,boolean published,boolean hostConnected){
        return expectedHost!=null&&expectedHost.equals(observedHost)&&playerCount==1&&!published&&hostConnected;
    }
}
