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
    private boolean armed,valid;
    private Button play,swap;
    JoinDevicesScreen(Screen parent,Consumer<InputAssignment> launch){
        super(Component.translatable("minecraft_together.join_title"));
        this.parent=parent;this.launch=launch;
    }
    private Component tr(String key,Object... args){return Component.translatable("minecraft_together."+key,args);}
    @Override protected void init(){
        int w=Math.max(70,Math.min(250,width-12)),x=(width-w)/2,y=Math.max(80,Math.min(height/2+12,height-90));
        play=addRenderableWidget(Button.builder(tr("join_play"),b->confirm()).bounds(x,y,w,20).build());
        swap=addRenderableWidget(Button.builder(tr("join_swap"),b->{devices=devices.swap();update();}).bounds(x,y+22,w,20).build());
        addRenderableWidget(Button.builder(tr("join_reset"),b->{devices=InputAssignment.empty();update();}).bounds(x,y+44,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+66,w,20).build());
        update();
    }
    private boolean available(int id){return id==InputAssignment.KEYBOARD||(id>=0&&GLFW.glfwJoystickIsGamepad(id));}
    private void update(){
        valid=devices.ready()&&available(devices.first())&&available(devices.second());
        if(play!=null)play.active=valid;
        if(swap!=null)swap.active=devices.ready();
    }
    private void confirm(){update();if(valid){var result=devices;onClose();launch.accept(result);}}
    @Override public void tick(){
        try(MemoryStack stack=MemoryStack.stackPush()){
            var state=GLFWGamepadState.malloc(stack);
            for(int id=0;id<16;id++){
                boolean down=GLFW.glfwJoystickIsGamepad(id)&&GLFW.glfwGetGamepadState(id,state)&&state.buttons(GLFW.GLFW_GAMEPAD_BUTTON_START)==GLFW.GLFW_PRESS;
                if(armed&&down&&!held[id]){
                    if(valid&&(id==devices.first()||id==devices.second())){confirm();return;}
                    devices=devices.join(id);update();
                }
                held[id]=down;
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
    @Override public void extractRenderState(GuiGraphicsExtractor context,int mouseX,int mouseY,float delta){
        super.extractRenderState(context,mouseX,mouseY,delta);
        int y=Math.max(4,Math.min(height/2-65,height-166)),half=width/2;
        context.centeredText(font,title,half,y,0xFFFFFFFF);
        context.centeredText(font,tr("join_hint"),half,y+14,0xFFDDDDDD);
        for(int i=0;i<2;i++){
            int id=i==0?devices.first():devices.second(),cx=(i==0?width/4:3*width/4),color=id==InputAssignment.EMPTY?0xFFAAAAAA:available(id)?0xFFAAFF88:0xFFFF5555;
            context.centeredText(font,tr("join_player",i+1),cx,y+32,0xFFFFFFFF);
            String label=font.plainSubstrByWidth(name(id).getString(),Math.max(30,half-8));
            context.centeredText(font,Component.literal(label),cx,y+45,color);
            context.centeredText(font,tr(id==InputAssignment.EMPTY?"join_wait":available(id)?"join_ready":"join_missing"),cx,y+57,color);
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
