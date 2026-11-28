package ua.minecrafttogether;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;
import java.nio.file.Path;

public final class TogetherClient {
    private final SplitScreenManager split=new SplitScreenManager();
    private final ControllerManager controller=new ControllerManager();
    private final LocalSessionManager sessions=new LocalSessionManager();
    private LocalProfile profile;
    private int sessionController=InputAssignment.EMPTY;
    private int priorGamepads=-1;
    private boolean priorStart;
    private SessionTicket guest;
    private boolean f6,f7,f8,f9,f10,localJoin,attempted,guestJoined;
    private long displayRevision,guestRevision,nextDisplayPoll;
    private DisplaySettings currentDisplay;
    private int joinPort;
    private Path configDir;
    public void onInitializeClient() {
        configDir=net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
        try { profile=LocalProfile.load(configDir.resolve("minecraft-together.properties")); }
        catch (Exception e) { LoggerFactory.getLogger("Minecraft Together").error("Invalid configuration; mod disabled",e); return; }
        currentDisplay=DisplaySettings.of(profile);
        if(profile.player()==2 && System.getenv(SessionTicket.DIR_ENV)!=null) {
            try { guest=SessionTicket.read(System.getenv(SessionTicket.DIR_ENV),System.getenv(SessionTicket.NONCE_ENV)); sessionController=guest.readInputs().forPlayer(2); }
            catch(Exception e) { guest=null; sessionController=InputAssignment.EMPTY; LoggerFactory.getLogger("Minecraft Together").warn("Launch session invalid or expired; use manual join"); }
        }
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent.Pre event) -> { var c=Minecraft.getInstance(); controller.tick(c,sessionController==InputAssignment.EMPTY?profile:profile.withController(sessionController),split.active()||guestJoined||sessions.joined()); });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.TickEvent.ClientTickEvent.Post event)->tick(Minecraft.getInstance()));
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn event)-> { var c=Minecraft.getInstance();
            if(localJoin && c.getCurrentServer()!=null && ("127.0.0.1:"+joinPort).equals(c.getCurrentServer().ip)) {
                boolean managed=guest!=null && attempted && guest.port()==joinPort;
                c.execute(()->{
                    if(managed) { guestJoined=true; guestRevision=0; report(SessionTicket.State.JOINED); pollGuestDisplay(c); if(sessionController==InputAssignment.KEYBOARD) GLFW.glfwFocusWindow(c.getWindow().getWindow()); }
                    else applyPreferred(c);
                });
            }
            localJoin=false;
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut event)-> { var c=Minecraft.getInstance();
            localJoin=false;
            c.execute(()->{
                if(guestJoined) { report(SessionTicket.State.LEFT); guestJoined=false; }
                sessions.close(); sessionController=InputAssignment.EMPTY; controller.release(c); split.restore(c);
            });
        });
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.addListener((net.minecraftforge.event.GameShuttingDownEvent event)->{
            if(guestJoined) report(SessionTicket.State.LEFT);
            sessions.close();
        });
    }
    private void report(SessionTicket.State state) {
        if(guest==null) return;
        try { guest.report(state); } catch(Exception e) { LoggerFactory.getLogger("Minecraft Together").warn("Could not report local session state"); }
    }
    private void message(Minecraft c,String key) {
        if(c.player!=null) c.player.displayClientMessage(Component.translatable("minecraft_together."+key),true);
    }
    private boolean applyDisplay(Minecraft c,DisplaySettings s) {
        boolean ok=split.apply(c,s.forPlayer(profile),s.layout());
        if(!ok) message(c,"layout_unavailable");
        if(!split.active()) controller.release(c);
        return ok;
    }
    private void publish(Minecraft c,DisplaySettings s) {
        if(!sessions.joined())return;
        try {new DisplayProtocol(sessions.ticket()).publish(new DisplayProtocol.Update(++displayRevision,s));}
        catch(Exception e){sessions.close();split.restore(c);controller.release(c);message(c,"launch_failed");}
    }
    private void hostApply(Minecraft c,DisplaySettings s) {
        if(applyDisplay(c,s)){currentDisplay=s;publish(c,s);}
        else if(sessions.joined()){
            currentDisplay=s.withLayout(ViewportManager.Layout.SINGLE);
            applyDisplay(c,currentDisplay);publish(c,currentDisplay);
        }
    }
    private void applyPreferred(Minecraft c) {hostApply(c,DisplaySettings.of(profile));}
    private void pollGuestDisplay(Minecraft c) {
        if(!guestJoined || guest==null)return;
        try {
            if(!guest.hostAlive()){guestJoined=false;sessionController=InputAssignment.EMPTY;controller.release(c);split.restore(c);return;}
            var protocol=new DisplayProtocol(guest);
            var update=protocol.latest();
            if(update!=null && update.revision()>guestRevision){
                guestRevision=update.revision();
                boolean ok=applyDisplay(c,update.settings());
                if(!ok){split.restore(c);controller.release(c);}
                protocol.acknowledge(guestRevision,ok);
            }
        } catch(Exception e){controller.release(c);split.restore(c);message(c,"launch_failed");}
    }
    private void openDisplayMenu(Minecraft c) {
        if(guestJoined)return;
        c.setScreen(new DisplaySettingsScreen(c.screen,DisplaySettings.of(profile),split.displayLabels(),s->{
            if(s.layout()==ViewportManager.Layout.DUAL_MONITOR && (s.first()>=split.displayCount()||s.second()>=split.displayCount()))return false;
            try{
                var saved=s.forPlayer(profile);
                saved.save(configDir.resolve("minecraft-together.properties"));
                profile=saved;
                if(c.player!=null)hostApply(c,s);
                return true;
            }catch(Exception e){return false;}
        }));
    }
    private void startGuest(Minecraft c,InputAssignment devices) {
        if(sessions.active()) { message(c,"session_active"); return; }
        var server=c.getSingleplayerServer();
        if(server==null || !server.isPublished() || server.getPort()<1024 || server.getPort()>65535) {
            message(c,"open_lan_first"); return;
        }
        if(c.getWindow().isFullscreen()) { message(c,"windowed"); return; }
        try {
            displayRevision=0;
            sessions.start(configDir.resolve("minecraft-together-launch.txt"),server.getPort(),devices);
            sessionController=devices.forPlayer(1);
            message(c,"launch_started");
        } catch(Exception e) {
            message(c,"launch_failed");
            LoggerFactory.getLogger("Minecraft Together").warn("Configured guest launcher could not start: {}",e.getClass().getSimpleName());
        }
    }
    private void connect(Minecraft c,int port) {
        joinPort=port;
        String address="127.0.0.1:"+port;
        localJoin=true;
        ConnectScreen.startConnecting(c.screen,c,ServerAddress.parseString(address),new ServerData("Minecraft Together",address,ServerData.Type.OTHER),false,null);
    }
    private void tick(Minecraft c) {
        long w=c.getWindow().getWindow();
        boolean launch=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F6)==GLFW.GLFW_PRESS;
        boolean preferred=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F7)==GLFW.GLFW_PRESS;
        boolean a=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F8)==GLFW.GLFW_PRESS;
        boolean b=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F9)==GLFW.GLFW_PRESS;
        boolean menu=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F10)==GLFW.GLFW_PRESS;
        if(c.screen instanceof TitleScreen) localJoin=false;
        boolean lost=false;
        if(split.active() && c.getWindow().isFullscreen()) {controller.release(c);split.restore(c);lost=true;}
        if(!split.checkDisplays(c)) {controller.release(c);message(c,"display_disconnected");lost=true;}
        if(lost){
            if(sessions.joined()){currentDisplay=currentDisplay.withLayout(ViewportManager.Layout.SINGLE);publish(c,currentDisplay);}
            if(guestJoined && guestRevision>0)try{new DisplayProtocol(guest).acknowledge(guestRevision,false);}catch(Exception ignored){}
        }
        if(System.nanoTime()>=nextDisplayPoll){
            nextDisplayPoll=System.nanoTime()+250_000_000L;
            pollGuestDisplay(c);
            if(sessions.joined() && currentDisplay.layout()!=ViewportManager.Layout.SINGLE)try{
                if(new DisplayProtocol(sessions.ticket()).rejected(displayRevision)){
                    message(c,"display_peer_failed");hostApply(c,currentDisplay.withLayout(ViewportManager.Layout.SINGLE));
                }
            }catch(Exception e){sessions.close();split.restore(c);controller.release(c);message(c,"launch_failed");}
        }
        if(profile.player()==1) {
            if(sessions.active() && (c.getSingleplayerServer()==null || c.level==null)) sessions.close();
            switch(sessions.poll()) {
                case JOINED -> { applyPreferred(c); if(sessionController==InputAssignment.KEYBOARD) GLFW.glfwFocusWindow(w); message(c,"guest_joined"); }
                case LEFT -> { sessionController=InputAssignment.EMPTY; controller.release(c); split.restore(c); message(c,"guest_left"); }
                case TIMEOUT -> {sessionController=InputAssignment.EMPTY; message(c,"launch_timeout");}
                case ERROR -> { sessionController=InputAssignment.EMPTY; controller.release(c); split.restore(c); message(c,"launch_failed"); }
                default -> {}
            }
            int pads=0; boolean start=false;
            try(org.lwjgl.system.MemoryStack stack=org.lwjgl.system.MemoryStack.stackPush()){
                var state=org.lwjgl.glfw.GLFWGamepadState.malloc(stack);
                for(int id=0;id<16;id++)if(GLFW.glfwJoystickIsGamepad(id)){
                    pads|=1<<id;
                    if(GLFW.glfwGetGamepadState(id,state)&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS)start=true;
                }
            }
            boolean newPad=priorGamepads>=0&&(pads&~priorGamepads)!=0;
            var server=c.getSingleplayerServer();
            boolean local=server!=null&&server.isPublished();
            if(!sessions.active()&&c.player!=null&&c.screen==null&&((launch&&!f6)||(local&&((start&&!priorStart)||newPad)))){
                if(!local)message(c,"open_lan_first");
                else if(c.getWindow().isFullscreen())message(c,"windowed");
                else c.setScreen(new JoinDevicesScreen(null,devices->startGuest(c,devices)));
            }
            priorGamepads=pads;priorStart=start;
            if(!sessions.active()&&!guestJoined)sessionController=InputAssignment.EMPTY;
        }
        if(menu&&!f10 && (c.screen==null || c.screen instanceof TitleScreen) && !guestJoined)openDisplayMenu(c);
        if(!guestJoined && preferred&&!f7 && c.player!=null)applyPreferred(c);
        if(!guestJoined && a&&!f8 && c.player!=null){
            var next=split.layout().next();
            var settings=DisplaySettings.of(profile);
            if(next==ViewportManager.Layout.DUAL_MONITOR && (settings.first()>=split.displayCount()||settings.second()>=split.displayCount()))next=ViewportManager.Layout.SINGLE;
            hostApply(c,settings.withLayout(next));
        }
        if(profile.player()==2 && c.screen instanceof TitleScreen && c.level==null && !c.getWindow().isFullscreen()) {
            if(guest!=null && !attempted) {
                attempted=true;
                if(guest.canJoin()) connect(c,guest.port());
            } else if(b&&!f9) connect(c,profile.port());
        }
        f6=launch;f7=preferred;f8=a;f9=b;f10=menu;
    }
}
