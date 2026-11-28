package ua.minecrafttogether;

import java.util.ArrayDeque;
import java.util.Objects;
import java.util.UUID;

/** Bounded, bidirectional in-process mailbox. No sockets, login or external connections. */
final class SeatMailbox implements AutoCloseable {
    enum Direction { TO_SERVER, TO_CLIENT }
    enum Kind {
        MOVE(Direction.TO_SERVER), HEALTH(Direction.TO_CLIENT), HELD_SLOT(Direction.TO_CLIENT);
        final Direction direction;
        Kind(Direction direction){this.direction=direction;}
    }
    record Frame(UUID world,UUID seat,long sequence,Kind kind,byte[] payload){
        Frame{
            Objects.requireNonNull(world);Objects.requireNonNull(seat);Objects.requireNonNull(kind);
            if(sequence<1||payload==null||payload.length<1||payload.length>1024)throw new IllegalArgumentException("Invalid seat frame");
            payload=payload.clone();
        }
        @Override public byte[] payload(){return payload.clone();}
    }
    private final UUID world,seat;
    private final int capacity;
    private final ArrayDeque<Frame> toServer=new ArrayDeque<>(),toClient=new ArrayDeque<>();
    private long clientSequence,serverSequence;
    private boolean closed;
    SeatMailbox(UUID world,UUID seat,int capacity){
        this.world=Objects.requireNonNull(world);this.seat=Objects.requireNonNull(seat);
        if(capacity<1||capacity>256)throw new IllegalArgumentException("Invalid capacity");this.capacity=capacity;
    }
    private ArrayDeque<Frame> queue(Direction direction){return direction==Direction.TO_SERVER?toServer:toClient;}
    synchronized boolean send(Frame frame,Direction direction){
        if(closed||!world.equals(frame.world())||!seat.equals(frame.seat())||frame.kind().direction!=direction)return false;
        long previous=direction==Direction.TO_SERVER?clientSequence:serverSequence;
        var q=queue(direction);
        if(frame.sequence()!=previous+1||q.size()>=capacity)return false;
        q.addLast(frame);
        if(direction==Direction.TO_SERVER)clientSequence=frame.sequence();else serverSequence=frame.sequence();
        return true;
    }
    synchronized Frame poll(Direction direction){return closed?null:queue(direction).pollFirst();}
    synchronized int pending(Direction direction){return queue(direction).size();}
    @Override public synchronized void close(){closed=true;toServer.clear();toClient.clear();}
}
