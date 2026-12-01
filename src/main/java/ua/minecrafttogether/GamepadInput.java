package ua.minecrafttogether;

/** Pure input edge detection. A new device or screen must release held actions before firing. */
final class GamepadInput {
    static final int ATTACK=0, USE=1, INVENTORY=2, PREVIOUS=3, NEXT=4, DROP=5, SWAP=6, PAUSE=7, CONFIRM=8, BACK=9, QUICK_MOVE=10, NAV_LEFT=11, NAV_RIGHT=12, NAV_UP=13, NAV_DOWN=14, SETTINGS=15, CHAT=16;
    private int previous;
    private boolean armed;
    void reset(){previous=0;armed=false;}
    int update(int mask){
        if(!armed){previous=mask;armed=true;return 0;}
        int edges=mask & ~previous;
        previous=mask;return edges;
    }
    static boolean pressed(int mask,int action){return (mask & (1<<action))!=0;}
    static int bit(boolean down,int action){return down?1<<action:0;}
    static boolean trigger(float value,boolean held){
        return Float.isFinite(value) && value >= (held?.15f:.30f);
    }
    static int wrapSlot(int current,int delta){return Math.floorMod(current+delta,9);}
}
