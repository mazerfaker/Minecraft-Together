package ua.minecrafttogether;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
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

public final class TogetherClient implements ClientModInitializer {
    private final SplitScreenManager split=new SplitScreenManager();
    private final ControllerManager controller=new ControllerManager();
    private LocalProfile profile;
    private boolean f7,f8,f9,localJoin;
    @Override public void onInitializeClient() {
        try { profile=LocalProfile.load(FabricLoader.getInstance().getConfigDir().resolve("minecraft-together.properties")); }
        catch (Exception e) { LoggerFactory.getLogger("Minecraft Together").error("Invalid configuration; mod disabled",e); return; }
        ClientTickEvents.START_CLIENT_TICK.register(c -> controller.tick(c,profile,split.active()));
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.JOIN.register((handler,sender,c)-> {
            if (localJoin && c.getCurrentServerEntry()!=null && ("127.0.0.1:"+profile.port()).equals(c.getCurrentServerEntry().address)) { c.execute(()->applyPreferred(c)); }
            localJoin=false;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((handler,c)-> { localJoin=false; c.execute(()->{controller.release(c);split.restore(c);}); });
    }
    private void applyPreferred(MinecraftClient c) {
        if (!split.apply(c,profile,profile.startLayout())) {
            if (c.player!=null) c.player.sendMessage(Text.translatable("minecraft_together.layout_unavailable"),true);
        }
    }
    private void tick(MinecraftClient c) {
        long w=c.getWindow().getHandle();
        boolean preferred=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F7)==GLFW.GLFW_PRESS;
        boolean a=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F8)==GLFW.GLFW_PRESS;
        boolean b=GLFW.glfwGetKey(w,GLFW.GLFW_KEY_F9)==GLFW.GLFW_PRESS;
        if (c.currentScreen instanceof TitleScreen) localJoin=false;
        if (split.active() && c.getWindow().isFullscreen()) { controller.release(c); split.restore(c); }
        if (!split.checkDisplays(c)) {
            controller.release(c);
            if (c.player!=null) c.player.sendMessage(Text.translatable("minecraft_together.display_disconnected"),true);
        }
        if (preferred&&!f7 && c.player!=null) applyPreferred(c);
        if (a&&!f8 && c.player!=null) {
            if (!split.cycle(c,profile)) c.player.sendMessage(Text.translatable("minecraft_together.layout_unavailable"),true);
            if (!split.active()) controller.release(c);
        }
        if (b&&!f9 && profile.player()==2 && c.currentScreen instanceof TitleScreen && c.world==null && !c.getWindow().isFullscreen()) {
            String address="127.0.0.1:"+profile.port();
            localJoin=true;
            ConnectScreen.connect(c.currentScreen,c,ServerAddress.parse(address),new ServerInfo("Minecraft Together",address,ServerInfo.ServerType.OTHER),false,null);
        }
        f7=preferred;f8=a;f9=b;
    }
}
