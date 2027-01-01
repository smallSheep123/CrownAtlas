package cn.crownatlas;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LakeSpanLanding.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Ordinary keys throughout. The only jumps allowed are three completed
 * rest requests. Both arms of both harbours remain live during a transfer. */
final class AtlasSmokeLakeSpan implements AtlasSmokeRegional {
    private enum Step { WALK,PIER,BOARD,CHOICE,CAST,SAIL,ANCHOR,STERN,BED,WAIT,WAKE,SAVE,LOGIN,
        MIDDLE,RESUME,DOCK,EDGE,OFF,LAND,CHANGE,LOCAL,JOIN,END }
    private final AtlasSmokeSpanPlan plan;
    private final boolean back;
    private final MarchDelivery.Ticket parcel;
    private final int silver;
    private final List<String> shots;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeSpanWalk approach,transfer;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.WALK;
    private volatile UUID hull,departing,connecting;
    private volatile int tick,keys,holds,previews,wakes,sights;
    private volatile boolean cast,restored,arrived,dry,aboard;
    private long time=-1,elapsed,preparing=-1;
    private int physical,anchor;
    private double bedU,bedV;
    private Vec3 last;
    private int age,leg,shot,steady;
    private boolean writing;

    AtlasSmokeLakeSpan(ServerPlayer p,Path save,String scratch,long seed,boolean back){
        this(p,save,scratch,seed,back,null);
    }
    static AtlasSmokeLakeSpan withCanvas(ServerPlayer p,Path save,String scratch,long seed,MarchDelivery.Ticket parcel){
        check(parcel!=null&&parcel.kind()==MarchDelivery.Kind.CANVAS&&parcel.pay()==5,"unexpected west stand parcel");
        return new AtlasSmokeLakeSpan(p,save,scratch,seed,false,parcel);
    }
    private AtlasSmokeLakeSpan(ServerPlayer p,Path save,String scratch,long seed,boolean back,MarchDelivery.Ticket parcel){
        this.parcel=parcel;silver=parcel==null?6:3;
        this.save=save;this.scratch=scratch;this.seed=seed;this.back=back;
        plan=new AtlasSmokeSpanPlan(back);shots=plan.shots();
        approach=new AtlasSmokeSpanWalk(back,true);transfer=new AtlasSmokeSpanWalk(!back,false);
        owner=p.getUUID();last=p.position();
        var b=VoyageBook.get(p.serverLevel());
        // The through journey reaches the same boards entirely on foot.
        // It must never acquire a Whiteport start marker.
        check(p.blockPosition().equals(plan.preset().feet())&&p.getPersistentData().getBoolean(preset().seen())&&
                (parcel==null||!p.getPersistentData().getBoolean(FirstStop.WHITEPORT.seen()))&&
                b.elapsed==0&&assets(b),"wrong lake start "+last);
    }
    FirstStop preset(){return parcel==null?plan.preset():FirstStop.MAIN;}
    private boolean assets(VoyageBook b){
        return !b.locked()&&b.coins(owner)==silver&&java.util.Objects.equals(parcel,b.parcels.ticket(owner))&&
                RoadLoad.parcels(b,owner)==(parcel==null?0:4000);
    }
    @Override public List<String> frames(){return shots;}
    private static double x(boolean bay){return (bay?BAY_X:WHITE_X)+.5;}
    private static double z(boolean bay){return (bay?BAY_Z:WHITE_Z)+.5;}
    private static LakeLaunch local(ServerLevel l,boolean bay){
        return bay?LakeLaunch.savedSouth(l):l.getDataStorage().get(LakeLaunch::read,LakeLaunch.KEY);
    }
    private static void coast(LakeLaunch t,UUID id,boolean bay){
        check(t!=null&&t.docked()&&id.equals(t.ship())&&t.river()==bay&&!t.span()&&!t.convoy()&&
                t.visitor()==null&&t.tick()==0&&t.pose().equals(bay?SouthCourse.at(false,0):LakeCourse.at(0)),
                "local service left its own berth");
    }
    private void clock(LakeLaunch t,VoyageBook b,Vec3 at,long game,long day){
        check(t!=null&&!t.locked()&&t.span()&&!t.river()&&!t.convoy()&&t.upstream()==back&&
                t.state()==LakeLaunch.State.STOPPED&&t.owns(owner)&&t.tick()==plan.wake(0)&&
                t.ship().equals(hull)&&t.rejoin(owner,at.x,at.y,at.z)!=null&&
                assets(b)&&b.contract(owner)==null&&b.elapsed==elapsed&&elapsed>0&&
                day==game+elapsed,"changed crossing, footprint or passage clock");
    }
    CompoundTag anchored(ServerPlayer p,Vec3 feet){
        var l=p.serverLevel();var t=LakeLaunch.savedSpan(l);
        clock(t,VoyageBook.get(l),feet,l.getGameTime(),l.getDayTime());
        coast(local(l,back),departing,back);
        check(owner.equals(p.getUUID())&&p.position().distanceToSqr(feet)<.04&&
                l.getEntity(hull) instanceof Windship s&&s.span()&&s.aboard(p)&&!s.lakeUnderWay()&&
                !s.riverResting()&&SpindleRest.atBed(s,p.getX(),p.getZ()),"not back on the same bedding");
        return t.save(new CompoundTag());
    }
    private static CompoundTag file(Path save,String key)throws IOException{
        return NbtIo.readCompressed(save.resolve("data").resolve(key+".dat").toFile()).getCompound("data");
    }
    void disk(Path save,CompoundTag world,Vec3 feet,CompoundTag before)throws IOException{
        var tag=file(save,LakeLaunch.SPAN_KEY);
        var t=LakeLaunch.readSpan(tag);var b=VoyageBook.read(file(save,"crownatlas_voyages_v1"));
        clock(t,b,feet,world.getLong("Time"),world.getLong("DayTime"));
        coast(back?LakeLaunch.readSouth(file(save,LakeLaunch.SOUTH_KEY)):
                LakeLaunch.read(file(save,LakeLaunch.KEY)),departing,back);
        check(tag.equals(before)&&"span".equals(tag.getString("leg"))&&tag.getInt("v")==1&&
                "STOPPED".equals(tag.getString("state"))&&owner.equals(tag.getCompound("deck").getUUID("who")),
                "lost span or mixed harbour saves");
        log("SPAN_DISK ship="+hull+" local="+departing+" tick="+t.tick()+" elapsed="+b.elapsed+" v=1 leg=span");
        if(parcel!=null)log("CANVAS_DISK world="+scratch+" owner="+owner+" ship="+hull+
                " silver="+b.coins(owner)+" grams="+RoadLoad.parcels(b,owner)+" pay="+parcel.pay());
    }

