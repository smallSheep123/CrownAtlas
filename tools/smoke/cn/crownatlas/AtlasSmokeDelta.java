package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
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
import static cn.crownatlas.DeltaLanding.*;
import static cn.crownatlas.SailOrder.CAST;
import static cn.crownatlas.SailOrder.DOWNRIVER;
import static cn.crownatlas.SailOrder.HOLD;
import static cn.crownatlas.SailOrder.REST_EVENT;
import static cn.crownatlas.SailOrder.RESUME;
import static java.lang.Math.*;

/** Two public departures on one packet. The witness never creates a ship,
 * forces a chunk or edits a clock. Only a completed bunk request may skip ticks. */
final class AtlasSmokeDelta implements AtlasSmokeRegional {
    private enum Step { EDGE, PIER, BOARD, CHOICE, CAST, MARK, HOLD, ANCHORED, STERN, BED, WAIT, WAKE,
        SAVE, REJOIN, MIDDLE, RESUME, LANDING, DOCK, RAIL, OFF, SHORE, HIKE, VIEW, BACK, REBOARD }
    private final boolean up;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeDeltaPlan[] legs;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeDeltaWalk path,back;
    private final List<String> frames;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.EDGE;
    private volatile UUID hull;
    private volatile int tick,keys,starts,landed,holds,previews,wakes,crouch;
    private volatile boolean restored,dry,away;
    private long prior=-1,elapsed,preparing=-1;
    private int physical,anchor,arch,sea,salt,off;
    private double bedU,bedV;
    private Vec3 previous;
    private int age,shot,stable,leg=1;
    private boolean writing;

