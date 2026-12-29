package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

import static cn.crownatlas.HookCast.*;
import static cn.crownatlas.EscortCourse.Phase.*;

/** No fishing hooks or projectiles are spawned. A practice line belongs to
 * this pair of vessels and cannot catch players or interact with the world. */
final class EscortWork {
    private static final String KEY="railDrill";
    final HookCast cast=new HookCast();
    private boolean showing;
    int wage(){return cast.wage();}
    void reset(){cast.reset();showing=false;}
    void save(CompoundTag t){if(cast.paid()!=0)t.putInt(KEY,cast.paid());}
    void load(CompoundTag t,ShipRecord v){
        if(!t.contains(KEY))return;
        if(!t.contains(KEY,Tag.TAG_INT)||v.job!=ShipRecord.Job.WATCH||
                !v.onDuty()&&v.stage!=ShipRecord.Stage.ARRIVAL||v.sailingTicks<LAND||
                v.course.progress()<300)throw new IllegalArgumentException("invalid rail drill");
        cast.load(t.getInt(KEY));
    }
    static boolean aim(Player p,Windship ship,int side,int zone){
        if(p==null||ship==null||zone<0||zone>2||Math.abs(side)!=1)return false;
        var f=ship.frame();var look=p.getLookAngle();
        double x=f.wx(side*U,v(zone)),y=ship.getY()+Y,z=f.wz(side*U,v(zone));
        if(p.getEyePosition().distanceToSqr(x,y,z)>3.5*3.5)return false;
        if(reachable(x-p.getX(),y-p.getEyeY(),z-p.getZ(),look.x,look.y,look.z))return true;
        // Foot packets trail the ship at speed. Only recheck the ray against
        // actual recent server poses. Current reach and the active window
        // remain mandatory, and no position is supplied by the request.
        if(ship.level() instanceof ServerLevel)for(int age=1;age<=3;age++){
            var last=ship.previous(age);
            if(last==null)break;
            if(reachable(last.wx(side*U,v(zone))-p.getX(),y-p.getEyeY(),
                    last.wz(side*U,v(zone))-p.getZ(),look.x,look.y,look.z))return true;
        }
        return false;
    }
    private static void sound(Windship ship,int side,int slot,SoundEvent sound,float pitch){
        var f=ship.frame();
        ship.level().playSound(null,f.wx(side*U,v(slot)),ship.getY()+Y,f.wz(side*U,v(slot)),sound,
                SoundSource.PLAYERS,.47f,pitch);
    }
    void stop(Windship ship){
        cast.clear();showing=false;
        if(ship!=null&&!ship.isRemoved())ship.hook(0);
    }
    String unhook(ServerPlayer p,Windship ship,ShipRecord trip){
        if(trip.job!=ShipRecord.Job.WATCH||trip.escort.phase()!=BEAM||!cast.hanging()||
                !trip.owns(p)||!ship.aboard(p)||!p.isAlive()||p.isSpectator()||p.isSleeping()||
                p.getAbilities().flying||p.isPassenger())return "inUse";
        if(!p.getMainHandItem().isEmpty())return "escort.occupied";
        int side=trip.escort.side();
        if(!aim(p,ship,side,cast.zone()))return "escort.far";
        boolean fresh=cast.newZone();
        if(!cast.turnAside())return "inUse";
        ship.hook(0);
        sound(ship,side,cast.zone(),SoundEvents.LEASH_KNOT_BREAK,1.14f);
        p.swing(InteractionHand.MAIN_HAND,true);
        return fresh?"escort.cleared":"escort.again";
    }
    private static void tell(ServerPlayer p,Windship ship,ShipRecord trip,VoyageBook book,String key){
        if(p!=null&&p.isAlive()&&ship.aboard(p)){
            trip.revision++;
            Voyages.exercise(p,ship,trip,book,key);
        }
    }
    void tick(ServerLevel level,Windship ship,ShipRecord trip,VoyageBook book){
        var chase=trip.escort;
        if(!showing&&!chase.active())return;
        var player=trip.customer==null?null:level.getEntity(trip.customer);
        ServerPlayer p=player instanceof ServerPlayer s?s:null;
        if(!chase.active()){
            if(showing)tell(p,ship,trip,book,"escort.finished");
            stop(ship);return;
        }
        showing=true;
        var opponent=chase.rival();
        if(chase.phase()!=BEAM||p==null){
            if(cast.zone()>=0){
                ship.hook(0);cast.clear();
            }
            return;
        }
        int side=chase.side();
        var f=ship.frame();
        cast.tick(f.v(p.getX(),p.getZ()));
        int zone=cast.zone(),age=cast.age();
        ship.hook(cast.image(side));
        if(zone<0)return;
        if(age==1){
            opponent.setActivity(Wayfarer.Activity.WINDUP);
            tell(p,ship,trip,book,switch(zone){case 0->"escort.fore"; case 1->"escort.middle";default->"escort.aft";});
        }
        if(age==WIND){
            opponent.setActivity(Wayfarer.Activity.FIGHT);
            opponent.swing(InteractionHand.MAIN_HAND,true);
            sound(ship,side,zone,SoundEvents.FISHING_BOBBER_THROW,.84f);
        }
        if(age==LAND){
            sound(ship,side,zone,SoundEvents.LEASH_KNOT_PLACE,.84f);
            opponent.setActivity(Wayfarer.Activity.GUARD);
            tell(p,ship,trip,book,"escort.grab");
        }
        if(cast.missed())tell(p,ship,trip,book,"escort.missed");
    }
}
