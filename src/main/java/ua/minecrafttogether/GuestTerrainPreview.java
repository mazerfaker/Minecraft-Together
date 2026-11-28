package ua.minecrafttogether;

/** CPU-only read-only camera preview, never calls or changes the vanilla renderer. */
final class GuestTerrainPreview {
    static final int UNKNOWN=-1,AIR=-2;
    private static final int SKY=0xFF87ACD0,FOG=0xFF454D55;
    @FunctionalInterface interface Blocks { int sample(int x,int y,int z); }
    record Frame(int width,int height,int[] pixels){
        Frame{
            if(width<1||height<1||width>128||height>128||pixels==null||pixels.length!=width*height)
                throw new IllegalArgumentException("Frame dimensions");
            pixels=pixels.clone();
        }
        @Override public int[] pixels(){return pixels.clone();}
        int pixel(int x,int y){return pixels[y*width+x];}
    }
    record Capture(Frame horizontal,Frame vertical,double x,double y,double z,float yaw,float pitch){}
    static Capture capture(Blocks blocks,double x,double y,double z,float yaw,float pitch){
        return new Capture(render(blocks,x,y,z,yaw,pitch,112,32),render(blocks,x,y,z,yaw,pitch,56,64),x,y,z,yaw,pitch);
    }
    static Frame render(Blocks blocks,double x,double y,double z,float yaw,float pitch,int width,int height){
        if(width<1||height<1||width>128||height>128||!Double.isFinite(x)||!Double.isFinite(y)||!Double.isFinite(z)||!Float.isFinite(yaw)||!Float.isFinite(pitch))
            throw new IllegalArgumentException("Invalid camera");
        double a=Math.toRadians(yaw),b=Math.toRadians(Math.max(-90,Math.min(90,pitch)));
        double fx=-Math.sin(a)*Math.cos(b),fy=-Math.sin(b),fz=Math.cos(a)*Math.cos(b);
        double rx=-Math.cos(a),rz=-Math.sin(a);
        double ux=-Math.sin(a)*Math.sin(b),uy=Math.cos(b),uz=Math.cos(a)*Math.sin(b);
        double scale=Math.tan(Math.toRadians(35)),aspect=(double)width/height;
        int[] pixels=new int[width*height];
        for(int j=0;j<height;j++)for(int i=0;i<width;i++){
            double sx=(2*(i+.5)/width-1)*aspect*scale,sy=(1-2*(j+.5)/height)*scale;
            double dx=fx+rx*sx+ux*sy,dy=fy+uy*sy,dz=fz+rz*sx+uz*sy;
            double n=Math.sqrt(dx*dx+dy*dy+dz*dz);
            pixels[j*width+i]=trace(blocks,x,y,z,dx/n,dy/n,dz/n);
        }
        return new Frame(width,height,pixels);
    }
    static int trace(Blocks blocks,double x,double y,double z,double dx,double dy,double dz){
        int bx=(int)Math.floor(x),by=(int)Math.floor(y),bz=(int)Math.floor(z);
        int sx=dx>0?1:dx<0?-1:0,sy=dy>0?1:dy<0?-1:0,sz=dz>0?1:dz<0?-1:0;
        double ix=sx==0?Double.POSITIVE_INFINITY:Math.abs(1/dx),
            iy=sy==0?Double.POSITIVE_INFINITY:Math.abs(1/dy),
            iz=sz==0?Double.POSITIVE_INFINITY:Math.abs(1/dz);
        double tx=sx==0?ix:(sx>0?bx+1-x:x-bx)*ix,
            ty=sy==0?iy:(sy>0?by+1-y:y-by)*iy,
            tz=sz==0?iz:(sz>0?bz+1-z:z-bz)*iz;
        double distance=0,face=1;
        for(int i=0;i<100&&distance<=32;i++){
            int sample=blocks.sample(bx,by,bz);
            if(sample==UNKNOWN)return FOG;
            if(sample!=AIR)return shade(sample,face*(1-.35*Math.min(1,distance/32)));
            if(tx<=ty&&tx<=tz){distance=tx;tx+=ix;bx+=sx;face=.79;}
            else if(ty<=tz){distance=ty;ty+=iy;by+=sy;face=sy<0?1:.58;}
            else{distance=tz;tz+=iz;bz+=sz;face=.88;}
        }
        return SKY;
    }
    private static int shade(int rgb,double f){
        return 0xFF000000|((int)(((rgb>>16)&255)*f)<<16)|((int)(((rgb>>8)&255)*f)<<8)|(int)((rgb&255)*f);
    }
}
