package cn.crownatlas;

import cn.crownatlas.AtlasSmokeViews.View;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.FootTraffic.Purpose.*;
import static cn.crownatlas.FootTraffic.Purpose.WATER;
import static cn.crownatlas.Wayfarer.Activity.*;
import static net.minecraft.world.level.block.Blocks.*;
import static java.lang.Math.*;

/** Observer only. The ordinary survey driver holds W twice and moves its
 * own camera between stops. No entity placement, forced goals or timeouts
 * that turn into a successful result. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeFootTraffic {
    private static final String[] ORDER={"gate","north","court","eaves","dusk","away","back"};
    private static volatile Trip active;

    @SubscribeEvent
    public static void stopped(net.minecraftforge.event.server.ServerStoppedEvent event){
        var prior=active;
        if(prior!=null&&prior.level.getServer()==event.getServer())active=null;
    }
    static void visit(ServerPlayer p,View v){
        if(!v.name().contains("_southwalk_")){active=null;return;}
        if(active==null)active=new Trip(p);
        var t=active;
        if(t.problem!=null)throw t.problem;
        if(t.row>=0){
            check(t.ready,"incomplete street observation");
            if(t.row<2)check(t.startZ-t.playerZ>(t.row==0?35:22),"did not walk the street");
        }
        int row=t.row+1;
        check(row<ORDER.length&&v.name().endsWith("_"+ORDER[row]),"street route order");
        t.ticks=t.held=0;t.startZ=t.playerZ=p.getZ();t.ready=false;t.row=row;
    }
    static boolean ready(View v){
        var t=active;
        if(t==null||!v.name().contains("_southwalk_"))return true;
        if(t.problem!=null)throw t.problem;
        return t.ready;
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void sample(TickEvent.ServerTickEvent e){
        var t=active;
        if(t==null||t.row<0||e.phase!=TickEvent.Phase.END||t.problem!=null||t.level.getServer()!=e.getServer())return;
        try{t.observe();}
        catch(RuntimeException ex){t.problem=ex;}
    }
    private static final class Person {
        final StreetLifeRoutes.Route route;
        final FootTraffic.Purpose job;
        final UUID id;
        int body=-1,births,seen=-1,stuck;
        double walked;
        boolean delivered,returned,emptyPail,fullPail;
        Vec3 last,parked;
        Person(ServerLevel level,StreetLifeRoutes.Route r){
            route=r;job=FootTraffic.job(r.id());id=Wayfarer.stableId(level,r.id());
        }
        private boolean close(Wayfarer mob,int n){
            var s=route.stops()[n];
            return mob.distanceToSqr(s.x()+.5,s.y(),s.z()+.5)<1.1;
        }
        void see(Wayfarer mob,int now){
            check(seen!=now&&id.equals(mob.getUUID())&&route.role()==mob.role()&&mob.isAlive()&&
                    !mob.isInWaterOrBubble(),"wrong body "+job);
            if(seen==now-1){
                var delta=mob.position().subtract(last);
                double d=delta.horizontalDistance();
                check(mob.getId()==body&&d<.50&&abs(delta.y)<.75,"jump "+job+" "+delta+" at "+last);
                stuck=mob.activity()==WALK&&d<.01?stuck+1:0;
                check(stuck<80,"not advancing "+job+" at "+last);
                walked+=d;
            }else{
                check(mob.getId()!=body,"old body reappeared "+job);
                if(parked!=null)check(parked.distanceToSqr(mob.position())<.04,"lost position "+job);
                body=mob.getId();births++;stuck=0;
            }
            last=mob.position();seen=now;
            if(mob.activity()==WORK){
                check(close(mob,route.outward()),"loitering on the road "+job+" at "+last);
                if(!delivered)log("FOOT_DEST job="+job+" tick="+now+" at="+last+" metres="+walked);
                delivered=true;
            }
            if(delivered&&mob.activity()==IDLE&&close(mob,0))returned=true;
            if(job==WATER&&mob.activity()==WALK){
                check(mob.getMainHandItem().isEmpty(),"two visible pails");
                if(!delivered){
                    check(!mob.hauling(),"water before reaching cistern");
                    emptyPail=true;
                }else if(mob.hauling())fullPail=true;
            }
            if(mob.activity()==WALK||mob.activity()==WORK)
                check(mob.getMainHandItem().is(job.prop(mob.activity())),"missing cargo "+job);
        }
    }
    private static final class Trip {
        final ServerPlayer visitor;
        final ServerLevel level;
        final Person[] people=new Person[5];
        final Wayfarer[] live=new Wayfarer[5];
        final HashSet<UUID> all=new HashSet<>();
        volatile RuntimeException problem;
        volatile boolean ready;
        int row=-1,ticks,held,time,peak,totalPeak,exits,maxScans,maxProbes,paired,near,overlap;
        double startZ,playerZ,playerWalk;
        StreetLife.Calls previous;
        Trip(ServerPlayer p){
            visitor=p;level=p.serverLevel();
            for(var r:FootTraffic.routes()){
                var who=new Person(level,r);people[who.job.ordinal()]=who;
            }
        }
        void fixture(int x,int y,int z,Block block){
            var c=level.getChunkSource().getChunkNow(x>>4,z>>4);
            check(c!=null&&c.getBlockState(new BlockPos(x,y,z)).is(block),"shop missing "+x+","+y+","+z);
        }
        void observe(){
            time++;ticks++;
            check(ticks<=2100,"street timeout "+ORDER[row]);
            if(row<2){
                double dz=playerZ-visitor.getZ();
                check(abs(dz)<.65&&!visitor.isPassenger()&&!visitor.getAbilities().flying,"player jump "+dz);
                playerWalk+=max(0,dz);playerZ=visitor.getZ();
            }
            all.clear();java.util.Arrays.fill(live,null);
            int count=0,walking=0,covered=0,sleeping=0,delivered=0,returned=0;
            boolean touching=false;
            Wayfarer watch=null;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer mob){
                check(all.add(mob.getUUID()),"duplicate street actor");
                if(mob.identity().equals("redwork/3"))watch=mob;
                var job=FootTraffic.job(mob.identity());
                if(job==null)continue;
                var who=people[job.ordinal()];
                check(level.getEntity(who.id)==mob,"not indexed "+job);
                who.see(mob,time);
                count++;live[job.ordinal()]=mob;
                if(ticks>3)check(visitor.distanceToSqr(mob)<=101*101,"not retired "+job);
                if(mob.activity()==WALK){
                    walking++;
                    if(row<2&&visitor.distanceToSqr(mob)<25)near++;
                }
                if(mob.activity()==SHELTER&&!level.canSeeSky(mob.blockPosition().above())
                        &&!level.isRainingAt(mob.blockPosition()))covered++;
                if(mob.activity()==REST&&!level.canSeeSky(mob.blockPosition().above()))sleeping++;
            }
            for(int i=0;i<people.length;i++){
                var who=people[i];
                if(who.seen==time-1)exits++;
                if(who.delivered)delivered++;
                if(who.returned)returned++;
                var a=live[i];
                if(a==null)continue;
                if(watch!=null)check(a.distanceToSqr(watch)>.36,"blocked patrol");
                for(int j=0;j<i;j++)if(live[j]!=null&&a.distanceToSqr(live[j])<.32)touching=true;
            }
            overlap=touching?overlap+1:0;
            check(overlap<4,"sustained pedestrian overlap");
            var one=live[PEDDLER.ordinal()];var two=live[FootTraffic.Purpose.WATER.ordinal()];
            if(one!=null&&two!=null&&one.activity()==WALK&&two.activity()==WALK&&
                    one.distanceToSqr(two)<12.25&&one.getZ()<-1408&&one.getZ()>-1418&&
                    one.getDeltaMovement().z*two.getDeltaMovement().z>0)paired++;
            var calls=StreetLife.streetCalls(level);
            if(previous!=null){
                maxProbes=max(maxProbes,calls.probes()-previous.probes());
                maxScans=max(maxScans,calls.scans()-previous.scans());
            }
            previous=calls;
            peak=max(peak,count);totalPeak=max(totalPeak,all.size());
            check(peak<=5&&maxProbes<=95&&maxScans<=5&&level.getForcedChunks().isEmpty(),"street budget");
            if(ready)return;
            if(ticks%200==0)for(var who:people)log("FOOT_TRACE stop="+ORDER[row]+" ticks="+ticks+
                    " job="+who.job+" pos="+who.last+" live="+(who.seen==time)+" delivered="+who.delivered);
            boolean enough=switch(row){
                case 0 -> walking>=1&&count>=3&&ticks>=50;
                case 1 -> count==5&&walking>=2&&ticks>=15;
                case 2 -> delivered==5&&returned>=1&&people[WATER.ordinal()].emptyPail&&people[WATER.ordinal()].fullPail;
                case 3 -> level.isRaining()&&covered==5;
                case 4,6 -> sleeping==5;
                case 5 -> count==0&&exits>=5;
                default -> false;
            };
            held=enough?held+1:0;
            if(held<(row<3?1:18))return;
            if(row==2){
                fixture(-75,158,-1428,BARREL);
                fixture(-75,159,-1428,FLOWER_POT);
                fixture(-81,156,-1418,SPRUCE_DOOR);
                fixture(-65,156,-1467,SPRUCE_DOOR);
                fixture(-82,159,-1440,WATER_CAULDRON);
            }
            if(row==4)for(var who:people)who.parked=who.last;
            log("FOOT_STOP stop="+ORDER[row]+" ticks="+ticks+" present="+count+" walk="+walking+
                    " delivered="+delivered+" returned="+returned+" dry="+covered+" night="+sleeping);
            if(row==6){
                double distance=0;
                for(var who:people){
                    check(who.births>=2&&who.walked>18,"missing return or short walk "+who.job);
                    distance+=who.walked;
                }
                check(near>0&&playerWalk>57&&peak==5&&maxProbes>0&&maxScans>0,"incomplete walk");
                log("FOOT_PASS jobs=5 filled=true player="+playerWalk+" metres="+distance+" peak="+peak+" total="+totalPeak+
                        " exits="+exits+" pairTicks="+paired+" nearTicks="+near+" scans="+maxScans+
                        " probes="+maxProbes+" elapsed="+time);
            }
            ready=true;
        }
    }
}
