package ua.minecrafttogether;
import net.minecraft.client.MinecraftClient;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.system.MemoryStack;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import static ua.minecrafttogether.ViewportManager.*;

/** Two native borderless windows; all GLFW access on the client/render thread. */
final class SplitScreenManager {
    private record Display(long handle, Rect bounds, Rect workarea) {}
    private Layout layout = Layout.SINGLE;
    private Rect original;
    private int decorated;
    private boolean originalPause;
    private long monitor, partner;
    Layout layout() { return layout; }
    boolean active() { return layout != Layout.SINGLE; }
    int displayCount() { return displays().size(); }
    List<String> displayLabels() {
        var all=displays(); var labels=new ArrayList<String>();
        for(int i=0;i<all.size();i++){ var r=all.get(i).bounds(); labels.add(i+": "+r.width()+"x"+r.height()+" ("+r.x()+", "+r.y()+")"); }
        return labels;
    }
    private List<Display> displays() {
        var handles=GLFW.glfwGetMonitors();
        var result=new ArrayList<Display>();
        if (handles==null) return result;
        long primary=GLFW.glfwGetPrimaryMonitor();
        try (MemoryStack s=MemoryStack.stackPush()) {
            var x=s.mallocInt(1); var y=s.mallocInt(1); var w=s.mallocInt(1); var h=s.mallocInt(1);
            for (int i=handles.position();i<handles.limit();i++) {
                long m=handles.get(i);
                var mode=GLFW.glfwGetVideoMode(m);
                if (mode==null) continue;
                GLFW.glfwGetMonitorPos(m,x,y);
                Rect bounds=new Rect(x.get(0),y.get(0),mode.width(),mode.height());
                GLFW.glfwGetMonitorWorkarea(m,x,y,w,h);
                if (w.get(0)<1 || h.get(0)<1) continue;
                result.add(new Display(m,bounds,new Rect(x.get(0),y.get(0),w.get(0),h.get(0))));
            }
        }
        // GLFW primary first; other displays ordered by virtual desktop coordinates.
        result.sort(Comparator.comparingInt((Display d)->d.handle()==primary?0:1)
                .thenComparingInt(d->d.bounds().x()).thenComparingInt(d->d.bounds().y()));
        return result;
    }
    private boolean available(List<Display> all, LocalProfile p, Layout next) {
        try { monitorIndex(next,p.player(),p.monitor1(),p.monitor2(),all.size()); return true; }
        catch (IllegalArgumentException e) { return false; }
    }
    boolean cycle(MinecraftClient c, LocalProfile p) {
        Layout next=layout.next();
        if(next==Layout.DUAL_MONITOR && !available(displays(),p,next)) next=Layout.SINGLE;
        return apply(c,p,next);
    }
    boolean apply(MinecraftClient c, LocalProfile p, Layout next) {
        if (next==Layout.SINGLE) { restore(c); return true; }
        if (c.getWindow().isFullscreen()) return false;
        var all=displays();
        if (!available(all,p,next)) return false;
        var display=all.get(monitorIndex(next,p.player(),p.monitor1(),p.monitor2(),all.size()));
        Rect target;
        try { target=calculate(next==Layout.DUAL_MONITOR?display.bounds():display.workarea(),next,p.player(),p.gap()); }
        catch (IllegalArgumentException e) { return false; }
        long window=c.getWindow().getHandle();
        try (MemoryStack s=MemoryStack.stackPush()) {
            var x=s.mallocInt(1); var y=s.mallocInt(1); var w=s.mallocInt(1); var h=s.mallocInt(1);
            if (!active()) {
                GLFW.glfwGetWindowPos(window,x,y); GLFW.glfwGetWindowSize(window,w,h);
                original=new Rect(x.get(0),y.get(0),w.get(0),h.get(0));
                decorated=GLFW.glfwGetWindowAttrib(window,GLFW.GLFW_DECORATED);
                originalPause=c.options.pauseOnLostFocus;
            }
            GLFW.glfwRestoreWindow(window);
            GLFW.glfwSetWindowAttrib(window,GLFW.GLFW_DECORATED,GLFW.GLFW_FALSE);
            c.options.pauseOnLostFocus=false;
            c.getWindow().setWindowedSize(target.width(),target.height());
            GLFW.glfwSetWindowPos(window,target.x(),target.y());
            monitor=display.handle();
            partner=next==Layout.DUAL_MONITOR?all.get(monitorIndex(next,3-p.player(),p.monitor1(),p.monitor2(),all.size())).handle():0;
            layout=next;
            return true;
        }
    }
    /** Never dereference cached monitor handles after unplug. Restore if either selected screen disappears. */
    boolean checkDisplays(MinecraftClient c) {
        if (!active()) return true;
        var handles=GLFW.glfwGetMonitors();
        boolean a=false,b=partner==0;
        if (handles!=null) for(int i=handles.position();i<handles.limit();i++) {
            long h=handles.get(i); if(h==monitor) a=true; if(h==partner) b=true;
        }
        if (a&&b) return true;
        restore(c); return false;
    }
    void restore(MinecraftClient c) {
        if (!active()) return;
        long window=c.getWindow().getHandle();
        GLFW.glfwSetWindowAttrib(window,GLFW.GLFW_DECORATED,decorated);
        if (!c.getWindow().isFullscreen()) {
            var all=displays();
            Rect target=original;
            if (!all.isEmpty() && all.stream().noneMatch(d->intersects(original,d.workarea()))) {
                var r=all.getFirst().workarea();
                target=new Rect(r.x(),r.y(),Math.min(original.width(),r.width()),Math.min(original.height(),r.height()));
            }
            c.getWindow().setWindowedSize(target.width(),target.height());
            GLFW.glfwSetWindowPos(window,target.x(),target.y());
        }
        c.options.pauseOnLostFocus=originalPause;
        layout=Layout.SINGLE;
        original=null; monitor=partner=0;
    }
}
