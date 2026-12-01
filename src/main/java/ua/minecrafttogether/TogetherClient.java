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
    private final PerformanceManager performance=new PerformanceManager();
    private boolean f12;
    private LocalProfile profile;
    private int sessionController=InputAssignment.EMPTY;
    private int priorGamepads=-1;
    private boolean priorStart;
    private SessionTicket guest;
    private InputAssignment guestInputs;
    private LocalProfile baseProfile;
    private boolean f4,f6,f7,f8,f9,f10,localJoin,attempted,guestJoined;
    private ControllerSettings padSettings=ControllerSettings.defaults();
    private long displayRevision,guestRevision,nextDisplayPoll;
    private DisplaySettings currentDisplay;
    private int joinPort;
    private boolean focusPending;
    private boolean manualSplit,manualKey;
    private int manualPad=InputAssignment.KEYBOARD;
    private boolean pauseOverride,priorPause;
    private long focusDeadline;
    private void trace(SessionDiagnostics.Event e){SessionDiagnostics.record(e);}
    private Path configDir;
    public void onInitializeClient() {
        configDir=net.minecraftforge.fml.loading.FMLPaths.CONFIGDIR.get();
        try { profile=LocalProfile.load(configDir.resolve("minecraft-together.properties")); }
        catch (Exception e) { LoggerFactory.getLogger("Minecraft Together").error("Invalid configuration; mod disabled",e); return; }
        baseProfile=profile;
        try{padSettings=ControllerSettings.load(configDir.resolve("minecraft-together-controller.properties"));}catch(Exception e){LoggerFactory.getLogger("Minecraft Together").warn("Invalid controller settings; defaults used");}
        controller.configure(padSettings);controller.onSettings(this::openControllerMenu);
        controller.onHub(this::openHub);
        net.minecraftforge.client.event.ScreenEvent.Init.Post.BUS.addListener(event->{
            var screen=event.getScreen();
            if(screen instanceof TitleScreen || screen instanceof net.minecraft.client.gui.screens.PauseScreen){
                var label=Component.literal("Minecraft Together");
                // Small separate entry, does not replace vanilla menu buttons.
                int w=Math.min(132,screen.width-8);
                event.addListener(net.minecraft.client.gui.components.Button.builder(label,b->openHub(Minecraft.getInstance())).bounds(4,4,w,20).build());
            }
        });
        currentDisplay=DisplaySettings.of(profile);
        try{performance.configure(PerformancePreset.load(configDir.resolve("minecraft-together-performance.txt")));}catch(Exception e){LoggerFactory.getLogger("Minecraft Together").warn("Invalid performance preset; disabled");}
        net.minecraftforge.event.TickEvent.RenderTickEvent.Post.BUS.addListener(event->performance.frame());
        if(System.getenv(SessionTicket.DIR_ENV)!=null) {
            try { var ticket=SessionTicket.read(System.getenv(SessionTicket.DIR_ENV),System.getenv(SessionTicket.NONCE_ENV)); if(!prepareGuest(ticket))throw new IllegalArgumentException("Guest claim unavailable"); }
            catch(Exception e) { guest=null;guestInputs=null;profile=baseProfile;sessionController=InputAssignment.EMPTY; LoggerFactory.getLogger("Minecraft Together").warn("Launch session invalid or expired; use manual join"); }
        }
        net.minecraftforge.event.TickEvent.ClientTickEvent.Pre.BUS.addListener(event -> { var c=Minecraft.getInstance(); controller.tick(c,manualSplit?profile.withController(manualPad):sessionController==InputAssignment.EMPTY?profile:profile.withController(sessionController),split.active()||guestJoined||sessions.joined()); });
        net.minecraftforge.event.TickEvent.ClientTickEvent.Post.BUS.addListener(event ->tick(Minecraft.getInstance()));
        net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingIn.BUS.addListener(event -> { var c=Minecraft.getInstance();
            if(localJoin && c.getCurrentServer()!=null && ("127.0.0.1:"+joinPort).equals(c.getCurrentServer().ip)) {
                var joiningTicket=guest;
                var joiningInputs=guestInputs;
                boolean managed=joiningTicket!=null && joiningInputs!=null && attempted && joiningTicket.port()==joinPort;
                c.execute(()->{
                    if(managed && guest==joiningTicket && joiningTicket.hostAlive()) { guestJoined=true; guestRevision=0; sessionController=joiningInputs.forPlayer(2); report(SessionTicket.State.JOINED);trace(SessionDiagnostics.Event.GUEST_JOINED);focusPending=sessionController==InputAssignment.KEYBOARD;focusDeadline=System.nanoTime()+3_000_000_000L;pollGuestDisplay(c); }
                    else if(!managed)applyPreferred(c);
                });
            }
            localJoin=false;
        });
        net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> { var c=Minecraft.getInstance();
            // Forge also fires LoggingOut during client transitions before a connection is established.
            // Keep the pending guest ticket and join intent until the connection succeeds or returns to title.
            c.execute(()->{
                if(guestJoined){localJoin=false;report(SessionTicket.State.LEFT);trace(SessionDiagnostics.Event.GUEST_LEFT);clearGuest(false);}
                else if(guest==null)localJoin=false;
                sessions.close();restoreLocal(c);
            });
        });
        net.minecraftforge.event.GameShuttingDownEvent.BUS.addListener(event ->{
            if(guestJoined) report(SessionTicket.State.LEFT);
            clearGuest(!guestJoined);sessions.close();performance.restore(Minecraft.getInstance());updatePause(Minecraft.getInstance(),false);
        });
    }
    private boolean prepareGuest(SessionTicket ticket)throws java.io.IOException{
        var inputs=ticket.readInputs();
        if(!ticket.claim(configDir))return false;
        guest=ticket;guestInputs=inputs;profile=baseProfile.withPlayer(2);attempted=false;trace(SessionDiagnostics.Event.GUEST_CLAIM);return true;
    }
    private void clearGuest(){clearGuest(true);}
    private void clearGuest(boolean releaseClaim){
        if(releaseClaim&&guest!=null)try{guest.releaseClaim();}catch(Exception ignored){}
        guest=null;guestInputs=null;attempted=false;guestJoined=false;profile=baseProfile;focusPending=false;
    }
    private void report(SessionTicket.State state) {
        if(guest==null) return;
        try { guest.report(state); } catch(Exception e) { LoggerFactory.getLogger("Minecraft Together").warn("Could not report local session state"); }
    }
    private void restoreLocal(Minecraft c){
        manualSplit=false;manualPad=InputAssignment.KEYBOARD;
        sessionController=InputAssignment.EMPTY;focusPending=false;controller.release(c);split.restore(c);performance.restore(c);updatePause(c,false);
    }
    private void updatePause(Minecraft c,boolean active){
        if(active&&!pauseOverride){priorPause=c.options.pauseOnLostFocus;pauseOverride=true;}
        if(active)c.options.pauseOnLostFocus=false;
        else if(!active&&pauseOverride){c.options.pauseOnLostFocus=priorPause;pauseOverride=false;}
    }
    private void endCoop(Minecraft c){
        if(guestJoined){report(SessionTicket.State.LEFT);clearGuest(false);trace(SessionDiagnostics.Event.GUEST_LEFT);}
        else {sessions.close();trace(SessionDiagnostics.Event.HOST_ENDED);}
        restoreLocal(c);message(c,"coop_ended");
    }
    private void focusKeyboard(Minecraft c){
        if(!focusPending)return;
        focusPending=false;
        long window=c.getWindow().handle();
        if(GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_FOCUSED)!=GLFW.GLFW_TRUE){
            GLFW.glfwFocusWindow(window);trace(SessionDiagnostics.Event.FOCUS_REQUEST);
        }
    }
    private void message(Minecraft c,String key) {
        if(c.player!=null) c.gui.setOverlayMessage(Component.translatable("minecraft_together."+key),false);
    }
    private boolean applyDisplay(Minecraft c,DisplaySettings s) {
        boolean ok=split.apply(c,s.forPlayer(profile),s.layout());
        if(!ok) message(c,"layout_unavailable");
        if(!split.active()&&!sessions.joined()&&!guestJoined) controller.release(c);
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
            if(!guest.hostAlive()){trace(SessionDiagnostics.Event.HOST_LOST);clearGuest();restoreLocal(c);message(c,"coop_ended");return;}
            var protocol=new DisplayProtocol(guest);
            var update=protocol.latest();
            if(update!=null && update.revision()>guestRevision){
                guestRevision=update.revision();
                boolean ok=applyDisplay(c,update.settings());
                if(!ok){split.restore(c);controller.release(c);}
                protocol.acknowledge(guestRevision,ok);
                trace(ok?SessionDiagnostics.Event.DISPLAY_ACK:SessionDiagnostics.Event.DISPLAY_REJECTED);
                if(ok)focusKeyboard(c);
            }
        } catch(Exception e){trace(SessionDiagnostics.Event.PROTOCOL_ERROR);report(SessionTicket.State.LEFT);clearGuest(false);restoreLocal(c);message(c,"launch_failed");}
    }
    private void openHub(Minecraft c){
        var parent=c.screen;
        boolean inWorld=c.level!=null&&c.player!=null;
        boolean managed=guestJoined||sessions.joined();
        boolean waiting=sessions.active()&&!sessions.joined();
        boolean host=inWorld&&c.getSingleplayerServer()!=null&&profile.player()==1;
        String status=managed?"hub_active":waiting?"hub_waiting":host?"hub_host":inWorld?"hub_remote":"hub_title";
        String action=managed?"end_confirm":waiting?"hub_cancel_wait":host?"hub_start":"hub_join";
        boolean enabled=managed||waiting||host||!inWorld;
        c.setScreen(new CoopHubScreen(parent,status,action,enabled,()->{
            if(managed){c.setScreen(new EndCoopScreen(c.screen,()->{endCoop(c);c.setScreen(parent);}));}
            else if(waiting){sessions.close();restoreLocal(c);trace(SessionDiagnostics.Event.CANCELLED);c.setScreen(parent);}
            else if(host){if(c.getWindow().isFullscreen()){message(c,"windowed");return;}c.setScreen(new JoinDevicesScreen(c.screen,devices->chooseLaunch(c,devices)));}
            else if(!inWorld){discoverGuest(c);}
        },!guestJoined,()->openDisplayMenu(c),()->openControllerMenu(c),()->openPerformanceMenu(c)));
    }
    private void discoverGuest(Minecraft c){
        if(c.level!=null)return;
        if(c.getWindow().isFullscreen()){c.setScreen(new GuestStatusScreen(c.screen,"windowed"));return;}
        try{
            var available=SessionTicket.discover(configDir);
            if(available.size()==1&&prepareGuest(available.getFirst())){attempted=true;connect(c,guest.port());}
            else if(available.isEmpty()&&baseProfile.player()==2)connect(c,profile.port());
            else c.setScreen(new GuestStatusScreen(c.screen,available.size()>1?"guest_multiple":"guest_no_session"));
        }catch(Exception e){c.setScreen(new GuestStatusScreen(c.screen,"guest_no_session"));}
    }
    private void openPerformanceMenu(Minecraft c){
        c.setScreen(new PerformanceScreen(c.screen,performance,value->{
            try{value.save(configDir.resolve("minecraft-together-performance.txt"));performance.configure(value);return true;}
            catch(Exception e){return false;}
        }));
    }
    private void openControllerMenu(Minecraft c){
        c.setScreen(new ControllerSettingsScreen(c.screen,padSettings,value->{
            try{value.save(configDir.resolve("minecraft-together-controller.properties"));padSettings=value;controller.configure(value);return true;}
            catch(Exception e){return false;}
        }));
    }
    private void openDisplayMenu(Minecraft c) {
        if(guestJoined)return;
        c.setScreen(new DisplaySettingsScreen(c.screen,DisplaySettings.of(profile),split.displayLabels(),s->{
            if(s.layout()==ViewportManager.Layout.DUAL_MONITOR && (s.first()>=split.displayCount()||s.second()>=split.displayCount()))return false;
            try{
                var saved=s.forPlayer(profile);
                saved.save(configDir.resolve("minecraft-together.properties"));
                profile=saved;baseProfile=saved;
                if(c.player!=null)hostApply(c,s);
                return true;
            }catch(Exception e){return false;}
        }));
    }
    private void chooseLaunch(Minecraft c,InputAssignment devices){
        var server=c.getSingleplayerServer();
        if(server==null||c.player==null||sessions.active())return;
        c.setScreen(new CoopLaunchScreen(null,configDir.resolve("minecraft-together-launch.txt"),server.isPublished(),devices,manual->startGuest(c,devices,manual)));
    }
    private void startGuest(Minecraft c,InputAssignment devices,boolean manual) {
        if(sessions.active()) { message(c,"session_active"); return; }
        var server=c.getSingleplayerServer();
        if(server==null) {
            message(c,"open_lan_first"); return;
        }
        if(c.getWindow().isFullscreen()) { message(c,"windowed"); return; }
        try {
            if(!server.isPublished()&&!server.publishServer(null,false,profile.port())){message(c,"lan_publish_failed");return;}
            if(server.getPort()<1024||server.getPort()>65535){message(c,"lan_publish_failed");return;}
            displayRevision=0;
            if(manual)sessions.startManual(server.getPort(),devices,configDir);
            else sessions.start(configDir.resolve("minecraft-together-launch.txt"),server.getPort(),devices,configDir);
            sessionController=devices.forPlayer(1);
            trace(manual?SessionDiagnostics.Event.HOST_WAIT_MANUAL:SessionDiagnostics.Event.HOST_WAIT_LAUNCH);
            message(c,manual?"launch_manual_wait":"launch_started");
        } catch(Exception e) {
            message(c,"launch_failed");
            LoggerFactory.getLogger("Minecraft Together").warn("Configured guest launcher could not start: {}",e.getClass().getSimpleName());
        }
    }
    private void connect(Minecraft c,int port) {
        joinPort=port;
        String address="127.0.0.1:"+port;
        localJoin=true;trace(SessionDiagnostics.Event.GUEST_CONNECT);
        ConnectScreen.startConnecting(c.screen,c,ServerAddress.parseString(address),new ServerData("Minecraft Together",address,ServerData.Type.OTHER),false,null);
    }
    private void tick(Minecraft c) {
        long w=c.getWindow().handle();
        boolean manualToggle=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F5)==GLFW.GLFW_PRESS;
        if(manualToggle&&!manualKey&&c.level!=null&&!sessions.active()&&!guestJoined){
            if(manualSplit){restoreLocal(c);}
            else if(!c.getWindow().isFullscreen()){
                int seat=c.getSingleplayerServer()!=null?1:2;
                if(seat==2&&(c.getCurrentServer()==null||!c.getCurrentServer().isLan())){message(c,"open_lan_first");}
                else{
                    int pad=-1;
                    if(seat==2)for(int i=0;i<16;i++)if(GLFW.glfwJoystickIsGamepad(i)){pad=i;break;}
                    if(seat==2&&pad<0){message(c,"pad_disconnected");}
                    else if(split.apply(c,profile.withPlayer(seat),ViewportManager.Layout.VERTICAL)){
                        manualPad=pad;manualSplit=true;updatePause(c,true);
                        if(c.screen instanceof net.minecraft.client.gui.screens.PauseScreen)c.setScreen(null);
                    }
                }
            }
        }
        manualKey=manualToggle;
        if(manualSplit&&c.level==null)restoreLocal(c);
        boolean perfMenu=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F12)==GLFW.GLFW_PRESS;
        boolean padMenu=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F4)==GLFW.GLFW_PRESS;
        boolean launch=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F6)==GLFW.GLFW_PRESS;
        boolean preferred=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F7)==GLFW.GLFW_PRESS;
        boolean a=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F8)==GLFW.GLFW_PRESS;
        boolean b=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F9)==GLFW.GLFW_PRESS;
        boolean menu=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F10)==GLFW.GLFW_PRESS;
        if(c.screen instanceof TitleScreen||c.screen instanceof CoopHubScreen){
            if(c.level==null)localJoin=false;
            if(guest!=null&&!guestJoined&&(attempted||!guest.canJoin())){trace(SessionDiagnostics.Event.CONNECT_FAILED);clearGuest();restoreLocal(c);}
        }
        if(guest!=null&&!guestJoined&&attempted&&c.screen instanceof net.minecraft.client.gui.screens.DisconnectedScreen){
            trace(SessionDiagnostics.Event.CONNECT_FAILED);clearGuest();restoreLocal(c);localJoin=false;
        }
        if(launch&&!f6&&c.screen==null&&(guestJoined||sessions.joined()))c.setScreen(new EndCoopScreen(null,()->endCoop(c)));
        boolean lost=false;
        if(split.active() && c.getWindow().isFullscreen()) {split.restore(c);lost=true;}
        if(!split.checkDisplays(c)) {message(c,"display_disconnected");lost=true;}
        if(lost){
            if(sessions.joined()){currentDisplay=currentDisplay.withLayout(ViewportManager.Layout.SINGLE);publish(c,currentDisplay);}
            if(guestJoined && guestRevision>0)try{new DisplayProtocol(guest).acknowledge(guestRevision,false);}catch(Exception ignored){}
        }
        if(System.nanoTime()>=nextDisplayPoll){
            nextDisplayPoll=System.nanoTime()+250_000_000L;
            pollGuestDisplay(c);
            if(sessions.joined())try{
                Boolean ack=displayRevision>0?new DisplayProtocol(sessions.ticket()).acknowledgement(displayRevision):null;
                if(Boolean.TRUE.equals(ack))focusKeyboard(c);
                if(Boolean.FALSE.equals(ack)&&currentDisplay.layout()!=ViewportManager.Layout.SINGLE){
                    trace(SessionDiagnostics.Event.DISPLAY_REJECTED);message(c,"display_peer_failed");hostApply(c,currentDisplay.withLayout(ViewportManager.Layout.SINGLE));
                }
            }catch(Exception e){sessions.close();split.restore(c);controller.release(c);message(c,"launch_failed");}
        }
        if(focusPending&&System.nanoTime()>=focusDeadline)focusKeyboard(c);
        if(profile.player()==1) {
            if(sessions.active() && (c.getSingleplayerServer()==null || c.level==null)){sessions.close();sessionController=InputAssignment.EMPTY;controller.release(c);split.restore(c);}
            switch(sessions.poll()) {
                case JOINED -> { trace(SessionDiagnostics.Event.HOST_JOINED);focusPending=sessionController==InputAssignment.KEYBOARD;focusDeadline=System.nanoTime()+3_000_000_000L;applyPreferred(c);message(c,"guest_joined"); }
                case LEFT -> {trace(SessionDiagnostics.Event.GUEST_LEFT);restoreLocal(c);message(c,"guest_left");}
                case TIMEOUT -> {trace(SessionDiagnostics.Event.TIMEOUT);restoreLocal(c);message(c,"launch_timeout");}
                case GUEST_EXITED -> {trace(SessionDiagnostics.Event.GUEST_EXITED);restoreLocal(c);message(c,"guest_crashed");}
                case ERROR -> {trace(SessionDiagnostics.Event.PROTOCOL_ERROR);restoreLocal(c);message(c,"launch_failed");}
                default -> {}
            }
            int pads=0; boolean start=false;
            if(!sessions.active()&&c.player!=null&&c.screen==null)try(org.lwjgl.system.MemoryStack stack=org.lwjgl.system.MemoryStack.stackPush()){
                var state=org.lwjgl.glfw.GLFWGamepadState.malloc(stack);
                for(int id=0;id<16;id++)if(GLFW.glfwJoystickIsGamepad(id)){
                    pads|=1<<id;
                    if(GLFW.glfwGetGamepadState(id,state)&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS)start=true;
                }
            }
            boolean newPad=priorGamepads>=0&&(pads&~priorGamepads)!=0;
            var server=c.getSingleplayerServer();
            boolean local=server!=null;
            if(!manualSplit&&!sessions.active()&&c.player!=null&&c.screen==null&&((launch&&!f6)||(local&&((start&&!priorStart)||newPad)))){
                if(!local)message(c,"open_lan_first");
                else if(c.getWindow().isFullscreen())message(c,"windowed");
                else c.setScreen(new JoinDevicesScreen(null,devices->chooseLaunch(c,devices)));
            }
            if(sessions.active()&&!sessions.joined()&&launch&&!f6){sessions.close();restoreLocal(c);trace(SessionDiagnostics.Event.CANCELLED);message(c,"launch_cancelled");}
            if(!sessions.active()&&c.player!=null&&c.screen==null){priorGamepads=pads;priorStart=start;}else{priorGamepads=-1;priorStart=false;}
            if(!sessions.active()&&!guestJoined)sessionController=InputAssignment.EMPTY;
        }
        if(menu&&!f10 && (c.screen==null || c.screen instanceof TitleScreen) && !guestJoined)openDisplayMenu(c);
        if(!manualSplit&&!guestJoined && preferred&&!f7 && c.player!=null)applyPreferred(c);
        if(!manualSplit&&!guestJoined && a&&!f8 && c.player!=null){
            var next=split.layout().next();
            var settings=DisplaySettings.of(profile);
            if(next==ViewportManager.Layout.DUAL_MONITOR && (settings.first()>=split.displayCount()||settings.second()>=split.displayCount()))next=ViewportManager.Layout.SINGLE;
            hostApply(c,settings.withLayout(next));
        }
        if(c.screen instanceof TitleScreen && c.level==null && !c.getWindow().isFullscreen()) {
            if(guest!=null && !attempted) {
                attempted=true;
                if(guest.canJoin())connect(c,guest.port());else clearGuest();
            } else if(b&&!f9){
                discoverGuest(c);
            }
        }
        boolean coopActive=c.level!=null&&(split.active()||guestJoined||sessions.joined());
        updatePause(c,coopActive);
        performance.tick(c,coopActive);
        if(perfMenu&&!f12&&(c.screen==null||c.screen instanceof TitleScreen))openPerformanceMenu(c);
        f12=perfMenu;
        if(padMenu&&!f4&&(c.screen==null||c.screen instanceof TitleScreen))openControllerMenu(c);
        f4=padMenu;f6=launch;f7=preferred;f8=a;f9=b;f10=menu;
    }
}
