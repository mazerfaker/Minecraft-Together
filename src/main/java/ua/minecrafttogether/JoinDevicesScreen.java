package ua.minecrafttogether;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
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
    private ButtonWidget play,swap;
    JoinDevicesScreen(Screen parent,Consumer<InputAssignment> launch){
        super(Text.translatable("minecraft_together.join_title"));
        this.parent=parent;this.launch=launch;
    }
    private Text tr(String key,Object... args){return Text.translatable("minecraft_together."+key,args);}
    @Override protected void init(){
        int w=Math.max(70,Math.min(250,width-12)),x=(width-w)/2,y=Math.max(80,Math.min(height/2+12,height-90));
        play=addDrawableChild(ButtonWidget.builder(tr("join_play"),b->confirm()).dimensions(x,y,w,20).build());
        swap=addDrawableChild(ButtonWidget.builder(tr("join_swap"),b->{devices=devices.swap();update();}).dimensions(x,y+22,w,20).build());
        addDrawableChild(ButtonWidget.builder(tr("join_reset"),b->{devices=InputAssignment.empty();update();}).dimensions(x,y+44,w,20).build());
        addDrawableChild(ButtonWidget.builder(Text.translatable("gui.cancel"),b->close()).dimensions(x,y+66,w,20).build());
        update();
    }
    private boolean available(int id){return id==InputAssignment.KEYBOARD||(id>=0&&GLFW.glfwJoystickIsGamepad(id));}
    private void update(){
        valid=devices.ready()&&available(devices.first())&&available(devices.second());
        if(play!=null)play.active=valid;
        if(swap!=null)swap.active=devices.ready();
    }
    private void confirm(){update();if(valid){var result=devices;close();launch.accept(result);}}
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
    @Override public boolean keyPressed(int keyCode,int scanCode,int modifiers){
        if(keyCode==GLFW.GLFW_KEY_ENTER||keyCode==GLFW.GLFW_KEY_KP_ENTER){
            if(valid&& (devices.first()==InputAssignment.KEYBOARD||devices.second()==InputAssignment.KEYBOARD))confirm();
            else {devices=devices.join(InputAssignment.KEYBOARD);update();}
            return true;
        }
        return super.keyPressed(keyCode,scanCode,modifiers);
    }
    private Text name(int id){
        if(id==InputAssignment.EMPTY)return tr("join_wait");
        if(id==InputAssignment.KEYBOARD)return tr("join_keyboard");
        String name=GLFW.glfwGetGamepadName(id);
        return name==null?tr("join_missing"):Text.literal(name+" #"+(id+1));
    }
    @Override public void render(DrawContext context,int mouseX,int mouseY,float delta){
        super.render(context,mouseX,mouseY,delta);
        int y=Math.max(4,Math.min(height/2-65,height-166)),half=width/2;
        context.drawCenteredTextWithShadow(textRenderer,title,half,y,0xFFFFFF);
        context.drawCenteredTextWithShadow(textRenderer,tr("join_hint"),half,y+14,0xDDDDDD);
        for(int i=0;i<2;i++){
            int id=i==0?devices.first():devices.second(),cx=(i==0?width/4:3*width/4),color=id==InputAssignment.EMPTY?0xAAAAAA:available(id)?0xAAFF88:0xFF5555;
            context.drawCenteredTextWithShadow(textRenderer,tr("join_player",i+1),cx,y+32,0xFFFFFF);
            String label=textRenderer.trimToWidth(name(id).getString(),Math.max(30,half-8));
            context.drawCenteredTextWithShadow(textRenderer,Text.literal(label),cx,y+45,color);
            context.drawCenteredTextWithShadow(textRenderer,tr(id==InputAssignment.EMPTY?"join_wait":available(id)?"join_ready":"join_missing"),cx,y+57,color);
        }
    }
    @Override public boolean shouldPause(){return false;}
    @Override public void close(){if(client!=null)client.setScreen(parent);}
}
