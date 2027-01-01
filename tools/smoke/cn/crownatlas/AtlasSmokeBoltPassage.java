package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.RiverReach.*;
import static cn.crownatlas.SailOrder.*;
import static java.lang.Math.*;

/** South Bay through Cape on the very packet that paid for the first defence.
 * The original patrol owns its save/rejoin. From that verified inventory to
 * handoff the rider stays on deck. Only the public bunk can advance a clock. */
final class AtlasSmokeBoltPassage implements AtlasSmokeRegional {
    record Handoff(UUID owner,UUID ship,int slot,int arrows,int wear,long gameTime,long elapsed,Vec3 feet){}
    private enum Step {DUEL,TRANSFER,CENTRE,CAST,SAIL,ANCHOR,STERN,BED,WAIT,WAKE,MIDDLE,RESUME,MARK,DOCK,PORT,BOW,READY}
    private static final List<RiverReach> LEGS=List.of(BAY,VINE,WEST,CAPE);
    private static final int BRIDGES=3;
    private record Stop(int leg,int hold,int wake,int mark){
        RiverReach reach(){return LEGS.get(leg);}
        LakeCourse.Pose at(int n){return reach().at(false,n);}
    }
    private static Stop before(int leg,int num,int hold){
        int mark=LEGS.get(leg).mark(false,num);
        return new Stop(leg,hold,mark-SpindleRestPlan.BRIDGE_LEAD,mark);
    }
    // Walk the last approach in full. Sea passage has a second, shorter
    // offer AFTER the mouth. The three bridges are never slept through.
    private static final List<Stop> STOPS=List.of(
            before(1,0,112),before(1,1,VINE.mark(false,0)+200),before(2,0,112),before(3,0,112),
            new Stop(3,CAPE.mark(false,0)+190,CAPE.last(false)-SpindleRestPlan.APPROACH,0));
    private static final List<String> EXTRA=List.of("vine","bed1","wake1","arch1","bed2","wake2","arch2","spindle",
            "west","bed3","wake3","arch3","ferry","cape","bed4","wake4","salt","bed5","wake5","haven","bow")
            .stream().map(k->"regional_bolt_passage_"+k).toList();
    private static final double U=-2.7,V=-6.65;
    private final AtlasSmokeRiverDuel duel;
    private final List<String> frames;
    private final UUID owner;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile Step step=Step.DUEL;
    private volatile UUID hull;
    private volatile int tick,keys,crouch,starts,landed,holds,previews,wakes;
    private int physical,anchor,marks,confirmed;
    private long prior,spent,warming=-1;
    private double bedU,bedV;
    private Vec3 previous;
    private ItemStack prize,copy;
    private int slot,arrows,wear;
    private int age,cycle,stable,shot;
    private boolean writing;
    private Handoff result;

