package ua.minecrafttogether;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
final class GuestStatusScreen extends Screen{
    private final Screen parent;
    GuestStatusScreen(Screen parent,String key){super(Component.translatable("minecraft_together."+key));this.parent=parent;}
    @Override protected void init(){addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(width/2-80,height/2+15,160,20).build());}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){super.extractRenderState(g,x,y,delta);g.centeredText(font,title,width/2,height/2-12,0xFFFFFFFF);}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