    private static void clear(ServerPlayer p,Windship ship){
        var l=p.serverLevel();
        check(!LakeFerry.waterTraffic(l,ship.frame(),ship,p)&&
                PassageClearance.physical(l,ship.frame())==PassageClearance.Status.CLEAR,
                "blocked live lake deck "+ship.position());
    }
    // Old services may stream out on a long trip. At a transfer they must
    // coexist as two real, independently boardable hulls at different slips.
    private UUID pair(ServerPlayer p,Windship ship,boolean bay){
        var l=p.serverLevel();var old=local(l,bay);
        check(old!=null&&old.ship()!=null&&!old.ship().equals(hull),"missing local service");
        coast(old,old.ship(),bay);
        var actor=l.getEntity(old.ship());
        check(actor instanceof Windship s&&s.lake()&&s.river()==bay&&!s.span()&&!s.wing()&&s.mooring()&&
                !s.shouldBeSaved()&&s.position().distanceToSqr(old.pose().x(),67,old.pose().z())<.001&&
                !ship.aboard(p)&&ship.mooring()&&ready(l,bay)&&
                (bay?LakeCourse.southBay(l):LakeCourse.landing(l)),"missing shore transfer "+bay);
        int n=0;
        for(var e:l.getAllEntities())if(e instanceof Windship w&&w.lake()&&!w.isRemoved()){
            check(e==ship||e==actor,"extra ship at the harbour");n++;
        }
        check(n==2,"missing ship at the harbour");
        clear(p,ship);clear(p,(Windship)actor);
        return old.ship();
    }

