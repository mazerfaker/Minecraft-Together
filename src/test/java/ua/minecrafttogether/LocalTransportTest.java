package ua.minecrafttogether;
import java.util.UUID;
import java.util.Arrays;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
public final class LocalTransportTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Local transport check "+count);}
    public static void main(String[] args)throws Exception{
        var weather=new NativeTerrainBridge();
        check(weather.offer(new NativeTerrainBridge.Weather(false,.75f)));
        check(weather.offer(new NativeTerrainBridge.Weather(true,.5f)));
        check(weather.poll().equals(new NativeTerrainBridge.Weather(false,.75f)));
        check(weather.poll().equals(new NativeTerrainBridge.Weather(true,.5f)));
        try{new NativeTerrainBridge.Weather(false,Float.NaN);throw new AssertionError("Accepted NaN");}catch(IllegalArgumentException expected){}
        try{new NativeTerrainBridge.Weather(true,1.1f);throw new AssertionError("Accepted invalid thunder");}catch(IllegalArgumentException expected){}
        weather.close();check(!weather.offer(new NativeTerrainBridge.Weather(false,0)));
        var world=UUID.randomUUID();var seat=UUID.randomUUID();var other=UUID.randomUUID();
        var move=new ServerboundMovePlayerPacket.PosRot(12.5,64,-3,90,-15,true,false);
        byte[] data=SeatPacketCodec.movement(move);
        var frame=new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.MOVE,data);
        data[0]^=1;check(!Arrays.equals(frame.payload(),data));
        byte[] copy=frame.payload();copy[0]^=1;check(!Arrays.equals(frame.payload(),copy));
        try(var mailbox=new SeatMailbox(world,seat,1)){
            check(!mailbox.send(frame,SeatMailbox.Direction.TO_CLIENT));
            check(!mailbox.send(new SeatMailbox.Frame(world,other,1,SeatMailbox.Kind.MOVE,frame.payload()),SeatMailbox.Direction.TO_SERVER));
            check(!mailbox.send(new SeatMailbox.Frame(other,seat,1,SeatMailbox.Kind.MOVE,frame.payload()),SeatMailbox.Direction.TO_SERVER));
            check(!mailbox.send(new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.MOVE,frame.payload()),SeatMailbox.Direction.TO_SERVER));
            check(mailbox.send(frame,SeatMailbox.Direction.TO_SERVER));
            check(!mailbox.send(frame,SeatMailbox.Direction.TO_SERVER));
            var second=new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.MOVE,frame.payload());
            check(!mailbox.send(second,SeatMailbox.Direction.TO_SERVER));
            check(LocalPlayerContext.verifyMovement(mailbox.poll(SeatMailbox.Direction.TO_SERVER),world,seat,move));
            check(mailbox.send(second,SeatMailbox.Direction.TO_SERVER));
            check(mailbox.pending(SeatMailbox.Direction.TO_SERVER)==1);
            check(mailbox.pending(SeatMailbox.Direction.TO_CLIENT)==0);
            mailbox.close();check(mailbox.poll(SeatMailbox.Direction.TO_SERVER)==null);check(!mailbox.send(second,SeatMailbox.Direction.TO_SERVER));
        }
        var p1=new LocalPlayerContext(world,other,0,64,0,0,0);
        var p2=new LocalPlayerContext(world,seat,12,64,-3,90,-15);
        var health=new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.HEALTH,SeatPacketCodec.health(new ClientboundSetHealthPacket(17.5f,13,4.5f)));
        check(!p1.receive(health));check(p2.receive(health));check(!p2.receive(health));check(p1.snapshot().health()==0);
        check(p2.snapshot().health()==17.5f&&p2.snapshot().food()==13&&p2.snapshot().saturation()==4.5f);
        var invalid=new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.HELD_SLOT,SeatPacketCodec.slot(new ClientboundSetHeldSlotPacket(9)));
        check(!p2.receive(invalid));check(p2.snapshot().slot()==0);
        var bytes=SeatPacketCodec.slot(new ClientboundSetHeldSlotPacket(6));
        var trailing=Arrays.copyOf(bytes,bytes.length+1);
        check(!p2.receive(new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.HELD_SLOT,trailing)));
        check(p2.receive(new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.HELD_SLOT,bytes)));
        check(p2.snapshot().slot()==6&&p1.snapshot().slot()==0);
        var view=LocalPlayerContext.probe(world,seat,12.5,64,-3,90,-15,19,14,3,7);
        check(view.seat().equals(seat)&&view.world().equals(world));
        check(view.x()==12.5&&view.y()==64&&view.z()==-3&&view.yaw()==90&&view.pitch()==-15);
        check(view.health()==19&&view.food()==14&&view.slot()==7);
        // Actual producer/consumer threads in the same JVM, not a second Minecraft.
        try(var mailbox=new SeatMailbox(world,seat,8)){
            var failure=new java.util.concurrent.atomic.AtomicReference<Throwable>();
            var worker=new Thread(()->{
                try{
                    for(int i=1;i<=64;i++){
                        var next=new SeatMailbox.Frame(world,seat,i,SeatMailbox.Kind.MOVE,frame.payload());
                        long end=System.nanoTime()+5_000_000_000L;
                        while(!mailbox.send(next,SeatMailbox.Direction.TO_SERVER)){
                            if(System.nanoTime()>end||Thread.currentThread().isInterrupted())throw new AssertionError("Producer timeout");
                            Thread.sleep(1);
                        }
                    }
                }catch(Throwable e){failure.set(e);}
            });
            worker.start();
            try{
                for(int i=1;i<=64;i++){
                    SeatMailbox.Frame got;long end=System.nanoTime()+5_000_000_000L;
                    while((got=mailbox.poll(SeatMailbox.Direction.TO_SERVER))==null){if(System.nanoTime()>end)throw new AssertionError("Consumer timeout");Thread.sleep(1);}
                    check(got.sequence()==i&&LocalPlayerContext.verifyMovement(got,world,seat,move));
                }
                worker.join(5000);check(!worker.isAlive()&&failure.get()==null);
            }finally{if(worker.isAlive()){worker.interrupt();worker.join(1000);}}
        }
        System.out.println("PASS: "+count+" local transport and vanilla packet codec assertions");
    }
}
