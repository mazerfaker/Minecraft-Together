package ua.minecrafttogether;

import java.util.UUID;
import java.util.List;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.configuration.ServerboundSelectKnownPacks;

public final class LocalConfigurationTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Configuration check "+count);}
    public static void main(String[] args){
        var host=UUID.randomUUID();var guest=LocalGuestProfile.select("Player2","Player1",null);
        var s=new LocalConfigurationState();
        check(s.phase()==LocalConfigurationState.Phase.LOGIN&&!s.mayEnterWorld());
        check(s.acceptProfile(guest,host,guest.localId(),guest.name()));
        check(s.phase()==LocalConfigurationState.Phase.CONFIGURATION);
        check(s.selectPacks());check(s.registry(8));check(s.registry(16));s.features();
        check(s.registryPackets()==2&&s.entries()==24);
        check(s.serverReady()&&!s.mayEnterWorld());check(s.phase()==LocalConfigurationState.Phase.SERVER_READY);
        var offline=new LocalConfigurationState();
        check(offline.acceptProfile(guest,host,LocalConfigurationState.localNameId(guest.name()),guest.name()));
        check(!new LocalConfigurationState().acceptProfile(guest,host,host,guest.name()));
        check(!new LocalConfigurationState().acceptProfile(guest,host,UUID.randomUUID(),guest.name()));
        check(!new LocalConfigurationState().acceptProfile(guest,host,guest.localId(),"Other"));
        check(!new LocalConfigurationState().serverReady());
        check(!offline.registry(1));check(offline.phase()==LocalConfigurationState.Phase.REJECTED);
        var early=new LocalConfigurationState();early.acceptProfile(guest,host,guest.localId(),guest.name());early.selectPacks();
        check(!early.serverReady());
        var duplicate=new LocalConfigurationState();duplicate.acceptProfile(guest,host,guest.localId(),guest.name());duplicate.selectPacks();
        check(!duplicate.selectPacks());
        var bound=new LocalConfigurationState();bound.acceptProfile(guest,host,guest.localId(),guest.name());bound.selectPacks();
        check(bound.registry(1_000_000));check(!bound.registry(1));
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try{
            var hello=new ServerboundHelloPacket(guest.name(),guest.localId());
            ServerboundHelloPacket.STREAM_CODEC.encode(buf,hello);
            var decoded=ServerboundHelloPacket.STREAM_CODEC.decode(buf);
            check(decoded.name().equals(guest.name())&&decoded.profileId().equals(guest.localId())&&!buf.isReadable());
            ServerboundSelectKnownPacks.STREAM_CODEC.encode(buf,new ServerboundSelectKnownPacks(List.of()));
            check(ServerboundSelectKnownPacks.STREAM_CODEC.decode(buf).knownPacks().isEmpty()&&!buf.isReadable());
        }finally{buf.release();}
        System.out.println("PASS: "+count+" local configuration state and packet assertions");
    }
}
