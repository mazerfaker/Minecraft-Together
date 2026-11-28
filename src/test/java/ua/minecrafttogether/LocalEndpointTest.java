package ua.minecrafttogether;

import java.net.InetSocketAddress;
import java.util.UUID;
import io.netty.channel.local.LocalAddress;

public final class LocalEndpointTest {
    private static int count;
    private static void check(boolean value){count++;if(!value)throw new AssertionError("Endpoint check "+count);}
    private static void invalid(Runnable r){try{r.run();throw new AssertionError("Accepted invalid endpoint");}catch(IllegalArgumentException e){count++;}}
    private static void blocked(Runnable r){try{r.run();throw new AssertionError("Admission prerequisite bypassed");}catch(IllegalStateException e){count++;}}
    public static void main(String[] args){
        UUID world=UUID.randomUUID(),seat=UUID.randomUUID(),host=UUID.randomUUID();
        var server=new LocalAddress("mct-test-server");var primary=new LocalAddress("mct-test-primary");
        var target=LocalEndpointPolicy.target(world,seat,true,true,server,primary);
        check(target.world().equals(world)&&target.seat().equals(seat));
        check(target.isNewPeer(new LocalAddress("mct-test-guest")));
        check(!target.isNewPeer(primary));check(!target.isNewPeer(server));
        check(!target.isNewPeer(null));check(!target.isNewPeer(LocalAddress.ANY));
        check(!target.isNewPeer(new InetSocketAddress("127.0.0.1",25565)));
        var guest=new LocalAddress("mct-test-guest");
        var pending=LocalEndpointPolicy.Readiness.PENDING;
        var rejected=LocalEndpointPolicy.Readiness.REJECTED;
        var ready=LocalEndpointPolicy.Readiness.READY;
        check(target.readiness(true,true,false,null,null)==pending);
        check(target.readiness(true,true,true,server,null)==pending);
        check(target.readiness(true,true,true,server,LocalAddress.ANY)==pending);
        check(target.readiness(true,true,false,server,guest)==pending);
        check(target.readiness(true,true,true,server,guest)==ready);
        check(target.readiness(false,true,true,server,guest)==rejected);
        check(target.readiness(true,false,true,server,guest)==rejected);
        check(target.readiness(true,true,true,primary,guest)==rejected);
        check(target.readiness(true,true,true,server,primary)==rejected);
        check(target.readiness(true,true,true,server,server)==rejected);
        check(target.readiness(true,true,true,new InetSocketAddress("127.0.0.1",25565),guest)==rejected);
        check(target.readiness(true,true,true,server,new InetSocketAddress("127.0.0.1",25565))==rejected);
        invalid(()->LocalEndpointPolicy.target(world,seat,false,true,server,primary));
        invalid(()->LocalEndpointPolicy.target(world,seat,true,false,server,primary));
        invalid(()->LocalEndpointPolicy.target(world,seat,true,true,new InetSocketAddress("127.0.0.1",25565),primary));
        invalid(()->LocalEndpointPolicy.target(world,seat,true,true,server,server));
        invalid(()->LocalEndpointPolicy.target(world,seat,true,true,LocalAddress.ANY,primary));
        check(LocalEndpointPolicy.unchanged(host,host,1,false,true));
        check(!LocalEndpointPolicy.unchanged(host,seat,1,false,true));
        check(!LocalEndpointPolicy.unchanged(host,host,2,false,true));
        check(!LocalEndpointPolicy.unchanged(host,host,1,true,true));
        check(!LocalEndpointPolicy.unchanged(host,host,1,false,false));
        var gate=new AdmissionGate();
        check(gate.next()==AdmissionGate.Step.PROFILE&&!gate.canRegister()&&!gate.admitted());
        blocked(()->gate.verify(AdmissionGate.Step.WORLD_REGISTRATION));
        gate.verify(AdmissionGate.Step.PROFILE);
        blocked(()->gate.verify(AdmissionGate.Step.MEMORY_CONNECTION));
        gate.verify(AdmissionGate.Step.DETACHED_PLAYER);
        gate.verify(AdmissionGate.Step.MEMORY_CONNECTION);
        check(gate.next()==AdmissionGate.Step.LOGIN_CONFIGURATION&&!gate.canRegister());
        blocked(()->gate.verify(AdmissionGate.Step.WORLD_REGISTRATION));
        gate.verify(AdmissionGate.Step.LOGIN_CONFIGURATION);
        gate.verify(AdmissionGate.Step.PLAY_PACKET_ROUTER);
        gate.verify(AdmissionGate.Step.CLIENT_WORLD);
        check(gate.canRegister()&&!gate.admitted());
        gate.verify(AdmissionGate.Step.WORLD_REGISTRATION);
        check(gate.admitted()&&gate.next()==null);
        gate.reset();check(!gate.admitted()&&gate.next()==AdmissionGate.Step.PROFILE);
        System.out.println("PASS: "+count+" local endpoint and admission gate assertions");
    }
}
