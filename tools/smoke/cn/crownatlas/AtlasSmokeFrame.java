package cn.crownatlas;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.renderer.LevelRenderer;

/** One isolated development shot. This helper never decides readiness. */
final class AtlasSmokeFrame {
    static final boolean ACTIVE=Boolean.getBoolean("atlas.drainUploads");
    private int firstReady,firstGate,gateSamples,acceptedAt,readyTick,shotTick;
    private int uploads,observed,maxPending,lastFrame=-1,reviews;
    private long cost,peak;
    private boolean finalReview;

    // Only a small set of already built buffers, once per rendered frame.
    // No waits, sync compilation, queue clearing or renderer state overrides.
    void sample(LevelRenderer renderer,int age,int drawn,int ready,int settle,int stable,boolean still){
        if(firstReady==0)firstReady=age;
        if(!ACTIVE||!still||drawn<10||stable<12||ready<settle-4||ready>=settle+200||
                lastFrame==drawn||!RenderSystem.isOnRenderThread())return;
        var queue=renderer.getChunkRenderDispatcher();
        if(queue==null||queue.getToBatchCount()!=0)return;
        int pending=queue.getToUpload();
        if(pending<=0||pending>12)return;
        lastFrame=drawn;
        long start=System.nanoTime();
        queue.uploadAllPendingUploads();
        long ns=System.nanoTime()-start;
        uploads++;observed+=pending;maxPending=Math.max(maxPending,pending);
        cost+=ns;peak=Math.max(peak,ns);
    }

    // Log the renderer warning once, keeping the total and the state of
    // the exact accepted shot. A waiting actor can take thousands of ticks.
    boolean review(){return ++reviews==1;}
    void gate(int age,boolean review){
        if(firstGate==0)firstGate=age;
        gateSamples++;finalReview=review;
    }
    void accepted(int age,int total){acceptedAt=age;readyTick=total;}
    void snapped(int total){shotTick=total;}
    String report(String label,boolean end,int total){
        return "FRAME_RESULT view="+label+" end="+end+" drain="+ACTIVE+" firstReady="+firstReady+
                " firstGate="+firstGate+" gateSamples="+gateSamples+" accepted="+acceptedAt+
                " lagTicks="+(shotTick-readyTick)+" writeTicks="+(total-shotTick)+
                " reviews="+reviews+" finalReview="+finalReview+" calls="+uploads+
                " pending="+observed+" maxPending="+maxPending+" uploadUs="+cost/1000+" peakUs="+peak/1000;
    }
}
