package ua.minecrafttogether;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.multiplayer.ConnectScreen;
import net.minecraft.client.network.ServerAddress;
import net.minecraft.client.network.ServerInfo;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;
import org.slf4j.LoggerFactory;
import java.nio.file.Path;

public final class TogetherClient implements ClientModInitializer {
    private final SplitScreenManager split=new SplitScreenManager();
    private final ControllerManager controller=new ControllerManager();
    private final LocalSessionManager sessions=new LocalSessionManager();
    private LocalProfile profile;
    private SessionTicket guest;
    private boolean f6,f7,f8,f9,localJoin,attempted,guestJoined;
    private int joinPort;
    private Path configDir;
    @Override public void onInitializeClient() {
        configDir=FabricLoader.getInstance().getConfigDir();
        try { profile=LocalProfile.load(configDir.resolve("minecraft-together.properties")); }
        catch (Exception e) { LoggerFactory.getLogger("Minecraft Together").error("Invalid configuration; mod disabled",e); return; }
        if(profile.player()==2 && System.getenv(SessionTicket.DIR_ENV)!=null) {
            try { guest=SessionTicket.read(System.getenv(SessionTicket.DIR_ENV),System.getenv(SessionTicket.NONCE_ENV)); }
            catch(Exception e) { LoggerFactory.getLogger("Minecraft Together").warn("Launch session invalid or expired; use manual join"); }
        }
        ClientTickEvents.START_CLIENT_TICK.register(c -> controller.tick(c,profile,split.active()));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.JOIN.register((handler,sender,c)-> {
            if(localJoin && c.getCurrentServerEntry()!=null && ("127.0.0.1:"+joinPort).equals(c.getCurrentServerEntry().address)) {
                boolean managed=guest!=null && attempted && guest.port()==joinPort;
                c.execute(()->{
                    applyPreferred(c);
                    if(managed) { guestJoined=true; report(SessionTicket.State.JOINED); }
                });
            }
            localJoin=false;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,c)-> {
            localJoin=false;
            c.execute(()->{
                if(guestJoined) { report(SessionTicket.State.LEFT); guestJoined=false; }
                sessions.close(); controller.release(c); split.restore(c);
            });
        });
        ClientLifecycleEvents.CLIENT_STOPPING.register(c->{
            if(guestJoined) report(SessionTicket.State.LEFT);
            sessions.close();
        });
    }
    private void report(SessionTicket.State state) {
        if(guest==null) return;
        try { guest.report(state); } catch(Exception e) { LoggerFactory.getLogger("Minecraft Together").warn("Could not report local session state"); }
    }
    private void message(MinecraftClient c,String key) {
        if(c.player!=null) c.player.sendMessage(Text.translatable("minecraft_together."+key),true);
    }
    private void applyPreferred(MinecraftClient c) {
        if(!split.apply(c,profile,profile.startLayout())) message(c,"layout_unavailable");
    }
    private void startGuest(MinecraftClient c) {
        if(sessions.active()) { message(c,"session_active"); return; }
        var server=c.getServer();
        if(server==null || !server.isRemote() || server.getServerPort()<1024 || server.getServerPort()>65535) {
            message(c,"open_lan_first"); return;
        }
        if(c.getWindow().isFullscreen()) { message(c,"windowed"); return; }
        try {
            sessions.start(configDir.resolve("minecraft-together-launch.txt"),server.getServerPort());
            message(c,"launch_started");
        } catch(Exception e) {
            message(c,"launch_failed");
            LoggerFactory.getLogger("Minecraft Together").warn("Configured guest launcher could not start: {}",e.getClass().getSimpleName());
        }
    }
    private void connect(MinecraftClient c,int port) {
        joinPort=port;
        String address="127.0.0.1:"+port;
        localJoin=true;
        ConnectScreen.connect(c.currentScreen,c,ServerAddress.parse(address),new ServerInfo("Minecraft Together",address,ServerInfo.ServerType.OTHER),false,null);
    }
    private void tick(MinecraftClient c) {
        long w=c.getWindow().getHandle();
        boolean launch=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F6)==GLFW.GLFW_PRESS;
        boolean preferred=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F7)==GLFW.GLFW_PRESS;
        boolean a=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F8)==GLFW.GLFW_PRESS;
        boolean b=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F9)==GLFW.GLFW_PRESS;
        if(c.currentScreen instanceof TitleScreen) localJoin=false;
        if(split.active() && c.getWindow().isFullscreen()) { controller.release(c); split.restore(c); }
        if(!split.checkDisplays(c)) { controller.release(c); message(c,"display_disconnected"); }
        if(profile.player()==1) {
            if(sessions.active() && (c.getServer()==null || c.world==null)) sessions.close();
            switch(sessions.poll()) {
                case JOINED -> { applyPreferred(c); message(c,"guest_joined"); }
                case LEFT -> { controller.release(c); split.restore(c); message(c,"guest_left"); }
                case TIMEOUT -> message(c,"launch_timeout");
                case ERROR -> { controller.release(c); split.restore(c); message(c,"launch_failed"); }
                default -> {}
            }
            if(launch&&!f6 && c.player!=null && c.currentScreen==null) startGuest(c);
        }
        if(preferred&&!f7 && c.player!=null) applyPreferred(c);
        if(a&&!f8 && c.player!=null) {
            if(!split.cycle(c,profile)) message(c,"layout_unavailable");
            if(!split.active()) controller.release(c);
        }
        if(profile.player()==2 && c.currentScreen instanceof TitleScreen && c.world==null && !c.getWindow().isFullscreen()) {
            if(guest!=null && !attempted) {
                attempted=true;
                if(guest.canJoin()) connect(c,guest.port());
            } else if(b&&!f9) connect(c,profile.port());
        }
        f6=launch;f7=preferred;f8=a;f9=b;
    }
}
