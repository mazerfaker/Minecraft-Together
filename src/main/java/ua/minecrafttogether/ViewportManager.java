package ua.minecrafttogether;

/** Pure geometry, using desktop logical pixels rather than framebuffer pixels. */
public final class ViewportManager {
    private ViewportManager() {}
    public enum Layout { SINGLE, HORIZONTAL, VERTICAL, DUAL_MONITOR;
        public Layout next() { return values()[(ordinal()+1)%values().length]; }
    }
    public record Rect(int x, int y, int width, int height) {
        public Rect { if (width < 1 || height < 1) throw new IllegalArgumentException("Empty viewport"); }
    }
    public static int monitorIndex(Layout layout, int player, int first, int second, int count) {
        if (player < 1 || player > 2 || count < 1 || first < 0 || first >= count)
            throw new IllegalArgumentException("Invalid primary display");
        if (layout != Layout.DUAL_MONITOR) return first;
        if (second < 0 || second >= count || first == second)
            throw new IllegalArgumentException("Two distinct connected displays required");
        return player == 1 ? first : second;
    }
    public static boolean intersects(Rect a, Rect b) {
        return (long)a.x+a.width>b.x && (long)b.x+b.width>a.x &&
               (long)a.y+a.height>b.y && (long)b.y+b.height>a.y;
    }
    public static Rect calculate(Rect screen, Layout layout, int player, int gap) {
        if (player != 1 && player != 2) throw new IllegalArgumentException("Exactly two players supported");
        if (gap < 0) throw new IllegalArgumentException("Negative divider");
        if (layout == Layout.SINGLE || layout == Layout.DUAL_MONITOR) return screen;
        int span = layout == Layout.HORIZONTAL ? screen.height : screen.width;
        if (span-gap < 2) throw new IllegalArgumentException("Display too small");
        int a = (span-gap)/2, b = span-gap-a;
        if (layout == Layout.HORIZONTAL) return player==1 ? new Rect(screen.x,screen.y,screen.width,a) : new Rect(screen.x,screen.y+a+gap,screen.width,b);
        return player==1 ? new Rect(screen.x,screen.y,a,screen.height) : new Rect(screen.x+a+gap,screen.y,b,screen.height);
    }
}
