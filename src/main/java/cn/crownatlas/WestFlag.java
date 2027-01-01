package cn.crownatlas;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;

/** One standard in one volunteer's detachment. Its owner and original bearer
 * are determined by the parent clash. No stack, second roster, or spawn. */
record WestFlag(long start,Vec3 drop,long taken,long raised,int next) {
    static final int GROUND=120,HOLD=10,CARRY=160;
    static int original(int side){return side==1?1:side==2?5:-1;}
    static boolean footman(int side,int index){
        return index>=0&&index<WestCampaign.COUNT&&SandFront.side(index)==side&&
                index!=original(side)&&!WestColumn.captain(index)&&!SandFront.bow(index);
    }
    boolean onGround(long now){
        return drop!=null&&taken==0&&now>=start&&now-start<GROUND;
    }
    boolean carrying(long now){
        return taken!=0&&raised==0&&now>=taken&&now-taken<CARRY;
    }
    CompoundTag save(){
        var t=new CompoundTag();
        t.putLong("start",start);
        if(drop!=null){
            t.putDouble("x",drop.x);t.putDouble("y",drop.y);t.putDouble("z",drop.z);
        }
        if(taken!=0)t.putLong("taken",taken);
        if(raised!=0){t.putLong("raised",raised);t.putInt("next",next);}
        return t;
    }
    // A replacement can fall later. Do not require him to be alive at load,
    // or reassign his flag to the first surviving man in iteration order.
    static WestFlag read(CompoundTag t,WestClash fight,int side,long pledged){
        long start=t.getLong("start"),taken=t.getLong("taken"),raised=t.getLong("raised");
        Vec3 drop=t.contains("x")?new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z")):null;
        int next=raised==0?-1:t.getInt("next");
        var data=new WestFlag(start,drop,taken,raised,next);
        long end=fight.ended()==0?fight.opened()+WestClash.LIMIT-1:fight.ended();
        float hp=fight.hp(original(side));
        boolean location=drop==null?hp<20&&taken==start:
                hp==0&&WestMelee.inside(drop)&&(taken==0||taken>=start+HOLD-1&&taken-start<GROUND);
        if(side<1||side>2||!location||start<fight.opened()||start<pledged||start>end||taken>end||
                raised!=0&&(taken==0||raised<taken||raised-taken>=CARRY||raised>end||
                        !footman(side,next)||!fight.arrived(next))||!data.save().equals(t))
            throw new IllegalArgumentException("west standard");
        return data;
    }
}
