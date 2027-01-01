package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.CapeGuard.*;
import static java.lang.Math.*;

/** Earn both marks normally, let both trial bolts through, then defend a
 * fresh pair of pads. No seeding arrow counts, badges, ship or course. */
final class AtlasSmokeCapeGuard implements AtlasSmokeRegional {
    private enum Step { RANGE,PROW,CAST,CASTOFF,CENTRE,WINDUP,STOP,HOLD,SAVE,BACK,RESUME,
        WEST_HIT,EAST_DRAW,EAST_HIT,LOST,AGAIN,RECAST,MID,WEST,EAST,WON }
    private final AtlasSmokeCapeShoot range;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final List<String> slides=List.of("ready","draw","air","back","west_hit","east_draw","east_hit",
            "lost","again","west","left","east","right","won").stream().map(k->"regional_guard_"+k).toList();
    private final List<String> frames;
    private final Set<UUID> shots=new HashSet<>();
    private volatile Step step=Step.RANGE;
    private volatile UUID hull;
    private volatile int n,run,arrived,held,wear,initial,marks,draws,misses;
    private volatile boolean back;
    private volatile AtlasSmokeFreeMarchSave reload;
    private int age,wait,frame,draw,charged;
    private boolean writing,posed;

    AtlasSmokeCapeGuard(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        range=new AtlasSmokeCapeShoot(p,save,scratch,seed);
        var all=new ArrayList<>(range.frames());all.addAll(slides);frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}
    static void disk(CompoundTag player,UUID who,int used,LakeLaunch trip){
        var root=player.getCompound("ForgeData").getCompound(Player.PERSISTED_NBT_TAG);
        check(DeckArrow.marks(root,who)==3&&stamp(root,who)==0&&trip.guard()==0&&
                trip.tick()>=fires(1)&&trip.tick()<fires(1)+FLIGHT,"saved after impact");
        var bag=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(bag.size()==2,"unexpected payout");
        for(int i=0;i<2;i++){
            var row=bag.getCompound(i);var item=ItemStack.of(row);
            check(row.getByte("Slot")==0?item.is(Items.BOW)&&item.getDamageValue()==used:
                    row.getByte("Slot")==1&&item.is(Items.ARROW)&&item.getCount()==12-used,"stock");
        }
        log("GUARD_DISK tick="+trip.tick()+" phase="+(trip.tick()-fires(1))+" wear="+used+" shield=0");
    }
    @Override public void sample(ServerPlayer p){
        var state=step;
        if(state==Step.RANGE){range.sample(p);return;}
        if(state==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();
        var trip=LakeLaunch.savedSouth(l);
        var bag=p.getInventory();
        int spent=bag.getItem(0).getDamageValue();
        if(hull==null){
            range.verify(p);hull=trip.ship();wear=initial=spent;
            check(initial>=2&&initial<=8&&trip.guard()<0,"range not ready");
            log("GUARD_BEGIN ship="+hull+" wear="+initial);
        }
        check(owner.equals(p.getUUID())&&trip.ship().equals(hull)&&!trip.locked()&&
                p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.isInWaterOrBubble()&&
                l.getEntity(hull) instanceof Windship lead&&lead.aboard(p)&&
                l.getDayTime()==l.getGameTime()&&VoyageBook.get(l).coins(owner)==2&&
                CapeRange.progress(p)==3&&bag.getItem(0).is(Items.BOW)&&spent>=wear&&spent<=wear+1&&
                bag.countItem(Items.ARROW)==12-spent,"changed kit, balance or position "+state+" "+p.position());
        wear=spent;
        int tick=trip.tick();
        if(trip.docked()){
            check(trip.atCape()&&tick==0&&trip.guard()==-1,"wrong dock");
            if(arrived<run){
                check(n==LAST-1&&marks==(run==1?0:3)&&misses==3&&draws==3,"incomplete run "+run);
                log("GUARD_HOME run="+run+" marks="+marks+" shield="+bag.countItem(Items.SHIELD)+" wear="+wear);
                arrived=run;
            }
            int prize=arrived==2?1:0;
            check(bag.countItem(Items.SHIELD)==prize&&stamp(CapeRange.record(p),owner)==prize*2,"award");
            n=0;return;
        }
        check(trip.owns(owner)&&trip.offshore()&&trip.guard()>=0&&tick>=n&&tick-n<=1,"wrong sail "+tick+" prev="+n);
        if(tick==1&&n==0)run++;
        check(run==arrived+1&&run<=2&&bag.countItem(Items.SHIELD)==0,"early payout");
        if(!trip.sailing()){
            check(run==1&&tick>=fires(1)&&tick<fires(1)+FLIGHT&&(held==0||held==tick),"bolt didn't freeze "+tick);
            held=tick;
            if(state==Step.BACK&&reload.done()&&!back){
                log("GUARD_BACK tick="+tick+" phase="+(tick-fires(1))+" ship="+hull);back=true;
            }
        }
        var ship=(Windship)l.getEntity(hull);
        int score=trip.guard();
        if(tick>=FORM&&tick<BREAK){
            for(int lane=1;lane<=2;lane++){
                UUID id=LakeWings.identity(hull,lane);
                var name=WingBowman.id(id,lane);
                var actor=l.getEntity(Wayfarer.stableId(l,name));
                check(l.getEntity(id) instanceof Windship wing&&actor instanceof Wayfarer hand&&
                        hand.identity().equals(name)&&hand.isAlive()&&!hand.isPickable()&&
                        abs(wing.frame().u(hand.getX(),hand.getZ()))<=3.2&&
                        abs(wing.frame().v(hand.getX(),hand.getZ())-WingBowman.V)<.6,"archer "+lane+" at "+tick);
                int bit=DeckArrow.bit(lane);
                if(run==1&&tick==fires(lane)-12){
                    var hand=(Wayfarer)actor;
                    check(hand.isUsingItem()&&hand.getUseItem().is(Items.BOW),"not drawing");
                    draws|=bit;log("GUARD_DRAW lane="+lane+" tick="+tick+" actor="+actor.getUUID());
                }
                if(run==1&&tick==fires(lane)+FLIGHT){
                    check(((ship.targetBoard()-1)&bit)!=0,"pad unmarked");misses|=bit;
                    log("GUARD_HIT lane="+lane+" tick="+tick+" wear="+wear);
                }
                if(run==2)check(((ship.targetBoard()-1)&bit)==0,"lost bale in second run");
            }
        }
        if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))charged++;
        for(var a:l.getEntitiesOfClass(Arrow.class,p.getBoundingBox().inflate(23))){
            if(a.tickCount>12||!shots.add(a.getUUID()))continue;
            check(a.getOwner()==p&&run==2&&trip.sailing()&&charged>=18&&a.getDeltaMovement().length()>2.6,
                    "not a real shot");
            charged=0;log("GUARD_ARROW tick="+tick+" n="+shots.size()+" id="+a.getUUID());
        }
        if(score!=marks){
            int lane=score==1?1:2;
            check(run==2&&trip.sailing()&&wear==initial+shots.size()&&
                    (marks==0&&score==1||marks==1&&score==3)&&tick<fires(lane)&&tick>=opens(lane)&&
                    l.getEntity(LakeWings.identity(hull,lane)) instanceof Windship aim&&aim.targetBoard()==2,
                    "mark out of order "+marks+" to "+score+" at "+tick);
            log("GUARD_INTERCEPT lane="+lane+" tick="+tick+" wear="+wear);
            marks=score;
        }
        n=tick;
    }
    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private void order(){KeyMapping.click(SailClient.Keys.BOARD.getKey());next();}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ready){
        if(!ready&&!writing)return false;
        writing=!put.test(mc,slides.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private Windship find(Minecraft mc,int lane){
        UUID id=lane<0?hull:LakeWings.identity(hull,lane);
        for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(54)))
            if(id.equals(s.getUUID()))return s;
        return null;
    }
    private void shoot(Minecraft mc,BiPredicate<Minecraft,String> put,int lane){
        var p=mc.player;
        var target=find(mc,lane);
        boolean done=(marks&DeckArrow.bit(lane))!=0;
        check(done||n<fires(lane),"too late "+n);
        if(target==null||target.targetBoard()==0||!target.lakeUnderWay()){
            walk.face(mc,p.getX()-20*DeckArrow.side(lane),69.5,p.getZ());return;
        }
        var spot=DeckArrow.bull(target.frame(),lane);
        double flight=abs(spot.x-p.getX())/2.93;
        boolean view=walk.face(mc,spot.x,spot.y+(done?0:.10+.025*flight*(flight-1)),
                done?spot.z:p.getZ()+LakeCourse.CRUISE_SPEED*(flight+.5));
        if(done){
            mc.options.keyUse.setDown(false);
            if(photo(mc,put,view&&target.targetBoard()==2&&age-wait>20)){
                wait=0;posed=false;next();
            }
            return;
        }
        if(!view||wait>0&&age-wait<15)return;
        mc.options.keyUse.setDown(true);
        if(!p.isUsingItem()||p.getTicksUsingItem()<24)return;
        if(!posed){if(!photo(mc,put,true))return;posed=true;}
        draw++;wait=age;mc.options.keyUse.setDown(false);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.RANGE){if(range.drive(mc,put))next();return false;}
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atGuard(mc,save,scratch,seed,initial);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.AGAIN||
                step==Step.CASTOFF&&run==0||step==Step.RECAST&&run==1);
        if(++age%220==0)log("GUARD_WAIT step="+step+" run="+run+" tick="+n+" feet="+p.position()+" marks="+marks);
        check(age<2250,"guard timeout "+step);
        if(hull==null)return false;
        var lead=find(mc,-1);
        if(lead==null||lead.lakeToken()<=0)return false;
        var f=lead.frame();
        switch(step){
            case PROW->{if(walk.go(mc,f.wx(-2,4.6),f.wz(-2,4.6),.32)&&p.onGround())next();}
            case CAST,AGAIN->{
                if(!requested(p,lead)){
                    mc.options.keyShift.setDown(false);walk.go(mc,f.wx(-2,4.6),f.wz(-2,4.6),.32);break;
                }
                boolean look=walk.face(mc,f.wx(-2,25),69,f.wz(-2,25));
                if(photo(mc,put,age>16&&look&&p.isShiftKeyDown()&&SailClient.lakeAction(lead,p)==SailOrder.DRILL))order();
            }
            case CASTOFF,RECAST->{if(n>20&&lead.lakeUnderWay())next();}
            case CENTRE,MID->{
                if(abs(f.v(p.getX(),p.getZ()))>.38&&age<120)walk.go(mc,f.wx(-2,0),f.wz(-2,0),.18);
                else{
                    walk.face(mc,p.getX()-18,69,p.getZ()+2);
                    if(n>=FORM+2)next();
                }
            }
            case WINDUP->{
                boolean view=walk.face(mc,p.getX()-18,68.8,p.getZ()+2.4);
                if(photo(mc,put,n>=fires(1)-18&&view))next();
            }
            case STOP->{if(n>=fires(1)+1&&SailClient.lakeAction(lead,p)==SailOrder.HOLD)order();}
            case HOLD,BACK->{
                boolean look=walk.face(mc,p.getX()-14,69.3,p.getZ()+3);
                if(photo(mc,put,look&&held!=0&&(step!=Step.BACK||back)&&age>16&&
                        SailClient.lakeAction(lead,p)==SailOrder.RESUME))next();
            }
            case RESUME->{if(age>10&&SailClient.lakeAction(lead,p)==SailOrder.RESUME)order();}
            case WEST_HIT,EAST_HIT->{
                int lane=step==Step.WEST_HIT?1:2;
                boolean view=walk.face(mc,f.wx(-DeckArrow.side(lane)*4.1,3.1),68.45,f.wz(0,3.1));
                if(photo(mc,put,view&&n>fires(lane)+FLIGHT+12))next();
            }
            case EAST_DRAW->{
                boolean view=walk.face(mc,p.getX()+18,68.8,p.getZ()+2.4);
                if(photo(mc,put,view&&n>=fires(2)-18))next();
            }
            case LOST,WON->{
                boolean win=step==Step.WON;
                if(arrived==(win?2:1)&&lead.mooring()){
                    if(win)mc.player.getInventory().selected=2;
                    boolean look=walk.face(mc,DeltaLanding.CAPE_X-2,67,DeltaLanding.CAPE_Z+.5);
                    if(photo(mc,put,look&&p.onGround()&&(!win||p.getMainHandItem().is(Items.SHIELD)))){
                        if(win)return true;
                        next();
                    }
                }else walk.face(mc,f.wx(-2,20),69,f.wz(-2,20));
            }
            case WEST->shoot(mc,put,1);
            case EAST->shoot(mc,put,2);
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var t=LakeLaunch.savedSouth(p.serverLevel());
        check(run==2&&arrived==2&&t.docked()&&t.atCape()&&n==0&&t.guard()<0&&back&&
                marks==3&&misses==3&&draws==3&&wear==initial+draw&&shots.size()==draw&&draw>=2&&
                p.getInventory().countItem(Items.SHIELD)==1&&stamp(CapeRange.record(p),owner)==2&&
                frame==slides.size()&&p.serverLevel().getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(100),
                        w->WingBowman.is(w.identity())).isEmpty(),"guard completion");
        log("REGIONAL_GUARD_OK ship="+hull+" runs=2 hits=2 saved=2 shield=1 silver=2 wear="+wear+
                " left="+(12-wear)+" reload=true fixture=false");
    }
}
