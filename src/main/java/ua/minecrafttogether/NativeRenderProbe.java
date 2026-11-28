package ua.minecrafttogether;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import org.joml.Matrix4f;

/** Real GPU attachment/camera isolation check. No vanilla world draw or singleton swap. */
final class NativeRenderProbe {
    private static final class GuestCamera extends Camera {
        void moveTo(GuestTerrainPreview.Capture capture){
            setPosition(capture.x(),capture.y(),capture.z());
            setRotation(capture.yaw(),capture.pitch());
        }
    }
    static void run(Minecraft client,GuestLiveSession.View view){
        if(view==null||!client.isSameThread())throw new IllegalStateException("Native probe requires client thread and live guest");
        var hostLevel=client.level;
        var hostPlayer=client.player;
        var hostCamera=client.gameRenderer.getMainCamera();
        var hostTarget=client.getMainRenderTarget();
        var hostColor=hostTarget.getColorTexture();
        var hostDepth=hostTarget.getDepthTexture();
        var hostPosition=hostCamera.position();
        float hostYaw=hostCamera.yRot(),hostPitch=hostCamera.xRot();
        var camera=new GuestCamera();
        camera.moveTo(view.frame());
        var matrix=camera.getViewRotationMatrix(new Matrix4f());
        if(camera==hostCamera||!matrix.isFinite()||!camera.position().equals(new net.minecraft.world.phys.Vec3(view.frame().x(),view.frame().y(),view.frame().z())))
            throw new IllegalStateException("Guest camera pose failed");
        TextureTarget first=null,second=null;
        try{
            var bounds=new ViewportManager.Rect(0,0,640,360);
            for(var layout:new ViewportManager.Layout[]{ViewportManager.Layout.VERTICAL,ViewportManager.Layout.HORIZONTAL}){
                var a=ViewportManager.calculate(bounds,layout,1,2);
                var b=ViewportManager.calculate(bounds,layout,2,2);
                if(first==null){
                    first=new TextureTarget("MCT native P1 test",a.width(),a.height(),true);
                    second=new TextureTarget("MCT native P2 test",b.width(),b.height(),true);
                }else{
                    first.resize(a.width(),a.height());second.resize(b.width(),b.height());
                }
                if(first.width!=a.width()||first.height!=a.height()||second.width!=b.width()||second.height!=b.height()
                    ||first.getColorTexture()==null||second.getColorTexture()==null||first.getDepthTexture()==null||second.getDepthTexture()==null
                    ||first.getColorTexture()==second.getColorTexture()||first.getDepthTexture()==second.getDepthTexture()
                    ||first.getColorTexture()==hostColor||second.getColorTexture()==hostColor||first.getDepthTexture()==hostDepth||second.getDepthTexture()==hostDepth)
                    throw new IllegalStateException("Independent native attachments failed");
                var encoder=RenderSystem.getDevice().createCommandEncoder();
                encoder.clearColorAndDepthTextures(first.getColorTexture(),0xFF264060,first.getDepthTexture(),1.0);
                encoder.clearColorAndDepthTextures(second.getColorTexture(),0xFF614027,second.getDepthTexture(),1.0);
            }
        }finally{
            if(second!=null)second.destroyBuffers();
            if(first!=null)first.destroyBuffers();
        }
        if(client.level!=hostLevel||client.player!=hostPlayer||client.getMainRenderTarget()!=hostTarget
            ||hostTarget.getColorTexture()!=hostColor||hostTarget.getDepthTexture()!=hostDepth
            ||client.gameRenderer.getMainCamera()!=hostCamera||!hostCamera.position().equals(hostPosition)
            ||hostCamera.yRot()!=hostYaw||hostCamera.xRot()!=hostPitch)
            throw new IllegalStateException("Primary context changed");
        org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native camera and independent color/depth targets passed allocate/clear/resize/destroy");
    }
}
