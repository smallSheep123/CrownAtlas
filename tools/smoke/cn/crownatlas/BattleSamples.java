package cn.crownatlas;

import java.util.Arrays;
import java.util.Locale;

/** QA measurements are in nanoseconds. No screen sampling or logging
 * during a measured interval. The slowest 1% include stalls. */
final class BattleSamples {
    private final long[] nanos;
    private int used;
    BattleSamples(int limit){nanos=new long[limit];}
    void put(long value){
        if(value<=0||used>=nanos.length)throw new IllegalStateException("invalid sample "+value+" at "+used);
        nanos[used++]=value;
    }
    int size(){return used;}
    long get(int i){
        if(i<0||i>=used)throw new IllegalArgumentException("index");
        return nanos[i];
    }
    record Stats(long count,double mean,double p95,double p99,double max,double low,int longCount){
        String format(){
            return String.format(Locale.ROOT,"n=%d avg=%.3f p95=%.3f p99=%.3f worst=%.3f over50=%d",
                    count,mean,p95,p99,max,longCount);
        }
    }
    Stats stats(){
        if(used==0)throw new IllegalStateException("empty window");
        long total=0,tail=0;
        var sorted=Arrays.copyOf(nanos,used);
        Arrays.sort(sorted);
        int k=(used+99)/100,slow=0;
        for(int i=0;i<used;i++){
            total+=sorted[i];
            if(sorted[i]>50_000_000L)slow++;
            if(i>=used-k)tail+=sorted[i];
        }
        return new Stats(used,total/(used*1e6),sorted[(95*used-1)/100]/1e6,sorted[(99*used-1)/100]/1e6,
                sorted[used-1]/1e6,k*1e9/tail,slow);
    }
}
