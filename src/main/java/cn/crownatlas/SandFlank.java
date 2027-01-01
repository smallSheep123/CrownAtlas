package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.util.function.IntPredicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandFront.*;

/** One authorised detour by the two existing western reserves. A defender
 * who responds leaves a hole in the line. There is no bonus, free strike,
 * replacement soldier or extra time on the battle clock. */
final class SandFlank {
    private static final int PENDING=-2,OPEN=-1,REACTION=22,WINDOW=420;
    private final int side,first,sign;
    private final long sent;
    private int guard=PENDING;
    private long decided=-1;
    SandFlank(int side,long sent){
        this.side=side;this.sent=sent;
        first=side==1?1:5;sign=side==1?1:-1;
    }
    boolean wing(int i){return i==first||i==first+6;}
    boolean bowTarget(int i){return i<LIMIT&&SandFront.side(i)==3-side&&bow(i);}
    private int archer(SandFront f){
        for(int i=side==1?4:2;i<LIMIT;i+=6)if(f.hp(i)>0)return i;
        return -1;
    }
    boolean possible(SandFront f){return f.hp(first)>0&&f.hp(first+6)>0&&archer(f)>=0;}
    boolean active(SandFront f,long now){
        return f.phase()==Phase.WAR&&now>=sent&&now-sent<WINDOW&&
                (f.hp(first)>0||f.hp(first+6)>0)&&archer(f)>=0;
    }
    boolean pending(long now){return guard==PENDING&&now-sent>=REACTION;}
    long decision(){return decided;}
    int guard(long now){return now>=decided?guard:PENDING;}
    private double depth(Vec3 at){return sign*(at.z-SandField.center().z);}
    boolean exposed(Vec3 at){
        return at.x<=SandField.center().x-8&&depth(at)>-13;
    }
    private Vec3 point(double x,double z){
        var c=SandField.center();
        return new Vec3(c.x+x,c.y,c.z+sign*z);
    }
    // A waypoint is a heading only. RoadFooting still chooses a real,
    // loaded, collision-free next step and follows the slope underfoot.
    Vec3 route(int i,Vec3 at){
        if(!wing(i))return point(-11.5,3);
        double lane=i==first?-13:-10;
        if(depth(at)<-10.6)return point(lane,-10);
        if(depth(at)<6)return point(lane,8);
        return point(i==first?-4:0,10);
    }
    boolean canPursue(int i,Vec3 at){
        return wing(i)?depth(at)>=6:at.x<=SandField.center().x-9;
    }

    // Pick once. Prefer a nearby infantryman, but a free archer may cover
    // an exposed wing if all the nearer footmen are committed. No reroll
    // when the man dies, a chunk unloads, or the player relogs.
    void decide(SandFront f,long now,IntPredicate free){
        if(!active(f,now)||!pending(now))return;
        Vec3 at=point(-11.5,3);
        int pick=OPEN;
        double best=Double.MAX_VALUE;
        for(int i=0;i<LIMIT;i++){
            if(SandFront.side(i)!=3-side||f.hp(i)<5)continue;
            var pos=f.last(i);
            if(pos==null)pos=SandField.post(i);
            double d=pos.subtract(at).horizontalDistanceSqr();
            if(d>19*19)continue;
            double score=d+(bow(i)?70:0)+(20-f.hp(i))*2;
            if(score<best&&free.test(i)){best=score;pick=i;}
        }
        guard=pick;decided=now;f.setDirty();
    }

    // A remote round has no eyesight or step-by-step blocking. Only a file
    // with a standing shield can spare its rear man. The screening soldier
    // and one attacker pin each other; the other presses the western bow.
    void unseen(SandFront f,long at){
        decide(f,at,i->(i%6==(side==1?5:1))&&f.hp(i/6*6+(side==1?3:0))>0);
    }
    int focus(SandFront f,int i,long at,int usual){
        if(decided<0||at<decided||!active(f,at))return usual;
        int man=f.hp(first)>0?first:first+6;
        if(i==guard)return man;
        if(!wing(i))return usual;
        if(i==man&&guard>=0&&f.hp(guard)>0)return guard;
        return archer(f);
    }
    CompoundTag save(){
        var tag=new CompoundTag();
        tag.putInt("screen",guard);tag.putLong("decided",decided);
        return tag;
    }
    static SandFlank read(SandFront f,int side,long sent,CompoundTag tag){
        var plan=new SandFlank(side,sent);
        int unit=tag.getInt("screen");long at=tag.getLong("decided");
        if(sent<0||(unit==PENDING?at!=-1:(unit!=OPEN&&(unit>=LIMIT||SandFront.side(unit)!=3-side))||
                at<sent+REACTION||at>=sent+WINDOW||at>f.signalThrough()))
            throw new IllegalArgumentException("invalid west screen");
        plan.guard=unit;plan.decided=at;
        return plan;
    }
}
