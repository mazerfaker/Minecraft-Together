package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.List;
import java.util.function.Function;
import static ua.minecrafttogether.ViewportManager.Layout;

final class DisplaySettingsScreen extends Screen {
    private final Screen parent;
    private final List<String> displays;
    private final Function<DisplaySettings,Boolean> save;
    private DisplaySettings draft;
    private boolean error;
    DisplaySettingsScreen(Screen parent,DisplaySettings initial,List<String> displays,Function<DisplaySettings,Boolean> save){
        super(Component.translatable("minecraft_together.display_title"));
        this.parent=parent;this.draft=initial;this.displays=List.copyOf(displays);this.save=save;
    }
    private Component tr(String key,Object... args){return Component.translatable("minecraft_together."+key,args);}
    private String display(int i){return i<displays.size()?displays.get(i):Integer.toString(i)+" (?)";}
    private Component mode(){return tr("display_mode",tr("layout_"+draft.layout().name().toLowerCase(java.util.Locale.ROOT)));}
    @Override protected void init(){
        int w=Math.max(60,Math.min(300,width-16)), x=(width-w)/2;
        int y=Math.max(22,(height-142)/2);
        addRenderableWidget(Button.builder(mode(),b->{
            Layout n=draft.layout().next();
            if(n==Layout.SINGLE || (n==Layout.DUAL_MONITOR && displays.size()<2)) n=Layout.HORIZONTAL;
            draft=draft.withLayout(n);b.setMessage(mode());
        }).bounds(x,y,w,20).build());
        var first=addRenderableWidget(Button.builder(tr("monitor_p1",display(draft.first())),b->{draft=draft.nextMonitor(true,displays.size());refresh();}).bounds(x,y+23,w,20).build());
        var second=addRenderableWidget(Button.builder(tr("monitor_p2",display(draft.second())),b->{draft=draft.nextMonitor(false,displays.size());refresh();}).bounds(x,y+46,w,20).build());
        var swap=addRenderableWidget(Button.builder(tr("swap_monitors"),b->{draft=draft.swap();refresh();}).bounds(x,y+69,w,20).build());
        first.active=second.active=swap.active=displays.size()>=2;
        addRenderableWidget(Button.builder(tr("save_display"),b->{if(save.apply(draft))onClose();else error=true;}).bounds(x,y+92,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+115,w,20).build());
    }
    private void refresh(){clearWidgets();init();}
    @Override public void extractRenderState(GuiGraphicsExtractor context,int mouseX,int mouseY,float delta){
        super.extractRenderState(context,mouseX,mouseY,delta);
        context.centeredText(font,title,width/2,Math.max(5,(height-142)/2-13),0xFFFFFFFF);
        if(error) context.centeredText(font,tr("display_save_failed"),width/2,height-10,0xFFFF5555);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