    AtlasSmokeDelta(ServerPlayer p,Path save,String scratch,long seed,boolean up){
        this.up=up;this.save=save;this.scratch=scratch;this.seed=seed;
        legs=new AtlasSmokeDeltaPlan[]{null,AtlasSmokeDeltaPlan.leg(up,1),AtlasSmokeDeltaPlan.leg(up,2)};
        path=new AtlasSmokeDeltaWalk(!up,false);
        back=up?new AtlasSmokeDeltaWalk(false,true):null;
        owner=p.getUUID();previous=p.position();
        var origin=up?FirstStop.CAPE:FirstStop.SPINDLE;
        check(p.blockPosition().equals(origin.feet())&&p.getPersistentData().getBoolean(origin.seen())&&
                previous.distanceToSqr(x(0)-19,66,z(0))<.1&&VoyageBook.get(p.serverLevel()).elapsed==0,
                "wrong estuary departure "+previous);
        var names=new ArrayList<>(List.of("pier","cast1"));
        if(up)names.add("sea");
        names.addAll(List.of("bed1","wake1","rejoin"));
        if(!up)names.add("arch");
        names.add("ferry");
        if(up)names.addAll(List.of("jetty","road","back"));
        names.add("cast2");
        if(up)names.add("arch");
        names.addAll(List.of("bed2","wake2"));
        if(!up)names.add("sea");
        names.addAll(List.of("destination","shore"));
        if(!up)names.add("lookout");
        frames=names.stream().map(k->"regional_delta_"+(up?"up_":"down_")+k).toList();
    }
    @Override public List<String> frames(){return frames;}
    private boolean cape(int dock){return dock==(up?0:2);}
    private double x(int dock){return .5+(dock==1?FERRY_X:cape(dock)?CAPE_X:SpindleLanding.X);}
    private double z(int dock){return .5+(dock==1?FERRY_Z:cape(dock)?CAPE_Z:SpindleLanding.Z);}
    private boolean berth(LakeLaunch t,int i){return i==1?t.atFerry():cape(i)?t.atCape():t.atSpindle();}
    private boolean real(ServerPlayer p,int i){
        return i==1||cape(i)?DeltaLanding.ready(p.serverLevel(),cape(i)):SpindleLanding.ready(p.serverLevel());
    }
    private void solo(ServerPlayer p,Windship ship){
        var l=p.serverLevel();
        int count=0;
        for(var e:l.getAllEntities())if(e instanceof Windship s&&s.river()){
            check(e==ship&&!s.wing()&&hull.equals(e.getUUID()),"duplicate packet");
            count++;
        }
        check(count==1&&!LakeFerry.waterTraffic(l,ship.frame(),ship,p)&&
                PassageClearance.physical(l,ship.frame())==PassageClearance.Status.CLEAR,"obstructed river service");
    }
    private void landmark(ServerPlayer p,Windship s,AtlasSmokeDeltaPlan a,int n){
        int x=s.getBlockX(),z=s.getBlockZ();
        var l=p.serverLevel();
        if(a.cape()&&salt==0&&Relief.coast(x,z)<0){
            var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
            check(chunk!=null&&chunk.getBlockState(new BlockPos(x,62,z)).getFluidState().isSource()&&
                    s.lakeUnderWay()&&s.aboard(p),"dry sea crossing");
            log("DELTA_SALT ship="+hull+" tick="+(salt=n)+" water=true");
        }
        if(n!=a.mark())return;
        check(s.lakeUnderWay()&&s.aboard(p)&&abs(p.getY()-LakeCourse.DECK_Y)<.08&&!s.riverResting(),
                "passenger missed landmark "+n);
        solo(p,s);
        if(a.cape()){
            check(sea==0&&salt>0,"missing sea");
            log("DELTA_SEA ship="+hull+" tick="+(sea=n)+" feet="+p.position());
            return;
        }
        var c=Atlas.at(x,z);
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        check(arch==0&&c.road()&&c.span()&&chunk!=null,"missing bridge");
        for(int y=87;y<=c.y()+1;y++){
            var pos=new BlockPos(x,y,z);
            if(chunk.getBlockState(pos).getCollisionShape(l,pos).isEmpty())continue;
            log("DELTA_ARCH ship="+hull+" tick="+(arch=n)+" deck="+y+" feet="+p.position());
            return;
        }
        throw new IllegalStateException("no physical bridge above traveller");
    }
    private void pause(ServerPlayer p,Windship s,LakeLaunch t,AtlasSmokeDeltaPlan a,int n,long time,long spent){
        var f=s.frame();
        double u=f.u(p.getX(),p.getZ()),v=f.v(p.getX(),p.getZ());
        boolean bed=BerthPassage.berth(u,v);
        if(holds<starts){
            check(keys==starts*4-2&&!bed&&!s.riverResting()&&n>=a.hold()&&n<=a.hold()+15&&
                    n-tick<=1&&SpindleRestPlan.target(t)==a.wake(),"unscheduled anchor "+n);
            physical+=n-tick;tick=anchor=n;
            log("DELTA_HOLD leg="+(++holds)+" tick="+n+" wake="+a.wake());
        }
        if(n>tick){
            check(keys==starts*4-1&&previews==starts&&wakes+1==starts&&preparing>=0&&
                    time-preparing>=49&&time-preparing<=650&&n==a.wake()&&tick==anchor&&spent-elapsed==n-tick&&
                    !s.riverResting()&&bed&&hypot(u-bedU,v-bedV)<.08&&abs(p.getY()-LakeCourse.DECK_Y)<.08&&
                    t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null,"wrong bunk or clock "+n);
            solo(p,s);
            log("DELTA_WAKE leg="+(++wakes)+" from="+anchor+" to="+n+" elapsed="+spent+" warm="+(time-preparing));
            preparing=-1;elapsed=spent;
            return;
        }
        check(n==(wakes==starts?a.wake():anchor),"unexpected anchorage "+n);
        if(s.riverResting()){
            if(preparing<0){
                check(keys==starts*4-1&&previews+1==starts&&t.hasFoot()&&bed,"unrequested preparation");
                preparing=time;previews++;bedU=u;bedV=v;
            }
            check(n==anchor&&bed&&hypot(u-bedU,v-bedV)<.08&&time-preparing<=650,"moved during preview");
        }else check(preparing<0,"bunk request rejected");
    }
    @Override public void sample(ServerPlayer p){
        var state=step;
        if(state==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var pos=p.position();
        long time=l.getGameTime(),spent=b.elapsed;
        // A hit can throw the walker above a perfectly good half-step.
        // Diagnose it before the path or deck checks can obscure the cause.
        if(p.hurtTime>0||p.getHealth()<p.getMaxHealth()){
            var hit=p.getLastDamageSource();
            var source=hit==null?null:hit.getEntity();
            var direct=hit==null?null:hit.getDirectEntity();
            String damage="DELTA_DAMAGE step="+state+" tick="+tick+" feet="+pos+" hp="+p.getHealth()+
                    " cause="+(hit==null?"unknown":hit.getMsgId())+
                    " attacker="+(source==null?"none":source.getType().getDescriptionId()+"@"+source.position())+
                    " direct="+(direct==null?"none":direct.getType().getDescriptionId());
            log(damage);
            throw new IllegalStateException(damage);
        }
        check(p.getUUID().equals(owner)&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&b.onFoot(owner)==0&&b.contract(owner)==null&&
                (prior<0||time>=prior&&time<=prior+1||state==Step.REJOIN&&!restored)&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==time+spent&&
                b.travelTime(time)==l.getDayTime(),"wrong passenger or time "+time+" / "+spent);
        if(spent==elapsed)check(pos.subtract(previous).horizontalDistance()<(starts==landed?1.4:2.5)&&
                abs(pos.y-previous.y)<1.5,"unrequested movement "+previous+" -> "+pos);
        else check(spent>elapsed&&preparing>=0,"unexpected rest "+spent);
        prior=time;previous=pos;
        if(state==Step.EDGE)return;
        var t=LakeLaunch.savedSouth(l);
        if(t==null&&state==Step.PIER)return;
        check(t!=null&&!t.locked()&&t.river()&&!t.convoy(),"wrong packet");
        var actor=l.getEntity(t.ship());
        if(hull==null){
            if(actor==null&&state==Step.PIER)return;
            check(berth(t,0)&&t.tick()==0&&real(p,0)&&pos.distanceToSqr(x(0),66,z(0))<.7,"wrong slip");
            hull=t.ship();
            log("DELTA_PIER ship="+hull+" owner="+owner+" up="+up+" silver=6");
        }
        check(hull.equals(t.ship())&&b.find(hull)==null,"changed estuary ship");
        if(state==Step.HIKE||state==Step.VIEW||state==Step.BACK){
            check(dry&&berth(t,landed)&&t.tick()==legs[landed].last()&&t.visitor()==null&&!t.hasFoot()&&
                    !(actor instanceof Windship boat&&boat.aboard(p)),"away from a different berth");
            if(state==Step.BACK)back.sample(p);else path.sample(p);
            if(up&&state==Step.VIEW&&actor==null)away=true;
            return;
        }
        check(actor instanceof Windship packet&&packet.river()&&!packet.wing()&&!packet.shouldBeSaved(),
                "absent estuary packet "+state);
        var s=(Windship)actor;
        int n=t.tick();
        check(s.position().distanceToSqr(t.pose().x(),LakeCourse.DECK_Y,t.pose().z())<1e-6&&
                s.lakeUnderWay()==t.sailing()&&s.mooring()==t.docked()&&s.openSide()==t.pose().openSide(),
                "wrong hull or rail at "+n);
        if(starts==landed&&t.docked()){
            check(berth(t,landed)&&t.visitor()==null&&n==tick,"ship moved at dock");
            crouch=s.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
            if((state==Step.SHORE||state==Step.REBOARD)&&!s.aboard(p)&&!t.hasFoot()&&p.onGround()&&
                    pos.distanceToSqr(x(landed),66,z(landed))<.7){
                if(state==Step.REBOARD)check(away&&real(p,1),"ferry not restored");
                else if(!dry){
                    check(real(p,landed),"missing landing");solo(p,s);
                    log("DELTA_OFF ship="+hull+" leg="+landed+" feet="+p.position());off++;dry=true;
                }
            }
            return;
        }
        if(starts==landed){
            check(starts<2&&keys==starts*4+1&&t.sailing()&&n<=1&&p.isShiftKeyDown()!=up&&(up||crouch>=5)&&
                    (starts==0||!up||away&&dry),"wrong cast-off "+n);
            tick=0;dry=false;
            log("DELTA_CAST ship="+hull+" leg="+(++starts)+" up="+up+" tick="+n);
        }
        var a=legs[starts];
        check(n>=tick&&t.delta()&&t.capeward()==a.cape()&&t.upstream()==up&&t.pose().equals(a.at(n))&&
                (n==a.last()?t.docked()&&t.visitor()==null:t.owns(owner))&&s.aboard(p),"left scheduled reach "+n);
        if(t.state()==LakeLaunch.State.STOPPED)pause(p,s,t,a,n,time,spent);
        else{
            check(!s.riverResting()&&preparing<0&&n-tick<=1&&holds==wakes&&
                    (wakes<starts||keys>=starts*4),"unsolicited sailing or jump "+tick+" -> "+n);
            if(n>tick){physical++;landmark(p,s,a,n);}
        }
        check(elapsed==spent&&n+(starts==2?legs[1].last():0)==physical+spent,"delta clock mismatch");
        tick=n;
        if(state==Step.REJOIN&&!restored){
            check(reload.done()&&wakes==1&&n==a.wake()&&!t.sailing()&&
                    SpindleRest.atBed(s,p.getX(),p.getZ())&&t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null,
                    "lost the bunk on login");
            solo(p,s);restored=true;
            log("DELTA_REJOIN ship="+hull+" owner="+owner+" tick="+n+" elapsed="+elapsed);
        }
        if(t.docked()){
            check(n==a.last()&&keys==starts*4&&wakes==starts&&berth(t,starts)&&real(p,starts)&&
                    (a.cape()?sea:arch)==a.mark()&&t.save(new CompoundTag()).getInt("v")==6,"wrong landing");
            solo(p,s);
            log("DELTA_BERTH ship="+hull+" leg="+starts+" tick="+n+" physical="+physical+" elapsed="+elapsed);
            landed=starts;
        }
    }

    private void go(Step next){age=stable=0;step=next;}
    private boolean move(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.29);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&(mc.player.horizontalCollision||
                step==Step.BOARD&&mc.player.getY()<66.5))mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean deck(Minecraft mc,Windship s,double u,double v){
        if(s==null||s.lakeUnderWay()||s.riverResting()||!s.aboard(mc.player))return false;
        var f=s.frame();
        boolean there=walk.go(mc,f.wx(u,v),f.wz(u,v),.26);
        stable=there&&mc.player.onGround()?stable+1:0;
        return stable>=10;
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!ready&&!writing)return false;
        writing=!photo.test(mc,frames.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean ready(Minecraft mc,Windship boat,SailOrder key){
        return age>12&&boat!=null&&boat.lakeToken()>0&&mc.player.onGround()&&SailClient.lakeAction(boat,mc.player)==key;
    }
    private void order(Minecraft mc,Windship s,SailOrder key,Step next){
        check(ready(mc,s,key),"missing passenger action "+key);
        log("DELTA_KEY n="+(++keys)+" order="+key+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());go(next);
    }
    private boolean view(Minecraft mc,int n,double y){
        var a=legs[leg];var pose=a.at(min(a.last(),n));
        return walk.face(mc,pose.x(),y,pose.z());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){if(reload.rejoin(mc))go(Step.REJOIN);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;var a=legs[leg];
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(!up&&(step==Step.CAST||step==Step.HOLD&&starts<leg)||
                step==Step.BED||step==Step.WAIT&&previews<leg);
        if(++age%500==0)log("DELTA_WAIT leg="+leg+" step="+step+" tick="+tick+" feet="+p.position());
        check(age<3400,"delta timeout "+step+" tick="+tick+" feet="+p.position());
        Windship s=null;
        if(hull!=null&&step!=Step.HIKE&&step!=Step.BACK)
            for(var boat:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(23)))
                if(hull.equals(boat.getUUID())&&boat.river()&&!boat.wing())s=boat;
        int from=leg-1;
        switch(step){
            case EDGE->{if(move(mc,x(0),z(0)))go(Step.PIER);}
            case PIER->{
                boolean look=walk.face(mc,x(0)+8,70,z(0));
                if(snap(mc,photo,age>18&&look&&s!=null&&s.mooring()&&!s.aboard(p)))go(Step.BOARD);
            }
            case BOARD->{if(move(mc,x(from)+(from==1?-3.3:3.3),z(from)))go(Step.CHOICE);}
            case CHOICE->{
                if(deck(mc,s,-2.1,0)&&!p.isShiftKeyDown()&&ready(mc,s,CAST))go(Step.CAST);
            }
            case CAST->{
                var key=up?CAST:DOWNRIVER;
                boolean look=view(mc,195,70);
                if(snap(mc,photo,look&&p.isShiftKeyDown()!=up&&(up||crouch>=5)&&ready(mc,s,key)))
                    order(mc,s,key,a.early()?Step.MARK:Step.HOLD);
            }
            case MARK->{
                if(starts<leg)break;
                int left=a.mark()-tick;
                if(left>190){view(mc,tick+112,68);break;}
                boolean look=a.cape()?view(mc,tick+140,70):view(mc,a.mark(),89);
                check(writing||left>(a.cape()?-110:12),"missed physical landmark");
                if(snap(mc,photo,look&&left<=(a.cape()?0:132)&&s!=null&&s.lakeUnderWay()))
                    go(a.early()?Step.HOLD:Step.LANDING);
            }
            case HOLD->{
                if(starts<leg)break;
                view(mc,tick+114,68);
                check(tick<a.hold()+14,"missed anchorage");
                if(tick>=a.hold()&&ready(mc,s,HOLD))order(mc,s,HOLD,Step.ANCHORED);
            }
            case ANCHORED->{
                if(holds==leg&&age>18&&ready(mc,s,RESUME)){
                    check(s.riverBed()&&!s.riverResting()&&!SpindleRest.atBed(s,p.getX(),p.getZ()),"bad mooring");
                    go(Step.STERN);
                }
            }
            case STERN->{if(deck(mc,s,-2.7,-6.65))go(Step.BED);}
            case BED->{
                if(s==null)break;
                var f=s.frame();
                boolean look=walk.face(mc,f.wx(-2.7,-7.65),67.08,f.wz(-2.7,-7.65));
                if(snap(mc,photo,look&&p.isShiftKeyDown()&&ready(mc,s,REST_EVENT)))
                    order(mc,s,REST_EVENT,Step.WAIT);
            }
            case WAIT->{if(wakes==leg)go(Step.WAKE);}
            case WAKE,REJOIN->{
                boolean look=view(mc,a.early()?tick+150:a.mark(),a.cape()?70:87);
                boolean same=tick==a.wake()&&ready(mc,s,RESUME)&&!s.riverResting()&&s.aboard(p)&&
                        s.position().distanceToSqr(a.at(tick).x(),67,a.at(tick).z())<.01&&
                        SpindleRest.atBed(s,p.getX(),p.getZ())&&(step!=Step.REJOIN||restored);
                stable=same?stable+1:0;
                if(snap(mc,photo,stable>=20&&look)){
                    if(leg==1&&step==Step.WAKE){
                        reload=AtlasSmokeFreeMarchSave.atDelta(mc,save,scratch,seed,a);go(Step.SAVE);
                    }else go(Step.MIDDLE);
                }
            }
            case MIDDLE->{if(deck(mc,s,-2.1,0))go(Step.RESUME);}
            case RESUME->{
                if(view(mc,tick+150,69)&&ready(mc,s,RESUME))order(mc,s,RESUME,a.early()?Step.LANDING:Step.MARK);
            }
            case LANDING->{
                if(tick<a.last()-220){view(mc,tick+110,68);break;}
                boolean look=walk.face(mc,x(leg)+(leg==1?4:-4),69,z(leg)-3);
                if(snap(mc,photo,tick>=a.last()-142&&tick<a.last()&&look&&s!=null&&s.lakeUnderWay()))go(Step.DOCK);
                else check(writing||tick<a.last(),"missed real approach");
            }
            case DOCK->{
                if(landed<leg||!ready(mc,s,CAST))break;
                if(!up&&leg==1){leg=2;go(Step.CHOICE);}
                else go(Step.RAIL);
            }
            case RAIL->{if(move(mc,x(leg)+(leg==1?-3.3:3.3),z(leg)))go(Step.OFF);}
            case OFF->{if(move(mc,x(leg),z(leg)))go(Step.SHORE);}
            case SHORE->{
                boolean look=walk.face(mc,x(leg)+(leg==1?-8:8),70,z(leg));
                if(snap(mc,photo,dry&&age>18&&look&&s!=null&&s.mooring()&&!s.aboard(p))){
                    if(up&&leg==2)return true;
                    go(Step.HIKE);
                }
            }
            case HIKE->{if(path.drive(mc))go(Step.VIEW);}
            case VIEW->{
                boolean look=up?walk.face(mc,FORK_X+21,77,FORK_Z-2):walk.face(mc,LOOKOUT+42,67,CAPE_Z+80);
                if(snap(mc,photo,age>18&&look&&(!up||away))){
                    if(!up)return true;
                    go(Step.BACK);
                }
            }
            case BACK->{if(back.drive(mc))go(Step.REBOARD);}
            case REBOARD->{
                boolean look=walk.face(mc,x(1)-8,70,z(1));
                if(snap(mc,photo,age>20&&look&&s!=null&&s.mooring()&&!s.aboard(p))){leg=2;go(Step.BOARD);}
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        check(shot==frames.size()&&starts==2&&landed==2&&holds==2&&wakes==2&&previews==2&&keys==8&&
                arch==DeltaCourse.bridge(up)&&sea==DeltaCourse.sea(up)&&salt==(up?144:14080)&&
                restored&&reload.done()&&off==(up?2:1)&&dry&&p.onGround()&&t!=null&&berth(t,2)&&
                t.visitor()==null&&!t.hasFoot()&&hull.equals(t.ship())&&t.tick()==legs[2].last()&&
                b.coins(owner)==6&&b.elapsed==elapsed&&l.getDayTime()==l.getGameTime()+elapsed&&
                physical+elapsed==legs[1].last()+legs[2].last()&&
                (up?away&&step==Step.SHORE&&p.distanceToSqr(x(2),66,z(2))<.7:
                        step==Step.VIEW&&p.distanceToSqr(LOOKOUT+.5,72,CAPE_Z+.5)<.7),"incomplete estuary sailing");
        log("REGIONAL_DELTA_OK ship="+hull+" owner="+owner+" up="+up+" keys=8 rests=2 saved=true dry=true"+
                " physical="+physical+" elapsed="+elapsed+" silver=6 clock=true feet="+p.position());
    }
}
