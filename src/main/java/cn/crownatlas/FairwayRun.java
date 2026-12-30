package cn.crownatlas;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import static java.lang.Math.*;

/** A passing coastal lighter, not a client aim target or a second contract.
 * Only the past encounter is saved. A missing crew or closed lane never
 * re-creates a boat next to the viewer. */
final class FairwayRun {
    boolean passed;
    private Fairway course;
    private EscortWater water;
    private EscortBoat body;
    private Wayfarer pilot,hand;
    private boolean dark;
    boolean active(){return body!=null;}
    void reset(){dismiss();passed=false;}
    void dismiss(){
        if(hand!=null&&!hand.isRemoved())hand.discard();
        if(pilot!=null&&!pilot.isRemoved())pilot.discard();
        if(body!=null&&!body.isRemoved())body.discard();
        hand=pilot=null;body=null;course=null;water=null;
    }
    private Wayfarer crew(ServerLevel level,String name,boolean aft){
        if(level.getEntity(Wayfarer.stableId(level,name))!=null)return null;
        var actor=Wayfarer.create(level,aft?Wayfarer.Role.PILOT:Wayfarer.Role.HAND,name);
        actor.setInvulnerable(true);actor.setNoAi(true);actor.setNoGravity(true);actor.noPhysics=true;
        actor.setActivity(aft?Wayfarer.Activity.HELM:Wayfarer.Activity.WORK);
        var f=body.frame();
        double u=Fairway.seatU(aft),v=Fairway.seatV(aft);
        float yaw=body.getYRot()+(aft?0:180);
        actor.moveTo(f.wx(u,v),EscortCourse.DECK,f.wz(u,v),yaw,0);
        actor.setYHeadRot(yaw);actor.setYBodyRot(yaw);
        if(!level.addFreshEntity(actor))return null;
        if(!actor.startRiding(body,true)){actor.discard();return null;}
        return actor;
    }
    private boolean open(ServerLevel level,Windship ship,ShipRecord v){
        course=new Fairway(v.course);
        for(var player:NearbyPlayers.around(level,ship.getX(),ship.getZ()))
            if(player.isAlive()&&!player.isSpectator()&&!ship.aboard(player)&&
                    course.crossing(player.getX(),player.getY(),player.getZ()))return false;
        water=new EscortWater(level,ship);
        var pose=course.pose();
        body=new EscortBoat(EscortBoat.TYPE.get(),level);
        body.begin(pose,course.side*2);
        if(!water.clear(pose,body)||!level.addFreshEntity(body))return false;
        String key="deck/lighter/"+v.id+"/"+v.run;
        pilot=crew(level,key+"/pilot",true);
        hand=crew(level,key+"/hand",false);
        dark=level.isNight()||level.isRaining();
        return pilot!=null&&hand!=null;
    }
    private boolean swimmer(ServerLevel level,Windship ship){
        var frame=body.frame();
        for(var p:NearbyPlayers.around(level,frame.x(),frame.z()))
            if(p.isAlive()&&!p.isSpectator()&&Fairway.atHull(frame,p.getX(),p.getY(),p.getZ())&&!ship.aboard(p))return true;
        return false;
    }
    private static void face(Wayfarer actor,float yaw){
        float turn=Mth.approachDegrees(actor.getYRot(),yaw,9);
        actor.setYRot(turn);actor.setYBodyRot(turn);actor.setYHeadRot(turn);
    }
    private void watch(Windship ship){
        face(pilot,body.getYRot()+12);
        // Look up from the lashings, watch the real ship pass abeam, then
        // take the line up again. An anchored customer is passed as usual.
        double along=body.frame().v(ship.getX(),ship.getZ());
        if(along<39&&along>-32){
            face(hand,(float)toDegrees(atan2(hand.getX()-ship.getX(),ship.getZ()-hand.getZ())));
            if(along<=17&&along>=-17){
                if(hand.activity()!=Wayfarer.Activity.GUARD){
                    hand.setActivity(Wayfarer.Activity.GUARD);
                    if(dark)hand.setItemSlot(EquipmentSlot.MAINHAND,new ItemStack(Items.LANTERN));
                }
            }else hand.setActivity(Wayfarer.Activity.IDLE);
        }else{
            face(hand,body.getYRot()+180);
            hand.setActivity(Wayfarer.Activity.WORK);
        }
    }
    void tick(ServerLevel level,Windship ship,ShipRecord v,VoyageBook book){
        if(!active()){
            if(passed||!v.onDuty()||v.course.progress()<abs(Fairway.station(v.course.from(),v.course.to())))return;
            // Claim this crossing even on an older save beyond the window,
            // an obstructed route or during another activity.
            passed=true;book.setDirty();
            if(!Fairway.ready(v.course)||v.training()||v.raidState==1||v.raid.underway()||
                    v.line.occupied()||v.escort.active()||v.mooring.visible()||v.assist.assigned())return;
            if(!(level.getEntity(v.customer) instanceof ServerPlayer p)||!p.isAlive()||p.isSpectator()||!ship.aboard(p))return;
            if(!open(level,ship,v))dismiss();
            return;
        }
        if(!v.onDuty()||body.isRemoved()||!pilot.isAlive()||!hand.isAlive()||
                pilot.getVehicle()!=body||hand.getVehicle()!=body){
            dismiss();return;
        }
        if(course.hold(swimmer(level,ship))){
            body.heaveTo();watch(ship);
            return;
        }
        if(!course.advance(v.course)){dismiss();return;}
        var next=course.pose();
        if(!water.clear(next,body)){
            dismiss();return;
        }
        body.follow(next);watch(ship);
    }
}
