package ua.minecrafttogether;
import java.nio.file.*;
import static ua.minecrafttogether.ViewportManager.*;
public final class PrototypeTest {
    static int checks;
    static void check(boolean ok) { checks++; if(!ok) throw new AssertionError("Check "+checks); }
    static void invalid(Runnable f) { try { f.run(); } catch(IllegalArgumentException expected) { checks++; return; } throw new AssertionError("Expected invalid argument"); }
    public static void main(String[] args) throws Exception {
        for(int w:new int[]{1280,1920,1921,2560}) for(int h:new int[]{720,1080,1081,1440}) for(int gap:new int[]{0,2,8}) {
            Rect r=new Rect(-100,50,w,h);
            Rect a=calculate(r,Layout.HORIZONTAL,1,gap),b=calculate(r,Layout.HORIZONTAL,2,gap);
            check(a.x()==r.x()&&b.x()==r.x()&&a.width()==w&&b.width()==w);
            check(a.y()==r.y()&&a.y()+a.height()+gap==b.y()&&b.y()+b.height()==r.y()+h);
            a=calculate(r,Layout.VERTICAL,1,gap); b=calculate(r,Layout.VERTICAL,2,gap);
            check(a.y()==r.y()&&b.y()==r.y()&&a.height()==h&&b.height()==h);
            check(a.x()==r.x()&&a.x()+a.width()+gap==b.x()&&b.x()+b.width()==r.x()+w);
            check(calculate(r,Layout.SINGLE,2,gap).equals(r));
        }
        invalid(()->calculate(new Rect(0,0,100,100),Layout.VERTICAL,3,0));
        invalid(()->calculate(new Rect(0,0,100,100),Layout.VERTICAL,1,100));
        invalid(()->new LocalProfile(3,25565,0,2));
        invalid(()->new LocalProfile(2,0,0,2));
        invalid(()->new LocalProfile(2,25565,16,2));
        check(Layout.SINGLE.next()==Layout.HORIZONTAL&&Layout.HORIZONTAL.next()==Layout.VERTICAL&&Layout.VERTICAL.next()==Layout.DUAL_MONITOR&&Layout.DUAL_MONITOR.next()==Layout.SINGLE);
        Rect left=new Rect(-2560,-200,2560,1440), primary=new Rect(0,0,1920,1080);
        check(calculate(left,Layout.DUAL_MONITOR,2,2).equals(left));
        check(calculate(primary,Layout.DUAL_MONITOR,1,2).equals(primary));
        check(!intersects(left,primary)); check(intersects(primary,new Rect(100,100,800,600)));
        for(int count=2;count<=5;count++) for(int first=0;first<count;first++) for(int second=0;second<count;second++) {
            if(first==second) continue;
            check(monitorIndex(Layout.DUAL_MONITOR,1,first,second,count)==first);
            check(monitorIndex(Layout.DUAL_MONITOR,2,first,second,count)==second);
            check(monitorIndex(Layout.HORIZONTAL,2,first,second,count)==first);
        }
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,1,0,1,1));
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,2,0,0,2));
        invalid(()->monitorIndex(Layout.DUAL_MONITOR,2,1,0,1));
        invalid(()->new LocalProfile(2,25565,0,2,0,0,Layout.DUAL_MONITOR));
        invalid(()->new LocalProfile(2,25565,0,2,0,1,Layout.SINGLE));
        Path dir=Files.createTempDirectory("mct-test"), f=dir.resolve("settings.properties");
        try { check(LocalProfile.load(f).equals(new LocalProfile(1,25565,-1,2))); Files.writeString(f,"player=2\ncontroller=0\nport=25566\ngap=4\n"); check(LocalProfile.load(f).equals(new LocalProfile(2,25566,0,4))); Files.writeString(f,"player=2\nmonitor1=1\nmonitor2=0\nlayout=dual_monitor\n"); check(LocalProfile.load(f).equals(new LocalProfile(2,25565,-1,2,1,0,Layout.DUAL_MONITOR))); } finally { Files.deleteIfExists(f); Files.deleteIfExists(dir); }
        Rect right=new Rect(1920,0,2560,1440), main=new Rect(0,0,1920,1080);
        check(calculate(right,Layout.DUAL_MONITOR,2,2).equals(right));
        check(!intersects(main,right));
        check(monitorIndex(Layout.DUAL_MONITOR,1,0,1,2)==0);
        check(monitorIndex(Layout.DUAL_MONITOR,2,0,1,2)==1);
        for(float v:new float[]{Float.NaN,Float.POSITIVE_INFINITY,Float.NEGATIVE_INFINITY,0f,.2f,-.2f}) {
            check(ControllerAxes.deadZone(v,.2f)==0f);
        }
        check(ControllerAxes.deadZone(5f,.2f)==1f);
        check(ControllerAxes.deadZone(-5f,.2f)==-1f);
        check(Math.abs(ControllerAxes.deadZone(.6f,.2f)-.5f)<.00001f);
        check(Math.abs(ControllerAxes.deadZone(-.6f,.2f)+.5f)<.00001f);
        check(ControllerAxes.normalize(Float.NaN)==0f);
        invalid(()->ControllerAxes.deadZone(0,1));
        invalid(()->ControllerAxes.deadZone(0,-.1f));
        invalid(()->ControllerAxes.deadZone(0,Float.NaN));
        System.out.println("PASS: "+checks+" assertions (pure Java geometry/settings/controller-axis math only)");
    }
}
