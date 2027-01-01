package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Additional observations for the same two battles as regional_sand_reserve.
 * Reuse that route's checks on all 24 UUIDs, every injury and every stride. */
final class AtlasSmokeSandFlank {
    private static final Vec3 CENTER=SandField.center();
    private final double[] lateral=new double[2];
    private int guard=-2;
    private double moved,closest=100,depth=-40;
    private Vec3 origin;
    private long at=-1;
    private boolean proof;
    private volatile boolean crossed,answered,contact;
    private int tips,preview,wings,counter,open;
    boolean crossed(){return crossed;}
    boolean answered(){return answered&&counter+open==1;}
    boolean contact(){return contact;}
    boolean hint(){return tips==1;}
    boolean message(String key){
        switch(key){
            case "journey.crownatlas.sand.flank.hint"->tips++;
            case "journey.crownatlas.sand.flank.offer"->preview++;
            case "journey.crownatlas.sand.flank.sent"->wings++;
            case "journey.crownatlas.sand.flank.screen"->{counter++;return true;}
            case "journey.crownatlas.sand.flank.open"->{open++;return true;}
        }
        return false;
    }
    private void observe(SandFront f,SandFlank plan,long now,long signal){
        at=plan.decision();guard=plan.guard(now);
        check(at==now&&at-signal>=22&&(guard==-1||SandFront.side(guard)==2&&f.hp(guard)>0),
                "instant, friendly or fallen screen "+guard);
        if(guard>=0)origin=f.scene.fighter(guard).position();
        // Do not stop a melee to force a save. Roundtrip exactly what the
        // server would write, including a decision made after the reload.
        var tag=f.save(new CompoundTag());
        var restored=SandFront.read(tag);
        check(!restored.locked()&&tag.getInt("v")==3&&tag.equals(restored.save(new CompoundTag()))&&
                restored.reserve.signalTick()==signal&&restored.reserve.flank().decision()==at&&
                restored.reserve.flank().guard(at)==guard,"flank response lost in save");
        proof=true;
        log("FLANK_REPLY batch="+f.batch()+" at="+at+" after="+(at-signal)+" guard="+guard+" v3=true");
        answered=true;
    }
    void sample(SandFront f,long now,long signal,Vec3[] before){
        var plan=f.reserve.flank();
        if(signal<0){check(plan==null,"preview issued an order");return;}
        check(plan!=null&&plan.wing(1)&&plan.wing(7),"wrong western reserve");
        if(at<0&&plan.decision()>=0)observe(f,plan,now,signal);
        if(at>=0)check(plan.decision()==at&&plan.guard(now)==guard,"changed decision");
        var defender=guard>=0?f.scene.fighter(guard):null;
        if(defender!=null)moved=max(moved,defender.position().subtract(origin).horizontalDistance());
        for(int j=0;j<2;j++){
            int i=1+6*j;
            var soldier=f.scene.fighter(i);
            if(soldier==null||!soldier.isAlive())continue;
            var feet=soldier.position();
            lateral[j]=max(lateral[j],before[i].x-feet.x);
            if(feet.x<=CENTER.x-8)depth=max(depth,feet.z-CENTER.z);
            if(defender!=null)closest=min(closest,feet.distanceTo(defender.position()));
        }
        if(!crossed&&min(lateral[0],lateral[1])>4){
            log("FLANK_ARC batch="+f.batch()+" after="+(now-signal)+" left="+lateral[0]+" right="+lateral[1]);
            crossed=true;
        }
        if(!contact&&crossed&&answered&&depth>=-3&&
                (guard==-1?depth>=6:moved>1.5&&closest<17||closest<4)){
            log("FLANK_ROUTE batch="+f.batch()+" after="+(now-signal)+" depth="+depth+" guard="+guard+
                    " guardWalk="+moved+" gap="+closest);
            contact=true;
        }
    }
    void verify(SandFront f,int clicks){
        check(clicks==10&&tips==1&&preview==1&&wings==1&&counter+open==1&&
                (guard>=0?counter==1:open==1)&&crossed&&answered&&contact&&proof&&f.reserve.flank()==null,
                "incomplete flank response "+guard+" at="+at+" walk="+moved+" closest="+closest+" depth="+depth);
        log("REGIONAL_SAND_FLANK_OK batch="+f.batch()+" hem=11743,73,8205 guard="+guard+
                " preview=1 order=1 answer=1 cleared=true");
    }
}
