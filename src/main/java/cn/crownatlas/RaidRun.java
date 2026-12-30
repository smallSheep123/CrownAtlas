package cn.crownatlas;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** One real, unfriendly cutter on one directed leg. Only the voyage record
 * carries the incident through a reload. No tickets, idle scans or loot entities. */
final class RaidRun {
    static final int SIGHT=1, CAST=2, CLIMB=3, FIGHT=4, LEAVING=5, REJOIN=6;
    private static final String[] STATIONS={"hook","port","star"};
    private OffingCourse course;
    private EscortBoat boat;
    private EscortWater water;
    private Windship ship;
    private final Wayfarer[] party=new Wayfarer[3];
    private RaidFight fight=new RaidFight();
    private int steps,back,phase;
    OffingCourse course(){return course;}
    EscortBoat boat(){return boat;}
    Wayfarer raider(){return party[0];}
    RaidFight fight(){return fight;}
    boolean underway(){return course!=null&&boat!=null&&!boat.isRemoved();}
    int side(){return course==null?0:course.side;}
    boolean boarding(){return steps>0;}
    boolean cuttable(){return underway()&&course.hanging();}
    boolean atHelm(){return underway()&&course.turnWindow();}
    void clear(){
        if(ship!=null&&!ship.isRemoved()){ship.hook(0);ship.pursue(null,0,0);}
        for(int i=0;i<party.length;i++){
            if(party[i]!=null&&!party[i].isRemoved())party[i].discard();
            party[i]=null;
        }
        if(boat!=null&&!boat.isRemoved())boat.discard();
        boat=null;ship=null;course=null;water=null;steps=back=phase=0;
        grace=loading=waitForView=0;image=null;
    }
    private static boolean present(ServerPlayer p,Windship ship,ShipRecord v){
        return p!=null&&p.isAlive()&&!p.isSpectator()&&ship!=null&&!ship.isRemoved()&&v.onDuty()&&
                ship.level()==p.level()&&v.owns(p)&&ship.getUUID().equals(v.id)&&ship.aboard(p);
    }
    private static void refresh(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book){
        v.revision++;book.setDirty();
        if(p!=null)Voyages.workerUpdate(p,ship,v,book);
    }
    static void tell(ServerPlayer p,String msg,Object... values){
        if(p!=null)p.displayClientMessage(Component.translatable("journey.crownatlas.pursuit."+msg,values),true);
    }
    static int draw(ShipRecord v,long sailed,int at){
        if(at<0||!v.protection&&sailed<1)return 0;
        int roll=java.util.Objects.hash(v.id,v.run,v.customer,sailed,at);
        if(!v.protection&&sailed>1&&floorMod(roll,10)>=3+v.load/2)return 0;
        return 1+floorMod(roll/11,3);
    }
    private void candidate(ServerLevel level,Windship hull,ShipRecord v,VoyageBook book){
        if(v.raidState!=0||!v.onDuty())return;
        var c=v.course;
        int at=OffingCourse.station(c.from(),c.to(),v.protection);
        // One outbound opportunity. A blocked or unavailable cutter
        // cannot be rerolled by circling back through the same station.
        if(v.protection&&at>0&&c.progress()>=at+.5){
            v.raidState=6;
            refresh(level.getEntity(v.customer) instanceof ServerPlayer captain?captain:null,hull,v,book);
            return;
        }
        if(at<0||c.progress()<at||c.progress()>=at+.5||v.training()||v.escort.active()||v.assist.assigned()||
                v.line.occupied()||v.mooring.visible()||!EscortCourse.cruising(c))return;
        if(!(level.getEntity(v.customer) instanceof ServerPlayer p)||!present(p,hull,v))return;
        long sailed=book.completed(v.customer);
        // Unless the player volunteers, keep the first crossing quiet, introduce on the next,
        // then fewer pursuers for lightly laden vessels. Same roll on reload.
        int company=draw(v,sailed,at);
        if(company==0)return;
        var probe=new EscortWater(level,hull);
        var plan=OffingCourse.begin(c,sailed+1,true,v.protection,StormWake.bearing(level.getGameTime()),
                StormWake.squall(level.getRainLevel(1),level.getThunderLevel(1)),q->probe.clear(q,null));
        if(plan==null)return;
        if(!materialize(level,hull,v,company,probe,plan))return;
        v.raidState=1;phase=SIGHT;ship.pursue(boat,side()*phase,0);
        refresh(p,hull,v,book);tell(p,"sail");
        level.playSound(null,hull.blockPosition(),SoundEvents.BELL_BLOCK,SoundSource.NEUTRAL,.8f,.82f);
    }
    private boolean materialize(ServerLevel level,Windship hull,ShipRecord v,int company,
                                EscortWater probe,OffingCourse plan){
        var skiff=new EscortBoat(EscortBoat.TYPE.get(),level);
        skiff.company(company);skiff.begin(plan.pose(),plan.side);
        if(!level.addFreshEntity(skiff))return false;
        course=plan;water=probe;boat=skiff;ship=hull;fight=new RaidFight();
        for(int i=0;i<party.length;i++){
            String key="deck/raid/"+company+"/"+STATIONS[i]+"/"+v.id+"/"+v.run;
            if(level.getEntity(Wayfarer.stableId(level,key))!=null){clear();return false;}
            var w=Wayfarer.create(level,Wayfarer.Role.RAIDER,key);
            w.noPhysics=true;w.setNoAi(true);w.setNoGravity(true);w.setInvulnerable(true);
            // An actor who already crossed the gunwale must never first be
            // sent as a rider and then snapped back to the merchantman.
            boolean aboard=i==0&&image!=null&&image.steps()>=24;
            if(aboard){
                var f=hull.frame();
                if(image.steps()>=64){
                    var d=image.duel();
                    w.moveTo(f.wx(d.u(),d.v()),67,f.wz(d.u(),d.v()),image.yaw(),0);
                    w.deckFoot(hull,d.u(),d.v());
                }else{
                    var q=RaidLadderPath.foot(plan.side,(image.steps()-24)/40.);
                    w.moveTo(f.wx(q.u(),q.v()),q.y(),f.wz(q.u(),q.v()),image.yaw(),0);
                }
            }else w.moveTo(skiff.stationX(),EscortCourse.DECK,skiff.stationZ(),skiff.getYRot(),0);
            w.setActivity(Wayfarer.Activity.WORK);
            party[i]=w;
            if(!level.addFreshEntity(w)||!aboard&&!skiff.board(w)){clear();return false;}
        }
        return true;
    }
    private RaidResume image;
    private int grace,loading,waitForView;
    void viewed(ServerPlayer p,Windship host,ShipRecord v,java.util.UUID rival){
        if(grace>0&&ship==host&&underway()&&present(p,ship,v)&&boat.getUUID().equals(rival))waitForView=0;
    }
    boolean waiting(){return grace>0||course==null;}
    void load(ShipRecord v,net.minecraft.nbt.CompoundTag t){
        if(v.raidState==1)image=RaidResume.read(v,t);
    }
    private void capture(ShipRecord v){
        if(!underway()||v.raidState!=1||grace>0||!raider().isAlive())return;
        var sample=RaidResume.capture(v,boat.company(),steps,raider().getYRot(),fight);
        if(sample!=null)image=sample;
    }
    void write(ShipRecord v,net.minecraft.nbt.CompoundTag t){
        if(v.raidState!=1)return;
        capture(v);
        if(image!=null)image.write(t);
    }
    void suspend(ShipRecord v){
        if(v.raidState==1)capture(v);
        var saved=v.raidState==1?image:null;
        clear();image=saved;
    }
    // The host advances first on an ordinary tick. During a rejoin neither
    // clock may run until there is water, a loaded deck and its owner.
    boolean paused(ServerLevel level,Windship hull,ShipRecord v,VoyageBook book){
        if(v.raidState!=1)return false;
        var resident=level.getEntity(v.customer);
        if(!(resident instanceof ServerPlayer p)||p.isRemoved()){
            if(course!=null)suspend(v);
            if(!v.course.anchor()){v.course=v.course.halt();v.revision++;book.setDirty();}
            return true;
        }
        if(waiting())return true;
        if(!present(p,hull,v)){finish(p,hull,v,book);return false;}
        return false;
    }
    private void restore(ServerLevel level,Windship hull,ShipRecord v,VoyageBook book){
        if(!(level.getEntity(v.customer) instanceof ServerPlayer p)||p.isRemoved())return;
        var saved=image;
        if(saved==null||!saved.attached(v,book.completed(v.customer),hull.parcelMask())){
            finish(p,hull,v,book);return;
        }
        if(!present(p,hull,v)){
            if(++loading>160)finish(p,hull,v,book);
            return;
        }
        // Never demand-load the tail of a chase outside a player's view.
        if(loading++%5!=0)return;
        var plan=saved.course();
        var probe=new EscortWater(level,hull);
        if(plan==null){finish(p,hull,v,book);return;}
        if(!probe.clear(plan.pose(),null)||PassageClearance.test(level,saved.motion())!=PassageClearance.Status.CLEAR){
            if(loading>160)finish(p,hull,v,book);
            return;
        }
        if(!materialize(level,hull,v,saved.company(),probe,plan)){
            finish(p,hull,v,book);return;
        }
        steps=saved.steps();waitForView=120;grace=20;phase=REJOIN;
        if(steps>=64){
            boat.detach(raider());
            fight=saved.fight();fight.rejoin(ship,raider(),saved.yaw());
        }else{
            if(steps>=24)moveOnLadder();
            else if(plan.hook()!=0)raider().setActivity(Wayfarer.Activity.FIGHT);
            raider().setYRot(saved.yaw());raider().setYBodyRot(saved.yaw());raider().setYHeadRot(saved.yaw());
        }
        ship.hook(plan.hook());ship.pursue(boat,side()*phase,steps);
        refresh(p,ship,v,book);tell(p,"still");
    }
    private void settleView(ServerPlayer p,ShipRecord v,VoyageBook book){
        boat.follow(course.pose());
        if(steps>=64)fight.rejoin(ship,raider(),image.yaw());
        if(waitForView>0){waitForView--;return;}
        if(--grace==0){
            v.course=image.motion();
            v.wait=0;v.clearance=PassageClearance.Status.CLEAR;
            show(v);refresh(p,ship,v,book);
        }
    }
    private void show(ShipRecord v){
        phase=v.raidState!=1?LEAVING:steps>=64?FIGHT:steps>0?CLIMB:
                course.elapsed()>=course.beamTick()-30?CAST:SIGHT;
        ship.pursue(boat,side()*phase,phase==CAST?course.lineTime():Math.min(24,steps));
    }
    private void standDown(ShipRecord v){
        ship.hook(0);
        show(v);
        var w=raider();
        if(w.onWindship())w.setActivity(Wayfarer.Activity.GUARD);
        else if(w.isPassenger())w.setActivity(Wayfarer.Activity.WORK);
    }
    private void done(ServerPlayer p,ShipRecord v,VoyageBook book,int verdict,String msg){
        if(v.raidState!=1)return;
        v.raidState=verdict;standDown(v);
        refresh(p,ship,v,book);tell(p,msg);
    }
    void cut(ServerPlayer p,Windship hull,ShipRecord v,VoyageBook book){
        if(v.raidState!=1||ship!=hull||!cuttable()||!present(p,ship,v))return;
        if(!p.getMainHandItem().isEmpty()&&!(p.getMainHandItem().getItem() instanceof SwordItem)){
            tell(p,"emptyRail");return;
        }
        if(!EscortWork.aim(p,ship,side(),course.zone())){tell(p,"cutnow");return;}
        if(!course.turnAside())return;
        p.swing(InteractionHand.MAIN_HAND,true);
        done(p,v,book,3,"repel");
    }
    void yieldLoad(ServerPlayer p,Windship hull,ShipRecord v,VoyageBook book){
        if(v.raidState!=1||ship!=hull||!underway()||!present(p,ship,v))return;
        int loss=book.yieldCargo(v,p.getUUID());
        if(loss<0)return;
        standDown(v);
        if(!boarding())course.withdraw();
        Voyages.workerUpdate(p,ship,v,book);
        boolean defeated=fight.wounds()>=3;
        if(loss==3)tell(p,defeated?"blame":"surrender");
        else if(loss==0)tell(p,"empty");
        else tell(p,defeated?"defeat":"coin",loss);
    }
    boolean duelling(ServerPlayer p,ShipRecord v){
        return v.raidState==1&&!waiting()&&steps>=64&&underway()&&present(p,ship,v)&&raider().isAlive()&&raider().onWindship();
    }
    void strike(ServerPlayer p,Wayfarer foe,ShipRecord v,VoyageBook book){
        if(raider()==foe&&duelling(p,v)&&fight.strike(p,ship,v,foe))done(p,v,book,5,"won");
    }
    private void moveOnLadder(){
        var w=raider();
        var f=ship.frame();
        if(w.getVehicle()==boat)boat.detach(w);
        if(w.onWindship()){
            w.deckFoot(null,0,0);
            // The return walk and the climb share WALK. No activity
            // transition will clear the blade when both hands take the rungs.
            w.setItemInHand(InteractionHand.MAIN_HAND,net.minecraft.world.item.ItemStack.EMPTY);
        }
        var foot=RaidLadderPath.foot(side(),(steps-24)/40.);
        w.setDeltaMovement(Vec3.ZERO);
        w.setPos(f.wx(foot.u(),foot.v()),foot.y(),f.wz(foot.u(),foot.v()));
        w.setActivity(Wayfarer.Activity.WALK);face(w,ship.getX(),ship.getZ());
    }
    private static void face(Wayfarer w,double x,double z){
        float aim=(float)toDegrees(atan2(w.getX()-x,z-w.getZ()));
        float yaw=Mth.approachDegrees(w.getYRot(),aim,14);
        w.setYRot(yaw);w.setYHeadRot(yaw);w.setYBodyRot(yaw);
    }
    private boolean cross(ServerPlayer p,ShipRecord v,VoyageBook book){
        if(v.raidState!=1){
            if(steps==0)return true;
            if(steps>=64&&!fight.returnToRail(p,ship,v,raider(),side()))return ++back<130;
            steps=min(steps,64);
            if(steps>24)moveOnLadder();
            if(steps==24&&!raider().isPassenger()&&!boat.board(raider()))return false;
            if(--steps==0)course.withdraw();
            return true;
        }
        if(++steps==1){tell(p,"rung");refresh(p,ship,v,book);}
        if(steps>=24&&steps<64)moveOnLadder();
        if(steps==64){
            moveOnLadder();
            fight.land(ship,raider(),side());tell(p,"fend");
        }
        if(steps>=64){
            fight.tick(p,ship,v,raider());
            if(fight.wounds()>=3)yieldLoad(p,ship,v,book);
            else if(steps>=390)done(p,v,book,6,"lull");
        }
        return true;
    }
    private void finish(ServerPlayer p,Windship hull,ShipRecord v,VoyageBook book){
        clear();
        if(v.raidState==1){v.raidState=6;tell(p,"lull");}
        refresh(p,hull,v,book);
    }
    void tick(ServerLevel level,Windship hull,ShipRecord v,VoyageBook book){
        if(course==null){
            if(v.raidState==1)restore(level,hull,v,book);
            else candidate(level,hull,v,book);
            return;
        }
        var p=v.customer!=null&&level.getEntity(v.customer) instanceof ServerPlayer s?s:null;
        if(!underway()||hull!=ship||!present(p,ship,v)||!raider().isAlive()||
                party[1].getVehicle()!=boat||party[2].getVehicle()!=boat){
            finish(p,hull,v,book);return;
        }
        if(grace>0){settleView(p,v,book);return;}
        boolean was=cuttable(),turn=atHelm();
        if(course.handoff()&&boarding())course.holdForClimb();
        var f=ship.frame();
        if(!course.advance(v.course,true,f.v(p.getX(),p.getZ()),q->water.clear(q,boat))){
            finish(p,hull,v,book);return;
        }
        boat.follow(course.pose());ship.hook(course.hook());
        if(course.result()==OffingCourse.Result.OUTSAILED&&v.raidState==1)done(p,v,book,2,"clear");
        if(course.returnDue(v.course)){
            v.course=v.course.order(false,2,0,false);refresh(p,hull,v,book);
        }
        if(course.handoff()&&!cross(p,v,book)){finish(p,hull,v,book);return;}
        if(steps<24){
            face(raider(),hull.getX(),hull.getZ());
            raider().setActivity(course.hook()!=0?Wayfarer.Activity.FIGHT:
                    phase==CAST?Wayfarer.Activity.WINDUP:Wayfarer.Activity.WORK);
        }
        if(!was&&cuttable())tell(p,"hook");
        if(was!=cuttable()||turn!=atHelm())refresh(p,hull,v,book);
        show(v);
    }
}
