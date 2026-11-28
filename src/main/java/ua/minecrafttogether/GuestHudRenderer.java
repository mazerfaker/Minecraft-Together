package ua.minecrafttogether;
import java.nio.*;
import java.util.*;
import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.*;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.resources.Identifier;

/** Compact P2-only HUD using immutable actual guest hotbar counts and health/food. */
final class GuestHudRenderer implements AutoCloseable {
    private GpuBuffer mesh;private RenderPipeline pipeline;private GuestActions.Hotbar last;private GuestInventory.Panel lastPanel;private int w,h,vertices;
    private static final int SELECTED=0xFFF6DE85;
    static int selectedColor(){return SELECTED&0xFFFFFF;}
    static int slotSize(int w,int h){return Math.max(8,Math.min(24,Math.min(w/12,h/7)));}
    static int barX(int w,int h){return (w-slotSize(w,h)*9)/2;}
    static int barY(int w,int h){return h-slotSize(w,h)-4;}
    static int borderSampleX(int w,int h,int slot){return barX(w,h)+slot*slotSize(w,h)+slotSize(w,h)/2;}
    static int borderSampleY(int w,int h){return barY(w,h);}
    static boolean hudArea(int x,int y,int w,int h){
        return y>=barY(w,h)-8||Math.abs(x-w/2)<=7&&Math.abs(y-h/2)<=7;
    }
    private void vertex(ByteBuffer b,int x,int y,int color){
        b.putFloat(2f*x/w-1).putFloat(1-2f*y/h).putFloat(0);
        b.put((byte)(color>>16)).put((byte)(color>>8)).put((byte)color).put((byte)(color>>24));
    }
    private void rect(ByteBuffer b,int x,int y,int a,int z,int color){
        if(a<=0||z<=0)return;
        vertex(b,x,y,color);vertex(b,x,y+z,color);vertex(b,x+a,y+z,color);
        vertex(b,x,y,color);vertex(b,x+a,y+z,color);vertex(b,x+a,y,color);
    }
    private static final String[] DIGITS={"111101101101111","010110010010111","111001111100111","111001111001111","101101111001001","111100111001111","111100111101111","111001001001001","111101111101111","111101111001111"};
    private void number(ByteBuffer b,int n,int x,int y){
        String s=Integer.toString(n);
        for(int k=0;k<s.length();k++){String bits=DIGITS[s.charAt(k)-'0'];for(int i=0;i<15;i++)if(bits.charAt(i)=='1')rect(b,x+k*4+i%3,y+i/3,1,1,0xFFFFFFFF);}
    }
    void draw(TextureTarget target,GuestActions.Hotbar bar,GuestInventory.Panel panel){
        if(bar==null||target.width<96||target.height<64)return;
        if(mesh==null||!bar.equals(last)||!Objects.equals(panel,lastPanel)||w!=target.width||h!=target.height){
            w=target.width;h=target.height;last=bar;lastPanel=panel;
            var b=ByteBuffer.allocateDirect(262144).order(ByteOrder.nativeOrder());
            int s=slotSize(w,h),x=barX(w,h),y=barY(w,h);
            for(int i=0;i<9;i++){
                int sx=x+i*s;rect(b,sx,y,s-1,s,i==bar.selected()?SELECTED:0xFF777777);
                rect(b,sx+1,y+1,s-3,s-2,0xFF202329);
                if(bar.count(i)>0){rect(b,sx+3,y+3,s-7,Math.max(1,s-10),0xFF8797A3);number(b,bar.count(i),sx+2,y+s-6);}
            }
            int length=s*4;
            rect(b,x,y-6,length,3,0xFF52252B);rect(b,x,y-6,Math.round(length*Math.max(0,Math.min(1,bar.health()/20))),3,0xFFDF5058);
            rect(b,x+s*5,y-6,length,3,0xFF523B23);rect(b,x+s*5,y-6,Math.round(length*bar.food()/20f),3,0xFFE3AF58);
            rect(b,w/2-5,h/2,11,1,0xFFFFFFFF);rect(b,w/2,h/2-5,1,11,0xFFFFFFFF);
            if(panel!=null){
                int cell=Math.max(8,Math.min(28,Math.min(w/11,h/6))),px=(w-cell*9)/2,py=Math.max(4,(h-cell*3)/2-cell/2);
                rect(b,px-3,py-3,cell*9+6,cell*3+6,0xFF12151B);
                for(int i=9;i<36;i++){
                    int k=i-9,sx=px+(k%9)*cell,sy=py+(k/9)*cell,n=panel.inventory().count(i);
                    rect(b,sx,sy,cell-1,cell-1,i==panel.cursor()?SELECTED:0xFF676C75);
                    rect(b,sx+1,sy+1,cell-3,cell-3,0xFF202329);
                    if(n>0){rect(b,sx+3,sy+3,Math.max(1,cell-7),Math.max(1,cell-10),0xFF8797A3);number(b,n,sx+2,sy+cell-6);}
                }
            }
            b.flip();vertices=b.remaining()/16;
            var fresh=RenderSystem.getDevice().createBuffer(()->"MCT P2 HUD",GpuBuffer.USAGE_VERTEX,b);
            if(mesh!=null)mesh.close();mesh=fresh;
        }
        if(pipeline==null){var id=Identifier.fromNamespaceAndPath("minecraft_together","core/guest_hud");
            pipeline=RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("minecraft_together","pipeline/guest_hud")).withVertexShader(id).withFragmentShader(id)
                .withVertexFormat(DefaultVertexFormat.POSITION_COLOR,VertexFormat.Mode.TRIANGLES).withCull(false).withDepthStencilState(Optional.empty()).build();}
        try(var pass=RenderSystem.getDevice().createCommandEncoder().createRenderPass(()->"MCT P2 HUD",target.getColorTextureView(),OptionalInt.empty())){
            pass.setPipeline(pipeline);pass.setVertexBuffer(0,mesh);pass.draw(0,vertices);
        }
    }
    @Override public void close(){if(mesh!=null){mesh.close();mesh=null;}}
}
