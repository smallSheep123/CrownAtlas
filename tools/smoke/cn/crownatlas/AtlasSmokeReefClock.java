package cn.crownatlas;

import java.util.Arrays;

/** Consecutive frame-end stamps. No clipping or removal of late frames. */
final class AtlasSmokeReefClock {
    static final long WARM=5_000_000_000L, WINDOW=60_000_000_000L;
    private final long warmStart;
    private long start,previous;
    private long[] data=new long[16_384];
    private int count;
    private boolean started;
    AtlasSmokeReefClock(long warmStart){this.warmStart=warmStart;}
    boolean ready(long now){return !started&&now-warmStart>=WARM;}
    boolean stamp(long now){
        if(!started){
            if(ready(now)){
                started=true;start=previous=now;
            }
            return false;
        }
        if(now-previous<=0||previous-start>=WINDOW)throw new IllegalStateException("non-contiguous reef clock");
        if(count==data.length)data=Arrays.copyOf(data,2*count);
        data[count++]=now-previous;
        previous=now;
        return previous-start>=WINDOW;
    }
    record Stats(int n,long ns,long warmNs,double meanMs,double p50Ms,double p95Ms,double p99Ms,
                 double maxMs,double averageFps,double slowOnePctFps){}
    Stats summary(){
        long elapsed=previous-start;
        if(!started||elapsed<WINDOW||count<2)throw new IllegalStateException("short reef window");
        long[] ordered=Arrays.copyOf(data,count);
        Arrays.sort(ordered);
        int tail=(count+99)/100;
        long slow=0;
        for(int i=count-tail;i<count;i++)slow+=ordered[i];
        return new Stats(count,elapsed,start-warmStart,elapsed*1e-6/count,
                percentile(ordered,50),percentile(ordered,95),percentile(ordered,99),
                ordered[count-1]*1e-6,1e9*count/elapsed,1e9*tail/slow);
    }
    private static double percentile(long[] sorted,int pct){
        return sorted[(sorted.length*pct+99)/100-1]*1e-6;
    }
    long[] samples(){return Arrays.copyOf(data,count);}
}
