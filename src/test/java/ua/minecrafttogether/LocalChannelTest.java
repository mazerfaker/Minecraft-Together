package ua.minecrafttogether;

import io.netty.bootstrap.Bootstrap;
import io.netty.bootstrap.ServerBootstrap;
import io.netty.channel.*;
import io.netty.channel.local.*;
import java.util.UUID;
import java.util.concurrent.*;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;

/** Actual two-way Netty in-memory channels, no TCP, Minecraft process or login. */
public final class LocalChannelTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Local channel check "+count);}
    private static ChannelFuture await(ChannelFuture f)throws Exception{
        if(!f.await(5,TimeUnit.SECONDS)||!f.isSuccess())throw new AssertionError("Channel operation failed",f.cause());return f;
    }
    public static void main(String[] args)throws Exception{
        var group=new DefaultEventLoopGroup(2);
        Channel server=null,primary=null,guest=null;
        var accepted=new LinkedBlockingQueue<Channel>();
        var packets=new LinkedBlockingQueue<SeatMailbox.Frame>();
        var replies=new LinkedBlockingQueue<SeatMailbox.Frame>();
        var world=UUID.randomUUID();var seat=UUID.randomUUID();
        var move=new ServerboundMovePlayerPacket.PosRot(12,64,-4,45,0,true,false);
        try{
            server=await(new ServerBootstrap().group(group).channel(LocalServerChannel.class).childHandler(new ChannelInitializer<LocalChannel>(){
                @Override protected void initChannel(LocalChannel ch){
                    ch.pipeline().addLast(new SimpleChannelInboundHandler<SeatMailbox.Frame>(){
                        @Override public void channelActive(ChannelHandlerContext ctx)throws Exception{accepted.add(ctx.channel());super.channelActive(ctx);}
                        @Override protected void channelRead0(ChannelHandlerContext ctx,SeatMailbox.Frame frame){
                            packets.add(frame);
                            if(LocalPlayerContext.verifyMovement(frame,world,seat,move)){
                                ctx.writeAndFlush(new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.HEALTH,SeatPacketCodec.health(new ClientboundSetHealthPacket(18,15,4))));
                            }
                        }
                    });
                }
            }).bind(new LocalAddress("mct-test-"+UUID.randomUUID()))).channel();
            var bootstrap=new Bootstrap().group(group).channel(LocalChannel.class).handler(new ChannelInitializer<LocalChannel>(){
                @Override protected void initChannel(LocalChannel ch){ch.pipeline().addLast(new SimpleChannelInboundHandler<SeatMailbox.Frame>(){
                    @Override protected void channelRead0(ChannelHandlerContext ctx,SeatMailbox.Frame frame){replies.add(frame);}
                });}
            });
            primary=await(bootstrap.connect(server.localAddress())).channel();
            Channel primaryPeer=accepted.poll(5,TimeUnit.SECONDS);check(primaryPeer!=null);
            var target=LocalEndpointPolicy.target(world,seat,true,true,primary.remoteAddress(),primary.localAddress());
            guest=await(bootstrap.connect(target.address())).channel();
            Channel guestPeer=accepted.poll(5,TimeUnit.SECONDS);check(guestPeer!=null&&guestPeer!=primaryPeer);
            check(target.isNewPeer(guest.localAddress()));
            check(primary.isActive()&&guest.isActive());
            await(guest.writeAndFlush(new SeatMailbox.Frame(world,seat,1,SeatMailbox.Kind.MOVE,SeatPacketCodec.movement(move))));
            var received=packets.poll(5,TimeUnit.SECONDS);check(LocalPlayerContext.verifyMovement(received,world,seat,move));
            var context=new LocalPlayerContext(world,seat,12,64,-4,45,0);
            var response=replies.poll(5,TimeUnit.SECONDS);check(response!=null&&context.receive(response));
            check(context.snapshot().health()==18&&context.snapshot().food()==15);
            await(guest.close());await(guestPeer.closeFuture());
            check(!guest.isActive()&&!guestPeer.isActive());
            check(primary.isActive()&&primaryPeer.isActive());
        }finally{
            if(guest!=null)guest.close().awaitUninterruptibly(2000);
            if(primary!=null)primary.close().awaitUninterruptibly(2000);
            if(server!=null)server.close().awaitUninterruptibly(2000);
            group.shutdownGracefully(0,2,TimeUnit.SECONDS).awaitUninterruptibly(5000);
        }
        System.out.println("PASS: "+count+" actual Netty LocalChannel assertions (two peers, packet exchange, independent close)");
    }
}
