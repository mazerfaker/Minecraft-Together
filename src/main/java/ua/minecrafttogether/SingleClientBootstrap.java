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
    private void open(Minecraft c){
        if(!local(c))return;
        String host=c.player.getName().getString();
        c.setScreen(new LocalGuestScreen(c.screen,guest==null?"Player2":guest.name(),host,value->{
            try{var next=LocalGuestProfile.select(value,host,guest);next.save(file);guest=next;return true;}
            catch(Exception ex){return false;}
        }));
    }
    private void tick(Minecraft c){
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
