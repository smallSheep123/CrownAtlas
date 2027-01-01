package cn.crownatlas;

import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** An optional second pair of questions on WestJoin's walk. Only the player
 * moves under test control. Follow the actual rear file across the road. */
final class AtlasSmokeWestWing {
    static final List<String> FRAMES=List.of("neutral","captain","sworn","offer","sent","slope","line","cross","enter")
            .stream().map(n->"regional_west_wing_"+n).toList();
    private enum Step { WATCH,WAIT,VERGE,MEET,LOOK,ASK,ACCEPT,SWORN,FOLLOW,REQUEST,CONFIRM,SENT,
        HILL,OBSERVE,SOUTH,ARMIES,CROSS,ENTER,DONE }
    private static final int CALL=16400,OPEN=17400;
    private final AtlasSmokeWestJoin route;
    private final AtlasSmokeTrailWalk walk;
    private final RoadFighter[] rear=new RoadFighter[3];
    private final Vec3[] last=new Vec3[3];
    private final double[] metres=new double[3];
    private final long[] heard=new long[4];
    private RoadFighter officer;
    private int waiting,turned,crossed,active;
    private boolean reported,quoted;
    private volatile boolean neutral,paused,opened,arrived;
    volatile int offers,sent,arrivals;
    private volatile Step step=Step.WATCH;
    private long clicked;
    AtlasSmokeWestWing(AtlasSmokeWestJoin route,AtlasSmokeTrailWalk walk){this.route=route;this.walk=walk;}

    void neutral(ServerPlayer p,WestCampaign c,long now){
        if(neutral||now<15100)return;
        int seen=0;
        for(int i=0;i<24;i++){
            var f=c.scene.fighter(i);
            if(f==null)continue;
            check(!f.visibleEnemy()&&!f.gateHostile(p)&&f.getHealth()==20,"hostile earlier patrol");
            seen++;
        }
        if(seen==24){
            log("WEST_WING_NEUTRAL prior="+c.batch()+" at="+now+" seen=24");
            neutral=true;
        }
    }

    void click(RoadFighter f,WestClash w,UUID batch,int which){
        long now=f.level().getGameTime();
        if(which==0)officer=f;
        check(f==officer&&!w.wing()&&now<CALL+480&&(which==0||now-heard[which-1]>=8),
                "changed, late or repeated officer click "+which+" at "+now);
        heard[which]=now;
        if(which==2)log("WEST_WING_ASK batch="+batch+
                " at="+now+" captain=0 shift=false ally=1");
    }

    // Before authorization and throughout the halt, nobody may be replaced
    // by new troops. After contact an arrived ally can fall normally.
    private void track(ServerPlayer p,WestCampaign c,WestClash w,int n,long now){
        int i=18+n,bit=1<<n;
        if((active&bit)!=0){
            check(w.arrived(i)&&(w.hp(i)<=0||rear[n]==c.scene.fighter(i)),"lost an admitted soldier "+i);
            return;
        }
        var f=c.scene.fighter(i);
        if(rear[n]==null){
            check(f!=null&&f.getX()<11426&&f.getZ()>7997&&WestRoute.wing(i),"late rear file "+i);
            rear[n]=f;
        }
        check(f!=null&&f==rear[n]&&f.sandIndex()==i&&c.scene.belongs(f)&&f.gateSide()==3&&
                p.serverLevel().getEntity(f.getUUID())==f&&f.getHealth()==20&&f.arrowsSpent()==0&&
                !f.visibleEnemy()&&!f.gateHostile(p),"replaced, injured or hostile soldier "+i+" at "+now);
        var v=f.position();
        if(last[n]!=null){
            double d=last[n].subtract(v).horizontalDistance();
            check(d<.75&&abs(v.y-last[n].y)<=1.01,"skipped step "+i+" "+last[n]+" -> "+v);
            metres[n]+=d;
        }
        last[n]=v;
        if(abs(v.x-11426.5)<1.25&&v.z<7996&&v.z>7993)turned|=bit;
        if(paused&&abs(v.x-11440.5)<1.25&&abs(v.z-7999.85)<.6)crossed|=bit;
        if(now<OPEN)return;
        boolean here=w.arrived(i);
        boolean foe=false;
        for(int j=3;j<24;j+=6)for(int k=j;k<j+3;k++){
            var enemy=c.scene.fighter(k);
            if(enemy==null)continue;
            boolean they=enemy.gateHostile(f),we=f.gateHostile(enemy);
            check(we==they,"asymmetric target "+i+" and "+k);
            foe|=we;
        }
        check(here==foe,"combat eligibility differs from admission "+i+" at "+v);
        if(!here){
            check(v.z<8014.6,"missed the field edge "+i+" at "+v);
            return;
        }
        check(opened&&now>OPEN&&crossed==7&&WestMelee.inside(v)&&v.z>=8014&&metres[n]>55&&
                active==bit-1,"wrong entry order or place "+i+" at "+v);
        active|=bit;
        log("WEST_WING_ENTER batch="+c.batch()+" at="+now+" slot="+i+" id="+f.getUUID()+
                " metres="+metres[n]+" z="+v.z+" hostile=true same=true");
    }

