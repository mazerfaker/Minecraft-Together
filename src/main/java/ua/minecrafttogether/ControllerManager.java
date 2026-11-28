package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraftforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import static ua.minecrafttogether.GamepadInput.*;

/** GLFW device polling; gameplay via vanilla key mappings, GUI via a per-client virtual cursor. */
final class ControllerManager {
    private final GamepadInput edges=new GamepadInput();
    private final PhysicalInputGate gate=new PhysicalInputGate();
    private boolean owned,attack,use,clickLeft,clickRight;
    private int device=-1;
    private Screen previousScreen;
    private double cursorX,cursorY;
    private KeyMapping[] keys(Minecraft c) {
        var o=c.options;
        return new KeyMapping[]{o.keyUp,o.keyDown,o.keyLeft,o.keyRight,o.keyJump,o.keyShift,o.keySprint,o.keyAttack,o.keyUse};
    }
    ControllerManager(){
        ScreenEvent.Render.Post.BUS.addListener(e->{
            if(owned&&previousScreen==e.getScreen()){
                int x=(int)cursorX,y=(int)cursorY;
                e.getGuiGraphics().fill(x-5,y-5,x+6,y+6,0xCC000000);
                e.getGuiGraphics().fill(x-4,y-1,x+5,y+2,0xFFFFFFFF);
                e.getGuiGraphics().fill(x-1,y-4,x+2,y+5,0xFFFFFFFF);
            }
        });
    }
    private void clearKeys(Minecraft c){for(var k:keys(c)){k.setDown(false);while(k.consumeClick()){} }}
    private void releaseCursor(Screen screen){
        if(screen!=null){
            if(clickLeft)screen.mouseReleased(mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT));
            if(clickRight)screen.mouseReleased(mouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT));
        }
        clickLeft=clickRight=false;
    }
    void release(Minecraft c){
        if(owned){clearKeys(c);releaseCursor(previousScreen);}
        owned=false;attack=use=false;device=-1;previousScreen=null;edges.reset();
        gate.update(c,false);
    }
    private MouseButtonEvent mouse(int button){
        return new MouseButtonEvent(cursorX,cursorY,new MouseButtonInfo(button,0));
    }
    private static boolean down(GLFWGamepadState state,int b){return state.buttons(b)==GLFW.GLFW_PRESS;}
    private static void click(KeyMapping key){KeyMapping.click(key.getKey());}
    private static void set(KeyMapping key,boolean value,boolean edge){key.setDown(value);if(edge)click(key);}
    void tick(Minecraft c,LocalProfile p,boolean active){
        int id=p.controller();
        if(!active||id<0||c.player==null){release(c);return;}
        if(!GLFW.glfwJoystickIsGamepad(id)){
            if(owned){clearKeys(c);releaseCursor(previousScreen);owned=false;previousScreen=null;device=-1;attack=use=false;edges.reset();}gate.update(c,true);return;
        }
        gate.update(c,true);
        try(MemoryStack s=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(s);
            if(!GLFW.glfwGetGamepadState(id,state)){release(c);gate.update(c,true);return;}
            if(device!=id||previousScreen!=c.screen){
                clearKeys(c);releaseCursor(previousScreen);
                attack=use=false;edges.reset();device=id;previousScreen=c.screen;
                if(c.screen!=null){cursorX=c.screen.width/2.0;cursorY=c.screen.height/2.0;}
            }
            owned=true;
            attack=trigger(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER),attack);
            use=trigger(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER),use);
            int mask=bit(attack,ATTACK)|bit(use,USE)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_Y),INVENTORY)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER),PREVIOUS)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER),NEXT)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN),DROP)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP),SWAP)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_START),PAUSE)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_A),CONFIRM)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_B),BACK)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_X),QUICK_MOVE);
            int edge=edges.update(mask);
            if(c.screen!=null){clearKeys(c);gui(c,state,mask,edge);return;}
            var o=c.options;
            float x=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X)),y=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y));
            o.keyUp.setDown(y<-.25f);o.keyDown.setDown(y>.25f);o.keyLeft.setDown(x<-.25f);o.keyRight.setDown(x>.25f);
            o.keyJump.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_A));o.keyShift.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_B));o.keySprint.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB));
            set(o.keyAttack,attack,pressed(edge,ATTACK));set(o.keyUse,use,pressed(edge,USE));
            if(pressed(edge,INVENTORY))click(o.keyInventory);
            if(pressed(edge,DROP))click(o.keyDrop);
            if(pressed(edge,SWAP))click(o.keySwapOffhand);
            if(pressed(edge,PREVIOUS)||pressed(edge,NEXT)){
                int slot=GamepadInput.wrapSlot(c.player.getInventory().getSelectedSlot(),(pressed(edge,NEXT)?1:0)-(pressed(edge,PREVIOUS)?1:0));
                click(o.keyHotbarSlots[slot]);
            }
            if(pressed(edge,PAUSE)){clearKeys(c);c.pauseGame(false);return;}
            c.player.turn(axis(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X))*35,axis(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y))*35);
        }
    }
    private void gui(Minecraft c,GLFWGamepadState state,int mask,int edge){
        Screen screen=c.screen;
        double ox=cursorX,oy=cursorY;
        cursorX=cursor(cursorX,state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X),screen.width);
        cursorY=cursor(cursorY,state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y),screen.height);
        screen.mouseMoved(cursorX,cursorY);
        if(clickLeft&&(ox!=cursorX||oy!=cursorY))screen.mouseDragged(mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT),cursorX-ox,cursorY-oy);
        if(pressed(edge,CONFIRM)||pressed(edge,QUICK_MOVE)){
            if(!clickLeft){boolean quick=pressed(edge,QUICK_MOVE);screen.mouseClicked(new MouseButtonEvent(cursorX,cursorY,new MouseButtonInfo(GLFW.GLFW_MOUSE_BUTTON_LEFT,quick?GLFW.GLFW_MOD_SHIFT:0)),false);clickLeft=true;}
        }
        if(clickLeft&&!pressed(mask,CONFIRM)&&!pressed(mask,QUICK_MOVE)){screen.mouseReleased(mouse(GLFW.GLFW_MOUSE_BUTTON_LEFT));clickLeft=false;}
        if(pressed(edge,USE)){screen.mouseClicked(mouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT),false);clickRight=true;}
        if(clickRight&&!pressed(mask,USE)){screen.mouseReleased(mouse(GLFW.GLFW_MOUSE_BUTTON_RIGHT));clickRight=false;}
        if(pressed(edge,PREVIOUS)||pressed(edge,NEXT))screen.mouseScrolled(cursorX,cursorY,0,pressed(edge,PREVIOUS)?1:-1);
        if(pressed(edge,BACK)||pressed(edge,INVENTORY)||pressed(edge,PAUSE))screen.onClose();
    }
    static float axis(float v){return ControllerAxes.deadZone(v,.20f);}
}
