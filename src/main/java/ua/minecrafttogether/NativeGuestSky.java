package ua.minecrafttogether;

import com.mojang.blaze3d.ProjectionType;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ProjectionMatrixBuffer;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.fog.FogRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Native sky passes use a tightly scoped render target and projection, never P1's camera. */
final class NativeGuestSky implements AutoCloseable {
    private final SkyRenderer renderer;
    private final ProjectionMatrixBuffer projection=new ProjectionMatrixBuffer("MCT P2 sky");
    private final FogRenderer fog=new FogRenderer();
    private final java.lang.reflect.Field targetField;
    NativeGuestSky(Minecraft c){
        try{targetField=Minecraft.class.getDeclaredField("mainRenderTarget");targetField.setAccessible(true);}
        catch(ReflectiveOperationException e){throw new IllegalStateException("P2 sky target field",e);}
        renderer=new SkyRenderer(c.getTextureManager(),c.getAtlasManager());
    }
    void draw(Minecraft c,RenderTarget target,SkyRenderState sky,Matrix4f view,boolean celestial){
        if(sky.skybox==DimensionType.Skybox.NONE)return;
        var host=c.getMainRenderTarget();var oldProjection=RenderSystem.getProjectionMatrixBuffer();var oldType=RenderSystem.getProjectionType();
        var oldFog=RenderSystem.getShaderFog();var oldColor=RenderSystem.outputColorTextureOverride;var oldDepth=RenderSystem.outputDepthTextureOverride;
        var stack=RenderSystem.getModelViewStack();var oldModel=new Matrix4f(stack);
        stack.pushMatrix();
        try{
            targetField.set(c,target);RenderSystem.outputColorTextureOverride=null;RenderSystem.outputDepthTextureOverride=null;
            RenderSystem.setProjectionMatrix(projection.getBuffer(new Matrix4f().setPerspective((float)Math.toRadians(70),(float)target.width/target.height,.05f,1024f,RenderSystem.getDevice().isZZeroToOne())),ProjectionType.PERSPECTIVE);
            RenderSystem.setShaderFog(fog.getBuffer(FogRenderer.FogMode.NONE));stack.set(view);
            if(sky.skybox==DimensionType.Skybox.END)renderer.renderEndSky();
            else{
                renderer.renderSkyDisc(sky.skyColor);
                if(celestial){var poses=new PoseStack();renderer.renderSunriseAndSunset(poses,sky.sunAngle,sky.sunriseAndSunsetColor);renderer.renderSunMoonAndStars(poses,sky.sunAngle,sky.moonAngle,sky.starAngle,sky.moonPhase,sky.rainBrightness,sky.starBrightness);}
                if(sky.shouldRenderDarkDisc)renderer.renderDarkDisc();
            }
        }catch(ReflectiveOperationException e){throw new IllegalStateException("P2 sky target scope",e);}
        finally{
            try{targetField.set(c,host);}catch(ReflectiveOperationException e){throw new IllegalStateException("Restore P1 sky target",e);}
            finally{stack.popMatrix();RenderSystem.outputColorTextureOverride=oldColor;RenderSystem.outputDepthTextureOverride=oldDepth;if(oldProjection!=null)RenderSystem.setProjectionMatrix(oldProjection,oldType);RenderSystem.setShaderFog(oldFog);}
        }
        if(c.getMainRenderTarget()!=host||!oldModel.equals(stack)||RenderSystem.getProjectionMatrixBuffer()!=oldProjection||RenderSystem.getShaderFog()!=oldFog)throw new IllegalStateException("P1 sky state not restored");
    }
    record Sample(int changed,int bright,float stars){}
    Sample verify(Minecraft c,SkyRenderState sky,boolean night){
        // CI-only control camera points towards the actual sun/moon direction.
        var dir=new Matrix4f().rotationY((float)-Math.PI/2).rotateX(night?sky.moonAngle:sky.sunAngle).transformDirection(new Vector3f(0,1,0));
        var up=Math.abs(dir.y)>.9f?new Vector3f(0,0,1):new Vector3f(0,1,0);
        var view=new Matrix4f().lookAt(new Vector3f(),dir,up);
        var target=new TextureTarget("MCT native celestial smoke",128,128,true);
        var device=RenderSystem.getDevice();
        try(var before=device.createBuffer(()->"MCT sky before",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L);
            var after=device.createBuffer(()->"MCT sky after",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,65536L)){
            var enc=device.createCommandEncoder();
            enc.clearColorTexture(target.getColorTexture(),sky.skyColor);enc.clearDepthTexture(target.getDepthTexture(),1);
            draw(c,target,sky,view,false);
            enc.copyTextureToBuffer(target.getColorTexture(),before,0,()->{},0);
            enc.clearColorTexture(target.getColorTexture(),sky.skyColor);enc.clearDepthTexture(target.getDepthTexture(),1);
            draw(c,target,sky,view,true);
            enc.copyTextureToBuffer(target.getColorTexture(),after,0,()->{},0);
            try(var fence=enc.createFence()){if(!fence.awaitCompletion(5000))throw new IllegalStateException("Celestial GPU timeout");}
            int changed=0,bright=0;
            try(var b=enc.mapBuffer(before,true,false);var a=enc.mapBuffer(after,true,false)){
                var old=b.data();var now=a.data();
                for(int i=0;i<65536;i+=4){
                    int r=now.get(i)&255,g=now.get(i+1)&255,bl=now.get(i+2)&255;
                    if(r!=(old.get(i)&255)||g!=(old.get(i+1)&255)||bl!=(old.get(i+2)&255)){changed++;if(r+g+bl>300)bright++;}
                }
            }
            return new Sample(changed,bright,sky.starBrightness);
        }finally{target.destroyBuffers();}
    }
    @Override public void close(){try{renderer.close();}finally{try{projection.close();}finally{fog.close();}}}
}
