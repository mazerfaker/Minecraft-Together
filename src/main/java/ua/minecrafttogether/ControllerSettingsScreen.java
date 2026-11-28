package ua.minecrafttogether;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.function.Function;

final class ControllerSettingsScreen extends Screen {
    private final Screen parent;
    private final Function<ControllerSettings,Boolean> save;
    private ControllerSettings draft;
    private Button sensitivity,deadZone,invert;
    private boolean error;
    ControllerSettingsScreen(Screen parent,ControllerSettings initial,Function<ControllerSettings,Boolean> save){
        super(Component.translatable("minecraft_together.pad_settings"));this.parent=parent;this.draft=initial;this.save=save;
    }
    private Component tr(String key,Object... args){return Component.translatable("minecraft_together."+key,args);}
    private void refresh(){
        sensitivity.setMessage(tr("pad_sensitivity",draft.sensitivity()));
        deadZone.setMessage(tr("pad_deadzone",draft.deadZone()));
        invert.setMessage(tr("pad_invert",tr(draft.invertY()?"pad_on":"pad_off")));
    }
    @Override protected void init(){
        int w=Math.min(260,width-12),x=(width-w)/2,y=Math.max(22,(height-126)/2);
        sensitivity=addRenderableWidget(Button.builder(Component.empty(),b->{draft=draft.nextSensitivity();refresh();}).bounds(x,y,w,20).build());
        deadZone=addRenderableWidget(Button.builder(Component.empty(),b->{draft=draft.nextDeadZone();refresh();}).bounds(x,y+22,w,20).build());
        invert=addRenderableWidget(Button.builder(Component.empty(),b->{draft=draft.toggleY();refresh();}).bounds(x,y+44,w,20).build());
        addRenderableWidget(Button.builder(tr("pad_reset"),b->{draft=ControllerSettings.defaults();refresh();}).bounds(x,y+66,w,20).build());
        addRenderableWidget(Button.builder(tr("save_display"),b->{if(save.apply(draft))onClose();else error=true;}).bounds(x,y+88,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+110,w,20).build());
        refresh();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        g.centeredText(font,title,width/2,Math.max(4,(height-126)/2-15),0xFFFFFFFF);
        if(error)g.centeredText(font,tr("display_save_failed"),width/2,height-10,0xFFFF7777);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
