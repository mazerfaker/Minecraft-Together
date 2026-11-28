package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;
import org.lwjgl.system.MemoryStack;
import java.util.function.Consumer;

final class JoinDevicesScreen extends Screen {
    private final Screen parent;
    private final Consumer<InputAssignment> launch;
    private InputAssignment devices=InputAssignment.empty();
    private final boolean[] held=new boolean[16];
    private final boolean[] confirmHeld=new boolean[16],swapHeld=new boolean[16];
    private boolean armed,valid;
    private Button play,swap;
    JoinDevicesScreen(Screen parent,Consumer<InputAssignment> launch){
        super(Component.translatable("minecraft_together.join_title"));
        this.parent=parent;this.launch=launch;
    }
    private Component tr(String key,Object... args){return Component.translatable("minecraft_together."+key,args);}
    @Override protected void init(){
        int w=Math.max(70,Math.min(290,width-12)),x=(width-w)/2,y=buttonY();
        play=addRenderableWidget(Button.builder(tr("join_play"),b->confirm()).bounds(x,y,w,20).build());
        swap=addRenderableWidget(Button.builder(tr("join_swap"),b->{devices=devices.swap();update();}).bounds(x,y+22,w,20).build());
        addRenderableWidget(Button.builder(tr("join_reset"),b->{devices=InputAssignment.empty();update();}).bounds(x,y+44,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+66,w,20).build());
        update();
    }
    private int buttonY(){return Math.max(52,Math.min(height/2+25,height-88));}
    private boolean available(int id){return id==InputAssignment.KEYBOARD||(id>=0&&GLFW.glfwJoystickIsGamepad(id));}
    private void update(){
        devices=devices.retain(this::available);
        valid=devices.ready();
        if(play!=null)play.active=valid;
        if(swap!=null)swap.active=devices.ready();
    }
    private void confirm(){update();if(valid){var result=devices;onClose();launch.accept(result);}}
    @Override public void tick(){
        try(MemoryStack stack=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(stack);
            for(int id=0;id<16;id++){
                boolean connected=GLFW.glfwJoystickIsGamepad(id)&&GLFW.glfwGetGamepadState(id,state);
                boolean down=connected&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS;
                boolean ok=connected&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_A)==GLFW.GLFW_PRESS;
                boolean change=connected&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER)==GLFW.GLFW_PRESS;
                if(armed&&down&&!held[id]){
                    if(valid&&(id==devices.first()||id==devices.second())){confirm();return;}
                    devices=devices.join(id);update();
                }
                boolean assigned=id==devices.first()||id==devices.second();
                if(armed&&assigned&&valid&&ok&&!confirmHeld[id]){confirm();return;}
                if(armed&&assigned&&valid&&change&&!swapHeld[id]){devices=devices.swap();update();}
                held[id]=down;confirmHeld[id]=ok;swapHeld[id]=change;
            }
        }
        armed=true;update();
    }
    @Override public boolean keyPressed(net.minecraft.client.input.KeyEvent event){
        int keyCode=event.key();
        if(keyCode==GLFW.GLFW_KEY_ENTER||keyCode==GLFW.GLFW_KEY_KP_ENTER){
            if(valid&& (devices.first()==InputAssignment.KEYBOARD||devices.second()==InputAssignment.KEYBOARD))confirm();
            else {devices=devices.join(InputAssignment.KEYBOARD);update();}
            return true;
        }
        return super.keyPressed(event);
    }
    private Component name(int id){
        if(id==InputAssignment.EMPTY)return tr("join_wait");
        if(id==InputAssignment.KEYBOARD)return tr("join_keyboard");
        String name=GLFW.glfwGetGamepadName(id);
        return name==null?tr("join_missing"):Component.literal(name+" #"+(id+1));
    }
    private void glyph(GuiGraphicsExtractor g,int x,int y,int device,int color){
        if(device==InputAssignment.KEYBOARD){
            g.fill(x-18,y,x+8,y+15,color);g.fill(x-16,y+2,x+6,y+13,0xFF202620);
            for(int row=0;row<2;row++)for(int col=0;col<5;col++)g.fill(x-14+col*4,y+4+row*4,x-11+col*4,y+7+row*4,color);
            g.fill(x+12,y,x+21,y+15,color);g.fill(x+15,y+2,x+18,y+7,0xFF202620);
        }else{
            g.fill(x-19,y+3,x+19,y+13,color);g.fill(x-15,y,x+15,y+16,color);
            g.fill(x-12,y+4,x-4,y+12,0xFF202620);g.fill(x-9,y+2,x-7,y+14,color);
            g.fill(x+7,y+3,x+11,y+7,0xFF202620);g.fill(x+12,y+8,x+16,y+12,0xFF202620);
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float delta){
        super.extractRenderState(g,mouseX,mouseY,delta);
        int bottom=buttonY()-5,top=Math.max(24,bottom-78),half=width/2;
        g.centeredText(font,title,half,Math.max(2,top-24),0xFFFFFFFF);
        g.centeredText(font,tr("join_hint"),half,Math.max(12,top-12),0xFFDDDDDD);
        for(int i=0;i<2;i++){
            int id=i==0?devices.first():devices.second(),cx=i==0?width/4:3*width/4;
            int w=Math.max(28,Math.min(154,half-12)),left=cx-w/2,color=id==InputAssignment.EMPTY?0xFF8C9690:0xFF9DE681;
            g.fill(left,top,left+w,bottom,0xEC19221D);
            g.fill(left,top,left+w,top+2,color);
            g.centeredText(font,tr("join_player",i+1),cx,top+6,0xFFFFFFFF);
            if(bottom-top>=65)glyph(g,cx,top+19,id,color);
            String label=font.plainSubstrByWidth(name(id).getString(),Math.max(18,w-8));
            g.centeredText(font,Component.literal(label),cx,bottom-24,color);
            g.centeredText(font,tr(id==InputAssignment.EMPTY?"join_wait":"join_ready"),cx,bottom-12,color);
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
