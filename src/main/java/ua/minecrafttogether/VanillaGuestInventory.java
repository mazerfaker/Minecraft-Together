package ua.minecrafttogether;

import java.util.List;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.platform.Lighting;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.GuiEntityRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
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
 * Render-thread-only scoped GUI rendering; never install the screen globally.
 */
final class VanillaGuestInventory implements AutoCloseable {
    private final Minecraft client;
    private final ClientLevel level;
    private final LocalPlayer player;
    private final MultiPlayerGameMode gameMode;
    private final SeatScreen screen;
    private GuiRenderer guiRenderer;
    private GuiRenderState drawState;
    private FogRenderer fog;
    private java.lang.reflect.Field mainTargetField,uiLightField;
    private int screenW=-1,screenH=-1;
    record Bounds(int x,int y,int width,int height){}
    private static final class SeatScreen extends InventoryScreen {
        SeatScreen(LocalPlayer player){super(player);}
        int cursorX(int slot){return leftPos+getMenu().getSlot(slot).x+8;}
        int cursorY(int slot){return topPos+getMenu().getSlot(slot).y+8;}
        Bounds bounds(int scale){return new Bounds(leftPos*scale,topPos*scale,imageWidth*scale,imageHeight*scale);}
    }
    private long revision=-1;
    VanillaGuestInventory(Minecraft client,ClientLevel level,ClientPacketListener listener){
        this.client=client;this.level=level;
        gameMode=new MultiPlayerGameMode(client,listener);
        player=gameMode.createPlayer(level,new StatsCounter(),new ClientRecipeBook());
        if(player==client.player||player.getInventory()==client.player.getInventory()
            ||player.inventoryMenu==client.player.inventoryMenu||player.level()!=level)
            throw new IllegalStateException("P2 native player aliases P1");
        screen=new SeatScreen(player);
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
    /** Resolve exact 26.1.2 fields once. Never modify host framebuffer contents.
     * The final render target redirection is an experimental version-specific adapter;
     * a scoped getter hook/AT should replace it before general release.
     */
    private void prepareRenderer(){
        if(guiRenderer!=null)return;
        try{
            mainTargetField=Minecraft.class.getDeclaredField("mainRenderTarget");mainTargetField.setAccessible(true);
            uiLightField=GameRenderer.class.getDeclaredField("useUiLightmap");uiLightField.setAccessible(true);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("Vanilla GUI target adapter unavailable",e);}
        var source=client.renderBuffers().bufferSource();
        drawState=new GuiRenderState();fog=new FogRenderer();
        guiRenderer=new GuiRenderer(drawState,source,client.gameRenderer.getSubmitNodeStorage(),
            client.gameRenderer.getFeatureRenderDispatcher(),List.of(new GuiEntityRenderer(source,client.getEntityRenderDispatcher())));
    }
    Bounds renderTo(RenderTarget target,int cursor){
        if(!client.isSameThread()||client.screen!=null||target==client.getMainRenderTarget()||!target.useDepth||cursor<9||cursor>35)
            throw new IllegalStateException("Invalid P2 GUI scope");
        int scale=Math.max(1,Math.min(3,Math.min(target.width/190,target.height/180)));
        int width=target.width/scale,height=target.height/scale;
        if(width<176||height<166)throw new IllegalStateException("P2 viewport too small for vanilla inventory");
        prepareRenderer();
        var p1=client.player;var world1=client.level;var mode1=client.gameMode;var screen1=client.screen;
        var listener1=client.getConnection();var renderer1=client.levelRenderer;
        var target1=client.getMainRenderTarget();
        var window=client.gameRenderer.getGameRenderState().windowRenderState;
        int oldW=window.width,oldH=window.height,oldScale=window.guiScale;
        var oldProjection=RenderSystem.getProjectionMatrixBuffer();var oldProjectionType=RenderSystem.getProjectionType();
        var oldFog=RenderSystem.getShaderFog();var oldLights=RenderSystem.getShaderLights();
        var oldColor=RenderSystem.outputColorTextureOverride;var oldDepth=RenderSystem.outputDepthTextureOverride;
        boolean oldUiLight=false,uiCaptured=false;
        try{
            oldUiLight=uiLightField.getBoolean(client.gameRenderer);uiCaptured=true;
            client.player=player;client.level=level;client.gameMode=gameMode;
            window.width=target.width;window.height=target.height;window.guiScale=scale;
            mainTargetField.set(client,target);
            if(client.getMainRenderTarget()!=target)throw new IllegalStateException("P2 target redirection failed");
            uiLightField.setBoolean(client.gameRenderer,true);
            if(screenW!=width||screenH!=height){screen.init(width,height);screenW=width;screenH=height;}
            if(client.screen!=screen1||screen.getMenu()!=player.inventoryMenu)throw new IllegalStateException("Native GUI scope changed active screen");
            drawState.reset();
            int x=screen.cursorX(cursor),y=screen.cursorY(cursor);
            var graphics=new GuiGraphicsExtractor(client,drawState,x,y);
            screen.extractRenderStateWithTooltipAndSubtitles(graphics,x,y,0f);
            RenderSystem.getDevice().createCommandEncoder().clearDepthTexture(target.getDepthTexture(),1.0);
            client.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
            var noFog=fog.getBuffer(FogRenderer.FogMode.NONE);RenderSystem.setShaderFog(noFog);
            guiRenderer.render(noFog);guiRenderer.endFrame();
            return screen.bounds(scale);
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 GUI target scope failed",e);}
        finally{
            client.player=p1;client.level=world1;client.gameMode=mode1;
            window.width=oldW;window.height=oldH;window.guiScale=oldScale;
            try{
                mainTargetField.set(client,target1);
                if(uiCaptured)uiLightField.setBoolean(client.gameRenderer,oldUiLight);
            }catch(ReflectiveOperationException e){throw new IllegalStateException("Failed to restore P1 GUI target",e);}
            finally{
                RenderSystem.outputColorTextureOverride=oldColor;RenderSystem.outputDepthTextureOverride=oldDepth;
                if(oldProjection!=null)RenderSystem.setProjectionMatrix(oldProjection,oldProjectionType);
                RenderSystem.setShaderFog(oldFog);RenderSystem.setShaderLights(oldLights);
                drawState.reset();
            }
            if(client.getMainRenderTarget()!=target1||client.screen!=screen1||client.player!=p1||client.level!=world1
                ||client.gameMode!=mode1||client.getConnection()!=listener1||client.levelRenderer!=renderer1)
                throw new IllegalStateException("P1 context changed in GUI draw");
        }
    }
    @Override public void close(){
        try{if(guiRenderer!=null)guiRenderer.close();}finally{if(fog!=null)fog.close();guiRenderer=null;fog=null;}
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
            screen.init(320,240);screenW=320;screenH=240;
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
