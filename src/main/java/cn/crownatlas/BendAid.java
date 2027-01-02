package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.BendJourney.*;
import static cn.crownatlas.Waystation.msg;

/** One voluntary defence per passing caravan, not a faction or a job.
 * Forge copies PlayerPersisted on death. Keep only the spent choice there;
 * the active body's matching tag survives a login, but not a respawn. */
final class BendAid {
    private BendAid(){}
    enum State { OPEN, IN, OUT, DAMAGED }
    private static final String MARK="crownatlas:bend_choice",HERE="crownatlas:bend_fighting";
    static State state(CompoundTag data,UUID who,UUID batch){
        if(who==null||batch==null||data.contains(Player.PERSISTED_NBT_TAG)&&
                !data.contains(Player.PERSISTED_NBT_TAG,Tag.TAG_COMPOUND))return State.DAMAGED;
        var saved=data.getCompound(Player.PERSISTED_NBT_TAG);
        if(!saved.contains(MARK))return data.contains(HERE)?State.DAMAGED:State.OPEN;
        var tag=saved.getCompound(MARK);
        if(tag.size()!=2||!tag.hasUUID("owner")||!who.equals(tag.getUUID("owner"))||!tag.hasUUID("batch")||
                data.contains(HERE)&&(!data.hasUUID(HERE)||!tag.getUUID("batch").equals(data.getUUID(HERE))))
            return State.DAMAGED;
        if(!tag.getUUID("batch").equals(batch))return State.OPEN;
        return data.hasUUID(HERE)?State.IN:State.OUT;
    }
    static boolean live(BendJourney r,long now){
        return !r.locked()&&r.batch()!=null&&r.opened()>=0&&r.opened()<=now&&r.ended()<0&&now<r.start()+LIMIT;
    }
    static boolean admits(State state,int slot,boolean sword,boolean close){
        return slot>PACK&&slot<SIZE&&close&&(state==State.IN||state==State.OPEN&&sword);
    }
    static boolean engage(CompoundTag data,UUID who,BendJourney r,long now,boolean accepted,float before,float after){
        if(!accepted||!(before>after&&after>=0&&before<=20)||!live(r,now)||state(data,who,r.batch())!=State.OPEN)
            return false;
        var choice=new CompoundTag();choice.putUUID("owner",who);choice.putUUID("batch",r.batch());
        var saved=data.getCompound(Player.PERSISTED_NBT_TAG);saved.put(MARK,choice);
        if(!data.contains(Player.PERSISTED_NBT_TAG))data.put(Player.PERSISTED_NBT_TAG,saved);
        data.putUUID(HERE,r.batch());return true;
    }
    static boolean leave(CompoundTag data,UUID who,UUID batch){
        if(state(data,who,batch)!=State.IN)return false;
        data.remove(HERE);return true;
    }
    static boolean inside(Vec3 v){
        double s=BendRoad.mile(v)-1812,u=BendRoad.side(v)-7;
        return v.y>=94&&v.y<=108&&s*s+u*u<=16*16;
    }
    static boolean available(ServerPlayer p){
        if(p.isSpectator()||p.isCreative()||p.isPassenger()||p.isSleeping()||!p.isAlive()||p.isRemoved()||
                p.hasDisconnected()||!RoadCamp.single(p.serverLevel()))return false;
        var b=VoyageBook.get(p.serverLevel());
        return !b.locked()&&b.escorts.live(p.getUUID())==null&&b.contract(p.getUUID())==null;
    }
    static State state(ServerPlayer p,BendJourney r){return state(p.getPersistentData(),p.getUUID(),r.batch());}
    static boolean helped(ServerPlayer p,BendJourney r){return state(p,r)==State.IN;}
    static void withdraw(ServerPlayer p,BendJourney r){
        if(!inside(p.position())||!available(p)){
            if(leave(p.getPersistentData(),p.getUUID(),r.batch()))p.displayClientMessage(msg("bend.out"),false);
        }
    }
    static boolean close(ServerPlayer p,RoadFighter f){
        return p.distanceToSqr(f)<=3.4*3.4&&p.hasLineOfSight(f)&&f.hasLineOfSight(p);
    }
    static boolean blade(ServerPlayer p){
        var hand=p.getMainHandItem();
        return !hand.isEmpty()&&hand.getItem() instanceof SwordItem;
    }
}
