package ua.minecrafttogether;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import java.util.function.Predicate;

/** Setup only: the second gameplay context is not yet implemented. */
final class LocalGuestScreen extends Screen {
    private final Screen parent;
    private final String initial,host;
    private final Predicate<String> save;
    private final Runnable probe;
    private final java.util.function.Supplier<String> probeStatus;
    private EditBox name;
    private String status="local_guest_pending";
    LocalGuestScreen(Screen parent,String initial,String host,Predicate<String> save,Runnable probe,java.util.function.Supplier<String> probeStatus){
        super(Component.translatable("minecraft_together.local_guest_title"));
        this.parent=parent;this.initial=initial;this.host=host;this.save=save;this.probe=probe;this.probeStatus=probeStatus;
    }
    private Component tr(String key){return Component.translatable("minecraft_together."+key);}
    @Override protected void init(){
        int w=Math.min(260,width-12),x=(width-w)/2,y=Math.max(34,(height-146)/2);
        String old=name==null?initial:name.getValue();
        name=addRenderableWidget(new EditBox(font,x,y,w,20,tr("local_guest_name")));
        name.setMaxLength(16);name.setValue(old);setInitialFocus(name);
        addRenderableWidget(Button.builder(tr("local_guest_save"),b->{
            String value=name.getValue();
            if(!LocalGuestProfile.validName(value)||value.equalsIgnoreCase(host)){status="local_guest_invalid";return;}
            status=save.test(value)?"local_guest_saved":"local_guest_failed";
        }).bounds(x,y+25,w,20).build());
        addRenderableWidget(Button.builder(tr("local_probe_button"),b->probe.run()).bounds(x,y+47,w,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.back"),b->onClose()).bounds(x,y+69,w,20).build());
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float delta){
        super.extractRenderState(g,x,y,delta);
        int top=Math.max(34,(height-146)/2);
        g.centeredText(font,title,width/2,top-28,0xFFFFFFFF);
        g.centeredText(font,tr("local_guest_name"),width/2,top-12,0xFFDDDDDD);
        g.centeredText(font,tr(status),width/2,top+96,status.equals("local_guest_invalid")||status.equals("local_guest_failed")?0xFFFF8888:0xFFDDDDDD);
        g.centeredText(font,tr("local_guest_no_auth"),width/2,top+109,0xFFAAAAAA);
        g.centeredText(font,tr(probeStatus.get()),width/2,top+122,0xFFE6D58C);
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void onClose(){if(minecraft!=null)minecraft.setScreen(parent);}
}