    // Observe a real, loaded piece of each island closest to the bow.
    private static BlockPos point(int sight){
        return switch(sight){
            case 0->new BlockPos(IsleWatch.LOOK_X,IsleWatch.LOOK_Y,IsleWatch.LOOK_Z);
            case 1->new BlockPos(4836,73,899);
            default->new BlockPos(5495,70,1028);
        };
    }
    private void witness(ServerPlayer p,Windship s,int n){
        if(sights==3||n!=plan.mark(sights))return;
        int i=plan.sight(sights);
        var m=point(i);
        Block expected=switch(i){case 0->WAXED_CUT_COPPER;case 1->OAK_LOG;default->HAY_BLOCK;};
        var c=p.serverLevel().getChunkSource().getChunkNow(m.getX()>>4,m.getZ()>>4);
        check(c!=null&&c.getBlockState(m).is(expected)&&s.aboard(p)&&s.lakeUnderWay()&&!s.riverResting()&&
                hypot(s.getX()-m.getX(),s.getZ()-m.getZ())<100,"missing physical "+plan.name(sights)+" at "+m);
        clear(p,s);
        log("SPAN_SIGHT ship="+hull+" name="+plan.name(sights)+" tick="+n+" awake=true feet="+p.position());
        sights++;
    }

    private void paused(ServerPlayer p,Windship s,LakeLaunch t,int n,long now,long spent){
        var f=s.frame();
        double u=f.u(p.getX(),p.getZ()),v=f.v(p.getX(),p.getZ());
        boolean bed=BerthPassage.berth(u,v);
        if(holds==wakes&&holds<3&&keys==holds*3+2){
            check(!bed&&!s.riverResting()&&n>=plan.hold(holds)&&n<=plan.hold(holds)+15&&
                    n-tick<=1&&SpindleRestPlan.target(t)==plan.wake(holds),"unexpected stop "+n);
            physical+=n-tick;tick=anchor=n;
            log("SPAN_HOLD n="+(holds+1)+" tick="+n+" wake="+plan.wake(holds));
            holds++;
        }
        if(n>tick){
            check(wakes<3&&keys==holds*3&&previews==holds&&wakes+1==holds&&preparing>=0&&
                    now-preparing>=49&&now-preparing<=650&&n==plan.wake(wakes)&&tick==anchor&&spent-elapsed==n-tick&&
                    !s.riverResting()&&bed&&hypot(u-bedU,v-bedV)<.08&&abs(p.getY()-67)<.08&&
                    t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null,"wrong lake rest "+tick+" -> "+n);
            clear(p,s);
            log("SPAN_WAKE n="+(wakes+1)+" from="+anchor+" to="+n+" elapsed="+spent+" warm="+(now-preparing));
            preparing=-1;elapsed=spent;wakes++;
            return;
        }
        check(holds>0&&n==(wakes==holds?plan.wake(holds-1):anchor),"slipped anchor "+n);
        if(s.riverResting()){
            if(preparing<0){
                check(keys==holds*3&&previews+1==holds&&t.hasFoot()&&bed,"unrequested bunk");
                preparing=now;previews++;bedU=u;bedV=v;
            }
            check(n==anchor&&bed&&hypot(u-bedU,v-bedV)<.08&&now-preparing<=650,"moved during preparation");
        }else check(preparing<0,"failed lake rest");
    }
    @Override public void sample(ServerPlayer p){
        var state=step;
        if(state==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var pos=p.position();
        long now=l.getGameTime(),spent=b.elapsed;
        check(p.getUUID().equals(owner)&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&assets(b)&&b.onFoot(owner)==0&&b.contract(owner)==null&&
                (time<0||now>=time&&now<=time+1||state==Step.LOGIN&&!restored)&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==now+spent&&
                b.travelTime(now)==l.getDayTime(),"wrong lake passenger or time "+now+" / "+spent);
        if(spent==elapsed)check(pos.subtract(last).horizontalDistance()<(cast&&!arrived?2.5:1.4)&&
                abs(pos.y-last.y)<1.5,"unrequested movement "+last+" -> "+pos);
        else check(spent>elapsed&&preparing>=0,"unexpected crossing "+spent);
        time=now;last=pos;
        if(state==Step.WALK){approach.sample(p);return;}
        var t=LakeLaunch.savedSpan(l);
        check(t!=null&&!t.locked()&&t.span()&&t.longReach()&&!t.river()&&!t.convoy()&&
                t.upstream()==back&&t.length()==plan.last(),"wrong ship service");
        var actor=l.getEntity(t.ship());
        if(hull==null&&actor==null&&state==Step.PIER)return;
        check(actor instanceof Windship w&&w.span()&&w.lake()&&!w.river()&&!w.wing()&&!w.shouldBeSaved(),
                "missing lake ship at "+state+" tick="+tick);
        var s=(Windship)actor;
        int n=t.tick();
        if(hull==null){
            check(state==Step.PIER&&t.docked()&&t.atSpanBay()==back&&n==0&&
                    pos.distanceToSqr(x(back),66,z(back))<.6,"wrong starting bank");
            hull=t.ship();
            departing=pair(p,s,back);
            log("SPAN_PIER ship="+hull+" local="+departing+" owner="+owner+" back="+back+" silver="+silver);
        }
        check(hull.equals(t.ship())&&b.find(hull)==null&&n>=tick&&t.pose().equals(plan.at(n))&&
                s.position().distanceToSqr(t.pose().x(),67,t.pose().z())<1e-6&&s.lakeUnderWay()==t.sailing()&&
                s.mooring()==t.docked()&&s.openSide()==t.pose().openSide(),"unexpected crossing hull or position "+n);
        if(t.docked()&&(!cast||arrived)){
            check(t.atSpanBay()==(back!=arrived)&&t.visitor()==null&&n==tick,"ship changed while docked");
            if(state==Step.LAND&&!dry&&p.onGround()&&!s.aboard(p)&&!t.hasFoot()&&
                    pos.distanceToSqr(x(!back),66,z(!back))<.6){
                connecting=pair(p,s,!back);
                check(!departing.equals(connecting),"local launch followed the passenger across the lake");
                log("SPAN_LAND ship="+hull+" local="+connecting+" bay="+!back+" feet="+pos);
                dry=true;
            }
            if(state==Step.CHANGE)transfer.sample(p);
            if(dry){
                var other=local(l,!back);
                coast(other,connecting,!back);
                check(!t.hasFoot()&&!s.aboard(p),"old ticket on the crossing");
                if(state==Step.END&&p.onGround()&&l.getEntity(connecting) instanceof Windship w&&w.aboard(p)&&
                        other.hasFoot()&&other.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null)aboard=true;
            }
            return;
        }
        if(!cast){
            check(keys==1&&t.sailing()&&n<=1&&!p.isShiftKeyDown(),"wrong cast-off");
            cast=true;
        }
        check((n==plan.last()?t.docked()&&t.visitor()==null:t.owns(owner))&&s.aboard(p)&&t.hasFoot(),
                "left the span deck at "+n);
        if(t.state()==LakeLaunch.State.STOPPED)paused(p,s,t,n,now,spent);
        else{
            check(!s.riverResting()&&preparing<0&&n-tick<=1&&holds==wakes&&keys>=wakes*3+1,
                    "unsolicited sailing "+tick+" -> "+n);
            if(n>tick){physical++;witness(p,s,n);}
        }
        check(spent==elapsed&&n==physical+elapsed,"lost span ticks "+n+" "+physical+"+"+elapsed);
        tick=n;
        if(state==Step.LOGIN&&!restored){
            check(reload.done()&&wakes==1&&n==plan.wake(0)&&!t.sailing()&&SpindleRest.atBed(s,p.getX(),p.getZ()),
                    "wrong waking point on login");
            clear(p,s);restored=true;
            log("SPAN_REJOIN ship="+hull+" owner="+owner+" tick="+n+" elapsed="+elapsed);
        }
        if(t.docked()){
            check(keys==10&&n==plan.last()&&restored&&sights==3&&wakes==3&&t.atSpanBay()!=back&&
                    ready(l,!back),"unfinished arrival");
            clear(p,s);
            log("SPAN_BERTH ship="+hull+" tick="+n+" physical="+physical+" elapsed="+elapsed);
            arrived=true;
        }
    }

    private void go(Step next){age=steady=0;step=next;}
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,shots.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean move(Minecraft mc,double x,double z){
        var p=mc.player;
        boolean close=walk.go(mc,x,z,.28);
        if(mc.options.keyUp.isDown()&&p.onGround()&&(p.horizontalCollision||
                (step==Step.BOARD||step==Step.JOIN)&&p.getY()<66.5))mc.options.keyJump.setDown(true);
        return close&&p.onGround();
    }
    private boolean deck(Minecraft mc,Windship s,double u,double v){
        if(s==null||s.lakeUnderWay()||s.riverResting()||!s.aboard(mc.player))return false;
        var f=s.frame();
        boolean close=walk.go(mc,f.wx(u,v),f.wz(u,v),.26);
        steady=close&&mc.player.onGround()?steady+1:0;
        return steady>=10;
    }
    private boolean prompt(Minecraft mc,Windship s,SailOrder key){
        return age>12&&s!=null&&s.lakeToken()>0&&mc.player.onGround()&&SailClient.lakeAction(s,mc.player)==key;
    }
    private void press(Minecraft mc,Windship s,SailOrder k,Step next){
        check(s.span()&&prompt(mc,s,k),"wrong lake prompt "+k);
        log("SPAN_KEY n="+(++keys)+" order="+k+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());go(next);
    }
    private boolean bow(Minecraft mc,int n){
        var m=plan.at(min(plan.last(),n));
        return walk.face(mc,m.x(),69,m.z());
    }
    private boolean island(Minecraft mc){
        var m=point(plan.sight(leg));
        return walk.face(mc,m.getX()+.5,m.getY()-(plan.sight(leg)==0?12:1),m.getZ()+.5);
    }
    private void sailing(Minecraft mc,Windship ship,BiPredicate<Minecraft,String> photo){
        if(!cast)return;
        if(plan.before(leg)&&holds==plan.rest(leg)){
            int hold=plan.hold(holds);
            bow(mc,tick+106);
            check(tick<hold+14,"missed stop "+hold);
            if(tick>=hold&&prompt(mc,ship,HOLD))press(mc,ship,HOLD,Step.ANCHOR);
            return;
        }
        if(leg==3){
            if(tick<plan.last()-260){bow(mc,tick+145);return;}
            boolean look=walk.face(mc,x(!back),69,z(!back));
            check(writing||tick<plan.last(),"missed reverse approach");
            if(snap(mc,photo,look&&tick>=plan.last()-185&&ship!=null&&ship.lakeUnderWay()))go(Step.DOCK);
            return;
        }
        int left=plan.mark(leg)-tick;
        if(left>165){bow(mc,tick+120);return;}
        check(writing||left> -130,"missed photo "+plan.name(leg));
        boolean look=island(mc);
        if(snap(mc,photo,look&&sights==leg+1&&ship!=null&&ship.lakeUnderWay()&&ship.aboard(mc.player)))leg++;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){if(reload.rejoin(mc))go(Step.LOGIN);return false;}
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.BED||step==Step.WAIT&&previews<holds);
        if(++age%650==0)log("SPAN_WAIT step="+step+" leg="+leg+" tick="+tick+" feet="+p.position());
        check(age<2800,"lake crossing timeout "+step+" tick="+tick+" feet="+p.position());
        Windship s=null,local=null;
        if(hull!=null&&step!=Step.CHANGE)
            for(var candidate:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(22))){
                if(hull.equals(candidate.getUUID())&&candidate.span())s=candidate;
                if(candidate.getUUID().equals(connecting)&&candidate.lake()&&!candidate.span()&&!candidate.wing())local=candidate;
            }
        boolean bay=!back;
        switch(step){
            case WALK->{if(approach.drive(mc))go(Step.PIER);}
            case PIER->{
                boolean look=walk.face(mc,x(back)+(back?8:0),69,z(back)+(back?0:8));
                if(snap(mc,photo,age>=18&&look&&s!=null&&s.mooring()&&!s.aboard(p)))go(Step.BOARD);
            }
            case BOARD->{if(move(mc,x(back)+(back?3.3:0),z(back)+(back?0:3.3)))go(Step.CHOICE);}
            case CHOICE->{if(deck(mc,s,-2.1,0)&&!p.isShiftKeyDown()&&prompt(mc,s,CAST))go(Step.CAST);}
            case CAST->{
                boolean look=bow(mc,200);
                if(snap(mc,photo,look&&prompt(mc,s,CAST)))press(mc,s,CAST,Step.SAIL);
            }
            case SAIL->sailing(mc,s,photo);
            case ANCHOR->{
                if(holds>wakes&&age>=18&&prompt(mc,s,RESUME)){
                    check(s.riverBed()&&!s.riverResting()&&!SpindleRest.atBed(s,p.getX(),p.getZ()),"no bed at stop");
                    go(Step.STERN);
                }
            }
            case STERN->{if(deck(mc,s,-2.7,-6.65))go(Step.BED);}
            case BED->{
                if(s==null)break;
                var f=s.frame();
                boolean look=walk.face(mc,f.wx(-2.7,-7.65),67.08,f.wz(-2.7,-7.65));
                if(snap(mc,photo,look&&p.isShiftKeyDown()&&prompt(mc,s,REST_EVENT)))press(mc,s,REST_EVENT,Step.WAIT);
            }
            case WAIT->{if(wakes==holds)go(Step.WAKE);}
            case WAKE,LOGIN->{
                boolean look=leg<3?island(mc):walk.face(mc,x(bay),69,z(bay));
                boolean same=tick==plan.wake(wakes-1)&&prompt(mc,s,RESUME)&&!s.riverResting()&&s.aboard(p)&&
                        s.position().distanceToSqr(plan.at(tick).x(),67,plan.at(tick).z())<.01&&
                        SpindleRest.atBed(s,p.getX(),p.getZ())&&(step!=Step.LOGIN||restored);
                steady=same?steady+1:0;
                if(snap(mc,photo,steady>=20&&look)){
                    if(wakes==1&&step==Step.WAKE){
                        reload=AtlasSmokeFreeMarchSave.atSpan(mc,save,scratch,seed,this);go(Step.SAVE);
                    }else go(Step.MIDDLE);
                }
            }
            case MIDDLE->{if(deck(mc,s,-2.1,0))go(Step.RESUME);}
            case RESUME->{
                if(bow(mc,tick+130)&&prompt(mc,s,RESUME))press(mc,s,RESUME,Step.SAIL);
            }
            case DOCK->{if(arrived&&prompt(mc,s,CAST))go(Step.EDGE);}
            case EDGE->{if(move(mc,x(bay)+(bay?3.3:0),z(bay)+(bay?0:3.3)))go(Step.OFF);}
            case OFF->{if(move(mc,x(bay),z(bay)))go(Step.LAND);}
            case LAND->{
                boolean look=walk.face(mc,x(bay)+(bay?8:0),69,z(bay)+(bay?0:8));
                if(snap(mc,photo,age>=18&&look&&dry&&s!=null&&!s.aboard(p)))go(Step.CHANGE);
            }
            case CHANGE->{if(transfer.drive(mc))go(Step.LOCAL);}
            case LOCAL->{
                boolean look=walk.face(mc,bay?6564.5:2371.5,69,bay?2316.5:55.5);
                if(snap(mc,photo,age>=18&&look&&local!=null&&local.mooring()&&!local.aboard(p)))go(Step.JOIN);
            }
            case JOIN->{if(move(mc,bay?6559.8:2371.5,bay?2316.5:59.2))go(Step.END);}
            case END->{
                boolean look=walk.face(mc,bay?6562.5:2394.5,69,bay?2306.5:57.5);
                return snap(mc,photo,age>=18&&look&&aboard&&local!=null&&local.aboard(p)&&prompt(mc,local,CAST));
            }
            default->throw new IllegalStateException("wrong lake step "+step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var t=LakeLaunch.savedSpan(l);var b=VoyageBook.get(l);
        var old=local(l,!back);
        coast(old,connecting,!back);
        check(step==Step.END&&shot==shots.size()&&cast&&restored&&reload.done()&&arrived&&dry&&aboard&&sights==3&&
                holds==3&&previews==3&&wakes==3&&keys==10&&physical+elapsed==plan.last()&&
                t!=null&&hull.equals(t.ship())&&t.tick()==plan.last()&&t.atSpanBay()!=back&&
                t.docked()&&!t.hasFoot()&&t.visitor()==null&&p.onGround()&&
                l.getEntity(hull) instanceof Windship s&&connecting.equals(pair(p,s,!back))&&
                l.getEntity(connecting) instanceof Windship w&&w.mooring()&&w.aboard(p)&&old.hasFoot()&&
                assets(b)&&b.elapsed==elapsed&&l.getDayTime()==l.getGameTime()+elapsed,
                "unfinished lake transfer");
        log("REGIONAL_SPAN_OK ship="+hull+" back="+back+" join="+connecting+" rests=3 sights=3 keys=10"+
                " saved=true aboard=true silver="+silver+" tick="+tick+" physical="+physical+" elapsed="+elapsed+" feet="+p.position());
    }
}
