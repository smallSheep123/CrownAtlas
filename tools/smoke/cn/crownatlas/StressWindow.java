package cn.crownatlas;

import java.io.BufferedWriter;
import java.io.IOException;
import java.util.*;
import static cn.crownatlas.StressFormation.check;

/** The integrated server and client run on different clocks. One row per
 * completed tick, one row per complete inter-frame interval. Never drop a
 * slow interval. No screenshots, logging, sorting or file I/O in a window. */
final class StressWindow {
    static final String TICKS="section,age,gameTime,ns,wheat,copper,moving,advanced,posted,windups,blocks,arrowsTotal,hitsTotal,woundedTotal,hpLostTotal,paths,entities,chunks,usedMiB,ordersNs,probeNs\n";
    static final String FRAMES="section,index,latestAge,ns,rendered,dying\n";
    private static final int LIMIT=24000;
    record Tick(StressFormation.Count count,int entities,int chunks,long used,long orders,long probe){}
    final String name;
    final int start,duration;
    private final BattleSamples frames=new BattleSamples(LIMIT),ticks;
    private final int[] age=new int[LIMIT],drawn=new int[LIMIT],dying=new int[LIMIT];
    private final Tick[] rows;
    private long prev;
    private boolean closed,overflow;
    private volatile int current;
    StressWindow(String name,int start,int duration){
        this.name=name;this.start=start;this.duration=duration;
        rows=new Tick[duration];ticks=new BattleSamples(duration);
    }
    void observe(int n,Tick tick){
        if(rows[n-start]!=null)throw new IllegalStateException("duplicate tick");
        rows[n-start]=tick;
        current=n;
    }
    // The current render's complete entity pass belongs to the time between
    // this END and the previous END. Omit the first partial interval.
    synchronized void frame(long nano,int count,int down){
        if(closed)return;
        if(prev!=0){
            int k=frames.size();
            if(k==LIMIT||nano<=prev){overflow=true;return;}
            frames.put(nano-prev);
            drawn[k]=count;dying[k]=down;age[k]=current;
        }
        prev=nano;
    }
    void interval(int n,long nanos){
        if(ticks.size()!=n-start)throw new IllegalStateException("misaligned tick");
        ticks.put(nanos);
    }
    synchronized void close(){
        closed=true;
        check(!overflow&&frames.size()>1&&ticks.size()==duration,"bad stress sample "+name);
    }
    private int peak(){return Arrays.stream(drawn,0,frames.size()).max().orElseThrow();}
    private double average(){return Arrays.stream(drawn,0,frames.size()).average().orElseThrow();}
    void validate(int size){
        check(closed,"unclosed window "+name);
        int high=0;
        boolean fight=name.equals("fight"),quiet=name.equals("quiet");
        for(int i=0;i<duration;i++){
            Tick row=rows[i];var c=row.count();
            check(row.entities()>=c.living()&&row.chunks()>0&&row.used()>0&&row.probe()>0&&
                    (quiet?row.orders()==0:row.orders()>0),"missing counters "+name+" "+i);
            if(!fight)check(c.living()==(quiet?0:size)&&c.hurt()==0&&c.shots()==0,"contaminated "+name);
            if(name.equals("ranks"))check(c.advanced()==size&&c.posted()>=size*.95,"uneven ranks "+c);
            high=Math.max(high,c.moving());
        }
        for(int k=0;k<frames.size();k++)check(age[k]>=start&&age[k]<start+duration&&
                dying[k]>=0&&dying[k]<=drawn[k]&&drawn[k]<=size,"incomplete render sample "+name);
        check(quiet?peak()==0:peak()>=size/3,"missing soldiers on screen "+name+" peak="+peak());
        if(name.equals("march"))check(high>=size/2,"motion absent");
        if(fight){
            var first=rows[0].count();var last=rows[duration-1].count();
            check(first.living()==size&&last.damage()>first.damage()&&last.shots()>first.shots()&&
                    last.hit()>first.hit()&&last.hurt()>=2&&Arrays.stream(rows).anyMatch(r->r.count().winding()>0),
                    "no real combined combat "+last);
        }
    }
    void write(BufferedWriter server,BufferedWriter client,long origin)throws IOException{
        for(int i=0;i<duration;i++){
            var row=rows[i];var c=row.count();
            server.write(name+","+(start+i)+","+(origin+start+i)+","+ticks.get(i)+","+c.wheat()+","+c.copper()+","+
                    c.moving()+","+c.advanced()+","+c.posted()+","+c.winding()+","+c.guards()+","+c.shots()+","+
                    c.hit()+","+c.hurt()+","+c.damage()+","+c.paths()+","+row.entities()+","+row.chunks()+","+
                    row.used()+","+row.orders()+","+row.probe()+"\n");
        }
        for(int i=0;i<frames.size();i++)client.write(name+","+i+","+age[i]+","+frames.get(i)+","+drawn[i]+","+dying[i]+"\n");
    }
    String summary(int size){
        var f=frames.stats();var t=ticks.stats();
        var c=rows[duration-1].count();
        return String.format(Locale.ROOT,"STRESS_WINDOW roster=%d part=%s frames=%d fps=%.2f low1=%.2f frame99=%.2f "+
                "drawMean=%.2f drawMax=%d wheat=%d copper=%d movingMax=%d advanced=%d posted=%d shots=%d hits=%d "+
                "hurt=%d hpLost=%.3f paths=%d heapMiB=%d orderUs=%.1f probeUs=%.1f mspt %s",
                size,name,f.count(),1000/f.mean(),f.low(),f.p99(),average(),peak(),c.wheat(),c.copper(),
                Arrays.stream(rows).mapToInt(r->r.count().moving()).max().orElseThrow(),c.advanced(),c.posted(),
                c.shots(),c.hit(),c.hurt(),c.damage(),Arrays.stream(rows).mapToInt(r->r.count().paths()).sum(),
                Arrays.stream(rows).mapToLong(Tick::used).max().orElseThrow(),
                Arrays.stream(rows).mapToLong(Tick::orders).average().orElseThrow()/1000,
                Arrays.stream(rows).mapToLong(Tick::probe).average().orElseThrow()/1000,t.format());
    }
}
