package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import static cn.crownatlas.Sounding.*;
import static cn.crownatlas.SoundingWire.Step.*;

/** One lead per contract. Never save a live line, a client timing claim
 * or an estimate of the seabed. The only persistent value is a completed
 * hand's unpaid station measured from the departure berth. */
final class SoundingWork {
    private static final String TAG="soundingAt";
    private Lead line;
    private long first,next;
    private boolean ready;
    private int receipt;
    int pay(){return receipt==0?0:1;}
    boolean active(){return line!=null;}
    void clear(){line=null;ready=false;}
    void reset(){clear();next=0;receipt=0;}
    void save(CompoundTag t){if(receipt!=0)t.putInt(TAG,receipt);}
    void load(CompoundTag t,ShipRecord v){
        if(!t.contains(TAG))return;
        int at=t.getInt(TAG);
        if(!t.contains(TAG,Tag.TAG_INT)||v.job!=ShipRecord.Job.HAND||
                v.stage!=ShipRecord.Stage.SAILING&&v.stage!=ShipRecord.Stage.ARRIVAL||
                at<MIN||at>SailingLane.between(v.course.from(),v.course.to()).length()-MIN||
                v.sailingTicks<at*2L)throw new IllegalArgumentException("invalid sounding station");
        receipt=at;
    }
    boolean earn(ShipRecord v){
        if(receipt!=0||!v.onDuty()||v.job!=ShipRecord.Job.HAND||!waters(v.course)||
                v.course.anchor()||v.course.speed()<.16||v.sailingTicks<2L*(int)v.course.progress())return false;
        receipt=(int)v.course.progress();
        return true;
    }
    private static boolean free(ShipRecord v){
        return v.onDuty()&&(v.job==ShipRecord.Job.HAND||v.job==ShipRecord.Job.CAPTAIN)&&
                waters(v.course)&&!v.guardingCoast()&&!v.training()&&!v.escort.active()&&
                v.raidState!=1&&!v.raid.underway()&&!v.line.occupied()&&!v.mooring.visible()&&!v.assist.assigned()&&
                (v.job==ShipRecord.Job.CAPTAIN||
                !v.course.anchor()&&v.course.speed()>=.16);
    }
    private static int post(ServerPlayer p,Windship ship,ShipRecord v){
        if(!free(v)||!v.owns(p)||!ship.aboard(p)||p.hasDisconnected()||p.isPassenger()||
                p.isUsingItem()||p.getAbilities().flying||p.isSleeping()||p.isInWaterOrBubble()||
                !p.getMainHandItem().isEmpty()||!p.getOffhandItem().isEmpty()||Math.abs(p.getY()-ship.getY())>.2)return 0;
        return station(ship.frame(),p.getX(),p.getZ());
    }
    private void abort(ServerPlayer p,Windship ship,long now){
        if(p!=null)SoundingWire.update(p,ship,first,ABORT,null,null,false);
        clear();next=now+12;
    }
    void use(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,long stamp){
        long now=p.serverLevel().getGameTime();
        if(now<next||active()!=(stamp!=0))return;
        int side=post(p,ship,v);
        if(side==0)return;
        if(!active()){
            var look=p.getLookAngle();
            if(!p.isShiftKeyDown()||!aimed(ship.frame(),side,look.x,look.y,look.z))return;
            next=now+8;first=now;
            line=cast(ship.frame(),side,new SoundingWater(p.serverLevel()));
            if(line==null){abort(p,ship,now);return;}
            SoundingWire.update(p,ship,first,SINK,line,null,false);
        }else{
            if(!ready||stamp!=first||side!=line.side()||!line.ready(now-first))return;
            var answer=reel(line,v.course,new SoundingWater(p.serverLevel()));
            if(answer==null){abort(p,ship,now);return;}
            int seen=Shoal.measured(ship.frame(),line,answer);
            if((seen&~v.shoalsSeen)!=0){v.shoalsSeen|=seen;book.setDirty();}
            boolean paid=earn(v);
            clear();next=now+65;
            if(paid){v.revision++;book.setDirty();Voyages.workerUpdate(p,ship,v,book);}
            SoundingWire.update(p,ship,first,RESULT,null,answer,paid);
        }
        p.swing(InteractionHand.MAIN_HAND,true);
    }
    void tick(ServerLevel level,Windship ship,ShipRecord v){
        if(line==null)return;
        if(v.customer==null||!(level.getEntity(v.customer) instanceof ServerPlayer p)){clear();return;}
        long now=level.getGameTime(),elapsed=now-first;
        if(elapsed<0||elapsed>line.fall()+SLACK||!line.clear(ship.frame())||post(p,ship,v)!=line.side()){
            abort(p,ship,now);return;
        }
        if(!ready&&line.ready(elapsed)){
            ready=true;
            SoundingWire.update(p,ship,first,READY,line,null,false);
        }
    }
}
