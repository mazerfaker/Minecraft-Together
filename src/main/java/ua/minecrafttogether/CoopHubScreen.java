package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Entry point for the existing co-op functions; no launcher-specific assumptions. */
final class CoopHubScreen extends Screen {
    private final Screen parent;
    private final Runnable action,display,controller,performance;
    private final String actionKey,statusKey;
    private final boolean actionEnabled,displayEnabled;
    CoopHubScreen(Screen parent,String statusKey,String actionKey,boolean actionEnabled,Runnable action,boolean displayEnabled,Runnable display,Runnable controller,Runnable performance){
        super(Component.literal("Minecraft Together"));
        this.parent=parent;this.statusKey=statusKey;this.actionKey=actionKey;this.actionEnabled=actionEnabled;this.action=action;this.displayEnabled=displayEnabled;this.display=display;this.controller=controller;this.performance=performance;
    }
    private Component tr(String key){return Component.translatable("minecraft_together."+key);}
    @Override protected void init(){
        int w=Math.min(260,width-12),x=(width-w)/2,y=Math.max(32,(height-134)/2);
        addRenderableWidget(Button.builder(tr(actionKey),b->action.run()).bounds(x,y,w,20).build()).active=actionEnabled;
        addRenderableWidget(Button.builder(tr("display_title"),b->display.run()).bounds(x,y+22,w,20).build()).active=displayEnabled;
        addRenderableWidget(Button.builder(tr("pad_settings"),b->controller.run()).bounds(x,y+44,w,20).build());
        addRenderableWidget(Button.builder(tr("perf_title"),b->performance.run()).bounds(x,y+66,w,20).build());
        addRenderableWidget(Button.builder(tr("hub_help"),b->minecraft.setScreen(new CoopHelpScreen(this))).bounds(x,y+88,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(x,y+110,w,20).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        int top=Math.max(32,(height-134)/2);
        g.centeredText(font,title,width/2,top-26,0xFFFFFFFF);
        g.centeredText(font,tr(statusKey),width/2,top-13,0xFFAADD99);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
