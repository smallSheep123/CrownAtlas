package cn.crownatlas;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** Public controls only. The server witness never creates a launch, opens
 * chunks, adjusts time, moves a player or commits a quote. Only the two
 * advertised bunk crossings are permitted to advance by more than a tick. */
final class AtlasSmokeSpindleRest implements AtlasSmokeRegional {
    private enum Step { EDGE,PIER,BOARD,CHOICE,CAST,SAIL,OUTSIDE,STERN,BED,CANCEL,AWAKE,
        RETRY,WAIT,WAKE,MIDDLE,RESUME,BRIDGE,QUAY,DOCK,RAIL,OFF,LAND }
    private static final SailOrder[] KEYS={DOWNRIVER,HOLD,REST_EVENT,WAKE,REST_EVENT,RESUME,HOLD,REST_EVENT,RESUME};
    private static final List<String> SHOTS=List.of("pier","cast","bed1","cancel","wait","wake1",
            "arch1","bed2","wake2","arch2","quay","land").stream().map(s->"regional_spindle_rest_"+s).toList();
    private static final double X=SouthLanding.X+.5,Z=SouthLanding.Z+.5;
    private static final double END_X=SpindleLanding.X+.5,END_Z=SpindleLanding.Z+.5;
    private static final double U=-2.7,V=-6.65;
    private static final int LAST=SpindleCourse.last(false);
    private static int arch(int i){return SpindleCourse.bridge(false,i);}
    private static int holdAt(int i){return i==0?112:arch(0)+200;}
    private static int wakeAt(int i){return arch(i)-240;}
    private final UUID owner;
    private final AtlasSmokeCanvasSpan.Handoff relay;
    private final long inherited;
    private final int purse;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.EDGE;
    private volatile UUID hull;
    private volatile int tick,keys,holds,beds,wakes,crouch,previews;
    private volatile boolean started,cancelled,landed,dry;
    private int arches,physical,heldAt;
    private long previousTime=-1,elapsed,preparing=-1;
    private Vec3 previous;
    private double bedU,bedV;
    private int age,shot,cycle,stable;
    private boolean writing,sawWaiting;

    AtlasSmokeSpindleRest(ServerPlayer p){
        relay=null;inherited=0;purse=6;
        owner=p.getUUID();previous=p.position();
        var l=p.serverLevel();
        check(p.blockPosition().equals(FirstStop.VINEYARD.feet())&&p.getPersistentData().getBoolean(FirstStop.VINEYARD.seen())&&
                previous.distanceToSqr(X-19,66,Z)<.1&&VoyageBook.get(l).coins(owner)==6&&VoyageBook.get(l).elapsed==0,
                "wrong Vineyard rest start "+previous);
    }
    static List<String> labels(){return SHOTS;}
    AtlasSmokeSpindleRest(ServerPlayer p,AtlasSmokeCanvasSpan.Handoff relay){
        this.relay=relay;owner=relay.owner();inherited=relay.elapsed();purse=3;
        previous=relay.feet();previousTime=relay.gameTime();step=Step.PIER;
        relay.inTransit(p,0);
        check(previous.equals(p.position())&&previous.distanceToSqr(X,66,Z)<.65&&p.onGround()&&
                SouthLanding.ready(p.serverLevel()),"not at the same Vineyard landing");
    }
    @Override public List<String> frames(){return SHOTS;}

