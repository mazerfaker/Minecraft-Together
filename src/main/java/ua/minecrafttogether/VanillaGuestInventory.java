package ua.minecrafttogether;

import java.util.List;
import net.minecraft.client.ClientRecipeBook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.stats.StatsCounter;
import net.minecraft.world.item.ItemStack;

/** Native P2 player, inventory, menu and screen. No host inventory edits.
 * The listener is detached: gameplay packets still use the verified P2 transport.
 * Only CI invokes scoped vanilla GUI extraction until its render-target path is isolated.
 */
final class VanillaGuestInventory {
    private final Minecraft client;
    private final ClientLevel level;
    private final LocalPlayer player;
    private final MultiPlayerGameMode gameMode;
    private InventoryScreen screen;
    private long revision=-1;
    VanillaGuestInventory(Minecraft client,ClientLevel level,ClientPacketListener listener){
        this.client=client;this.level=level;
        gameMode=new MultiPlayerGameMode(client,listener);
        player=gameMode.createPlayer(level,new StatsCounter(),new ClientRecipeBook());
        if(player==client.player||player.getInventory()==client.player.getInventory()
            ||player.inventoryMenu==client.player.inventoryMenu||player.level()!=level)
            throw new IllegalStateException("P2 native player aliases P1");
        screen=new InventoryScreen(player);
        if(screen.getMenu()!=player.inventoryMenu)throw new IllegalStateException("Native screen bound to wrong menu");
    }
    void sync(GuestLiveSession.InventoryStacks stacks,GuestLiveSession.View view,GuestActions.Hotbar bar){
        if(!client.isSameThread()||view==null)throw new IllegalStateException("Native inventory thread");
        var pose=view.state().pose();
        player.setId(view.state().entityId());
        player.setPos(pose.position().x,pose.position().y,pose.position().z);
        player.setYRot(pose.yRot());player.setXRot(pose.xRot());
        if(bar!=null)player.getInventory().setSelectedSlot(bar.selected());
        if(stacks==null||revision==stacks.revision())return;
        List<ItemStack> copies=stacks.copyStacks();
        for(int i=0;i<copies.size();i++)player.getInventory().setItem(i,copies.get(i));
        revision=stacks.revision();
    }
    boolean matches(int storage,int hotbar,net.minecraft.world.item.Item a,int countA,net.minecraft.world.item.Item b,int countB){
        var first=player.inventoryMenu.getSlot(storage).getItem();
        var second=player.inventoryMenu.getSlot(36+hotbar).getItem();
        return first.is(a)&&first.getCount()==countA&&second.is(b)&&second.getCount()==countB;
    }
    void verifyNativeScreen(){
        if(!client.isSameThread()||client.screen!=null)throw new IllegalStateException("Native GUI probe requires gameplay");
        var p1=client.player;var world1=client.level;var mode1=client.gameMode;var screen1=client.screen;
        var listener1=client.getConnection();var renderer1=client.levelRenderer;
        // Vanilla InventoryScreen reads Minecraft.player and Minecraft.level, not
        // only its constructor parameter. A narrow synchronous scope is required.
        // Never tick, click, install the screen, or send any packet inside this scope.
        var state=new GuiRenderState();int[] items={0},pictures={0};
        try{
            client.player=player;client.level=level;client.gameMode=gameMode;
            screen.init(320,240);
            if(client.screen!=screen1)throw new IllegalStateException("Vanilla inventory tried to install a global screen");
            var graphics=new GuiGraphicsExtractor(client,state,-100,-100);
            // 26.1.2's standard Screen entry point extracts the background
            // (including InventoryScreen's player preview) before the slots,
            // then deferred elements. Calling extractRenderState alone skips it.
            screen.extractRenderStateWithTooltipAndSubtitles(graphics,-100,-100,0f);
            state.forEachItem(item->items[0]++);
            state.forEachPictureInPicture(picture->pictures[0]++);
            if(client.screen!=screen1||screen.getMenu()!=player.inventoryMenu)throw new IllegalStateException("Native extraction changed active screen/menu");
            if(items[0]<2||pictures[0]<1)throw new IllegalStateException("Vanilla inventory extraction incomplete: items="+items[0]+", player="+pictures[0]);
        }finally{
            client.player=p1;client.level=world1;client.gameMode=mode1;
            state.reset();
        }
        if(client.screen!=screen1||client.player!=p1||client.level!=world1||client.gameMode!=mode1
            ||client.getConnection()!=listener1||client.levelRenderer!=renderer1)
            throw new IllegalStateException("Host context changed in vanilla GUI probe");
        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Vanilla P2 InventoryScreen extracted: {} real item states, {} player preview states; P1 context restored",items[0],pictures[0]);
    }
}
