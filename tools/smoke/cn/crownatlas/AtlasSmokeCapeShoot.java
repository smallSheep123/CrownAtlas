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
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CapeConvoy.*;
import static java.lang.Math.*;

/** Pay at the real stall, shoot vanilla arrows while both boats are in
 * motion, stop halfway and check the saved hull, inventory and qualification. */
final class AtlasSmokeCapeShoot implements AtlasSmokeRegional {
    private enum Step { KIT, HANDOFF, CAST, START, WEST, STOP, ANCHOR, SAVE, BACK, RESUME, EAST, CLEAR, DOCK }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final List<String> slides=List.of("sail","west","one","still","back","east","both","clear","dock")
            .stream().map(k->"regional_shoot_"+k).toList();
    private final List<String> frames;
    private final Set<UUID> arrows=new HashSet<>();
    private final Set<UUID> bodies=new HashSet<>();
    private final AtlasSmokeCapeBow bow;
    private volatile Step step=Step.KIT;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile UUID hull;
    private volatile int tick,marked,wear;
    private volatile boolean started,resumed,returned,docked;
    private int age,frame,shot,wait,last,held,westShots,draw;
    private boolean writing,found;
    private Vec3 pos;

    AtlasSmokeCapeShoot(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        bow=new AtlasSmokeCapeBow(p);
        var all=new ArrayList<>(bow.frames());all.addAll(slides);
        frames=List.copyOf(all);
    }
    @Override public List<String> frames(){return frames;}
    static void disk(CompoundTag player,UUID who,int used){
        var root=player.getCompound("ForgeData").getCompound(Player.PERSISTED_NBT_TAG);
        int n=DeckArrow.marks(root,who);
        var bag=player.getList("Inventory",Tag.TAG_COMPOUND);
        check(n==1&&bag.size()==2,"missing western mark or inventory "+n);
        for(int k=0;k<bag.size();k++){
            var row=bag.getCompound(k);
            var item=ItemStack.of(row);
            check(row.getByte("Slot")==0?item.is(Items.BOW)&&item.getCount()==1&&item.getDamageValue()==used:
                    row.getByte("Slot")==1&&item.is(Items.ARROW)&&item.getCount()==12-used,"changed cargo");
        }
        log("SHOOT_FILE marks=1 wear="+used+" arrows="+(12-used));
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.KIT){bow.sample(p);return;}
        if(phase==Step.SAVE||p.isRemoved())return;
        if(hull==null){
            check(phase==Step.HANDOFF,"premature sailing");
            bow.verify(p);pos=p.position();hull=bow.hull();
        }
        var l=p.serverLevel();var book=VoyageBook.get(l);
        check(owner.equals(p.getUUID())&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                !book.locked()&&book.coins(owner)==2&&book.elapsed==0&&pos.distanceToSqr(p.position())<6.25,
                "passenger or time changed "+pos+" -> "+p.position());
        pos=p.position();
        var t=LakeLaunch.savedSouth(l);
        check(t!=null&&!t.locked()&&hull.equals(t.ship())&&l.getEntity(hull) instanceof Windship s&&
                s.lake()&&!s.wing()&&s.aboard(p)&&s.lakeUnderWay()==t.sailing(),"lost packet or archer");
        var bag=p.getInventory();var heldBow=p.getMainHandItem();
        int used=heldBow.getDamageValue();
        check(heldBow.is(Items.BOW)&&!heldBow.isEnchanted()&&used>=wear&&used<=wear+1&&used<=12&&
                bag.countItem(Items.BOW)==1&&bag.countItem(Items.ARROW)==12-used,"arrow debit "+used);
        wear=used;
        if(p.isUsingItem()&&p.getUseItem().is(Items.BOW))draw++;
        for(var a:l.getEntitiesOfClass(Arrow.class,p.getBoundingBox().inflate(24))){
            if(a.getOwner()!=p||a.tickCount>12||!arrows.add(a.getUUID()))continue;
            check(t.offshore()&&t.sailing()&&t.tick()>=FORM&&t.tick()<BREAK&&
                    a.getDeltaMovement().length()>2.6&&draw>=18,"invalid launch");
            log("SHOOT_ARROW n="+arrows.size()+" tick="+t.tick()+" draw="+draw+" id="+a.getUUID()+" v="+a.getDeltaMovement());
            draw=0;
        }
        int n=t.tick();
        int credit=CapeRange.progress(p);
        check(credit==marked||marked==0&&credit==1||marked==1&&credit==3,"score "+marked+" -> "+credit);
        if(credit!=marked){
            int lane=credit==1?1:2;
            check(t.sailing()&&n>=FORM&&n<BREAK&&used==arrows.size()&&used>(lane==1?0:westShots)&&
                    (lane==1?!returned:resumed)&&l.getEntity(LakeWings.identity(hull,lane)) instanceof Windship aim&&
                    aim.targetBoard()==2&&aim.lakeUnderWay()&&bodies.add(aim.getUUID()),"mark without moving target");
            log("SHOOT_TARGET lane="+lane+" tick="+n+" wear="+used+" marks="+credit+" ship="+hull);
            if(lane==1)westShots=used;
            marked=credit;
        }
        if(!started&&n>0){
            check(t.offshore()&&n==1&&phase==Step.START,"not a drill");started=true;
        }
        if(started&&!t.docked()){
            check(t.owns(owner)&&t.offshore()&&n>=last&&n<=last+1,"unexpected sailing step "+n);
            if(!t.sailing()){
                check(marked==1&&n>FORM&&n<BREAK-38&&(held==0||held==n),"wrong stop "+n);
                held=n;
                if(phase==Step.BACK&&!returned){
                    check(reload!=null&&reload.done()&&used==westShots,"missing actual save");
                    log("SHOOT_BACK tick="+n+" marks=1 wear="+used+" ship="+hull);returned=true;
                }
            }else if(held>0&&!resumed){
                check(returned&&n==held+1,"unexpected resume");resumed=true;
            }
        }
        if(t.docked()&&started){
            // Only the first berth sample follows the last moving pose.
            // All subsequent ticks must remain at the local solo mooring.
            check(last==(docked?0:LAST-1)&&marked==3&&t.atCape()&&!t.offshore()&&n==0&&t.visitor()==null,
                    "wrong return "+last+" -> "+n+" docked="+docked);
            docked=true;
        }
        last=n;tick=n;
    }
    private void next(){
        step=Step.values()[step.ordinal()+1];age=0;
    }
    private void order(){
        KeyMapping.click(SailClient.Keys.BOARD.getKey());next();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,boolean ready){
        if(!ready&&!writing)return false;
        writing=!put.test(mc,slides.get(frame));
        if(!writing)frame++;
        return !writing;
    }
    private Windship find(Minecraft mc,int lane){
        UUID id=lane<0?hull:LakeWings.identity(hull,lane);
        for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(51)))
            if(id.equals(s.getUUID()))return s;
        return null;
    }
    private void aim(Minecraft mc,BiPredicate<Minecraft,String> put,int lane){
        var p=mc.player;
        var target=find(mc,lane);
        if(target==null||target.targetBoard()==0||!target.lakeUnderWay())return;
        check(tick<BREAK-10,"shooting window elapsed");
        var spot=DeckArrow.bull(target.frame(),lane);
        boolean done=(marked&DeckArrow.bit(lane))!=0;
        // Lead a moving target and compensate for ordinary bow drop.
        // Do not set the arrow's direction, charge or position.
        double flight=abs(spot.x-p.getX())/2.93;
        boolean view=walk.face(mc,spot.x,spot.y+(done?0:.10+.025*flight*(flight-1)),
                done?spot.z:p.getZ()+LakeCourse.CRUISE_SPEED*(flight+.5));
        if(done){
            mc.options.keyUse.setDown(false);
            if(photo(mc,put,view&&target.targetBoard()==2&&age-wait>10)){
                wait=0;found=false;next();
            }
            return;
        }
        if(!view||wait>0&&age-wait<15)return;
        check(shot<12,"out of arrows at "+tick);
        mc.options.keyUse.setDown(true);
        if(!p.isUsingItem()||p.getTicksUsingItem()<24)return;
        if(!found){
            if(!photo(mc,put,true))return;
            found=true;
        }
        log("SHOOT_DRAW lane="+lane+" tick="+tick+" target="+spot+" shooter="+p.position()+
                " yaw="+p.getYRot()+" pitch="+p.getXRot());
        shot++;wait=age;mc.options.keyUse.setDown(false);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(step==Step.KIT){if(bow.drive(mc,put))next();return false;}
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atCapeRange(mc,save,scratch,seed,westShots);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.START&&!started);
        if(++age%160==0)log("SHOOT_WAIT step="+step+" tick="+tick+" arrows="+shot+" marks="+marked+" feet="+p.position());
        check(age<2300&&(!(step==Step.WEST||step==Step.EAST)||age<340),"shoot timeout "+step);
        if(hull==null)return false;
        var lead=find(mc,-1);
        if(lead==null||lead.lakeToken()<=0)return false;
        switch(step){
            case HANDOFF->{if(p.onGround()&&age>=10&&SailClient.lakeAction(lead,p)==SailOrder.CAST)next();}
            case CAST->{
                boolean view=walk.face(mc,p.getX(),69,p.getZ()+50);
                if(photo(mc,put,view&&age>15&&p.isShiftKeyDown()&&SailClient.lakeAction(lead,p)==SailOrder.DRILL))order();
            }
            case START->{
                if(tick>325)walk.face(mc,p.getX()-22,69,p.getZ()+4);
                if(tick>=FORM+4)next();
            }
            case WEST->aim(mc,put,1);
            case STOP->{
                if(age>15&&SailClient.lakeAction(lead,p)==SailOrder.HOLD)order();
            }
            case ANCHOR,BACK->{
                var w=find(mc,1);boolean view=walk.face(mc,p.getX()-18,69.4,p.getZ());
                if(photo(mc,put,view&&age>23&&w!=null&&!w.lakeUnderWay()&&w.targetBoard()==2&&
                        (step==Step.ANCHOR||returned)&&SailClient.lakeAction(lead,p)==SailOrder.RESUME))next();
            }
            case RESUME->{if(age>10&&SailClient.lakeAction(lead,p)==SailOrder.RESUME)order();}
            case EAST->{if(resumed)aim(mc,put,2);}
            case CLEAR->{
                boolean view=walk.face(mc,p.getX()+21,70,p.getZ()-20);
                var target=find(mc,2);
                if(photo(mc,put,view&&tick>BREAK+12&&target!=null&&target.targetBoard()==0))next();
            }
            case DOCK->{
                var ray=lead.frame();
                boolean view=docked?walk.face(mc,DeltaLanding.CAPE_X-2,67,DeltaLanding.CAPE_Z+.5):
                        walk.face(mc,ray.wx(-2,17),70,ray.wz(-2,17));
                if(photo(mc,put,docked&&lead.mooring()&&p.onGround()&&view))return true;
            }
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var t=LakeLaunch.savedSouth(p.serverLevel());
        check(t.docked()&&t.atCape()&&!t.offshore()&&tick==0&&resumed&&returned&&docked&&
                p.serverLevel().getEntity(hull) instanceof Windship h&&h.aboard(p)&&h.mooring()&&
                shot==arrows.size()&&wear==shot&&shot>=2&&shot<=12&&
                bodies.size()==2&&frame==slides.size()&&marked==DeckArrow.BOTH&&
                CapeRange.progress(p)==marked&&VoyageBook.get(p.serverLevel()).coins(owner)==2,
                "incomplete crossing");
        log("REGIONAL_SHOOT_OK ship="+hull+" arrows="+shot+" left="+(12-shot)+
                " marks=3 moving=true reload=true dock=true silver=2");
    }
}
