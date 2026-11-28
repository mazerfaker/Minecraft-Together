package ua.minecrafttogether;

import static ua.minecrafttogether.ViewportManager.Layout;

/** Shared host-authoritative display preferences. SINGLE is a runtime-only state. */
public record DisplaySettings(Layout layout, int first, int second, int gap) {
    public DisplaySettings {
        if(layout==null || first<0 || second<0 || first==second || gap<0 || gap>32)
            throw new IllegalArgumentException("Invalid display settings");
    }
    static DisplaySettings of(LocalProfile p) { return new DisplaySettings(p.startLayout(),p.monitor1(),p.monitor2(),p.gap()); }
    DisplaySettings withLayout(Layout next) { return new DisplaySettings(next,first,second,gap); }
    DisplaySettings swap() { return new DisplaySettings(layout,second,first,gap); }
    LocalProfile forPlayer(LocalProfile p) {
        return new LocalProfile(p.player(),p.port(),p.controller(),gap,first,second,layout==Layout.SINGLE?p.startLayout():layout);
    }
    DisplaySettings nextMonitor(boolean playerOne,int count) {
        if(count<2) return this;
        int a=first,b=second;
        if(a>=count || b>=count) {a=0;b=1;}
        if(count==2) return new DisplaySettings(layout,b,a,gap);
        if(playerOne) { do {a=(a+1)%count;} while(a==b); }
        else { do {b=(b+1)%count;} while(b==a); }
        return new DisplaySettings(layout,a,b,gap);
    }
}
