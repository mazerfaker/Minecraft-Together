package ua.minecrafttogether;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;

/** Narrow allowlist of actual vanilla game codecs. Not the vanilla login/play connection. */
final class SeatPacketCodec {
    private static <T> byte[] encode(StreamCodec<? super FriendlyByteBuf,T> codec,T packet){
        var buf=new FriendlyByteBuf(Unpooled.buffer(64,1024));
        try{codec.encode(buf,packet);byte[] bytes=new byte[buf.readableBytes()];buf.readBytes(bytes);return bytes;}
        finally{buf.release();}
    }
    private static <T> T decode(StreamCodec<? super FriendlyByteBuf,T> codec,byte[] bytes){
        if(bytes==null||bytes.length<1||bytes.length>1024)throw new IllegalArgumentException("Invalid payload");
        var buf=new FriendlyByteBuf(Unpooled.wrappedBuffer(bytes));
        try{
            T value=codec.decode(buf);
            if(buf.isReadable())throw new IllegalArgumentException("Trailing packet data");
            return value;
        }finally{buf.release();}
    }
    static byte[] movement(ServerboundMovePlayerPacket.PosRot packet){return encode(ServerboundMovePlayerPacket.PosRot.STREAM_CODEC,packet);}
    static ServerboundMovePlayerPacket.PosRot movement(byte[] bytes){return decode(ServerboundMovePlayerPacket.PosRot.STREAM_CODEC,bytes);}
    static byte[] health(ClientboundSetHealthPacket packet){return encode(ClientboundSetHealthPacket.STREAM_CODEC,packet);}
    static ClientboundSetHealthPacket health(byte[] bytes){return decode(ClientboundSetHealthPacket.STREAM_CODEC,bytes);}
    static byte[] slot(ClientboundSetHeldSlotPacket packet){return encode(ClientboundSetHeldSlotPacket.STREAM_CODEC,packet);}
    static ClientboundSetHeldSlotPacket slot(byte[] bytes){return decode(ClientboundSetHeldSlotPacket.STREAM_CODEC,bytes);}
}
