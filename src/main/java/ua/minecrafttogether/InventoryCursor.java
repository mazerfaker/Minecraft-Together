package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraftforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import java.lang.reflect.Field;
import static ua.minecrafttogether.GamepadInput.*;

/** Xbox-style local GUI pointer. Vanilla Screen handles all clicks and item transfers. */
final class InventoryCursor {
    private final CursorPosition position=new CursorPosition();
    private Screen screen;
    private Field xField,yField;
    private boolean lookupAttempted,logged;
    private int scrollDelay;
    private long lastMotion;
    private double axisX,axisY;
    InventoryCursor(){
        net.minecraftforge.event.TickEvent.RenderTickEvent.Pre.BUS.addListener(e->{
            var c=Minecraft.getInstance();
            if(screen!=null&&c.screen==screen)advance(c,System.nanoTime());
        });
        ScreenEvent.Render.Post.BUS.addListener(e->{
            if(screen==null||e.getScreen()!=screen)return;
            int x=(int)Math.round(position.x()),y=(int)Math.round(position.y());
            var g=e.getGuiGraphics();
            // Small square reticle, black outline and white center; GUI coordinates.
            g.fill(x-5,y-5,x+6,y-2,0xFF151515);
            g.fill(x-5,y+3,x+6,y+6,0xFF151515);
            g.fill(x-5,y-2,x-2,y+3,0xFF151515);
            g.fill(x+3,y-2,x+6,y+3,0xFF151515);
            g.fill(x-4,y-4,x+5,y-3,0xFFFFFFFF);
            g.fill(x-4,y+4,x+5,y+5,0xFFFFFFFF);
            g.fill(x-4,y-3,x-3,y+4,0xFFFFFFFF);
            g.fill(x+4,y-3,x+5,y+4,0xFFFFFFFF);
        });
    }
    void reset(){screen=null;scrollDelay=0;lastMotion=0;axisX=axisY=0;}
    void open(Minecraft c,Screen current,boolean crafting){
        reset();
        if(!(current instanceof AbstractContainerScreen<?> container))return;
        screen=current;
        lastMotion=System.nanoTime();
        position.center(screen.width,screen.height);
        if(crafting&&current instanceof InventoryScreen&&container.getMenu().slots.size()>1){
            var slot=container.getMenu().slots.get(1);
            // Container exposes its GUI-relative origin in 26.1.2.
            position.place(container.getGuiLeft()+slot.x+8,container.getGuiTop()+slot.y+8,screen.width,screen.height);
        }
        sync(c);
    }
    private void sync(Minecraft c){
        if(screen==null)return;
        // Minecraft 26.1.2 uses readable names; update only the per-client MouseHandler
        // coordinates so vanilla hover, tooltips and the carried item follow the reticle.
        try{
            if(!lookupAttempted){
                lookupAttempted=true;
                xField=MouseHandler.class.getDeclaredField("xpos");
                yField=MouseHandler.class.getDeclaredField("ypos");
                xField.setAccessible(true);yField.setAccessible(true);
            }
            if(xField!=null&&yField!=null){
                double sx=MouseHandler.getScaledXPos(c.getWindow(),1.0),sy=MouseHandler.getScaledYPos(c.getWindow(),1.0);
                if(sx>0&&sy>0&&Double.isFinite(sx)&&Double.isFinite(sy)){
                    xField.setDouble(c.mouseHandler,position.x()/sx);
                    yField.setDouble(c.mouseHandler,position.y()/sy);
                }
            }
        }catch(ReflectiveOperationException|RuntimeException ex){
            xField=yField=null;
            if(!logged){logged=true;org.slf4j.LoggerFactory.getLogger("Minecraft Together").warn("Local GUI pointer hover bridge unavailable; direct screen clicks remain available",ex);}
        }
        screen.mouseMoved(position.x(),position.y());
    }
    private void advance(Minecraft c,long now){
        if(screen==null||c.screen!=screen)return;
        long elapsed=lastMotion==0?0:now-lastMotion;
        lastMotion=now;
        position.advance(axisX,axisY,elapsed,screen.width,screen.height);
        sync(c);
    }
    void tick(Minecraft c,GLFWGamepadState state,ControllerSettings settings,int edge,int repeat){
        if(screen==null||c.screen!=screen)return;
        // Integrate the previous sample up to this tick before applying a new one.
        advance(c,System.nanoTime());
        axisX=settings.movement(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X));
        axisY=settings.movement(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y));
        int nav=edge|repeat;
        // Nudge only for physical D-pad directions, not stick-derived menu navigation bits.
        int dx=(state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)==GLFW.GLFW_PRESS&&pressed(nav,NAV_RIGHT)?16:0)
              -(state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT)==GLFW.GLFW_PRESS&&pressed(nav,NAV_LEFT)?16:0);
        int dy=(state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN)==GLFW.GLFW_PRESS&&pressed(nav,NAV_DOWN)?16:0)
              -(state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)==GLFW.GLFW_PRESS&&pressed(nav,NAV_UP)?16:0);
        if(dx!=0||dy!=0){position.move(dx,dy,screen.width,screen.height);sync(c);}
        if(scrollDelay>0)scrollDelay--;
        float scroll=settings.movement(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y));
        if(Math.abs(scroll)>.4&&scrollDelay==0){
            screen.mouseScrolled(position.x(),position.y(),0,scroll>0?-1:1);
            scrollDelay=3;
        }
        if(pressed(edge,QUICK_MOVE))click(c,GLFW.GLFW_MOUSE_BUTTON_LEFT,GLFW.GLFW_MOD_SHIFT);
        else if(pressed(edge,CONFIRM))click(c,GLFW.GLFW_MOUSE_BUTTON_LEFT,0);
        else if(pressed(edge,USE))click(c,GLFW.GLFW_MOUSE_BUTTON_RIGHT,0);
    }
    private void click(Minecraft c,int button,int modifiers){
        Screen target=screen;
        if(target==null||c.screen!=target)return;
        var event=new MouseButtonEvent(position.x(),position.y(),new MouseButtonInfo(button,modifiers));
        target.mouseClicked(event,false);
        if(c.screen==target)target.mouseReleased(event);
    }
}
