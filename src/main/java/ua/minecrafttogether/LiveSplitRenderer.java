package ua.minecrafttogether;

import java.nio.*;
import java.util.*;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.GpuFence;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.Identifier;
import net.minecraft.core.SectionPos;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

/** Experimental post-world compositor. Main frame is fitted, not independently reprojected.
 * P2 renders nearby real vanilla solid/cutout section meshes using its own perspective.
 * No world singleton swaps, no synchronous readback during normal play.
 */
final class LiveSplitRenderer implements AutoCloseable {
    private final NativeGuestWorld world;
    private final List<SectionMesh> meshes=new ArrayList<>();
    private final Map<VertexFormat,RenderPipeline> terrainPipelines=new HashMap<>();
    private final Map<VertexFormat,RenderPipeline> translucentPipelines=new HashMap<>();
    private TextureTarget guestTarget,composite;
    private net.minecraft.client.renderer.Lightmap guestLightmap;
    private NativeGuestSky guestSky;
    private NativeGuestWeather guestWeather;
    int snowColumns(){return guestWeather==null?0:guestWeather.snowColumns();}
    int rainColumns(){return guestWeather==null?0:guestWeather.rainColumns();}
    int verifyWeather(Minecraft c,net.minecraft.world.phys.Vec3 eye,boolean cloud){return guestWeather==null||guestLightmap==null?0:guestWeather.verify(c,world.weatherLevel(),eye,guestLightmap,cloud);}
    int verifyAnimal(int id){return guestLightmap==null?0:world.entities().verify(id,guestLightmap);}
    int verifyRemotePlayer(int id){return verifyAnimal(id);}
    int verifyEntity(int id){return verifyAnimal(id);}
    NativeGuestEntities.ModelSample sampleEntity(int id){return world.entities().sampleModel(id,guestLightmap);}
    private NativeGuestSky.Sample daySky,nightSky;
    NativeGuestSky.Sample daySky(){return daySky;}
    NativeGuestSky.Sample nightSky(){return nightSky;}
    private int skyColor=0xFF87ACD0;
    private int sampleClock=-1;
    record LightingSample(int sky,float factor,int skyPixel,int blockPixel,int darkPixel){}
    private LightingSample lightingSample;
    void requestLightingSample(int minClock){sampleClock=minClock;lightingSample=null;}
    LightingSample lightingSample(){return lightingSample;}
    private boolean translucentRequested,translucentVerified;
    private int translucentMinRevision;
    private LayerReadback layerPending;
    private record LayerReadback(GpuBuffer before,GpuBuffer after,GpuFence fence,int pixels,long started) implements AutoCloseable{public void close(){try{fence.close();}finally{try{before.close();}finally{after.close();}}}}
    void requestTranslucentReadback(int minRevision){translucentRequested=true;translucentMinRevision=minRevision;}
    boolean translucentVerified(){return translucentVerified;}
    private GpuBuffer quad;
    private ViewportManager.Rect quadP1,quadP2,quadScreen;
    private RenderPipeline blit;
    private long lastBuild=Long.MIN_VALUE;
    private int revision=-1;
    private int builtX=Integer.MIN_VALUE,builtY,builtZ;
    private double builtEyeX,builtEyeY,builtEyeZ;
    private int frames,verticalVerified,horizontalVerified;
    private long meshRebuilds,meshReuses,uniformWrites,uniformSkips,lightmapWrites,lightmapSkips;
    private record CameraKey(double x,double y,double z,float yaw,float pitch,int width,int height){}
    private CameraKey lastCamera;
    private record LightKey(float sky,float block,float brightness,org.joml.Vector3f blockTint,org.joml.Vector3f skyTint,org.joml.Vector3f ambient){}
    private LightKey lastLight;
    private final List<SectionMesh> transparent=new ArrayList<>();
    record Performance(long rebuilds,long reused,long uniformWrites,long uniformSkips,long lightmapWrites,long lightmapSkips,int meshes,int frames){}
    Performance performance(){return new Performance(meshRebuilds,meshReuses,uniformWrites,uniformSkips,lightmapWrites,lightmapSkips,meshes.size(),frames);}
    private boolean closed,inventoryRequested,inventoryVerified;
    private InventoryReadback inventoryPending;
    private boolean chestRequested,chestVerified,craftRequested,craftVerified,furnaceRequested,furnaceVerified;
    void requestFurnaceReadback(){furnaceRequested=true;}
    boolean furnaceVerified(){return furnaceVerified;}
    void requestCraftReadback(){craftRequested=true;}
    boolean craftVerified(){return craftVerified;}
    void requestChestReadback(){chestRequested=true;}
    boolean chestVerified(){return chestVerified;}
    void requestInventoryReadback(){inventoryRequested=true;}
    boolean inventoryVerified(){return inventoryVerified;}
    private record InventoryReadback(GpuBuffer before,GpuBuffer after,GpuBuffer composed,GpuBuffer host,GpuFence fence,int gw,int gh,int w,int h,ViewportManager.Rect p1,ViewportManager.Rect p2,VanillaGuestInventory.Bounds bounds,int menuKind,long started) implements AutoCloseable {
        @Override public void close(){try{fence.close();}finally{try{before.close();}finally{try{after.close();}finally{try{composed.close();}finally{host.close();}}}}}
    }
    private PendingReadback pending;
    private long lastReadback;
    private record PendingReadback(GpuBuffer before,GpuBuffer guest,GpuBuffer composed,GpuFence fence,int gw,int gh,int w,int h,ViewportManager.Rect area,boolean vertical,VanillaGuestInventory.Bounds hudBounds,int skyColor,long started) implements AutoCloseable {
        @Override public void close(){try{fence.close();}finally{try{before.close();}finally{try{guest.close();}finally{composed.close();}}}}
    }
    private static final int SKY=0xFF87ACD0, BORDER=0xFF18181C;
    LiveSplitRenderer(NativeGuestWorld world){this.world=world;}
    int frames(){return frames;}
    boolean verifiedBoth(){return verticalVerified>0&&horizontalVerified>0;}
    boolean verifiedVertical(){return verticalVerified>0;}
    record SectionMesh(SectionPos section,VertexFormat format,GpuBuffer vertex,GpuBuffer index,GpuBuffer uniform,int indices,VertexFormat.IndexType indexType,boolean translucent) implements AutoCloseable {
        @Override public void close(){try{vertex.close();}finally{try{index.close();}finally{uniform.close();}}}
    }
    static SectionMesh upload(SectionPos section,MeshData mesh,boolean translucent){
        var state=mesh.drawState();int n=state.vertexCount(),count=state.indexCount();
        if(n<4||n%4!=0||count!=n/4*6||n>262144)return null;
        var device=RenderSystem.getDevice();
        ByteBuffer index;VertexFormat.IndexType indexType;
        if(translucent){if(mesh.indexBuffer()==null)return null;index=mesh.indexBuffer().duplicate();indexType=state.indexType();}
        else{index=org.lwjgl.system.MemoryUtil.memAlloc(count*4).order(ByteOrder.nativeOrder());for(int i=0;i<n;i+=4)index.putInt(i).putInt(i+1).putInt(i+2).putInt(i+2).putInt(i+3).putInt(i);index.flip();indexType=VertexFormat.IndexType.INT;}
        GpuBuffer v=null,b=null,u=null;
        try{
            v=device.createBuffer(()->"MCT P2 mesh",GpuBuffer.USAGE_VERTEX,mesh.vertexBuffer().duplicate());
            b=device.createBuffer(()->"MCT P2 indices",GpuBuffer.USAGE_INDEX,index);
            u=device.createBuffer(()->"MCT P2 MVP",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,64L);
            return new SectionMesh(section,state.format(),v,b,u,count,indexType,translucent);
        }catch(RuntimeException|Error e){if(u!=null)u.close();if(b!=null)b.close();if(v!=null)v.close();throw e;}finally{if(!translucent)org.lwjgl.system.MemoryUtil.memFree(index);}
    }
    private void rebuild(GuestLiveSession.View view){
        var pos=view.state().pose().position();
        int x=((int)Math.floor(pos.x))>>4,y=((int)Math.floor(pos.y))>>4,z=((int)Math.floor(pos.z))>>4;
        int rev=world.revision();long now=System.nanoTime();
        var eye=view.frame();double eyeMove=Math.abs(eye.x()-builtEyeX)+Math.abs(eye.y()-builtEyeY)+Math.abs(eye.z()-builtEyeZ);
        if(!meshes.isEmpty()&&rev==revision&&x==builtX&&y==builtY&&z==builtZ&&eyeMove<.5)return;
        if(lastBuild!=Long.MIN_VALUE&&now-lastBuild<1_000_000_000L)return;
        lastBuild=now;
        // Static opaque geometry is reusable across camera movement, but never across a world revision.
        var reusable=new HashMap<SectionPos,List<SectionMesh>>();
        if(rev==revision){
            for(var mesh:meshes)if(!mesh.translucent())reusable.computeIfAbsent(mesh.section(),k->new ArrayList<>()).add(mesh);
        }
        var fresh=world.buildVisibleMeshes(x,y,z,eye.x(),eye.y(),eye.z(),reusable);
        if(fresh.isEmpty())return;
        var retained=Collections.newSetFromMap(new IdentityHashMap<SectionMesh,Boolean>());
        retained.addAll(fresh);
        for(var mesh:meshes){if(retained.contains(mesh))meshReuses++;else mesh.close();}
        meshes.clear();meshes.addAll(fresh);transparent.clear();
        for(var mesh:meshes)if(mesh.translucent())transparent.add(mesh);
        meshRebuilds++;lastCamera=null;
        revision=rev;builtX=x;builtY=y;builtZ=z;builtEyeX=eye.x();builtEyeY=eye.y();builtEyeZ=eye.z();
    }
    private void targets(int w,int h,int gw,int gh){
        if(composite==null)composite=new TextureTarget("MCT split composite",w,h,false);
        else if(composite.width!=w||composite.height!=h)composite.resize(w,h);
        if(guestTarget==null)guestTarget=new TextureTarget("MCT live guest view",gw,gh,true);
        else if(guestTarget.width!=gw||guestTarget.height!=gh)guestTarget.resize(gw,gh);
        if(blit==null){
            var id=Identifier.fromNamespaceAndPath("minecraft_together","core/split_composite");
            blit=RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("minecraft_together","pipeline/split_composite"))
                .withVertexShader(id).withFragmentShader(id).withVertexFormat(DefaultVertexFormat.POSITION_TEX,VertexFormat.Mode.TRIANGLES)
                .withSampler("Sampler0").withCull(false).withDepthStencilState(Optional.empty()).build();
        }
    }
    private void drawGuest(Minecraft c,GuestLiveSession.View view,boolean smoke){
        var device=RenderSystem.getDevice();var encoder=device.createCommandEncoder();
        var atlas=c.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        var camera=view.frame();
        if(guestLightmap==null)guestLightmap=new net.minecraft.client.renderer.Lightmap();
        var eye=new net.minecraft.world.phys.Vec3(camera.x(),camera.y(),camera.z());
        var lighting=world.lighting(eye);var sky=world.sky(eye);
        if(guestSky==null)guestSky=new NativeGuestSky(c);
        if(guestWeather==null)guestWeather=new NativeGuestWeather(c);
        var ls=lighting.state();
        var key=new LightKey(ls.skyFactor,ls.blockFactor,ls.brightness,new org.joml.Vector3f(ls.blockLightTint),new org.joml.Vector3f(ls.skyLightColor),new org.joml.Vector3f(ls.ambientColor));
        if(!key.equals(lastLight)){guestLightmap.render(ls);lastLight=key;lightmapWrites++;}else lightmapSkips++;
        sky.skyColor=world.lightningSkyColor(sky.skyColor);skyColor=world.lightningSkyColor(lighting.sky());
        if(smoke&&sampleClock>=0&&world.clockRevision()>=sampleClock){
            lightingSample=sampleLighting(lighting);
            boolean night=lighting.state().skyFactor<.5f;
            var celestial=guestSky.verify(c,sky,night);if(night)nightSky=celestial;else daySky=celestial;
            sampleClock=-1;
        }
        double yaw=Math.toRadians(camera.yaw()),pitch=Math.toRadians(Math.max(-89.9,Math.min(89.9,camera.pitch())));
        float dx=(float)(-Math.sin(yaw)*Math.cos(pitch)),dy=(float)-Math.sin(pitch),dz=(float)(Math.cos(yaw)*Math.cos(pitch));
        // Static cameras do not need another uniform upload. Resizing or mesh replacement invalidates the key.
        var cameraKey=new CameraKey(camera.x(),camera.y(),camera.z(),(float)camera.yaw(),(float)camera.pitch(),guestTarget.width,guestTarget.height);
        boolean cameraChanged=!cameraKey.equals(lastCamera);
        // Use section-relative eye positions to preserve precision far from spawn.
        if(cameraChanged)try(var stack=MemoryStack.stackPush()){
            var bytes=stack.malloc(64);
            for(var m:meshes){
                float x=(float)(camera.x()-m.section().x()*16.0),y=(float)(camera.y()-m.section().y()*16.0),z=(float)(camera.z()-m.section().z()*16.0);
                var matrix=new Matrix4f().setPerspective((float)Math.toRadians(70),(float)guestTarget.width/guestTarget.height,.05f,1024f,device.isZZeroToOne())
                    .lookAt(x,y,z,x+dx,y+dy,z+dz,0,1,0);
                if(!matrix.isFinite())throw new IllegalStateException("Guest camera matrix");
                matrix.get(bytes);bytes.position(0).limit(64);
                encoder.writeToBuffer(m.uniform().slice(),bytes);uniformWrites++;
            }
            lastCamera=cameraKey;
        }else uniformSkips+=meshes.size();
        encoder.clearColorTexture(guestTarget.getColorTexture(),skyColor);encoder.clearDepthTexture(guestTarget.getDepthTexture(),1);
        guestSky.draw(c,guestTarget,sky,new Matrix4f().lookAt(0,0,0,dx,dy,dz,0,1,0),true);
        // Sky and terrain have independent projections; reset depth, retain sky color.
        encoder.clearDepthTexture(guestTarget.getDepthTexture(),1);
        try(var pass=encoder.createRenderPass(()->"MCT live P2 terrain",guestTarget.getColorTextureView(),OptionalInt.empty(),guestTarget.getDepthTextureView(),OptionalDouble.empty())){
            for(var m:meshes){
                if(m.translucent())continue;
                pass.setPipeline(terrainPipelines.computeIfAbsent(m.format(),NativeTerrainDrawProbe::litPipeline));
                pass.setUniform("GuestView",m.uniform());
                pass.bindTexture("Sampler0",atlas.getTextureView(),atlas.getSampler());
                pass.bindTexture("Sampler2",guestLightmap.getTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                pass.setVertexBuffer(0,m.vertex());pass.setIndexBuffer(m.index(),m.indexType());
                pass.drawIndexed(0,0,m.indices(),1);
            }
        }
        world.entities().draw(guestTarget,eye,new Matrix4f().lookAt(0,0,0,dx,dy,dz,0,1,0),guestLightmap,-1);
        if(transparent.isEmpty()){
            guestWeather.draw(c,guestTarget,world.weatherLevel(),eye,new Matrix4f().lookAt(0,0,0,dx,dy,dz,0,1,0),guestLightmap);
            return;
        }
        if(cameraChanged)transparent.sort(Comparator.comparingDouble((SectionMesh m)->{double x=m.section().x()*16.0+8-camera.x(),y=m.section().y()*16.0+8-camera.y(),z=m.section().z()*16.0+8-camera.z();return x*x+y*y+z*z;}).reversed());
        boolean verify=smoke&&translucentRequested&&!translucentVerified&&layerPending==null&&revision>=translucentMinRevision;
        GpuBuffer before=verify?copyPixels(guestTarget,"MCT opaque terrain"):null,after=null;GpuFence fence=null;
        try{
            try(var pass=encoder.createRenderPass(()->"MCT P2 translucent terrain",guestTarget.getColorTextureView(),OptionalInt.empty(),guestTarget.getDepthTextureView(),OptionalDouble.empty())){
                for(var m:transparent){
                    pass.setPipeline(translucentPipelines.computeIfAbsent(m.format(),NativeTerrainDrawProbe::translucentPipeline));
                    pass.setUniform("GuestView",m.uniform());pass.bindTexture("Sampler0",atlas.getTextureView(),atlas.getSampler());
                    pass.bindTexture("Sampler2",guestLightmap.getTextureView(),RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
                    pass.setVertexBuffer(0,m.vertex());pass.setIndexBuffer(m.index(),m.indexType());pass.drawIndexed(0,0,m.indices(),1);
                }
            }
            if(verify){after=copyPixels(guestTarget,"MCT translucent terrain");fence=RenderSystem.getDevice().createCommandEncoder().createFence();layerPending=new LayerReadback(before,after,fence,guestTarget.width*guestTarget.height,System.nanoTime());before=null;after=null;fence=null;}
        }finally{if(fence!=null)fence.close();if(after!=null)after.close();if(before!=null)before.close();}
        guestWeather.draw(c,guestTarget,world.weatherLevel(),eye,new Matrix4f().lookAt(0,0,0,dx,dy,dz,0,1,0),guestLightmap);
    }
    private LightingSample sampleLighting(NativeGuestWorld.Lighting lighting){
        // CI-only bounded readback of the actual native 16x16 lightmap.
        var device=RenderSystem.getDevice();var encoder=device.createCommandEncoder();
        try(var buffer=device.createBuffer(()->"MCT P2 lightmap smoke",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,1024L)){
            encoder.copyTextureToBuffer(guestLightmap.getTextureView().texture(),buffer,0,()->{},0);
            try(var fence=encoder.createFence()){if(!SmokeGpuFence.await(fence))throw new IllegalStateException("Lightmap readback timeout");}
            try(var map=encoder.mapBuffer(buffer,true,false)){var b=map.data();return new LightingSample(lighting.sky(),lighting.state().skyFactor,rgb(b,15*16*4),rgb(b,15*4),rgb(b,0));}
        }
    }
    private void pollLayerReadback(){
        var r=layerPending;if(r==null)return;
        if(!r.fence().awaitCompletion(0)){if(System.nanoTime()-r.started()>10_000_000_000L)throw new IllegalStateException("Translucent readback timeout");return;}
        layerPending=null;
        try(r){var encoder=RenderSystem.getDevice().createCommandEncoder();try(var b=encoder.mapBuffer(r.before(),true,false);var a=encoder.mapBuffer(r.after(),true,false)){
            int changed=0;for(int i=0;i<r.pixels();i++)if(rgb(b.data(),i*4)!=rgb(a.data(),i*4))changed++;
            if(changed>=128){translucentVerified=true;org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native translucent terrain GPU verified: {} pixels changed after blended pass",changed);}
        }}
    }
    private static ViewportManager.Rect fit(ViewportManager.Rect r,int w,int h){
        double s=Math.min((double)r.width()/w,(double)r.height()/h);
        int a=Math.max(1,(int)(w*s)),b=Math.max(1,(int)(h*s));
        return new ViewportManager.Rect(r.x()+(r.width()-a)/2,r.y()+(r.height()-b)/2,a,b);
    }
    private static void putQuad(ByteBuffer b,ViewportManager.Rect r,ViewportManager.Rect screen){
        float left=2f*r.x()/screen.width()-1f,right=2f*(r.x()+r.width())/screen.width()-1f;
        float top=1f-2f*r.y()/screen.height(),bottom=1f-2f*(r.y()+r.height())/screen.height();
        for(float v:new float[]{left,bottom,0,0,0, right,bottom,0,1,0, right,top,0,1,1, left,bottom,0,0,0, right,top,0,1,1, left,top,0,0,1})b.putFloat(v);
    }
    private void updateQuads(ViewportManager.Rect p1,ViewportManager.Rect p2,ViewportManager.Rect screen){
        if(quad!=null&&p1.equals(quadP1)&&p2.equals(quadP2)&&screen.equals(quadScreen))return;
        var b=ByteBuffer.allocateDirect(18*20).order(ByteOrder.nativeOrder());
        putQuad(b,p1,screen);putQuad(b,p2,screen);putQuad(b,screen,screen);b.flip();
        var replacement=RenderSystem.getDevice().createBuffer(()->"MCT split layout vertices",GpuBuffer.USAGE_VERTEX,b);
        if(quad!=null)quad.close();
        quad=replacement;quadP1=p1;quadP2=p2;quadScreen=screen;
    }
    private void tile(com.mojang.blaze3d.systems.RenderPass pass,com.mojang.blaze3d.textures.GpuTextureView source,int first){
        pass.setPipeline(blit);
        pass.bindTexture("Sampler0",source,RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST));
        pass.setVertexBuffer(0,quad);pass.draw(first,6);
    }
    void render(Minecraft c,GuestLiveSession.View view,boolean vertical,boolean smoke){
        if(closed||view==null||!c.isSameThread())return;
        var main=c.getMainRenderTarget();int w=main.width,h=main.height;
        if(w<32||h<32)return;
        if(smoke){pollReadback();pollInventoryReadback();pollLayerReadback();}
        rebuild(view);if(meshes.isEmpty())return;
        var screen=new ViewportManager.Rect(0,0,w,h);
        var layout=vertical?ViewportManager.Layout.VERTICAL:ViewportManager.Layout.HORIZONTAL;
        var p1=fit(ViewportManager.calculate(screen,layout,1,2),w,h);
        var p2=ViewportManager.calculate(screen,layout,2,2);
        var panel=world.session().inventoryPanel();var chest=world.session().chestPanel();
        double scale=Math.min(1,640.0/Math.max(p2.width(),p2.height()));
        scale=Math.max(scale,Math.min(1280.0/Math.max(p2.width(),p2.height()),Math.max(190.0/p2.width(),(chest==null||chest.snapshot().crafting()||chest.snapshot().furnace()?170.0:122.0+chest.snapshot().rows*18)/p2.height())));
        targets(w,h,Math.max(1,(int)(p2.width()*scale)),Math.max(1,(int)(p2.height()*scale)));
        updateQuads(p1,p2,screen);
        drawGuest(c,view,smoke);
        var hotbar=world.session().hotbar();
        GpuBuffer before=null;VanillaGuestInventory.Bounds bounds=null;
        boolean verify=smoke&&inventoryPending==null&&(chest!=null?(chest.snapshot().furnace()?furnaceRequested&&!furnaceVerified:chest.snapshot().crafting()?craftRequested&&!craftVerified:chestRequested&&!chestVerified):panel!=null&&inventoryRequested&&!inventoryVerified);
        boolean verifyHud=smoke&&chest==null&&panel==null&&hotbar!=null&&frames>=3&&pending==null&&(vertical?verticalVerified==0:horizontalVerified==0)&&System.nanoTime()-lastReadback>=500_000_000L;
        try{
        if(chest!=null){if(verify)before=copyPixels(guestTarget,"MCT chest before");bounds=world.vanillaInventory().renderChest(guestTarget,chest);}
        else if(panel==null){
            if(verifyHud)before=copyPixels(guestTarget,"MCT native HUD before");
            if(hotbar!=null)bounds=world.vanillaInventory().renderHud(guestTarget);
        }
        else{
            if(verify)before=copyPixels(guestTarget,"MCT inventory before");
            bounds=world.vanillaInventory().renderTo(guestTarget,panel.cursor());
        }
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        // Never sample a texture attached to the current pass.
        try(var pass=encoder.createRenderPass(()->"MCT split composition",composite.getColorTextureView(),OptionalInt.of(BORDER))){
            tile(pass,main.getColorTextureView(),0);
            tile(pass,guestTarget.getColorTextureView(),6);
        }
        if(verifyHud){queueReadback(before,composite,p2,guestTarget,vertical,bounds);before=null;}
        if(verify){queueInventoryReadback(before,main,p1,p2,bounds,chest==null?0:chest.snapshot().furnace()?3:chest.snapshot().crafting()?2:1);before=null;}
        try(var pass=encoder.createRenderPass(()->"MCT split present",main.getColorTextureView(),OptionalInt.empty())){
            tile(pass,composite.getColorTextureView(),12);
        }
        frames++;
        }finally{if(before!=null)before.close();}
    }
    private static GpuBuffer copyPixels(TextureTarget target,String label){return copyPixels((RenderTarget)target,label);}
    private static GpuBuffer copyPixels(RenderTarget target,String label){
        var device=RenderSystem.getDevice();var b=device.createBuffer(()->label,GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,(long)target.width*target.height*4);
        try{device.createCommandEncoder().copyTextureToBuffer(target.getColorTexture(),b,0,()->{},0);return b;}catch(RuntimeException|Error e){b.close();throw e;}
    }
    private void queueInventoryReadback(GpuBuffer before,RenderTarget main,ViewportManager.Rect p1,ViewportManager.Rect p2,VanillaGuestInventory.Bounds bounds,int menuKind){
        GpuBuffer after=null,composed=null,host=null;GpuFence fence=null;
        try{
            after=copyPixels(guestTarget,"MCT vanilla inventory after");composed=copyPixels(composite,"MCT vanilla inventory composite");host=copyPixels(main,"MCT P1 before present");
            fence=RenderSystem.getDevice().createCommandEncoder().createFence();
            inventoryPending=new InventoryReadback(before,after,composed,host,fence,guestTarget.width,guestTarget.height,main.width,main.height,p1,p2,bounds,menuKind,System.nanoTime());
        }catch(RuntimeException|Error e){if(fence!=null)fence.close();if(host!=null)host.close();if(composed!=null)composed.close();if(after!=null)after.close();throw e;}
    }
    private static int matchingSamples(ByteBuffer src,int sw,int sh,ByteBuffer composed,int cw,int ch,ViewportManager.Rect area){
        int matches=0,bottom=ch-area.y()-area.height();
        for(int j=0;j<16;j++)for(int i=0;i<16;i++){
            int x=Math.min(area.width()-1,(int)((i+.5)*area.width()/16)),y=Math.min(area.height()-1,(int)((j+.5)*area.height()/16));
            int sx=Math.min(sw-1,(int)((x+.5)*sw/area.width())),sy=Math.min(sh-1,(int)((y+.5)*sh/area.height()));
            int actual=rgb(composed,((bottom+y)*cw+area.x()+x)*4);boolean match=false;
            for(int dy=-1;dy<=1&&!match;dy++)for(int dx=-1;dx<=1;dx++){
                int xx=Math.max(0,Math.min(sw-1,sx+dx)),yy=Math.max(0,Math.min(sh-1,sy+dy));if(rgb(src,(yy*sw+xx)*4)==actual){match=true;break;}
            }
            if(match)matches++;
        }
        return matches;
    }
    private void pollInventoryReadback(){
        var r=inventoryPending;if(r==null)return;
        if(!r.fence().awaitCompletion(0)){if(System.nanoTime()-r.started()>10_000_000_000L)throw new IllegalStateException("Vanilla GUI readback timeout");return;}
        inventoryPending=null;
        try(r){var enc=RenderSystem.getDevice().createCommandEncoder();
            try(var bm=enc.mapBuffer(r.before(),true,false);var am=enc.mapBuffer(r.after(),true,false);var cm=enc.mapBuffer(r.composed(),true,false);var hm=enc.mapBuffer(r.host(),true,false)){
                var a=am.data();var b=bm.data();var box=r.bounds();int changed=0,light=0;
                for(int y=Math.max(0,box.y());y<Math.min(r.gh(),box.y()+box.height());y++)for(int x=Math.max(0,box.x());x<Math.min(r.gw(),box.x()+box.width());x++){
                    int off=((r.gh()-1-y)*r.gw()+x)*4,actual=rgb(a,off);
                    if(actual!=rgb(b,off))changed++;
                    int red=actual>>16&255,green=actual>>8&255,blue=actual&255;if(red>120&&Math.abs(red-green)<12&&Math.abs(red-blue)<12)light++;
                }
                int p2=matchingSamples(a,r.gw(),r.gh(),cm.data(),r.w(),r.h(),r.p2());
                int p1=matchingSamples(hm.data(),r.w(),r.h(),cm.data(),r.w(),r.h(),r.p1());
                if(changed<500||light<100||p2<244||p1<244)throw new IllegalStateException("Vanilla inventory GPU gate: changed="+changed+", light="+light+", P2="+p2+", P1="+p1);
                if(r.menuKind()==3)furnaceVerified=true;else if(r.menuKind()==2)craftVerified=true;else if(r.menuKind()==1)chestVerified=true;else inventoryVerified=true;
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Vanilla {} GPU output verified: {} changed panel pixels, {} light pixels, P2 composite {}/256, P1 preserved {}/256",r.menuKind()==3?"FurnaceScreen":r.menuKind()==2?"CraftingScreen":r.menuKind()==1?"ContainerScreen":"InventoryScreen",changed,light,p2,p1);
            }
        }
    }
    /** Queue copies before present, then poll their fence on a later frame. CI only. */
    private void queueReadback(GpuBuffer before,TextureTarget composed,ViewportManager.Rect area,TextureTarget guest,boolean vertical,VanillaGuestInventory.Bounds bounds){
        int gw=guest.width,gh=guest.height,w=composed.width,h=composed.height;
        if((long)w*h>4_194_304L)throw new IllegalStateException("Smoke readback size limit");
        var device=RenderSystem.getDevice();var enc=device.createCommandEncoder();
        GpuBuffer g=null,c=null;GpuFence fence=null;
        try{
            g=device.createBuffer(()->"MCT guest perspective readback",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,(long)gw*gh*4);
            c=device.createBuffer(()->"MCT composite readback",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,(long)w*h*4);
            enc.copyTextureToBuffer(guest.getColorTexture(),g,0,()->{},0);
            enc.copyTextureToBuffer(composed.getColorTexture(),c,0,()->{},0);
            fence=enc.createFence();
            pending=new PendingReadback(before,g,c,fence,gw,gh,w,h,area,vertical,bounds,skyColor,System.nanoTime());
            lastReadback=System.nanoTime();
        }catch(RuntimeException|Error e){if(fence!=null)fence.close();if(g!=null)g.close();if(c!=null)c.close();throw e;}
    }
    private static int rgb(ByteBuffer b,int offset){
        return ((b.get(offset)&255)<<16)|((b.get(offset+1)&255)<<8)|(b.get(offset+2)&255);
    }
    private static boolean hudArea(int x,int y,int w,int h,VanillaGuestInventory.Bounds b){return x>=b.x()&&x<b.x()+b.width()&&y>=b.y()&&y<b.y()+b.height()||Math.abs(x-w/2)<=24&&Math.abs(y-h/2)<=24;}
    private void pollReadback(){
        var r=pending;if(r==null)return;
        // Do not block the pre-present render hook: Mesa and hardware can finish after submission/present.
        if(!r.fence().awaitCompletion(0)){
            if(System.nanoTime()-r.started()>10_000_000_000L)throw new IllegalStateException("Asynchronous perspective readback timeout");
            return;
        }
        pending=null;
        try(r){
            var enc=RenderSystem.getDevice().createCommandEncoder();
            try(var bm=enc.mapBuffer(r.before(),true,false);var gm=enc.mapBuffer(r.guest(),true,false);var cm=enc.mapBuffer(r.composed(),true,false)){
                var g=gm.data();var c=cm.data();
                var base=bm.data();var box=r.hudBounds();int count=0,changed=0,red=0,food=0;
                for(int i=0;i<r.gw()*r.gh();i++){
                    int x=i%r.gw(),y=r.gh()-1-i/r.gw(),v=rgb(g,i*4);
                    if(!hudArea(x,y,r.gw(),r.gh(),box)&&rgb(base,i*4)!=(r.skyColor()&0xFFFFFF))count++;
                    if(x>=box.x()&&x<box.x()+box.width()&&y>=box.y()&&y<box.y()+box.height()&&v!=rgb(base,i*4)){
                        changed++;int rr=v>>16&255,gg=v>>8&255,bb=v&255;
                        if(x<r.gw()/2&&rr>100&&rr>gg+35&&rr>bb+35)red++;
                        if(x>r.gw()/2&&rr>90&&rr>bb+35&&gg>bb+15)food++;
                    }
                }
                if(changed<200||red<8||food<8)throw new IllegalStateException("Native HUD GPU gate: changed="+changed+", hearts="+red+", food="+food);
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native HUD GPU pixels: changed={}, heart-colored={}, food-colored={}",changed,red,food);
                if(count<64)return;
                var a=r.area();int bottom=r.h()-a.y()-a.height();
                int dividerX=r.vertical()?a.x()-1:r.w()/2;
                int dividerY=r.vertical()?r.h()/2:r.h()-a.y();
                if(rgb(c,(dividerY*r.w()+dividerX)*4)!=(BORDER&0xFFFFFF))throw new IllegalStateException("Split separator overwritten");
                // Compare sampled guest pixels against the actual composite P2 region.
                // Nearest filtering can select either adjacent texel at an exact edge; accept +/- one texel.
                int matches=0,terrainMatches=0,total=0;
                for(int j=0;j<24;j++)for(int i=0;i<24;i++){
                    int x=Math.min(a.width()-1,(int)((i+.5)*a.width()/24)),y=Math.min(a.height()-1,(int)((j+.5)*a.height()/24));
                    int gx=Math.min(r.gw()-1,(int)((x+.5)*r.gw()/a.width())),gy=Math.min(r.gh()-1,(int)((y+.5)*r.gh()/a.height()));
                    int actual=rgb(c,((bottom+y)*r.w()+a.x()+x)*4);boolean match=false;
                    for(int dy=-1;dy<=1&&!match;dy++)for(int dx=-1;dx<=1;dx++){
                        int sx=Math.max(0,Math.min(r.gw()-1,gx+dx)),sy=Math.max(0,Math.min(r.gh()-1,gy+dy));
                        if(rgb(g,(sy*r.gw()+sx)*4)==actual){match=true;break;}
                    }
                    total++;if(match){matches++;if(actual!=(r.skyColor()&0xFFFFFF)&&!hudArea(gx,r.gh()-1-gy,r.gw(),r.gh(),box))terrainMatches++;}
                }
                if(matches*100<total*95)throw new IllegalStateException("Composite P2 mismatch: "+matches+"/"+total);
                if(terrainMatches<1)return;
                if(r.vertical())verticalVerified++;else horizontalVerified++;
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Live perspective split {}: {} terrain pixels, composite samples {}/{}, divider verified",r.vertical()?"VERTICAL":"HORIZONTAL",count,matches,total);
            }
        }
    }
    @Override public void close(){
        if(closed)return;closed=true;
        var failures=new ArrayList<Throwable>();
        if(pending!=null){release(failures,pending::close);pending=null;}
        if(inventoryPending!=null){release(failures,inventoryPending::close);inventoryPending=null;}
        if(layerPending!=null){release(failures,layerPending::close);layerPending=null;}
        for(var mesh:meshes)release(failures,mesh::close);meshes.clear();transparent.clear();
        if(guestSky!=null){release(failures,guestSky::close);guestSky=null;}
        if(guestWeather!=null){release(failures,guestWeather::close);guestWeather=null;}
        if(guestLightmap!=null){release(failures,guestLightmap::close);guestLightmap=null;}
        if(quad!=null){release(failures,quad::close);quad=null;}
        if(guestTarget!=null){release(failures,guestTarget::destroyBuffers);guestTarget=null;}
        if(composite!=null){release(failures,composite::destroyBuffers);composite=null;}
        terrainPipelines.clear();translucentPipelines.clear();lastCamera=null;lastLight=null;
        if(!failures.isEmpty()){var e=new IllegalStateException("Guest renderer cleanup failed");failures.forEach(e::addSuppressed);throw e;}
    }
    private static void release(List<Throwable> failures,Runnable action){try{action.run();}catch(RuntimeException|LinkageError e){failures.add(e);}}
    boolean resourcesReleased(){
        return closed&&pending==null&&inventoryPending==null&&layerPending==null&&meshes.isEmpty()&&transparent.isEmpty()&&guestSky==null&&guestWeather==null&&guestLightmap==null&&quad==null&&guestTarget==null&&composite==null;
    }
}
