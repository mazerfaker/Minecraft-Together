package ua.minecrafttogether;

public final class GuestTerrainPreviewTest {
    private static int count;
    private static void check(boolean ok){count++;if(!ok)throw new AssertionError("Terrain preview check "+count);}
    public static void main(String[] args){
        var air=(GuestTerrainPreview.Blocks)(x,y,z)->GuestTerrainPreview.AIR;
        var unknown=(GuestTerrainPreview.Blocks)(x,y,z)->GuestTerrainPreview.UNKNOWN;
        var wall=(GuestTerrainPreview.Blocks)(x,y,z)->z==3?0xFF0000:GuestTerrainPreview.AIR;
        var frame=GuestTerrainPreview.render(wall,.5,1.5,.5,0,0,3,3);
        check((frame.pixel(1,1)&0xFF0000)!=0&&(frame.pixel(1,1)&0x00FFFF)==0);
        check(GuestTerrainPreview.render(wall,.5,1.5,.5,180,0,3,3).pixel(1,1)==0xFF87ACD0);
        check(GuestTerrainPreview.render(air,.5,1.5,.5,0,0,3,3).pixel(1,1)==0xFF87ACD0);
        check(GuestTerrainPreview.render(unknown,.5,1.5,.5,0,0,3,3).pixel(1,1)==0xFF454D55);
        var floor=(GuestTerrainPreview.Blocks)(x,y,z)->y<0?0x00FF00:GuestTerrainPreview.AIR;
        check((GuestTerrainPreview.render(floor,.5,1.5,.5,0,90,3,3).pixel(1,1)&0x00FF00)!=0);
        var west=(GuestTerrainPreview.Blocks)(x,y,z)->x==-3?0x0000FF:GuestTerrainPreview.AIR;
        check((GuestTerrainPreview.render(west,.5,1.5,.5,90,0,3,3).pixel(1,1)&0x0000FF)!=0);
        int[] pixels=frame.pixels();pixels[0]=0;check(frame.pixel(0,0)!=0);
        var capture=GuestTerrainPreview.capture(air,0,64,0,0,0);
        check(capture.horizontal().width()==112&&capture.horizontal().height()==32);
        check(capture.vertical().width()==56&&capture.vertical().height()==64);
        for(var layout:new ViewportManager.Layout[]{ViewportManager.Layout.VERTICAL,ViewportManager.Layout.HORIZONTAL}){
            var bounds=new ViewportManager.Rect(0,30,1921,1051);
            var p1=ViewportManager.calculate(bounds,layout,1,2);var p2=ViewportManager.calculate(bounds,layout,2,2);
            check(!ViewportManager.intersects(p1,p2));check(p1.width()>0&&p2.height()>0);
        }
        try{GuestTerrainPreview.render(air,0,0,0,0,0,129,1);throw new AssertionError("Oversized frame");}catch(IllegalArgumentException e){count++;}
        System.out.println("PASS: "+count+" guest camera preview and split geometry assertions");
    }
}
