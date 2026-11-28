package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

final class CoopHelpScreen extends Screen{
    private final Screen parent;
    CoopHelpScreen(Screen parent){super(Component.translatable("minecraft_together.hub_help"));this.parent=parent;}
    @Override protected void init(){int w=Math.min(200,width-12);addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds((width-w)/2,height-24,w,20).build());}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        g.centeredText(font,title,width/2,8,0xFFFFFFFF);
        int line=24;
        for(int i=1;i<=7;i++){
            String s=Component.translatable("minecraft_together.help_"+i).getString();
            while(!s.isEmpty()&&line<height-30){
                String part=font.plainSubstrByWidth(s,Math.max(20,width-16));
                if(part.isEmpty())break;
                g.centeredText(font,Component.literal(part),width/2,line,0xFFDDDDDD);
                line+=11;s=s.substring(part.length()).stripLeading();
            }
        }
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
