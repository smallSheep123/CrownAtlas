package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.ArrayList;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.model.HumanoidModel;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLivingEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.WORK;
import static java.lang.Math.*;

/** Inspect a complete, uninterrupted working gesture. A frame counts only
 * after that exact actor has been rendered. Never adjust the animation clock. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeCounterFrames {
    private record Cue(String name,float from,float until){}
    private static final Cue[] FORGE={
            new Cue("start",2,6),new Cue("raise",11.5f,14.5f),new Cue("strike",17.8f,19.6f),
            new Cue("raise2",29.5f,31.5f),new Cue("strike2",34.8f,36.6f),
            new Cue("check",44,48),new Cue("end",56,60)};
    private static final Cue[] SCALE={
            new Cue("start",2,6),new Cue("pinch",12,16),new Cue("pan",19,23),
            new Cue("read",29,36),new Cue("hold",42,45),new Cue("end",56,60)};
    private static AtlasSmokeCounterFrames active;
    private final ArrayList<CompletableFuture<Boolean>> files=new ArrayList<>();
    private final CounterFolk.Member seller;
    private final Cue[] cues;
    private final String bench;
    private Wayfarer target;
    private RuntimeException failure;
    private int actionStart,rendered;
    private float first,elapsed,phase,pitch,right,left;
    private boolean drawn,finished;
    AtlasSmokeCounterFrames(CounterFolk.Member seller){
        this.seller=seller;
        boolean forge=seller.craft()==CounterFolk.Craft.FORGE;
        check(forge||seller.craft()==CounterFolk.Craft.SCALE,"unsupported test bench");
        cues=forge?FORGE:SCALE;bench=forge?"forge":"scale";
    }
    boolean complete(Wayfarer actor){
        if(failure!=null)throw failure;
        if(!finished){
            if(target==null){target=actor;active=this;}
            check(target==actor&&actor.identity().equals(seller.id()),"changed worker");
            return false;
        }
        for(var file:files){
            if(!file.isDone())return false;
            check(file.join(),"missing "+bench+" image");
        }
        check(files.size()==cues.length&&rendered>=24,"incomplete action");
        log("BENCH_PASS bench="+bench+" actor="+actor.getId()+" start="+first+" end="+elapsed+
                " renderFrames="+rendered+" shots="+files.size());
        return true;
    }
    @SubscribeEvent public static void rendered(RenderLivingEvent.Post<?,?> event){
        var r=active;
        if(r==null||event.getEntity()!=r.target||r.failure!=null)return;
        if(!(event.getRenderer().getModel() instanceof HumanoidModel<?> model))return;
        r.drawn=true;
        r.elapsed=r.target.actingFor(r.target.tickCount+event.getPartialTick());
        r.right=model.rightArm.xRot;r.left=model.leftArm.xRot;r.pitch=model.head.xRot;
        int n=r.seller.number(),period=CounterHands.period(n);
        r.phase=(r.elapsed+CounterHands.offset(n))%period*(168f/period);
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        var r=active;
        if(r==null||e.phase!=TickEvent.Phase.END||r.failure!=null)return;
        try{
            if(r.drawn)r.sample(Minecraft.getInstance());
            r.drawn=false;
        }catch(RuntimeException error){r.failure=error;active=null;}
    }
    private void sample(Minecraft mc){
        boolean stable=mc.screen==null&&mc.getOverlay()==null&&mc.options.hideGui&&target.activity()==WORK&&
                mc.player.hasLineOfSight(target)&&target.getMainHandItem().is(seller.hand(WORK));
        int i=files.size();
        var cue=cues[i];
        int start=target.tickCount-Math.round(target.actingFor(target.tickCount));
        int period=CounterHands.period(seller.number());
        float t=phase%62;
        if(i==0){
            // The first view may open mid-swing. Wait for the next full
            // gesture with enough natural working time remaining.
            if(!stable||phase>=124||elapsed<12||elapsed+period*60f/168f+6>=seller.pause(seller.counter())||
                    t<cue.from||t>cue.until)return;
            actionStart=start;first=elapsed;
        }
        check(stable&&start==actionStart&&elapsed>=first&&elapsed-first<period*62f/168f&&phase<124,
                "interrupted "+bench+" action at "+t);
        rendered++;
        if(t<cue.from)return;
        check(t<=cue.until,"missing "+bench+"/"+cue.name+" phase="+t);
        var folder=mc.gameDirectory.toPath().resolve("screenshots").toAbsolutePath().normalize();
        var file=folder.resolve("atlas-bench_"+bench+"_"+i+"_"+cue.name+".png");
        check(!Files.isSymbolicLink(folder)&&Files.notExists(file,LinkOption.NOFOLLOW_LINKS),"existing "+file);
        var saved=new CompletableFuture<Boolean>();
        files.add(saved);
        Screenshot.grab(mc.gameDirectory,file.getFileName().toString(),mc.getMainRenderTarget(),
                message->saved.complete(Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)&&file.toFile().length()>100));
        log("BENCH_FRAME bench="+bench+" cue="+cue.name+" actor="+target.getId()+" time="+elapsed+
                " phase="+t+" right="+right+" left="+left+" head="+pitch+" frame="+rendered);
        if(files.size()==cues.length){finished=true;active=null;}
    }
}