    // The five travelling River Oath guards on the same road retain their
    // own identity. Never let either faction engage them as reinforcements.
    private int bypass(ServerPlayer p,WestCampaign c){
        int seen=0;
        for(int i=0;i<WestBypass.SIZE;i++){
            var f=c.scene.bypass.fighter(i);
            if(f==null)continue;
            check(f.gateSide()==WestBypass.BANNER&&!f.visibleEnemy()&&!f.gateHostile(p)&&
                    f.run().equals(WestBypass.identity(c.batch()))&&!c.scene.belongs(f)&&
                    f.getHealth()==20&&f.arrowsSpent()==0,"passer changed sides");
            for(var a:rear)if(a!=null)check(!f.gateHostile(a)&&!a.gateHostile(f),"rear targeted a traveller");
            seen++;
        }
        return seen;
    }

    void observe(ServerPlayer p,WestCampaign c,WestClash w,long now){
        check(neutral&&w.wing()==(heard[3]>0)&&!w.withdrawn(p.getUUID())&&
                (heard[1]==0||w.ally(p.getUUID())==1),"unauthorized northern march at "+now);
        if(heard[0]==0)return;
        if(!reported&&w.wing()){
            check(heard[2]>0&&now>=heard[3]&&now-heard[3]<=1&&!paused,"no deliberate route confirmation");
            log("WEST_WING_SENT batch="+c.batch()+" at="+now+" captain=0 shift=true slots=18,19,20");
            reported=true;
        }
        if(now>=OPEN){
            check(c.phase()==WestCampaign.Phase.WAR&&c.scene.attended(c.batch())&&
                    w.permits(p.getUUID(),now)&&!WestMelee.inside(p.position())&&
                    p.distanceToSqr(11446.5,p.getY(),8010.5)<1,"missed unarmed field watch "+p.position());
        }
        for(int n=0;n<3;n++)track(p,c,w,n,now);
        if(turned==7&&!paused){
            boolean lined=true;
            for(int n=0;n<3;n++){
                var v=last[n];
                lined&=abs(v.x-(11440.5-2.6*n))<.75&&abs(v.z-7992.5)<.65;
            }
            waiting=lined?waiting+1:0;
            if(waiting==80){
                var copy=WestCampaign.read(c.save(new CompoundTag()));
                check(!copy.locked()&&copy.fight().wing()&&c.batch().equals(copy.batch()),"lost lookout order");
                log("WEST_WING_SHELF batch="+c.batch()+" at="+now+" file=3 wait=80 roundtrip=true");
                paused=true;
            }
        }
        int travellers=bypass(p,c);
        if(now==OPEN){
            int line=0;
            for(int i=0;i<24;i++){
                var f=c.scene.fighter(i);boolean north=i>=18&&i<=20;
                check(f!=null&&WestRoute.wing(i)==north&&w.arrived(i)!=north&&
                        f.visibleEnemy()==(SandFront.side(i)==2)&&!f.gateHostile(p)&&
                        WestMelee.inside(f.position())!=north,"wrong opening roster "+i);
                if(!north)line++;
            }
            check(paused&&crossed==7&&line==21&&w.alive(1)==12&&w.alive(2)==12&&travellers==5,
                    "lost the road or bystanders");
            log("WEST_WING_OPEN batch="+c.batch()+" at="+now+" field="+line+" arriving=3 neutral="+travellers);
            opened=true;
        }
        if(active==7)arrived=true;
    }