    private void solo(ServerPlayer p,Windship boat){
        var l=p.serverLevel();
        int count=0;
        for(var e:l.getAllEntities())if(e instanceof Windship s&&s.river()){
            check(e==boat&&hull.equals(s.getUUID())&&!s.wing(),"unexpected river hull");
            count++;
        }
        check(count==1&&!LakeFerry.waterTraffic(l,boat.frame(),boat,p)&&
                PassageClearance.physical(l,boat.frame())==PassageClearance.Status.CLEAR,
                "obstructed single crossing "+boat.position());
    }
    private void bridge(ServerPlayer p,Windship boat,int n){
        if(arches>=2||n!=arch(arches))return;
        int x=boat.getBlockX(),z=boat.getBlockZ();
        var c=Atlas.at(x,z);var l=p.serverLevel();
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        check(c.span()&&c.road()&&chunk!=null&&wakes==arches+1&&boat.lakeUnderWay()&&
                abs(p.getY()-LakeCourse.DECK_Y)<.08&&boat.aboard(p),"crossing a missing arch or a sleeping passenger");
        solo(p,boat);
        for(int y=87;y<=c.y()+1;y++){
            var at=new BlockPos(x,y,z);
            if(chunk.getBlockState(at).getCollisionShape(l,at).isEmpty())continue;
            log("NAP_ARCH n="+(++arches)+" tick="+n+" deck="+y+" feet="+p.position());
            return;
        }
        throw new IllegalStateException("no real bridge overhead "+x+","+z);
    }
    private void stopped(ServerPlayer p,LakeLaunch trip,Windship s,int n,long time,long clock){
        var f=s.frame();
        double u=f.u(p.getX(),p.getZ()),v=f.v(p.getX(),p.getZ());
        boolean here=BerthPassage.berth(u,v);
        if(holds==wakes&&holds<2&&n>=holdAt(holds)){
            check(n<=holdAt(holds)+15&&arches==holds&&keys==(holds==0?2:7)&&!here&&
                    !s.riverResting()&&n-tick<=1,"unexpected drop of anchor "+n);
            // A stop received after the level tick includes that final
            // ordinary stride. Neither case grants the bunk an extra tick.
            if(n>tick){physical++;tick=n;}
            heldAt=n;
            log("NAP_HOLD n="+(++holds)+" tick="+n+" outside=true feet="+p.position());
        }
        if(n>tick){
            check(wakes<2&&cancelled&&keys==(wakes==0?5:8)&&previews==wakes+2&&preparing>=0&&
                    !s.riverResting()&&n==wakeAt(wakes)&&tick==heldAt&&arches==wakes&&
                    clock-elapsed==n-tick&&time-preparing>=49&&time-preparing<=650&&here&&
                    hypot(u-bedU,v-bedV)<.08&&abs(p.getY()-LakeCourse.DECK_Y)<.08&&
                    trip.hasFoot()&&trip.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null,
                    "unexpected rest arrival "+tick+" -> "+n+" at "+u+","+v+" offset="+clock);
            solo(p,s);
            log("NAP_WAKE n="+(wakes+1)+" from="+tick+" to="+n+" held="+(time-preparing)+
                    " skipped="+(n-tick)+" elapsed="+clock+" feet="+p.position());
            elapsed=clock;preparing=-1;wakes++;
            return;
        }
        check(holds>wakes?n==heldAt:wakes>0&&n==wakeAt(wakes-1),"unrequested layover "+n);
        if(beds<holds&&step==Step.BED&&p.onGround()&&here){
            check(hypot(u-U,v-V)<.55&&n==heldAt,"not on the marked bedding");
            log(String.format(Locale.ROOT,"NAP_BED n=%d tick=%d u=%.3f v=%.3f",++beds,n,u,v));
        }
        if(s.riverResting()){
            if(preparing<0){
                check(previews<3&&beds==holds&&holds==wakes+1&&keys==(previews==0?3:previews==1?5:8)&&
                        (previews==0||cancelled)&&here&&trip.hasFoot(),"invalid preparation");
                preparing=time;bedU=u;bedV=v;previews++;
            }
            check(n==heldAt&&time-preparing<=650&&here&&hypot(u-bedU,v-bedV)<.08,
                    "moved during preparation");
        }else if(preparing>=0){
            check(previews==1&&!cancelled&&keys==4&&here&&hypot(u-bedU,v-bedV)<.08&&
                    clock==0&&time>preparing&&n==heldAt&&trip.hasFoot(),"cancellation moved or charged the traveller");
            log("NAP_CANCEL tick="+n+" held="+(time-preparing)+" elapsed=0 silver="+purse);
            preparing=-1;cancelled=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        var l=p.serverLevel();var b=VoyageBook.get(l);var pos=p.position();
        // Only subtract the frozen lake offset in this leg's arithmetic.
        // The real world clock and saved ledger must keep the full amount.
        long time=l.getGameTime(),clock=b.elapsed-inherited;
        if(relay!=null)relay.inTransit(p,clock);
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==purse&&b.onFoot(owner)==0&&b.contract(owner)==null&&
                (previousTime<0||time>=previousTime&&time-previousTime<=1)&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==time+inherited+clock&&b.travelTime(time)==l.getDayTime(),"unexpected traveller or calendar "+time+" / "+clock);
        if(clock==elapsed)check(pos.subtract(previous).horizontalDistance()<(started&&!landed?2.5:1.4)&&
                abs(pos.y-previous.y)<1.5,"unrequested displacement "+previous+" -> "+pos);
        else check(clock>elapsed&&preparing>=0,"unrequested calendar advance "+elapsed+" -> "+clock);
        previousTime=time;previous=pos;
        if(phase==Step.EDGE)return;
        var trip=LakeLaunch.savedSouth(l);
        if(trip==null&&phase==Step.PIER)return;
        check(trip!=null&&!trip.locked()&&trip.river()&&!trip.convoy(),"wrong river service");
        var actor=l.getEntity(trip.ship());
        if(hull==null){
            if(actor==null&&phase==Step.PIER)return;
            check(trip.atVineyard()&&trip.tick()==(relay==null?0:SouthCourse.last(false))&&SouthLanding.ready(l)&&
                    pos.distanceToSqr(X,66,Z)<.7,"wrong boarding point");
            hull=trip.ship();
            log("NAP_PIER ship="+hull+" silver="+purse+" feet="+pos);
        }
        check(hull.equals(trip.ship())&&b.find(hull)==null&&actor instanceof Windship ship&&
                ship.river()&&!ship.wing()&&!ship.shouldBeSaved(),"changed passenger hull");
        var s=(Windship)actor;
        // A previously arrived packet retains the completed SouthCourse
        // counter until the actual DOWNRIVER command starts a new leg.
        int n=trip.tick();
        if(relay!=null&&!started&&trip.docked()){
            check(n==SouthCourse.last(false)&&trip.atVineyard()&&!trip.spindle()&&!trip.upstream(),
                    "replaced Vineyard packet before departure");
            n=0;
        }
        var pose=SpindleCourse.at(false,n);
        check(n>=tick&&trip.pose().equals(pose)&&trip.sailing()==s.lakeUnderWay()&&trip.docked()==s.mooring()&&
                s.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6,"hull, berth or course mismatch "+n);
        if(!started&&trip.docked()){
            check(trip.atVineyard()&&n==0&&trip.visitor()==null,"changed departure");
            crouch=s.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
            return;
        }
        if(!started){
            check(keys==1&&trip.sailing()&&n<=1&&p.isShiftKeyDown()&&crouch>=5,"wrong passenger departure");
            started=true;
        }
        check(trip.spindle()&&!trip.upstream()&&(n==LAST?trip.docked()&&trip.visitor()==null:trip.owns(owner))&&
                (landed||s.aboard(p)),"wrong leg or passenger "+n);
        if(trip.state()==LakeLaunch.State.STOPPED)stopped(p,trip,s,n,time,clock);
        else{
            check(!s.riverResting()&&preparing<0&&n-tick<=1&&holds==wakes&&
                    (wakes==0||keys>=(wakes==1?6:9)),"unrequested sailing or jump "+tick+" -> "+n);
            if(n>tick){physical++;bridge(p,s,n);}
        }
        check(clock==elapsed&&n==physical+elapsed,"course and clocks disagree "+physical+" + "+elapsed+" vs "+n);
        tick=n;
        if(!landed&&trip.docked()){
            check(n==LAST&&trip.atSpindle()&&arches==2&&wakes==2&&keys==9&&cancelled&&
                    trip.save(new CompoundTag()).getInt("v")==5&&SpindleLanding.ready(l),"missed Spindle landing");
            solo(p,s);
            log("NAP_BERTH ship="+hull+" tick="+n+" physical="+physical+" elapsed="+elapsed+" v=5");
            landed=true;
        }
        if(landed&&phase==Step.LAND&&p.onGround()&&!s.aboard(p)&&!trip.hasFoot()&&
                pos.distanceToSqr(END_X,66,END_Z)<.7)dry=true;
    }

