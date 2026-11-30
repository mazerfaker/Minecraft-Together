package ua.minecrafttogether;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.WeatherRenderState;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Vanilla precipitation and cloud geometry, isolated to the guest target. */
final class NativeGuestWeather implements AutoCloseable {
    private static final class Clouds extends CloudRenderer {
        void load(ResourceManager manager){apply(prepare(manager,InactiveProfiler.INSTANCE),manager,InactiveProfiler.INSTANCE);}
    }
    private final Clouds clouds=new Clouds();
    private final WeatherEffectRenderer weather=new WeatherEffectRenderer();
    private final WeatherRenderState state=new WeatherRenderState();
    private final ProjectionMatrixBuffer projection=new ProjectionMatrixBuffer("MCT P2 weather");
    private final FogRenderer fog=new FogRenderer();
    private final java.lang.reflect.Field targetField,lightmapField,uiLightField;
    private ResourceManager resources;
    NativeGuestWeather(Minecraft c){
        try{
            targetField=Minecraft.class.getDeclaredField("mainRenderTarget");targetField.setAccessible(true);
            lightmapField=GameRenderer.class.getDeclaredField("lightmap");lightmapField.setAccessible(true);
            uiLightField=GameRenderer.class.getDeclaredField("useUiLightmap");uiLightField.setAccessible(true);
        }catch(ReflectiveOperationException e){close();throw new IllegalStateException("P2 weather scope",e);}
    }
    void draw(Minecraft c,RenderTarget target,ClientLevel level,Vec3 eye,Matrix4f view,Lightmap lightmap){
        draw(c,target,level,eye,view,lightmap,c.options.cloudStatus().get(),true,true);
    }
    private void draw(Minecraft c,RenderTarget target,ClientLevel level,Vec3 eye,Matrix4f view,Lightmap lightmap,CloudStatus mode,boolean renderClouds,boolean renderWeather){
        if(!level.canHaveWeather()&&level.dimensionType().skybox()!=net.minecraft.world.level.dimension.DimensionType.Skybox.OVERWORLD)return;
        var manager=c.getResourceManager();
        if(resources!=manager){clouds.load(manager);resources=manager;}
        var host=c.getMainRenderTarget();var oldProjection=RenderSystem.getProjectionMatrixBuffer();var oldType=RenderSystem.getProjectionType();
        var oldFog=RenderSystem.getShaderFog();var oldColor=RenderSystem.outputColorTextureOverride;var oldDepth=RenderSystem.outputDepthTextureOverride;
        var stack=RenderSystem.getModelViewStack();var oldModel=new Matrix4f(stack);
        Object previous=null;boolean previousUi=false,captured=false;
        stack.pushMatrix();
        try{
            previous=lightmapField.get(c.gameRenderer);previousUi=uiLightField.getBoolean(c.gameRenderer);captured=true;
            lightmapField.set(c.gameRenderer,lightmap);uiLightField.setBoolean(c.gameRenderer,false);
            targetField.set(c,target);
            RenderSystem.outputColorTextureOverride=target.getColorTextureView();RenderSystem.outputDepthTextureOverride=target.getDepthTextureView();
            RenderSystem.setProjectionMatrix(projection.getBuffer(new Matrix4f().setPerspective((float)Math.toRadians(70),(float)target.width/target.height,.05f,1024f,RenderSystem.getDevice().isZZeroToOne())),ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(fog.getBuffer(FogRenderer.FogMode.NONE));stack.set(view);
            long time=c.level!=null&&c.level.dimension().equals(level.dimension())?c.level.getGameTime():level.getGameTime();
            var attrs=level.environmentAttributes();
            float height=attrs.getValue(EnvironmentAttributes.CLOUD_HEIGHT,eye);
            int color=attrs.getValue(EnvironmentAttributes.CLOUD_COLOR,eye);
            if(renderClouds&&mode!=CloudStatus.OFF&&Float.isFinite(height)&&(color>>>24)!=0){
                try{clouds.render(color,mode,height,c.options.cloudRange().get(),eye,time,0);}finally{clouds.endFrame();}
            }
            if(renderWeather&&level.canHaveWeather()){
                state.reset();
                weather.extractRenderState(level,(int)time,0,eye,state);
                weather.render(eye,state);
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 weather render",e);}
        finally{
            try{targetField.set(c,host);if(captured){lightmapField.set(c.gameRenderer,previous);uiLightField.setBoolean(c.gameRenderer,previousUi);}}
            catch(ReflectiveOperationException e){throw new IllegalStateException("Restore P1 weather state",e);}
            finally{stack.popMatrix();RenderSystem.outputColorTextureOverride=oldColor;RenderSystem.outputDepthTextureOverride=oldDepth;if(oldProjection!=null)RenderSystem.setProjectionMatrix(oldProjection,oldType);RenderSystem.setShaderFog(oldFog);}
        }
        if(c.getMainRenderTarget()!=host||!oldModel.equals(stack)||RenderSystem.getProjectionMatrixBuffer()!=oldProjection||RenderSystem.getShaderFog()!=oldFog)throw new IllegalStateException("P1 weather state not restored");
    }
    int rainColumns(){return state.rainColumns.size();}
    int snowColumns(){return state.snowColumns.size();}
    // CI-only isolated GPU readback. No option changes and no live framebuffer readbacks.
    int verify(Minecraft c,ClientLevel level,Vec3 eye,Lightmap lightmap,boolean cloud){
        if(cloud){
            float height=level.environmentAttributes().getValue(EnvironmentAttributes.CLOUD_HEIGHT,eye);
            if(!Float.isFinite(height))return 0;
            eye=new Vec3(eye.x,height-12,eye.z);
        }else{
            int x=(int)Math.floor(eye.x),z=(int)Math.floor(eye.z);
            int surface=level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING,x,z);
            eye=new Vec3(eye.x,surface+2,eye.z);
        }
        var view=cloud?new Matrix4f().lookAt(0,0,0,0,.9f,.4f,0,1,0):new Matrix4f().lookAt(0,0,0,0,0,1,0,1,0);
        var target=new TextureTarget("MCT weather smoke",128,128,true);
        var enc=RenderSystem.getDevice().createCommandEncoder();
        int background=0xFF446688;
        try(var read=RenderSystem.getDevice().createBuffer(()->"MCT weather readback",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L);
            var before=RenderSystem.getDevice().createBuffer(()->"MCT weather baseline",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L)){
            enc.clearColorTexture(target.getColorTexture(),background);enc.clearDepthTexture(target.getDepthTexture(),1);
            enc.copyTextureToBuffer(target.getColorTexture(),before,0,()->{},0);
            draw(c,target,level,eye,view,lightmap,cloud?CloudStatus.FANCY:CloudStatus.OFF,cloud,!cloud);
            enc.copyTextureToBuffer(target.getColorTexture(),read,0,()->{},0);
            try(var fence=enc.createFence()){if(!fence.awaitCompletion(5000))throw new IllegalStateException("Weather GPU timeout");}
            int changed=0;
            try(var map=enc.mapBuffer(read,true,false);var base=enc.mapBuffer(before,true,false)){var b=map.data();var old=base.data();for(int i=0;i<65536;i+=4){if(b.get(i)!=old.get(i)||b.get(i+1)!=old.get(i+1)||b.get(i+2)!=old.get(i+2))changed++;}}
            return changed;
        }finally{target.destroyBuffers();}
    }
    @Override public void close(){try{clouds.close();}finally{try{projection.close();}finally{fog.close();}}}
}
