package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Explicit live diagnostic overlay; the original world is not resized or swapped. */
final class GuestPreviewScreen extends Screen {
    private final Screen parent;
    private final java.util.function.Supplier<GuestLiveSession.View> source;
    private boolean vertical=true;
    GuestPreviewScreen(Screen parent,java.util.function.Supplier<GuestLiveSession.View> source){
        super(Component.translatable("minecraft_together.preview_title"));this.parent=parent;this.source=source;
    }
    private Component tr(String k){return Component.translatable("minecraft_together."+k);}
    @Override protected void init(){
        int w=Math.min(150,Math.max(1,(width-12)/2));
        addRenderableWidget(Button.builder(tr("preview_layout"),b->vertical=!vertical).bounds(4,4,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(w+8,4,w,20).build());
    }
    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float delta){}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        var view=source.get();
        if(view==null){super.extractRenderState(g,x,y,delta);return;}
        var capture=view.frame();
        int top=30;
        if(width>12&&height>top+12){
            var screen=new ViewportManager.Rect(0,top,width,height-top);
            var area=ViewportManager.calculate(screen,vertical?ViewportManager.Layout.VERTICAL:ViewportManager.Layout.HORIZONTAL,2,2);
            var frame=vertical?capture.vertical():capture.horizontal();
            g.fill(area.x(),area.y(),area.x()+area.width(),area.y()+area.height(),0xFF151A20);
            int contentHeight=Math.max(1,area.height()-26);
            double scale=Math.min((double)area.width()/frame.width(),(double)contentHeight/frame.height());
            int w=Math.max(1,(int)(frame.width()*scale)),h=Math.max(1,(int)(frame.height()*scale));
            int ox=area.x()+(area.width()-w)/2,oy=area.y()+13+(contentHeight-h)/2;
            for(int j=0;j<frame.height();j++){
                int y0=oy+j*h/frame.height(),y1=oy+(j+1)*h/frame.height();
                if(y0==y1)continue;
                for(int i=0;i<frame.width();i++){
                    int x0=ox+i*w/frame.width(),x1=ox+(i+1)*w/frame.width();
                    if(x0!=x1)g.fill(x0,y0,x1,y1,frame.pixel(i,j));
                }
            }
            g.centeredText(font,tr("preview_p2"),area.x()+area.width()/2,area.y()+3,0xFFFFFFFF);
            g.centeredText(font,tr("preview_live"),area.x()+area.width()/2,area.y()+area.height()-11,0xFFE6D58C);
        }
        g.centeredText(font,tr("preview_title"),width/2,27,0xFFFFFFFF);
        super.extractRenderState(g,x,y,delta);
    }
    @Override public void tick(){super.tick();if(source.get()==null)onClose();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
