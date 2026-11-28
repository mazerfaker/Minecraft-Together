package ua.minecrafttogether;

/** -1 is the single keyboard/mouse pair; 0..15 are GLFW joystick IDs; -2 is empty. */
public record InputAssignment(int first,int second) {
    public static final int EMPTY=-2, KEYBOARD=-1;
    public InputAssignment {
        if(first<EMPTY||first>15||second<EMPTY||second>15||(first!=EMPTY&&first==second)||(first==EMPTY&&second!=EMPTY))
            throw new IllegalArgumentException("Invalid input assignment");
    }
    public static InputAssignment empty(){return new InputAssignment(EMPTY,EMPTY);}
    public boolean ready(){return first!=EMPTY&&second!=EMPTY;}
    public InputAssignment join(int device){
        if(device<KEYBOARD||device>15)throw new IllegalArgumentException("Invalid device");
        if(device==first||device==second||ready())return this;
        return first==EMPTY?new InputAssignment(device,EMPTY):new InputAssignment(first,device);
    }
    public int forPlayer(int player){
        if(!ready()||(player!=1&&player!=2))throw new IllegalArgumentException("Incomplete input assignment");
        return player==1?first:second;
    }
    public InputAssignment retain(java.util.function.IntPredicate present){
        InputAssignment next=empty();
        if(first!=EMPTY&&present.test(first))next=next.join(first);
        if(second!=EMPTY&&present.test(second))next=next.join(second);
        return next;
    }
    public InputAssignment swap(){return ready()?new InputAssignment(second,first):this;}
}
