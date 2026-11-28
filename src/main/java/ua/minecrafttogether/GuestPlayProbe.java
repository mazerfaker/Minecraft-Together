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
 * Short-lived, explicit diagnostic PLAY listener for a disposable local world.
 * Never invokes Minecraft's P1 ClientPacketListener, swaps singleton state, or sends gameplay actions.
 */
final class GuestPlayProbe {
    private final Connection guest;
    private final BooleanSupplier valid;
    private final GuestPlayState state=new GuestPlayState();
    private final ArrayBlockingQueue<Packet<?>> queue=new ArrayBlockingQueue<>(512);
    private volatile boolean failed;
    GuestPlayProbe(Connection guest,BooleanSupplier valid){this.guest=guest;this.valid=valid;}
    private boolean active(){return !failed&&valid.getAsBoolean()&&guest.isMemoryConnection()&&guest.isConnected();}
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
            return state.login(p.playerId(),p.commonPlayerSpawnInfo().dimension().identifier().toString());
        }else if(packet instanceof ClientboundPlayerPositionPacket p){
            if(!state.position(p))return false;
            guest.send(new ServerboundAcceptTeleportationPacket(p.id()));
        }else if(packet instanceof ClientboundSetHealthPacket p){
            return state.health(p.getHealth(),p.getFood());
        }else if(packet instanceof ClientboundSetHeldSlotPacket p){
            return state.slot(p.slot());
        }else if(packet instanceof ClientboundSetPlayerInventoryPacket p){
            return state.inventory(p.slot(),p.contents());
        }else if(packet instanceof ClientboundLevelChunkWithLightPacket p){
            return state.chunk(p.getX(),p.getZ());
        }else if(packet instanceof ClientboundForgetLevelChunkPacket p){
            state.forget(p.pos().x(),p.pos().z());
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
        var listener=(ClientGamePacketListener)Proxy.newProxyInstance(ClientGamePacketListener.class.getClassLoader(),new Class<?>[]{ClientGamePacketListener.class},this::dispatch);
        var decorator=RegistryFriendlyByteBuf.decorator(registries);
        guest.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(decorator),listener);
        guest.send(ServerboundFinishConfigurationPacket.INSTANCE);
        guest.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(decorator,()->false));
        long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while(active()&&System.nanoTime()<end){
            var p=queue.poll(50,TimeUnit.MILLISECONDS);
            if(p!=null&&!handle(p,0))return null;
            if(state.ready()&&active())return state.snapshot();
        }
        return null;
    }
}
