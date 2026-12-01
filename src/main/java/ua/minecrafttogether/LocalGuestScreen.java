package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.function.Predicate;

/** Alpha local guest setup, admission controls and split-screen entry. */
final class LocalGuestScreen extends Screen {
    private final Screen parent;
    private final String initial,host;
    private final Predicate<String> save;
    private final Runnable probe;
    private final java.util.function.Supplier<String> probeStatus;
    private final Runnable connectionProbe;
    private final java.util.function.Supplier<String> connectionStatus;
    private final java.util.function.BooleanSupplier previewReady;
    private final Runnable openPreview;
    private Button previewButton;
    private EditBox name;
    private String status="local_guest_pending";
    LocalGuestScreen(Screen parent,String initial,String host,Predicate<String> save,Runnable probe,java.util.function.Supplier<String> probeStatus,Runnable connectionProbe,java.util.function.Supplier<String> connectionStatus,java.util.function.BooleanSupplier previewReady,Runnable openPreview){
        super(Component.translatable("minecraft_together.local_guest_title"));
        this.parent=parent;this.initial=initial;this.host=host;this.save=save;this.probe=probe;this.probeStatus=probeStatus;this.connectionProbe=connectionProbe;this.connectionStatus=connectionStatus;this.previewReady=previewReady;this.openPreview=openPreview;
    }
    private Component tr(String key){return Component.translatable("minecraft_together."+key);}
    @Override protected void init(){
        int w=Math.min(280,width-12),x=(width-w)/2,y=Math.max(28,(height-199)/2);
        String old=name==null?initial:name.getValue();
        name=addRenderableWidget(new EditBox(font,x,y,w,20,tr("local_guest_name")));
        name.setMaxLength(16);name.setValue(old);setInitialFocus(name);
        addRenderableWidget(Button.builder(tr("local_guest_save"),b->{
            String value=name.getValue();
            if(!LocalGuestProfile.validName(value)||value.equalsIgnoreCase(host)){status="local_guest_invalid";return;}
            status=save.test(value)?"local_guest_saved":"local_guest_failed";
        }).bounds(x,y+25,w,20).build());
        addRenderableWidget(Button.builder(tr("local_probe_button"),b->probe.run()).bounds(x,y+47,w,20).build());
        addRenderableWidget(Button.builder(tr("local_connection_button"),b->connectionProbe.run()).bounds(x,y+69,w,20).build());
        previewButton=addRenderableWidget(Button.builder(tr("preview_button"),b->openPreview.run()).bounds(x,y+91,w,20).build());
        previewButton.active=previewReady.getAsBoolean();
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(x,y+113,w,20).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        int top=Math.max(28,(height-199)/2);
        g.centeredText(font,title,width/2,top-28,0xFFFFFFFF);
        g.centeredText(font,tr("local_guest_name"),width/2,top-12,0xFFDDDDDD);
        g.centeredText(font,tr(status),width/2,top+140,status.equals("local_guest_invalid")||status.equals("local_guest_failed")?0xFFFF8888:0xFFDDDDDD);
        g.centeredText(font,tr("local_guest_no_auth"),width/2,top+152,0xFFAAAAAA);
        g.centeredText(font,tr(probeStatus.get()),width/2,top+164,0xFFE6D58C);
        g.centeredText(font,tr(connectionStatus.get()),width/2,top+176,0xFFE6D58C);
    }
    @Override public void tick(){super.tick();if(previewButton!=null)previewButton.active=previewReady.getAsBoolean();}
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
