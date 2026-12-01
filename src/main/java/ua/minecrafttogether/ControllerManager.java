package ua.minecrafttogether;

import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraftforge.client.event.ContainerScreenEvent;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import static ua.minecrafttogether.GamepadInput.*;

/** GLFW device polling; gameplay via vanilla key mappings, menus via focus, inventory via discrete slot selection. */
final class ControllerManager {
    private final GamepadInput edges=new GamepadInput();
    private final GamepadInput.NeutralGate screenGate=new GamepadInput.NeutralGate();
    private final GamepadInput.NavigationRepeat navigation=new GamepadInput.NavigationRepeat();
    private final PhysicalInputGate gate=new PhysicalInputGate();
    private final DeviceGuard guard=new DeviceGuard();
    private DeviceGuard.State lastStatus;
    private ControllerSettings settings=ControllerSettings.defaults();
    private java.util.function.Consumer<Minecraft> openSettings=c->{};
    void configure(ControllerSettings value){settings=value;}
    void onSettings(java.util.function.Consumer<Minecraft> callback){openSettings=callback;}
    private java.util.function.Consumer<Minecraft> openHub=c->{};
    void onHub(java.util.function.Consumer<Minecraft> callback){openHub=callback;}
    private boolean owned,attack,use;
    private int device=-1;
    private Screen previousScreen;
    private int selectedSlot=-1;
    private boolean craftingRequested;
    private KeyMapping[] keys(Minecraft c) {
        var o=c.options;
        return new KeyMapping[]{o.keyUp,o.keyDown,o.keyLeft,o.keyRight,o.keyJump,o.keyShift,o.keySprint,o.keyAttack,o.keyUse,o.keyPlayerList};
    }
    ControllerManager(){
        ContainerScreenEvent.Render.Foreground.BUS.addListener(e->{
            var screen=e.getContainerScreen();
            if(!owned||previousScreen!=screen||!supportsSlots(screen))return;
            for(var slot:screen.getMenu().slots)if(slot.index==selectedSlot&&slot.isActive()&&!slot.isFake()){
                int x=slot.x,y=slot.y;
                var g=e.getGuiGraphics();
                g.fill(x-1,y-1,x+17,y,0xFFE5F0FF);
                g.fill(x-1,y+16,x+17,y+17,0xFFE5F0FF);
                g.fill(x-1,y,x,y+16,0xFFE5F0FF);
                g.fill(x+16,y,x+17,y+16,0xFFE5F0FF);
                break;
            }
        });
    }
    private void clearKeys(Minecraft c){for(var k:keys(c)){k.setDown(false);while(k.consumeClick()){} }}
    void release(Minecraft c){
        if(owned)clearKeys(c);
        owned=false;attack=use=craftingRequested=false;device=-1;previousScreen=null;selectedSlot=-1;edges.reset();screenGate.reset();navigation.reset();guard.reset();lastStatus=null;
        gate.update(c,false);
    }
    private void status(Minecraft c,DeviceGuard.State state){
        if(lastStatus==state)return;
        if(state!=DeviceGuard.State.ACTIVE||lastStatus!=state){
            String key=switch(state){case ACTIVE->"pad_reconnected";case WAITING->"pad_neutral";case DISCONNECTED->"pad_disconnected";case MISMATCH->"pad_mismatch";};
            c.gui.setOverlayMessage(net.minecraft.network.chat.Component.translatable("minecraft_together."+key),false);
        }
        lastStatus=state;
    }
    private void suspend(Minecraft c){
        if(owned)clearKeys(c);
        owned=false;previousScreen=null;selectedSlot=-1;device=-1;attack=use=craftingRequested=false;edges.reset();screenGate.reset();navigation.reset();
    }
    private static boolean neutral(GLFWGamepadState s){
        for(int b=0;b<=GLFW.GLFW_GAMEPAD_BUTTON_LAST;b++)if(down(s,b))return false;
        for(int a=0;a<4;a++){float v=s.axes(a);if(!Float.isFinite(v)||Math.abs(v)>.20f)return false;}
        float left=s.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER),right=s.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER);
        return Float.isFinite(left)&&Float.isFinite(right)&&left<.15f&&right<.15f;
    }
    private static boolean supportsSlots(Screen s){
        return s instanceof AbstractContainerScreen<?> && !(s instanceof CreativeModeInventoryScreen);
    }
    private static boolean down(GLFWGamepadState state,int b){return state.buttons(b)==GLFW.GLFW_PRESS;}
    private static void click(KeyMapping key){KeyMapping.click(key.getKey());}
    private static void set(KeyMapping key,boolean value,boolean edge){key.setDown(value);if(edge)click(key);}
    void tick(Minecraft c,LocalProfile p,boolean active){
        int id=p.controller();
        if(!active||id<0||c.player==null){release(c);return;}
        if(!GLFW.glfwJoystickIsGamepad(id)){
            suspend(c);gate.update(c,true);status(c,guard.sample(id,null,false));return;
        }
        gate.update(c,true);
        try(MemoryStack s=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(s);
            if(!GLFW.glfwGetGamepadState(id,state)){suspend(c);status(c,guard.sample(id,null,false));return;}
            var connection=guard.sample(id,GLFW.glfwGetJoystickGUID(id),neutral(state));
            status(c,connection);if(connection!=DeviceGuard.State.ACTIVE){suspend(c);return;}
            if(device!=id||previousScreen!=c.screen){
                clearKeys(c);
                attack=use=false;edges.reset();screenGate.reset();navigation.reset();device=id;previousScreen=c.screen;
                selectedSlot=craftingRequested&&c.screen instanceof net.minecraft.client.gui.screens.inventory.InventoryScreen?1:-1;
                craftingRequested=false;
            }
            owned=true;
            if(!screenGate.allow(neutral(state))){clearKeys(c);return;}
            attack=trigger(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_TRIGGER),attack);
            use=trigger(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_TRIGGER),use);
            int mask=bit(attack,ATTACK)|bit(use,USE)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_Y),INVENTORY)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER),PREVIOUS)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER),NEXT)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN),DROP)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP),SWAP)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT),CHAT)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_START),PAUSE)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_A),CONFIRM)
                |bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_B),BACK)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_X),QUICK_MOVE)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_BACK),SETTINGS);
            if(c.screen!=null){
                float x=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X)),y=ControllerAxes.normalize(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y));
                mask|=bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT)||x<-.55f,NAV_LEFT)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT)||x>.55f,NAV_RIGHT)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP)||y<-.55f,NAV_UP)|bit(down(state,GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN)||y>.55f,NAV_DOWN);
            }
            int edge=edges.update(mask);
            if(c.screen!=null){clearKeys(c);gui(c,edge|navigation.update(mask));return;}
            navigation.reset();
            // View is the vanilla multiplayer player list, not a mod settings shortcut.
            var o=c.options;
            float x=settings.movement(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X)),y=settings.movement(state.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y));
            o.keyUp.setDown(y<-.10f);o.keyDown.setDown(y>.10f);o.keyLeft.setDown(x<-.10f);o.keyRight.setDown(x>.10f);
            o.keyJump.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_A));o.keyShift.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_B));o.keySprint.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_LEFT_THUMB));
            set(o.keyAttack,attack,pressed(edge,ATTACK));set(o.keyUse,use,pressed(edge,USE));
            if(pressed(edge,INVENTORY)||pressed(edge,QUICK_MOVE)){
                craftingRequested=pressed(edge,QUICK_MOVE)&&!pressed(edge,INVENTORY);
                click(o.keyInventory);
            }
            if(pressed(edge,DROP))click(o.keyDrop);
            if(pressed(edge,SWAP))click(o.keyTogglePerspective);
            if(pressed(edge,CHAT))click(o.keyChat);
            o.keyPlayerList.setDown(down(state,GLFW.GLFW_GAMEPAD_BUTTON_BACK));
            if(pressed(edge,PREVIOUS)||pressed(edge,NEXT)){
                int slot=GamepadInput.wrapSlot(c.player.getInventory().getSelectedSlot(),(pressed(edge,NEXT)?1:0)-(pressed(edge,PREVIOUS)?1:0));
                click(o.keyHotbarSlots[slot]);
            }
            if(pressed(edge,PAUSE)){clearKeys(c);c.pauseGame(false);return;}
            c.player.turn(settings.look(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_X),false),settings.look(state.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y),true));
        }
    }
    private static void key(Screen screen,int key,int mods){
        var event=new KeyEvent(key,0,mods);
        screen.keyPressed(event);
        screen.keyReleased(event);
    }
    private void gui(Minecraft c,int edge){
        Screen screen=c.screen;
        if(pressed(edge,BACK)||pressed(edge,INVENTORY)||pressed(edge,PAUSE)){screen.onClose();return;}
        int dx=(pressed(edge,NAV_RIGHT)?1:0)-(pressed(edge,NAV_LEFT)?1:0);
        int dy=(pressed(edge,NAV_DOWN)?1:0)-(pressed(edge,NAV_UP)?1:0);
        if(dx!=0)dy=0;
        if(supportsSlots(screen)){
            var container=(AbstractContainerScreen<?>)screen;
            var menu=container.getMenu();
            // Avoid allocating the navigation list every tick when selection is unchanged.
            boolean valid=false;
            for(var slot:menu.slots)if(slot.index==selectedSlot&&slot.isActive()&&!slot.isFake()){valid=true;break;}
            if(!valid||dx!=0||dy!=0){
                var cells=menu.slots.stream().filter(s->s.isActive()&&!s.isFake()).map(s->new SlotNavigation.Cell(s.index,s.x,s.y)).toList();
                selectedSlot=SlotNavigation.move(cells,selectedSlot,dx,dy);
            }
            if(selectedSlot<0||c.gameMode==null||c.player.containerMenu!=menu)return;
            if(pressed(edge,QUICK_MOVE))c.gameMode.handleContainerInput(menu.containerId,selectedSlot,0,ContainerInput.QUICK_MOVE,c.player);
            else if(pressed(edge,CONFIRM))c.gameMode.handleContainerInput(menu.containerId,selectedSlot,0,ContainerInput.PICKUP,c.player);
            else if(pressed(edge,USE))c.gameMode.handleContainerInput(menu.containerId,selectedSlot,1,ContainerInput.PICKUP,c.player);
            return;
        }
        if(dx!=0||dy!=0)key(screen,dx<0?GLFW.GLFW_KEY_LEFT:dx>0?GLFW.GLFW_KEY_RIGHT:dy<0?GLFW.GLFW_KEY_UP:GLFW.GLFW_KEY_DOWN,0);
        else if(pressed(edge,PREVIOUS)||pressed(edge,NEXT))key(screen,GLFW.GLFW_KEY_TAB,pressed(edge,PREVIOUS)?GLFW.GLFW_MOD_SHIFT:0);
        else if(pressed(edge,CONFIRM))key(screen,GLFW.GLFW_KEY_ENTER,0);
    }
}
