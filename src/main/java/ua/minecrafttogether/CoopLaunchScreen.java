package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;

/** Separate consent step before exposing a vanilla LAN world. */
final class CoopLaunchScreen extends Screen {
    private final Screen parent;
    private final Path commandFile;
    private final boolean alreadyPublished;
    private final Consumer<Boolean> start;
    private final InputAssignment devices;
    private final GamepadInput padEdges=new GamepadInput();
    private Button permit,auto,manual,cancel;
    private int padFocus=-1;
    private EditBox executable,args;
    private boolean consent;
    private String error="";
    CoopLaunchScreen(Screen parent,Path commandFile,boolean alreadyPublished,InputAssignment devices,Consumer<Boolean> start){
        super(Component.translatable("minecraft_together.launch_setup"));
        this.parent=parent;this.commandFile=commandFile;this.alreadyPublished=alreadyPublished;this.devices=devices;this.start=start;consent=alreadyPublished;
    }
    private Component tr(String key){return Component.translatable("minecraft_together."+key);}
    private Component consentText(){return tr(consent?"lan_consent_yes":"lan_consent_no");}
    @Override protected void init(){
        int w=Math.max(70,Math.min(330,width-16)),x=(width-w)/2,y=Math.max(32,(height-160)/2);
        String oldExe=executable==null?"":executable.getValue(),oldArgs=args==null?"":args.getValue();
        if(executable==null)try{List<String> command=LocalSessionManager.readCommand(commandFile);oldExe=command.getFirst();oldArgs=String.join("|",command.subList(1,command.size()));}catch(Exception ignored){}
        executable=addRenderableWidget(new EditBox(font,x,y,w,20,tr("launcher_path")));
        executable.setMaxLength(2048);executable.setValue(oldExe);
        args=addRenderableWidget(new EditBox(font,x,y+34,w,20,tr("launcher_args")));
        args.setMaxLength(8192);args.setValue(oldArgs);
        permit=addRenderableWidget(Button.builder(consentText(),b->{consent=!consent;b.setMessage(consentText());}).bounds(x,y+60,w,20).build());
        permit.active=!alreadyPublished;
        auto=addRenderableWidget(Button.builder(tr("launch_auto"),b->go(false)).bounds(x,y+83,w,20).build());
        manual=addRenderableWidget(Button.builder(tr("launch_manual"),b->go(true)).bounds(x,y+106,w,20).build());
        cancel=addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+129,w,20).build());
    }
    @Override public void tick(){
        int id=devices.first()>=0?devices.first():devices.second();
        if(id<0||!org.lwjgl.glfw.GLFW.glfwJoystickIsGamepad(id)){padEdges.reset();return;}
        try(var stack=org.lwjgl.system.MemoryStack.stackPush()){
            var state=org.lwjgl.glfw.GLFWGamepadState.malloc(stack);
            if(!org.lwjgl.glfw.GLFW.glfwGetGamepadState(id,state)){padEdges.reset();return;}
            int mask=0;
            for(int b:new int[]{0,1,11,13})if(state.buttons(b)==1)mask|=1<<b;
            int edge=padEdges.update(mask);
            Button[] buttons={permit,auto,manual,cancel};
            if((edge&(1<<1))!=0){onClose();return;}
            if((edge&((1<<11)|(1<<13)))!=0){
                int delta=(edge&(1<<11))!=0?-1:1;
                if(padFocus<0)padFocus=delta>0?0:3;
                else padFocus=Math.floorMod(padFocus+delta,4);
                if(!buttons[padFocus].active)padFocus=Math.floorMod(padFocus+delta,4);
                setFocused(buttons[padFocus]);
            }
            if((edge&1)!=0){
                if(padFocus<0){padFocus=permit.active?0:1;setFocused(buttons[padFocus]);}
                else if(buttons[padFocus].active){
                    var event=new net.minecraft.client.input.KeyEvent(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER,0,0);
                    buttons[padFocus].keyPressed(event);
                }
            }
        }
    }
    private void go(boolean manual){
        if(!consent){error="lan_consent_required";return;}
        if(!manual)try{LauncherSettings.save(commandFile,LauncherSettings.parse(executable.getValue(),args.getValue()));}
        catch(Exception e){error="launcher_invalid";return;}
        onClose();start.accept(manual);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float delta){
        super.extractRenderState(g,mx,my,delta);
        int y=Math.max(32,(height-160)/2);
        g.centeredText(font,title,width/2,Math.max(3,y-29),0xFFFFFFFF);
        g.centeredText(font,tr("launcher_path"),width/2,y-11,0xFFDDDDDD);
        g.centeredText(font,tr("launcher_args"),width/2,y+23,0xFFDDDDDD);
        if(!error.isEmpty())g.centeredText(font,tr(error),width/2,Math.min(height-10,y+151),0xFFFF7777);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