    private void go(Step next){age=stable=0;step=next;}
    private boolean move(Minecraft mc,double x,double z){
        var p=mc.player;
        boolean there=walk.go(mc,x,z,.29);
        if(mc.options.keyUp.isDown()&&p.onGround()&&(p.horizontalCollision||step==Step.BOARD&&p.getY()<66.5))
            mc.options.keyJump.setDown(true);
        return there&&p.onGround();
    }
    private boolean deck(Minecraft mc,Windship s,double u,double v){
        if(s==null||s.lakeUnderWay()||s.riverResting()||!s.aboard(mc.player))return false;
        var f=s.frame();
        boolean there=walk.go(mc,f.wx(u,v),f.wz(u,v),.26);
        stable=there&&mc.player.onGround()?stable+1:0;
        return stable>=10;
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,SHOTS.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean ready(Minecraft mc,Windship boat,SailOrder key){
        return age>12&&boat!=null&&boat.lakeToken()>0&&mc.player.onGround()&&SailClient.lakeAction(boat,mc.player)==key;
    }
    private void order(Minecraft mc,Windship s,SailOrder key,Step next){
        check(keys<KEYS.length&&key==KEYS[keys]&&ready(mc,s,key),"wrong passenger control "+key);
        log("NAP_KEY n="+(++keys)+" order="+key+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());
        go(next);
    }
    private boolean look(Minecraft mc,int n,double y){
        var ahead=SpindleCourse.at(false,min(LAST,n));
        return walk.face(mc,ahead.x(),y,ahead.z());
    }
    private boolean bedding(Minecraft mc,Windship s){
        if(s==null)return false;
        var f=s.frame();
        return walk.face(mc,f.wx(U,-7.65),67.08,f.wz(U,-7.65));
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(switch(step){
            case CAST,BED,RETRY->true;
            case SAIL->!started;
            case OUTSIDE->holds>cycle;
            case CANCEL->previews==0;
            case WAIT->previews<cycle+2;
            default->false;
        });
        if(++age%500==0)log("NAP_WAIT step="+step+" tick="+tick+" feet="+p.position());
        check(age<1600,"rest timeout "+step+" tick="+tick+" feet="+p.position());
        Windship boat=null;
        if(hull!=null)for(var s:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(23)))
            if(hull.equals(s.getUUID())&&s.river()&&!s.wing())boat=s;
        switch(step){
            case EDGE->{if(move(mc,X,Z))go(Step.PIER);}
            case PIER->{
                boolean view=walk.face(mc,X+8,70,Z);
                if(snap(mc,photo,age>18&&view&&boat!=null&&boat.mooring()&&!boat.aboard(p)))go(Step.BOARD);
            }
            case BOARD->{if(move(mc,X+3.3,Z))go(Step.CHOICE);}
            case CHOICE->{if(!p.isShiftKeyDown()&&ready(mc,boat,CAST))go(Step.CAST);}
            case CAST->{
                boolean view=walk.face(mc,X+4,68,Z+42);
                if(snap(mc,photo,view&&crouch>=5&&p.isShiftKeyDown()&&ready(mc,boat,DOWNRIVER)))
                    order(mc,boat,DOWNRIVER,Step.SAIL);
            }
            case SAIL->{
                look(mc,tick+115,68);
                check(tick<holdAt(cycle)+14,"missed anchorage");
                if(tick>=holdAt(cycle)&&ready(mc,boat,HOLD))order(mc,boat,HOLD,Step.OUTSIDE);
            }
            case OUTSIDE->{
                if(holds>cycle&&age>=20&&p.isShiftKeyDown()&&boat!=null&&!boat.lakeUnderWay()){
                    check(boat.riverBed()&&!boat.riverResting()&&SailClient.lakeAction(boat,p)==RESUME,
                            "centre of the deck offered a bunk");
                    go(Step.STERN);
                }
            }
            case STERN->{if(deck(mc,boat,U,V))go(Step.BED);}
            case BED->{
                boolean view=bedding(mc,boat);
                if(snap(mc,photo,view&&beds>cycle&&p.isShiftKeyDown()&&ready(mc,boat,REST_EVENT)))
                    order(mc,boat,REST_EVENT,cycle==0?Step.CANCEL:Step.WAIT);
            }
            case CANCEL->{
                if(previews==1&&!p.isShiftKeyDown()&&ready(mc,boat,WAKE))order(mc,boat,WAKE,Step.AWAKE);
            }
            case AWAKE->{
                boolean view=bedding(mc,boat);
                if(snap(mc,photo,view&&cancelled&&ready(mc,boat,RESUME)))go(Step.RETRY);
            }
            case RETRY->{if(p.isShiftKeyDown()&&ready(mc,boat,REST_EVENT))order(mc,boat,REST_EVENT,Step.WAIT);}
            case WAIT->{
                if(!sawWaiting)sawWaiting=snap(mc,photo,previews>=2&&boat!=null&&boat.riverResting()&&
                        SailClient.lakeAction(boat,p)==WAKE);
                if(sawWaiting&&wakes>cycle)go(Step.WAKE);
            }
            case WAKE->{
                var pose=SpindleCourse.at(false,wakeAt(cycle));
                var f=pose.frame();
                boolean view=look(mc,arch(cycle),cycle==0?86:81);
                boolean here=boat!=null&&!boat.riverResting()&&!boat.lakeUnderWay()&&boat.aboard(p)&&p.onGround()&&
                        boat.position().distanceToSqr(pose.x(),67,pose.z())<.01&&
                        BerthPassage.berth(f.u(p.getX(),p.getZ()),f.v(p.getX(),p.getZ()))&&
                        SailClient.lakeAction(boat,p)==RESUME;
                stable=here?stable+1:0;
                if(snap(mc,photo,stable>=20&&view))go(Step.MIDDLE);
            }
            case MIDDLE->{if(deck(mc,boat,-2.1,0))go(Step.RESUME);}
            case RESUME->{
                boolean view=look(mc,arch(cycle),cycle==0?86:81);
                if(view&&tick==wakeAt(cycle)&&ready(mc,boat,RESUME))order(mc,boat,RESUME,Step.BRIDGE);
            }
            case BRIDGE->{
                int left=arch(cycle)-tick;
                check(writing||left>12,"missed the real bridge");
                boolean view=look(mc,arch(cycle),cycle==0?89:83);
                if(snap(mc,photo,view&&left<=138&&boat!=null&&boat.lakeUnderWay())){
                    if(cycle==0){cycle++;go(Step.SAIL);}
                    else go(Step.QUAY);
                }
            }
            case QUAY->{
                if(tick<LAST-230){look(mc,tick+125,68);break;}
                check(writing||tick<LAST,"missed final approach");
                boolean view=walk.face(mc,END_X-4,68.5,END_Z-6);
                if(snap(mc,photo,view&&tick>=LAST-155&&boat!=null&&boat.lakeUnderWay()))go(Step.DOCK);
            }
            case DOCK->{if(landed&&ready(mc,boat,CAST))go(Step.RAIL);}
            case RAIL->{if(move(mc,END_X+3.3,END_Z))go(Step.OFF);}
            case OFF->{if(move(mc,END_X,END_Z))go(Step.LAND);}
            case LAND->{
                boolean view=walk.face(mc,END_X+8,70,END_Z);
                return snap(mc,photo,age>18&&view&&dry&&boat!=null&&boat.mooring()&&!boat.aboard(p));
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        check(step==Step.LAND&&shot==SHOTS.size()&&keys==9&&cancelled&&started&&landed&&dry&&sawWaiting&&
                holds==2&&beds==2&&previews==3&&wakes==2&&arches==2&&physical+elapsed==LAST&&elapsed>14900&&
                t!=null&&t.atSpindle()&&t.tick()==LAST&&t.ship().equals(hull)&&t.visitor()==null&&
                b.coins(owner)==purse&&b.elapsed==inherited+elapsed&&l.getDayTime()==l.getGameTime()+b.elapsed&&
                p.onGround()&&p.position().distanceToSqr(END_X,66,END_Z)<.7&&
                l.getEntity(hull) instanceof Windship s&&s.mooring()&&!s.aboard(p),"incomplete rest sailing");
        log("REGIONAL_SPINDLE_REST_OK ship="+hull+" keys=9 cancelled=1 rests=2 arches=2 solo=true dry=true silver="+purse+" tick="+
                LAST+" physical="+physical+" elapsed="+elapsed+" clock=true feet="+p.position());
    }
    AtlasSmokeCanvasSpan.Handoff spindle(ServerPlayer p){
        check(relay!=null,"no incoming packet");
        verify(p);
        var next=relay.ashore(p,elapsed);
        log("CANVAS_SPINDLE packet="+hull+" owner="+owner+" tick="+tick+" elapsed="+next.elapsed()+
                " game="+next.gameTime()+" silver=3 grams=4000 feet="+next.feet());
        return next;
    }
    /** Survey the actual path to and from the bedding for each permissible
     * command latency. A delayed HOLD changes the ship's heading and deck
     * collision strips, but not which bridge the passenger must see. */
    public static void main(String...args){
        int points=0,skipped=0;
        var deck=new DeckFloor();
        for(int i=0;i<2;i++){
            int to=wakeAt(i);
            if(SpindleRestPlan.target(false,to)!=-1||to+240!=arch(i))throw new AssertionError("unsafe wake");
            skipped+=to-holdAt(i);
            for(int late=0;late<=15;late++){
                int from=holdAt(i)+late;
                if(SpindleRestPlan.target(false,from)!=to||from>=to)throw new AssertionError("lost offer "+from);
                for(int n:new int[]{from,to}){
                    var f=SpindleCourse.at(false,n).frame();
                    for(int j=0;j<=66;j++){
                        double t=j/66.,u=-2.1+(U+2.1)*t,v=V*t,x=f.wx(u,v),z=f.wz(u,v);
                        int row=(int)round(z-f.z());
                        if(!f.covers(x,z,-.36)||!deck.slice(f,row)||x<deck.minX||x>deck.maxX||
                                j==66&&!BerthPassage.berth(f.u(x,z),f.v(x,z))||
                                j==0&&BerthPassage.berth(f.u(x,z),f.v(x,z)))
                            throw new AssertionError("inaccessible deck point "+n+" "+j);
                        points++;
                    }
                }
            }
        }
        if(SHOTS.size()!=12||KEYS.length!=9||skipped!=15019||LAST-skipped!=1503)throw new AssertionError("unexpected plan");
        System.out.println("NAP_PLAN keys=9 frames=12 points="+points+" wake="+wakeAt(0)+"/"+wakeAt(1)+
                " nominal="+(LAST-skipped)+" elapsed="+skipped);
    }
}
