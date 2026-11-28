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
    }
    private boolean local(Minecraft c){return c.player!=null&&c.level!=null&&c.getSingleplayerServer()!=null;}
    private void bindWorld(Minecraft c){
        Object server=local(c)?c.getSingleplayerServer():null;
        if(server!=boundServer){
            boundServer=server;worldToken=server==null?null:java.util.UUID.randomUUID();
            probeStatus="local_probe_idle";diagnosticView=null;
        }
        seat.bind(worldToken,guest);
    }
    private String status(){return probeStatus;}
    private void probe(Minecraft c){
        bindWorld(c);
        var server=c.getSingleplayerServer();
        if(!local(c)||server==null||guest==null){probeStatus="local_probe_save_first";return;}
        if(server.isPublished()){probeStatus="local_probe_lan";return;}
        if(seat.phase()==LocalSeatLifecycle.Phase.CHECKING)return;
        final var request=seat.begin();
        final var hostId=c.player.getUUID();
        probeStatus="local_probe_checking";diagnosticView=null;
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
                    if(diagnosticView!=null)org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Detached seat packet round-trip verified; no player admitted");
                }
            });
        });
    }
    private void open(Minecraft c){
        if(!local(c))return;
        bindWorld(c);
        String host=c.player.getName().getString();
        c.setScreen(new LocalGuestScreen(c.screen,guest==null?"Player2":guest.name(),host,value->{
            try{var next=LocalGuestProfile.select(value,host,guest);next.save(file);guest=next;seat.reset();bindWorld(c);probeStatus="local_probe_idle";diagnosticView=null;return true;}
            catch(Exception ex){return false;}
        },()->probe(c),this::status));
    }
    private void tick(Minecraft c){
        bindWorld(c);
        if(seat.phase()==LocalSeatLifecycle.Phase.CHECKING&&System.nanoTime()>=deadline){seat.reset();seat.bind(worldToken,guest);probeStatus="local_probe_timeout";diagnosticView=null;}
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
