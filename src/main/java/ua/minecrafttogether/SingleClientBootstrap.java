package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.network.chat.Component;
import net.minecraftforge.client.event.ScreenEvent;
import net.minecraftforge.event.TickEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import java.nio.file.Path;

/** Only local profile preparation. No LAN publication, process creation or account changes. */
final class SingleClientBootstrap {
    private Path file;
    private LocalGuestProfile guest;
    private int previous;
    private boolean armed;
    private final LocalSeatLifecycle seat=new LocalSeatLifecycle();
    private Object boundServer;
    private java.util.UUID worldToken;
    private String probeStatus="local_probe_idle";
    private long deadline;
    private LocalPlayerContext.View diagnosticView;
    private final AdmissionGate admission=new AdmissionGate();
    private LocalConnectionProbe connectionProbe;
    private GuestTerrainPreview.Capture preview;
    private String connectionStatus="local_connection_idle";
    private long connectionDeadline;
    private String connectionStatus(){return connectionStatus;}
    private boolean liveReady(Minecraft c){return connectionProbe!=null&&connectionProbe.live().view()!=null&&local(c)&&!c.getSingleplayerServer().isPublished();}
    void init(){
        file=net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get().resolve("minecraft-together-local-guest.txt");
        try{guest=LocalGuestProfile.load(file);}catch(Exception e){org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("Local guest profile could not be loaded");}
        ScreenEvent.Init.Post.BUS.addListener(e->{
            var c=Minecraft.getInstance();
            var screen=e.getScreen();
            if(screen instanceof PauseScreen&&local(c)){
                e.addListener(Button.builder(Component.literal("Minecraft Together"),b->open(c)).bounds(4,4,Math.min(132,screen.width-8),20).build());
            }
        });
        TickEvent.ClientTickEvent.Post.BUS.addListener(e->tick(Minecraft.getInstance()));
        net.minecraftforge.event.GameShuttingDownEvent.BUS.addListener(e->resetConnection());
    }
    private boolean local(Minecraft c){return c.player!=null&&c.level!=null&&c.getSingleplayerServer()!=null;}
    private void bindWorld(Minecraft c){
        Object server=local(c)?c.getSingleplayerServer():null;
        if(server!=boundServer){
            boundServer=server;worldToken=server==null?null:java.util.UUID.randomUUID();
            probeStatus="local_probe_idle";diagnosticView=null;
            resetConnection();
        }
        seat.bind(worldToken,guest);
    }
    private String status(){return probeStatus;}
    private void resetConnection(){
        if(connectionProbe!=null){connectionProbe.cancel();connectionProbe=null;}
        preview=null;
        admission.reset();
        if(guest!=null&&worldToken!=null)admission.verify(AdmissionGate.Step.PROFILE);
        connectionStatus="local_connection_idle";
    }
    private void probeConnection(Minecraft c){
        bindWorld(c);
        if(connectionProbe!=null){connectionProbe.stop();connectionStatus="local_live_stopping";return;}
        if(!local(c)||guest==null||diagnosticView==null||!admission.verified(AdmissionGate.Step.DETACHED_PLAYER)){
            connectionStatus="local_connection_require_context";return;
        }
        var server=c.getSingleplayerServer();
        var listener=c.getConnection();
        if(server==null||server.isPublished()||listener==null){connectionStatus="local_connection_invalid";return;}
        var primary=listener.getConnection();
        try{
            if(primary.channel()==null)throw new IllegalArgumentException();
            var target=LocalEndpointPolicy.target(worldToken,guest.localId(),!server.isPublished(),primary.isMemoryConnection(),primary.channel().remoteAddress(),primary.channel().localAddress());
            preview=null;
            connectionProbe=new LocalConnectionProbe(server,primary,c.player.getUUID(),target,guest,true);
            connectionStatus="local_connection_checking";
            connectionDeadline=System.nanoTime()+50_000_000_000L;
            connectionProbe.start();
        }catch(RuntimeException ex){connectionProbe=null;connectionStatus="local_connection_invalid";}
    }
    private void pollConnection(Minecraft c){
        var probe=connectionProbe;
        if(probe==null)return;
        var phase=probe.live().phase();
        if(phase==GuestLiveSession.Phase.LIVE)connectionStatus="local_live_active";
        if(!local(c)||c.getSingleplayerServer().isPublished()||(phase==GuestLiveSession.Phase.CONNECTING&&System.nanoTime()>=connectionDeadline)){
            probe.cancel();connectionProbe=null;connectionStatus="local_connection_cancelled";return;
        }
        if(!probe.result().isDone())return;
        connectionProbe=null;
        var result=probe.result().getNow(LocalConnectionProbe.Result.FAILED);
        if(result==LocalConnectionProbe.Result.PLAY_VERIFIED){
            // Diagnostic registration is not full client-world readiness; never mark gameplay admitted.
            admission.verify(AdmissionGate.Step.MEMORY_CONNECTION);
            admission.verify(AdmissionGate.Step.LOGIN_CONFIGURATION);
            admission.verify(AdmissionGate.Step.PLAY_PACKET_ROUTER);
            preview=null;
            connectionStatus="local_live_closed";
        }else if(result==LocalConnectionProbe.Result.CONFIGURATION_READY){
            admission.verify(AdmissionGate.Step.MEMORY_CONNECTION);
            admission.verify(AdmissionGate.Step.LOGIN_CONFIGURATION);
            connectionStatus="local_configuration_ready";
            org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Guest login/configuration reached server ready and closed; host unchanged; no player admitted");
        }else connectionStatus=switch(result){
            case HOST_CHANGED,INVALID_ENDPOINT -> "local_connection_invalid";
            case CONFIGURATION_REJECTED -> "local_configuration_rejected";
            case CONFIGURATION_UNSUPPORTED -> "local_configuration_unsupported";
            case CONFIGURATION_TIMEOUT -> "local_configuration_timeout";
            case PLAY_INCOMPLETE -> "local_play_incomplete";
            case CANCELLED -> "local_connection_cancelled";
            case PEER_NOT_SEEN -> "local_connection_not_seen";
            case CLOSE_NOT_CONFIRMED -> "local_connection_close_failed";
            default -> "local_connection_failed";
        };
    }
    private void probe(Minecraft c){
        bindWorld(c);
        var server=c.getSingleplayerServer();
        if(!local(c)||server==null||guest==null){probeStatus="local_probe_save_first";return;}
        if(server.isPublished()){probeStatus="local_probe_lan";return;}
        if(connectionProbe!=null||seat.phase()==LocalSeatLifecycle.Phase.CHECKING)return;
        final var request=seat.begin();
        final var hostId=c.player.getUUID();
        resetConnection();probeStatus="local_probe_checking";diagnosticView=null;
        deadline=System.nanoTime()+10_000_000_000L;
        server.execute(()->{
            var report=server.isPublished()?LocalPlayerProbe.Report.error(LocalPlayerProbe.Result.LAN_OPEN):LocalPlayerProbe.run(server,hostId,request.worldToken(),request.profile());
            var result=report.result();
            c.execute(()->{
                bindWorld(c);
                if(seat.complete(request,result==LocalPlayerProbe.Result.DETACHED_VERIFIED)){
                    diagnosticView=report.view();
                    probeStatus=switch(result){
                        case DETACHED_VERIFIED -> "local_probe_verified";
                        case HOST_MISSING -> "local_probe_host";
                        case LAN_OPEN -> "local_probe_lan";
                        case COLLISION -> "local_probe_collision";
                        case TRANSPORT_FAILED -> "local_probe_transport_failed";
                        default -> "local_probe_failed";
                    };
                    if(diagnosticView!=null){admission.verify(AdmissionGate.Step.DETACHED_PLAYER);org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Detached seat packet round-trip verified; no player admitted");}
                }
            });
        });
    }
    private void open(Minecraft c){
        if(!local(c))return;
        bindWorld(c);
        String host=c.player.getName().getString();
        c.setScreen(new LocalGuestScreen(c.screen,guest==null?"Player2":guest.name(),host,value->{
            try{if(connectionProbe!=null)return false;var next=LocalGuestProfile.select(value,host,guest);next.save(file);guest=next;seat.reset();bindWorld(c);resetConnection();probeStatus="local_probe_idle";diagnosticView=null;return true;}
            catch(Exception ex){return false;}
        },()->probe(c),this::status,()->probeConnection(c),this::connectionStatus,() -> liveReady(c),()->{if(liveReady(c)){var session=connectionProbe.live();c.setScreen(new GuestPreviewScreen(c.screen,session::view));}}));
    }
    private void tick(Minecraft c){
        bindWorld(c);pollConnection(c);
        if(seat.phase()==LocalSeatLifecycle.Phase.CHECKING&&System.nanoTime()>=deadline){seat.reset();seat.bind(worldToken,guest);probeStatus="local_probe_timeout";diagnosticView=null;resetConnection();}
        if(!local(c)||c.screen!=null){armed=false;return;}
        int mask=0;
        try(var stack=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(stack);
            for(int id=0;id<16;id++)if(GLFW.glfwJoystickIsGamepad(id)&&GLFW.glfwGetGamepadState(id,state)&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS)mask|=1<<id;
        }
        if(armed&&(mask&~previous)!=0){open(c);armed=false;}
        else armed=true;
        previous=mask;
    }
}
