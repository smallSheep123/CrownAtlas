package cn.crownatlas;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.world.item.Items;
import static cn.crownatlas.ShipWatch.Task.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Server END samples from AtlasSmokeVoyage, before its next player order.
 * Do not issue orders, touch weather, or infer an animation from ship speed. */
final class ShipWatchProbe {
    private final Wayfarer[] actors=new Wayfarer[4];
    private final UUID[] ids=new UUID[4];
    private final double[] u=new double[4],v=new double[4];
    private final boolean[] talking=new boolean[4];
    private final EnumSet<ShipWatch.Task> jobs=EnumSet.noneOf(ShipWatch.Task.class);
    private final EnumSet<Wayfarer.Activity> actions=EnumSet.noneOf(Wayfarer.Activity.class);
    private ShipWatch.Task last=NONE;
    private long prior=-1;
    private int ticks,samples,skips,missing,walks,working,helm,rest,talk,drill,paired,arrivals,assist;
    private int line,glass,cutters,book,needle,helmYielded,current,longest;
    private double gap=Double.POSITIVE_INFINITY,maxStep;
    private static void check(boolean condition,String why){
        if(!condition)throw new IllegalStateException("SHIP_WATCH "+why);
    }
    private static void log(String line){System.out.println("[ATLAS] "+line);}
    private static int slot(Wayfarer person){
        return switch(person.role()){
            case MATE->0;
            case PILOT->1;
            case HAND->2;
            case WATCH->3;
            case RAIDER->-1;
            default->throw new IllegalStateException("unexpected crew role "+person.role());
        };
    }
    void sample(ShipRecord trip,Windship ship,List<Wayfarer> people){
        Arrays.fill(actors,null);
        int rivals=0;
        for(var person:people)if(trip.crew.owns(person)){
            int slot=slot(person);
            if(slot<0){rivals++;continue;}
            check(actors[slot]==null,"duplicate shipboard post");
            actors[slot]=person;
        }
        check(rivals<=1,"duplicate exercise actor");
        for(var a:actors)if(a==null){
            // A transient entity may be absent from the level index during chunk handoff.
            skips++;prior=-1;
            check(++missing<=4,"missing active crew");
            return;
        }
        missing=0;
        long clock=ship.level().getGameTime();
        boolean continuous=prior>=0&&clock==prior+1;
        prior=clock;ticks++;
        var f=ship.frame();
        var parts=ship.getParts();
        for(int i=0;i<4;i++){
            var a=actors[i];
            if(ids[i]==null){
                ids[i]=a.getUUID();
                check(a.identity().equals("deck/"+trip.id+"/"+i),"wrong actor identity");
            }
            check(a.getUUID().equals(ids[i])&&a.isAlive()&&ship.aboard(a),"crew changed or disembarked");
            double x=f.u(a.getX(),a.getZ()),z=f.v(a.getX(),a.getZ());
            check(abs(a.getY()-SailingLane.DECK_Y)<.01,"crew height drift");
            check(abs(x)+.425<ShipFrame.halfWidth(abs(z)+.425),"feet outside deck");
            for(int part=0;part<parts.length;part++){
                var p=parts[part];
                if(p.canBeCollidedWith()&&a.getBoundingBox().intersects(p.getBoundingBox()))
                    throw new IllegalStateException("SHIP_WATCH struck deck part "+part+" "+a.role()+" at "+x+","+z);
            }
            var activity=a.activity();
            actions.add(activity);
            if(continuous){
                double d=hypot(x-u[i],z-v[i]);
                maxStep=max(maxStep,d);
                check(d<.063,"jump between deck positions");
                if(!a.busy()&&!talking[i])check((activity==WALK)==(d>1e-5),"walk pose without local motion");
                if(a.busy()&&talking[i])check(d<1e-5,"walking out of conversation");
            }
            if(a.busy()){check(activity==TALK,"conversation overwritten");talk++;}
            talking[i]=a.busy();u[i]=x;v[i]=z;samples++;
            for(int j=0;j<i;j++){
                gap=min(gap,hypot(x-u[j],z-v[j]));
                check(gap>=.9&&!a.getBoundingBox().intersects(actors[j].getBoundingBox()),"crowded posts");
            }
            switch(activity){
                case WALK->walks++;
                case WORK->working++;
                case REST,SHELTER->rest++;
                case HELM->{helm++;check(i==1&&!trip.course.manual(),"NPC on player's wheel");}
                default->{}
            }
            if(i==1&&trip.course.manual()&&x<-.8)helmYielded++;
            var tool=a.getMainHandItem();
            if(tool.is(Items.LEAD))line++;
            if(tool.is(Items.SPYGLASS))glass++;
            if(tool.is(Items.SHEARS))cutters++;
            if(tool.is(Items.WRITABLE_BOOK))book++;
            if(tool.is(Items.COMPASS))needle++;
        }
        var work=trip.crew.task();
        if(trip.training())drill++;
        if(!trip.onDuty()||trip.training()||trip.course.anchor()||trip.course.sail()==0)
            check(work==NONE,"work during dock, exercise or stop");
        if(work!=last){
            log("SHIP_WATCH_JOB tick="+ticks+" job="+work+" progress="+(int)trip.course.progress()+
                    " wet="+ship.level().isRaining()+" from="+trip.course.from()+" manual="+trip.course.manual()+
                    " previousTicks="+current+" hand="+u[2]+","+v[2]+" lookout="+u[3]+","+v[3]);
            current=0;last=work;
        }
        if(work==NONE)return;
        longest=max(longest,++current);
        int lead=work==EYES?3:2;
        if(trip.crew.helping(work))assist++;
        int port=trip.remaining()<=210?trip.course.to():trip.course.from();
        if(hypot(work.u(port)-u[lead],work.v()-v[lead])<=2.65&&
                (actors[lead].activity()==WORK||actors[lead].activity()==GUARD)){
            jobs.add(work);
            if(work==LINES&&trip.remaining()<=210)arrivals++;
            if(work==REEF&&actors[2].activity()==WORK&&actors[3].activity()==WORK&&
                    u[2]>.45&&u[3]<-.45&&abs(v[2]-5)<1.15&&abs(v[3]-5)<1.15&&
                    actors[2].getMainHandItem().is(Items.LEAD)&&!actors[3].getMainHandItem().isEmpty())paired++;
        }
    }
    void verify(boolean boardOnly,boolean full,boolean storm){
        log(String.format(Locale.ROOT,"SHIP_WATCH ticks=%d samples=%d skips=%d minGap=%.3f maxStep=%.4f "+
                "walk=%d work=%d rest=%d talk=%d helm=%d yielded=%d practice=%d paired=%d assist=%d arrivals=%d "+
                "longest=%d line=%d glass=%d shears=%d book=%d compass=%d poses=%s tasks=%s",
                ticks,samples,skips,gap,maxStep,walks,working,rest,talk,helm,helmYielded,drill,paired,assist,arrivals,
                longest,line,glass,cutters,book,needle,actions,jobs));
        check(ticks>0&&samples==4*ticks&&missing==0,"incomplete server sample");
        if(boardOnly)return;
        check(helm>0&&line>0&&working>0&&walks>0,"no active crew");
        if(full){
            check(jobs.containsAll(List.of(LINES,TRIM,SPLICE,EYES))&&arrivals>0&&longest>=400,
                    "missing full-voyage duties");
            check(glass>0&&cutters>0&&book>0&&needle>0&&rest>0,"missing tool changes or rest");
        }
        if(storm)check(paired>30&&drill>0,"no visible storm exchange or drill");
    }
}
