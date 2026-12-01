package ua.minecrafttogether;

/** GUI-local coordinates: no OS pointer or other client is ever moved. */
final class CursorPosition {
    private double x,y;
    double x(){return x;}
    double y(){return y;}
    void center(int width,int height){place(width/2.0,height/2.0,width,height);}
    void place(double x,double y,int width,int height){
        this.x=clamp(x,Math.max(0,width-1));
        this.y=clamp(y,Math.max(0,height-1));
    }
    void move(double dx,double dy,int width,int height){
        place(x+(Double.isFinite(dx)?dx:0),y+(Double.isFinite(dy)?dy:0),width,height);
    }
    private static double clamp(double n,double max){return Double.isFinite(n)?Math.max(0,Math.min(n,max)):0;}
}
