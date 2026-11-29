package ua.minecrafttogether;

import java.util.OptionalInt;
import java.util.OptionalDouble;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.texture.TextureAtlas;
import org.joml.Matrix4f;
import org.lwjgl.system.MemoryStack;

/** Offscreen proof of textured GPU rasterization of an actual vanilla section mesh.
 * Custom isolated shader, control camera above the section. Not the live player renderer.
 */
final class NativeTerrainDrawProbe {
    private static final int SIZE=128;
    static RenderPipeline pipeline(VertexFormat format){
        return RenderPipeline.builder()
            .withLocation(Identifier.fromNamespaceAndPath("minecraft_together","pipeline/guest_terrain_probe"))
            .withVertexShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_probe"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_probe"))
            .withVertexFormat(format,VertexFormat.Mode.QUADS)
            .withUniform("GuestView",UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0").withCull(false)
            .withDepthStencilState(DepthStencilState.DEFAULT)
            .build();
    }
    static RenderPipeline litPipeline(VertexFormat format){
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("minecraft_together","pipeline/guest_terrain_lit"))
            .withVertexShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_lit"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_probe"))
            .withVertexFormat(format,VertexFormat.Mode.QUADS).withUniform("GuestView",UniformType.UNIFORM_BUFFER).withSampler("Sampler0").withSampler("Sampler2").withCull(false)
            .withDepthStencilState(DepthStencilState.DEFAULT).build();
    }
    static RenderPipeline translucentPipeline(VertexFormat format){
        return RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("minecraft_together","pipeline/guest_terrain_translucent"))
            .withVertexShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_lit"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("minecraft_together","core/guest_terrain_translucent"))
            .withVertexFormat(format,VertexFormat.Mode.QUADS).withUniform("GuestView",UniformType.UNIFORM_BUFFER).withSampler("Sampler0").withSampler("Sampler2").withCull(false)
            .withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
            .withDepthStencilState(new DepthStencilState(DepthStencilState.DEFAULT.depthTest(),false)).build();
    }
    static int draw(Minecraft client,MeshData mesh){
        if(!client.isSameThread())throw new IllegalStateException("GPU probe requires owning client thread");
        var state=mesh.drawState();
        int vertices=state.vertexCount(),indices=state.indexCount();
        if(vertices<4||vertices%4!=0||indices!=vertices/4*6||vertices>262144)
            throw new IllegalStateException("Unexpected quad mesh");
        var device=RenderSystem.getDevice();
        var main=client.getMainRenderTarget();
        var mainColor=main.getColorTexture();var mainDepth=main.getDepthTexture();
        var target=new TextureTarget("MCT native terrain draw",SIZE,SIZE,true);
        var atlas=client.getTextureManager().getTexture(TextureAtlas.LOCATION_BLOCKS);
        try(var stack=MemoryStack.stackPush()){
            var matrix=new Matrix4f().setOrtho(-10,10,-10,10,.1f,80f,device.isZZeroToOne())
                .lookAt(8,32,8,8,0,8,0,0,-1);
            var mvp=stack.malloc(64);matrix.get(mvp);mvp.position(0).limit(64);
            ByteBuffer index=ByteBuffer.allocateDirect(indices*4).order(ByteOrder.nativeOrder());
            for(int i=0;i<vertices;i+=4)index.putInt(i).putInt(i+1).putInt(i+2).putInt(i+2).putInt(i+3).putInt(i);
            index.flip();
            try(var vb=device.createBuffer(()->"MCT native terrain vertices",GpuBuffer.USAGE_VERTEX,mesh.vertexBuffer().duplicate());
                var ib=device.createBuffer(()->"MCT native terrain indices",GpuBuffer.USAGE_INDEX,index);
                var ub=device.createBuffer(()->"MCT native guest view",GpuBuffer.USAGE_UNIFORM,mvp);
                var read=device.createBuffer(()->"MCT native terrain readback",GpuBuffer.USAGE_COPY_DST|GpuBuffer.USAGE_MAP_READ,SIZE*SIZE*4L)){
                var encoder=device.createCommandEncoder();
                try(var pass=encoder.createRenderPass(()->"MCT native terrain offscreen",target.getColorTextureView(),OptionalInt.of(0xFFFF00FF),target.getDepthTextureView(),OptionalDouble.of(1))){
                    pass.setPipeline(pipeline(state.format()));
                    pass.setUniform("GuestView",ub);
                    pass.bindTexture("Sampler0",atlas.getTextureView(),atlas.getSampler());
                    pass.setVertexBuffer(0,vb);
                    pass.setIndexBuffer(ib,VertexFormat.IndexType.INT);
                    pass.drawIndexed(0,0,indices,1);
                }
                // Fence makes this CI-only synchronous readback safe before mapping.
                encoder.copyTextureToBuffer(target.getColorTexture(),read,0,()->{},0);
                try(var fence=encoder.createFence()){
                    if(!fence.awaitCompletion(5000))throw new IllegalStateException("GPU readback timed out");
                }
                int clear=0,drawn=0;
                try(var map=encoder.mapBuffer(read,true,false)){
                    var bytes=map.data();
                    for(int i=0;i<SIZE*SIZE;i++){
                        int off=i*4;
                        if((bytes.get(off)&255)==255&&(bytes.get(off+1)&255)==0&&(bytes.get(off+2)&255)==255&&(bytes.get(off+3)&255)==255)clear++;
                        else drawn++;
                    }
                }
                if(clear<64||drawn<64)throw new IllegalStateException("Offscreen pixels invalid: clear="+clear+", drawn="+drawn);
                if(client.getMainRenderTarget()!=main||main.getColorTexture()!=mainColor||main.getDepthTexture()!=mainDepth)
                    throw new IllegalStateException("Primary target changed");
                org.slf4j.LoggerFactory.getLogger("Minecraft Together").info("[MCT-SC] Native terrain GPU draw/readback: {} vertices, {} indices, {} drawn pixels, {} clear pixels",vertices,indices,drawn,clear);
                return drawn;
            }
        }finally{target.destroyBuffers();}
    }
}