    AtlasSmokeBoltPassage(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();
        duel=new AtlasSmokeRiverDuel(p,save,scratch,seed);
        var all=new ArrayList<>(duel.frames());all.addAll(EXTRA);
        frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}
    private void begin(ServerPlayer p){
        duel.verify(p);
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);
        var bag=p.getInventory();
        prize=p.getMainHandItem();copy=prize.copy();slot=bag.selected;
        arrows=bag.countItem(Items.ARROW);wear=bag.getItem(0).getDamageValue();
        check(slot==2&&arrows>=2&&arrows+wear==12&&prize.is(Items.CROSSBOW)&&prize.hasCustomHoverName()&&
                prize.getHoverName().equals(RiverDuel.msg("bolt"))&&t.atVineyard()&&t.tick()==BAY.last(false)&&
                t.reach()==BAY&&SouthLanding.ready(l),"missing original pass, weapon or ammunition");
        previous=p.position();prior=l.getGameTime();tick=t.tick();
        log("BOLT_PASS_START ship="+t.ship()+" owner="+owner+" tick="+tick+" slot="+slot+
                " left="+arrows+" wear="+wear+" silver=2 game="+prior);
        hull=t.ship();
    }
    private void account(ServerPlayer p,VoyageBook b){
        var bag=p.getInventory();
        check(owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !b.locked()&&b.coins(owner)==2&&b.contract(owner)==null&&b.onFoot(owner)==0&&b.find(hull)==null&&
                RiverDuel.status(CapeRange.record(p),owner)==2,"lost ownership, player or account");
        check(bag.selected==slot&&p.getMainHandItem()==prize&&ItemStack.matches(prize,copy)&&
                bag.countItem(Items.CROSSBOW)==1&&bag.countItem(Items.BOW)==1&&
                bag.getItem(0).is(Items.BOW)&&bag.getItem(0).getDamageValue()==wear&&
                bag.getItem(1).is(Items.ARROW)&&bag.getItem(1).getCount()==arrows&&bag.countItem(Items.ARROW)==arrows,
                "weapon, hotbar or arrows changed");
    }
    private void clear(ServerPlayer p,Windship s){
        var l=p.serverLevel();int count=0;
        for(var e:l.getAllEntities())if(e instanceof Windship ship&&ship.river()){
            check(e==s&&!ship.wing(),"extra river ship");count++;
        }
        check(count==1&&!LakeFerry.waterTraffic(l,s.frame(),s,p)&&
                PassageClearance.physical(l,s.frame())==PassageClearance.Status.CLEAR,"blocked passage");
    }
    private void landmark(ServerPlayer p,Windship s,int n){
        if(marks>BRIDGES||STOPS.get(marks).leg()!=starts||n!=STOPS.get(marks).mark())return;
        var l=p.serverLevel();int x=s.getBlockX(),z=s.getBlockZ();
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        check(chunk!=null&&s.lakeUnderWay()&&!s.riverResting()&&abs(p.getY()-LakeCourse.DECK_Y)<.08&&
                wakes==marks+1,"sleeping through a landmark");
        clear(p,s);
        int overhead=0;
        if(marks==BRIDGES){
            check(Relief.coast(x,z)<0&&chunk.getBlockState(new BlockPos(x,62,z)).getFluidState().isSource(),
                    "no seawater at mouth");
        }else{
            var c=Atlas.at(x,z);
            check(c.road()&&c.span(),"missing cart bridge");
            for(int y=87;y<=c.y()+1;y++){
                var at=new BlockPos(x,y,z);
                if(!chunk.getBlockState(at).getCollisionShape(l,at).isEmpty()){overhead=y;break;}
            }
            check(overhead>0,"missing physical arch");
        }
        log("BOLT_PASS_MARK n="+(++marks)+" leg="+starts+" tick="+n+" deck="+overhead+" ship="+hull);
    }
    private void anchored(ServerPlayer p,Windship s,LakeLaunch t,int n,long time,long elapsed){
        var frame=s.frame();
        double u=frame.u(p.getX(),p.getZ()),v=frame.v(p.getX(),p.getZ());
        boolean bed=BerthPassage.berth(u,v);
        if(holds==wakes&&keys==starts+3*holds+1){
            var a=STOPS.get(holds);
            check(a.leg()==starts&&n>=a.hold()&&n<=a.hold()+15&&n-tick<=1&&!s.riverResting()&&!bed&&
                    SpindleRestPlan.target(t)==a.wake()&&marks==holds,"unexpected anchorage "+n);
            physical+=n-tick;anchor=tick=n;holds++;
        }
        check(holds>0,"unrequested mooring");
        var a=STOPS.get(holds-1);
        if(n>tick){
            check(holds==wakes+1&&previews==holds&&keys==starts+3*holds-1&&warming>=0&&time-warming>=49&&
                    time-warming<=650&&n==a.wake()&&tick==anchor&&elapsed-spent==n-tick&&bed&&!s.riverResting()&&
                    hypot(u-bedU,v-bedV)<.08&&t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null,
                    "unearned rest or moved guest");
            clear(p,s);
            log("BOLT_PASS_REST n="+(++wakes)+" leg="+starts+" from="+anchor+" to="+n+" elapsed="+elapsed+
                    " warm="+(time-warming)+" ship="+hull);
            warming=-1;spent=elapsed;
            return;
        }
        check(n==(wakes==holds?a.wake():anchor),"anchor slipped");
        if(s.riverResting()){
            if(warming<0){
                check(previews==wakes&&holds==previews+1&&keys==starts+3*holds-1&&t.hasFoot()&&bed,
                        "unrequested preparation");
                warming=time;previews++;bedU=u;bedV=v;
            }
            check(n==anchor&&bed&&hypot(u-bedU,v-bedV)<.08&&time-warming<=650,"left bunk");
        }else check(warming<0,"rest was rejected");
    }
    private static boolean ready(ServerPlayer p,LakeLaunch t,int leg){
        var l=p.serverLevel();
        return switch(leg){
            case 0->t.atVineyard()&&SouthLanding.ready(l);
            case 1->t.atSpindle()&&SpindleLanding.ready(l);
            case 2->t.atFerry()&&DeltaLanding.ready(l,false);
            case 3->t.atCape()&&DeltaLanding.ready(l,true);
            default->false;
        };
    }
    private static int distance(int leg,int n){
        for(int i=1;i<leg;i++)n+=LEGS.get(i).last(false);
        return n;
    }
    private static int required(int leg){return switch(leg){case 1->2;case 2->3;case 3->5;default->0;};}
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.DUEL){duel.sample(p);return;}
        if(p.isRemoved())return;
        if(hull==null){begin(p);return;}
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        long time=l.getGameTime();
        account(p,b);
        check(time>=prior&&time<=prior+1&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                l.getDayTime()==time+b.elapsed&&b.travelTime(time)==l.getDayTime(),"clock mismatch");
        if(spent==b.elapsed)check(previous.distanceToSqr(p.position())<6.25,"deck skipped "+previous+" -> "+p.position());
        else check(warming>=0&&b.elapsed>spent,"clock changed outside a bunk");
        prior=time;previous=p.position();
        check(t!=null&&!t.locked()&&t.river()&&t.ship().equals(hull)&&!t.upstream()&&!t.convoy()&&
                t.guard()==-1&&t.duel()==-1&&l.getEntity(hull) instanceof Windship,"missing original packet");
        var s=(Windship)l.getEntity(hull);
        int n=t.tick();var pose=t.pose();
        check(s.river()&&!s.wing()&&!s.shouldBeSaved()&&s.aboard(p)&&s.lakeUnderWay()==t.sailing()&&
                s.mooring()==t.docked()&&s.openSide()==pose.openSide()&&
                s.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6,"left packet "+n);
        if(starts==landed&&t.docked()){
            check(t.reach()==LEGS.get(landed)&&n==tick&&n==t.length()&&t.visitor()==null&&t.hasFoot(),
                    "departure boat changed");
            crouch=p.isShiftKeyDown()?crouch+1:0;
            if(phase==Step.READY&&atBow(s,p)&&p.onGround()&&!p.isShiftKeyDown())confirmed++;
            return;
        }
        if(starts==landed){
            check(landed<3&&keys==starts+3*wakes+1&&starts==STOPS.get(wakes).leg()-1&&
                    p.isShiftKeyDown()&&crouch>=5&&t.sailing()&&n<=1,"not the next downstream leg");
            tick=0;
            log("BOLT_PASS_CAST leg="+(++starts)+" tick="+n+" crouch="+crouch+" ship="+hull);
        }
        var r=LEGS.get(starts);
        check(t.reach()==r&&n>=tick&&pose.equals(r.at(false,n))&&
                (n==r.last(false)?t.docked()&&t.visitor()==null:t.owns(owner)),"wrong leg "+starts+" tick="+n);
        if(t.state()==LakeLaunch.State.STOPPED)anchored(p,s,t,n,time,b.elapsed);
        else{
            check(n-tick<=1&&warming<0&&!s.riverResting()&&holds==wakes&&keys>=starts+3*wakes,
                    "unrequested jump or resume "+tick+" -> "+n);
            if(n>tick){physical++;landmark(p,s,n);}
        }
        check(b.elapsed==spent&&distance(starts,n)==physical+spent,"journey and clocks diverged");
        tick=n;
        if(t.docked()){
            check(ready(p,t,starts)&&wakes==required(starts)&&marks==min(wakes,4)&&keys==starts+3*wakes,
                    "missed stop "+starts);
            clear(p,s);
            log("BOLT_PASS_MOOR leg="+starts+" tick="+n+" elapsed="+spent+" physical="+physical+
                    " left="+arrows+" ship="+hull);
            landed=starts;
        }
    }
    private void go(Step to){age=stable=0;step=to;}
    private static boolean atBow(Windship s,net.minecraft.world.entity.player.Player p){
        var f=s.frame();return hypot(f.u(p.getX(),p.getZ())-2,f.v(p.getX(),p.getZ())-4.5)<.43;
    }
    private boolean walkTo(Minecraft mc,Windship s,double u,double v){
        if(s==null||s.lakeUnderWay()||s.riverResting()||!s.aboard(mc.player))return false;
        var f=s.frame();
        boolean still=walk.go(mc,f.wx(u,v),f.wz(u,v),.26);
        stable=still&&mc.player.onGround()?stable+1:0;
        return stable>=10;
    }
    private boolean frame(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean ready){
        if(!ready&&!writing)return false;
        writing=!capture.test(mc,EXTRA.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean offered(Minecraft mc,Windship s,SailOrder key){
        return age>12&&s!=null&&s.lakeToken()>0&&mc.player.onGround()&&SailClient.lakeAction(s,mc.player)==key;
    }
    private void order(Minecraft mc,Windship s,SailOrder key,Step to){
        check(offered(mc,s,key),"missing passage action "+key);
        keys++;
        KeyMapping.click(SailClient.Keys.BOARD.getKey());go(to);
    }
    private boolean look(Minecraft mc,Stop a,int n,double y){
        var q=a.at(min(n,a.reach().last(false)));
        return walk.face(mc,q.x(),y,q.z());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.DUEL){if(duel.drive(mc,capture))go(Step.TRANSFER);return false;}
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null||hull==null)return false;
        var p=mc.player;var a=STOPS.get(cycle);
        walk.stop(mc);
        mc.options.keyJump.setDown(false);mc.options.keyUse.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.SAIL&&starts<a.leg()||
                step==Step.BED||step==Step.WAIT&&previews<=cycle);
        if(++age%450==0)log("BOLT_PASS_WAIT step="+step+" leg="+starts+" tick="+tick+" feet="+p.position());
        check(age<1800,"passage timeout "+step+" at "+tick+" "+p.position());
        Windship s=null;
        for(var v:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(23)))
            if(hull.equals(v.getUUID())&&v.river()&&!v.wing())s=v;
        boolean armed=p.getInventory().selected==slot&&ItemStack.matches(copy,p.getMainHandItem())&&
                p.getInventory().countItem(Items.ARROW)==arrows;
        switch(step){
            case TRANSFER->{if(armed&&offered(mc,s,CAST))go(Step.CENTRE);}
            case CENTRE->{if(walkTo(mc,s,-2.1,0)&&armed&&offered(mc,s,CAST))go(Step.CAST);}
            case CAST->{
                boolean view=look(mc,a,190,70);
                if(frame(mc,capture,view&&armed&&crouch>=5&&p.isShiftKeyDown()&&offered(mc,s,DOWNRIVER)))
                    order(mc,s,DOWNRIVER,Step.SAIL);
            }
            case SAIL->{
                if(starts!=a.leg())break;
                look(mc,a,tick+114,68);
                check(tick<a.hold()+14,"missed hold "+tick);
                if(tick>=a.hold()&&offered(mc,s,HOLD))order(mc,s,HOLD,Step.ANCHOR);
            }
            case ANCHOR->{
                if(holds>cycle&&age>18&&offered(mc,s,RESUME)){
                    check(s.riverBed()&&!SpindleRest.atBed(s,p.getX(),p.getZ()),"bad berth");
                    go(Step.STERN);
                }
            }
            case STERN->{if(walkTo(mc,s,U,V))go(Step.BED);}
            case BED->{
                if(s==null)break;
                var f=s.frame();
                boolean view=walk.face(mc,f.wx(U,V-1),67.08,f.wz(U,V-1));
                if(frame(mc,capture,view&&p.isShiftKeyDown()&&armed&&offered(mc,s,REST_EVENT)))
                    order(mc,s,REST_EVENT,Step.WAIT);
            }
            case WAIT->{if(wakes>cycle)go(Step.WAKE);}
            case WAKE->{
                boolean view=look(mc,a,a.mark()==0?tick+140:a.mark(),a.leg()==3?69:86);
                var q=a.at(a.wake());
                boolean here=tick==a.wake()&&offered(mc,s,RESUME)&&s.aboard(p)&&!s.riverResting()&&
                        s.position().distanceToSqr(q.x(),LakeCourse.DECK_Y,q.z())<.01&&SpindleRest.atBed(s,p.getX(),p.getZ());
                stable=here?stable+1:0;
                if(frame(mc,capture,view&&armed&&stable>=20))go(Step.MIDDLE);
            }
            case MIDDLE->{if(walkTo(mc,s,-2.1,0))go(Step.RESUME);}
            case RESUME->{
                if(look(mc,a,tick+140,69)&&offered(mc,s,RESUME))
                    order(mc,s,RESUME,a.mark()==0?Step.DOCK:Step.MARK);
            }
            case MARK->{
                boolean sea=a.leg()==3;
                int left=a.mark()-tick;
                check(writing||left>(sea?-110:12),"missed landmark "+tick);
                boolean view=sea?look(mc,a,tick+130,69):look(mc,a,a.mark(),89);
                if(frame(mc,capture,view&&armed&&left<=(sea?0:132)&&s!=null&&s.lakeUnderWay())){
                    if(cycle+1<STOPS.size()&&STOPS.get(cycle+1).leg()==a.leg()){
                        cycle++;go(Step.SAIL);
                    }else go(Step.DOCK);
                }
            }
            case DOCK->{
                if(landed<a.leg()){look(mc,a,tick+114,68);break;}
                if(offered(mc,s,CAST))go(Step.PORT);
            }
            case PORT->{
                var end=a.at(a.reach().last(false));
                boolean view=walk.face(mc,end.x()+(a.leg()==2?10:-10),68.5,end.z()-4);
                if(frame(mc,capture,view&&armed&&offered(mc,s,CAST)&&s.mooring()&&s.aboard(p))){
                    if(cycle+1==STOPS.size())go(Step.BOW);
                    else{cycle++;go(Step.CENTRE);}
                }
            }
            case BOW->{if(walkTo(mc,s,2,4.5))go(Step.READY);}
            case READY->{
                if(s==null)break;
                var f=s.frame();
                boolean view=walk.face(mc,f.wx(2,20),68.2,f.wz(2,20));
                if(frame(mc,capture,view&&armed&&confirmed>=16&&offered(mc,s,CAST)&&s.mooring()&&atBow(s,p)))return true;
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    Handoff handoff(ServerPlayer p){
        if(result!=null)return result;
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.savedSouth(l);
        account(p,b);
        check(step==Step.READY&&shot==EXTRA.size()&&starts==3&&landed==3&&confirmed>=16&&keys==18&&
                holds==5&&previews==5&&wakes==5&&marks==4&&t!=null&&hull.equals(t.ship())&&
                t.reach()==CAPE&&ready(p,t,3)&&t.tick()==CAPE.last(false)&&t.visitor()==null&&t.hasFoot()&&
                p.onGround()&&!p.isShiftKeyDown()&&t.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&
                l.getEntity(hull) instanceof Windship s&&s.mooring()&&s.aboard(p)&&atBow(s,p)&&
                b.elapsed==spent&&l.getDayTime()==l.getGameTime()+spent&&
                physical+spent==distance(3,t.tick()),"incomplete through passage");
        clear(p,(Windship)l.getEntity(hull));
        log("REGIONAL_BOLT_PASSAGE_OK ship="+hull+" owner="+owner+" slot="+slot+" left="+arrows+" wear="+wear+
                " silver=2 keys="+keys+" rests="+wakes+" marks="+marks+" physical="+physical+
                " elapsed="+spent+" game="+l.getGameTime()+" bow=true feet="+p.position());
        return result=new Handoff(owner,hull,slot,arrows,wear,l.getGameTime(),spent,p.position());
    }
    @Override public void verify(ServerPlayer p){handoff(p);}
}
