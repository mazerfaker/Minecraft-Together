package ua.minecrafttogether;
import java.util.UUID;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Detached P2 view state; no Minecraft singleton, no world or player mutation. */
final class LocalPlayerContext {
    record View(UUID world,UUID seat,double x,double y,double z,float yaw,float pitch,float health,int food,float saturation,int slot){}
    private final UUID world,seat;
    private double x,y,z;
    private float yaw,pitch,health,saturation;
    private int food,slot;
    private long serverSequence;
    LocalPlayerContext(UUID world,UUID seat,double x,double y,double z,float yaw,float pitch){
        this.world=java.util.Objects.requireNonNull(world);this.seat=java.util.Objects.requireNonNull(seat);
        if(!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||!Float.isFinite(pitch))throw new IllegalArgumentException("Invalid position");
        this.x=x;this.y=y;this.z=z;this.yaw=yaw;this.pitch=pitch;
    }
    boolean receive(SeatMailbox.Frame frame){
        if(!world.equals(frame.world())||!seat.equals(frame.seat())||frame.sequence()!=serverSequence+1||frame.kind().direction!=SeatMailbox.Direction.TO_CLIENT)return false;
        try{
            switch(frame.kind()){
                case HEALTH -> {
                    var p=SeatPacketCodec.health(frame.payload());
                    if(!Float.isFinite(p.getHealth())||p.getHealth()<0||p.getFood()<0||p.getFood()>20||!Float.isFinite(p.getSaturation())||p.getSaturation()<0)return false;
                    health=p.getHealth();food=p.getFood();saturation=p.getSaturation();
                }
                case HELD_SLOT -> {
                    var p=SeatPacketCodec.slot(frame.payload());
                    if(p.slot()<0||p.slot()>8)return false;
                    slot=p.slot();
                }
                default -> {return false;}
            }
            serverSequence=frame.sequence();return true;
        }catch(RuntimeException e){return false;}
    }
    View snapshot(){return new View(world,seat,x,y,z,yaw,pitch,health,food,saturation,slot);}
    /** Verify a movement request round-trip, never apply it to a player or world. */
    static boolean verifyMovement(SeatMailbox.Frame frame,UUID world,UUID seat,ServerboundMovePlayerPacket.PosRot expected){
        if(frame==null||!frame.world().equals(world)||!frame.seat().equals(seat)||frame.kind()!=SeatMailbox.Kind.MOVE)return false;
        try{
            var p=SeatPacketCodec.movement(frame.payload());
            return p.hasPosition()&&p.hasRotation()&&p.getX(0)==expected.getX(0)&&p.getY(0)==expected.getY(0)&&p.getZ(0)==expected.getZ(0)
                &&p.getYRot(0)==expected.getYRot(0)&&p.getXRot(0)==expected.getXRot(0)&&p.isOnGround()==expected.isOnGround()&&p.horizontalCollision()==expected.horizontalCollision();
        }catch(RuntimeException e){return false;}
    }
    /** Both directions tested against real detached-player values, then the mailbox is closed. */
    static View probe(UUID world,UUID seat,double x,double y,double z,float yaw,float pitch,float health,int food,float saturation,int slot){
        var context=new LocalPlayerContext(world,seat,x,y,z,yaw,pitch);
        try(var mailbox=new SeatMailbox(world,seat,4)){
            var move=new ServerboundMovePlayerPacket.PosRot(x,y,z,yaw,pitch,false,false);
            if(!mailbox.send(new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.MOVE,SeatPacketCodec.movement(move)),SeatMailbox.Direction.TO_SERVER)
                ||!verifyMovement(mailbox.poll(SeatMailbox.Direction.TO_SERVER),world,seat,move))throw new IllegalStateException("Move codec");
            if(!mailbox.send(new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.HEALTH,SeatPacketCodec.health(new ClientboundSetHealthPacket(health,food,saturation))),SeatMailbox.Direction.TO_CLIENT)
                ||!mailbox.send(new SeatMailbox.Frame(world,seat,2,SeatMailbox.Kind.HELD_SLOT,SeatPacketCodec.slot(new ClientboundSetHeldSlotPacket(slot))),SeatMailbox.Direction.TO_CLIENT)
                ||!context.receive(mailbox.poll(SeatMailbox.Direction.TO_CLIENT))||!context.receive(mailbox.poll(SeatMailbox.Direction.TO_CLIENT)))throw new IllegalStateException("Client codec");
            return context.snapshot();
        }
    }
}
