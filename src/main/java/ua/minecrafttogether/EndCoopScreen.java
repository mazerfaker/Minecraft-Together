package ua.minecrafttogether;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
final class EndCoopScreen extends Screen {
    private final Screen parent;
    private final Runnable end;
    EndCoopScreen(Screen parent,Runnable end){super(Component.translatable("minecraft_together.end_title"));this.parent=parent;this.end=end;}
    @Override protected void init(){
        int w=Math.min(220,width-12);
        addRenderableWidget(Button.builder(Component.translatable("minecraft_together.end_confirm"),b->{onClose();end.run();}).bounds((width-w)/2,height/2+8,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"),b->onClose()).bounds((width-w)/2,height/2+32,w,20).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float d){
        super.extractRenderState(g,x,y,d);
        g.centeredText(font,title,width/2,height/2-32,0xFFFFFFFF);
        g.centeredText(font,Component.translatable("minecraft_together.end_hint"),width/2,height/2-16,0xFFDDDDDD);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
