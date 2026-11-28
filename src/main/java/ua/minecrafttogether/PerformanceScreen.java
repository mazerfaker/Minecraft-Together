package ua.minecrafttogether;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import java.util.function.Function;

final class PerformanceScreen extends Screen {
    private final Screen parent;
    private final PerformanceManager manager;
    private final Function<PerformancePreset,Boolean> save;
    private PerformancePreset draft;
    private boolean error;
    private long nextMemory;
    private String heap="";
    PerformanceScreen(Screen parent,PerformanceManager manager,Function<PerformancePreset,Boolean> save){
        super(Component.translatable("minecraft_together.perf_title"));this.parent=parent;this.manager=manager;this.save=save;draft=manager.preset();
    }
    private Component tr(String key,Object... args){return Component.translatable("minecraft_together."+key,args);}
    private Component label(){return tr("perf_preset",tr("perf_"+draft.name().toLowerCase(java.util.Locale.ROOT)));}
    @Override protected void init(){
        int w=Math.min(280,width-16),x=(width-w)/2,y=Math.max(80,(height+20)/2);
        addRenderableWidget(Button.builder(label(),b->{draft=draft.next();b.setMessage(label());}).bounds(x,y,w,20).build());
        addRenderableWidget(Button.builder(tr("save_display"),b->{if(save.apply(draft))onClose();else error=true;}).bounds(x,y+22,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds(x,y+44,w,20).build());
    }
    @Override public void tick(){
        long now=System.nanoTime();if(now<nextMemory)return;nextMemory=now+1_000_000_000L;
        var rt=Runtime.getRuntime();heap=((rt.totalMemory()-rt.freeMemory())/1048576)+" / "+(rt.maxMemory()/1048576)+" MiB";
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        int top=Math.max(4,(height-140)/2-8);
        var s=manager.stats();
        g.centeredText(font,title,width/2,top,0xFFFFFFFF);
        g.centeredText(font,s.count()==0?tr("perf_no_samples"):Component.literal(String.format(java.util.Locale.ROOT,"%.1f FPS | %.1f ms | P95 %.1f ms",s.fps(),s.averageMs(),s.p95Ms())),width/2,top+16,0xFF9DE681);
        g.centeredText(font,tr("perf_heap",heap),width/2,top+30,0xFFDDDDDD);
        g.centeredText(font,draft==PerformancePreset.OFF?tr("perf_original"):tr("perf_caps",draft.fps,draft.chunks),width/2,top+44,0xFFDDDDDD);
        if(error)g.centeredText(font,tr("display_save_failed"),width/2,height-10,0xFFFF7777);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