    private void next(Step s){step=s;}
    private boolean click(Minecraft mc,long tick,boolean shift,boolean low,boolean ready){
        var f=route.body(mc,0);var p=mc.player;
        mc.options.keyShift.setDown(low);
        if(!route.face(mc,f)||!ready||low!=shift||low!=p.isShiftKeyDown()||tick<clicked+9||
                p.distanceToSqr(f)>2.95*2.95||!p.hasLineOfSight(f))return false;
        check(!f.visibleEnemy()&&p.getMainHandItem().isEmpty()&&RoadPulse.meter()<0&&
                mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"missed the real officer");
        clicked=tick;return true;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot,long tick,boolean shift,boolean invited,boolean joined){
        var p=mc.player;
        check(tick<OPEN+300&&(sent==1||tick<CALL+480),"stalled at "+step+" "+tick+" "+p.position());
        switch(step){
            case WATCH->{
                if(route.photo(mc,shot,0,walk.face(mc,11450,79,7992.5)&&neutral))next(Step.WAIT);
            }
            // Keep the earlier camps outside the scene until the replacement
            // order has actually been issued. Never clear a group for the test.
            case WAIT->{if(tick>=CALL-180&&route.go(mc,11445.5,7999.55))next(Step.VERGE);}
            case VERGE->{if(tick>=CALL)next(Step.MEET);}
            case MEET->{if(route.go(mc,11404.5,7999.22))next(Step.LOOK);}
            case LOOK->{
                var f=route.body(mc,0);
                if(route.photo(mc,shot,1,f!=null&&walk.face(mc,f.getX(),f.getY()+1.3,f.getZ())&&
                        p.distanceTo(f)<11))next(Step.ASK);
            }
            case ASK->{if(click(mc,tick,shift,false,true))next(Step.ACCEPT);}
            case ACCEPT->{if(click(mc,tick,shift,true,invited))next(Step.SWORN);}
            case SWORN->{
                mc.options.keyShift.setDown(!joined);
                route.face(mc,route.body(mc,0));
                if(route.photo(mc,shot,2,joined))next(Step.FOLLOW);
            }
            // Stay on the north shoulder, walking ahead of the captain to
            // start the second conversation. Never click a trailing soldier.
            case FOLLOW->{if(route.go(mc,11426.55,7997.65))next(Step.REQUEST);}
            case REQUEST->{if(click(mc,tick,shift,false,joined))next(Step.CONFIRM);}
            case CONFIRM->{
                if(!quoted)quoted=route.photo(mc,shot,3,offers==1);
                if(click(mc,tick,shift,true,quoted))next(Step.SENT);
            }
            case SENT->{
                mc.options.keyShift.setDown(sent==0);
                route.face(mc,route.body(mc,0));
                if(route.photo(mc,shot,4,sent==1))next(Step.HILL);
            }
            case HILL->{if(route.go(mc,11446.5,7996.7))next(Step.OBSERVE);}
            case OBSERVE->{
                if(route.photo(mc,shot,5,walk.face(mc,11437.9,81.5,7992.5)&&paused))next(Step.SOUTH);
            }
            case SOUTH->{if(route.go(mc,11446.5,8010.5))next(Step.ARMIES);}
            case ARMIES->{
                if(route.photo(mc,shot,6,walk.face(mc,11456,79.5,8023.5)&&tick>=CALL+868))next(Step.CROSS);
            }
            case CROSS->{
                if(route.photo(mc,shot,7,walk.face(mc,11440.5,80.3,8004.6)&&opened))next(Step.ENTER);
            }
            case ENTER->{
                if(route.photo(mc,shot,8,walk.face(mc,11442,79,8016)&&arrived&&arrivals==1&&tick>=OPEN+95))next(Step.DONE);
            }
            case DONE->{return true;}
        }
        return false;
    }

    void verify(ServerPlayer p,WestClash w,WestCampaign copy){
        check(step==Step.DONE&&arrived&&opened&&offers==1&&sent==1&&arrivals==1&&reported&&w.wing()&&
                copy.fight().wing()&&copy.fight().ally(p.getUUID())==1,"missing northern outcome");
        for(int i=18;i<=20;i++)check(copy.fight().arrived(i),"lost admission "+i);
        log("REGIONAL_WEST_WING_OK batch="+copy.batch()+" at="+p.level().getGameTime()+
                " clicks=4 offers=1 sent=1 arrivals=1 same=3 active=3 roundtrip=true unarmed=true hp=20 silver=6");
    }
}
