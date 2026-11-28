package ua.minecrafttogether;
import java.util.Arrays;

/** Bounded ring of frame-event intervals. Sampling is allocation-free. */
final class FrameStats {
    record Snapshot(int count,double fps,double averageMs,double p95Ms,double maxMs){}
    private final long[] samples;
    private int count,next;
    private long previous;
    FrameStats(int capacity){if(capacity<1||capacity>4096)throw new IllegalArgumentException("Invalid capacity");samples=new long[capacity];}
    void reset(){count=next=0;previous=0;}
    void mark(long now){
        if(previous!=0){
            long delta=now-previous;
            if(delta>0&&delta<=2_000_000_000L){
                samples[next]=delta;next=(next+1)%samples.length;count=Math.min(samples.length,count+1);
            }else{count=next=0;}
        }
        previous=now;
    }
    Snapshot snapshot(){
        if(count==0)return new Snapshot(0,0,0,0,0);
        long sum=0;for(int i=0;i<count;i++)sum+=samples[i];
        long[] sorted=Arrays.copyOf(samples,count);Arrays.sort(sorted);
        double avg=sum/(double)count;
        return new Snapshot(count,1e9/avg,avg/1e6,sorted[(int)Math.ceil(count*.95)-1]/1e6,sorted[count-1]/1e6);
    }
}
