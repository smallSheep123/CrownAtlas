package cn.crownatlas;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.saveddata.SavedData;
import static java.lang.Math.*;

/** Local through freight at Amberford's first bridge. One clock advances
 * all four hulls. Leaving the observation area never creates more freight
 * or a passage entitlement. The moorings are 132 metres apart. */
final class ShoalRun extends SavedData {
    static final int COUNT=4,LAST=500,WAIT=1800;
    static final double PITCH=18.5;
    private static final int RAMP=60;
    private static final float YAW=-133;
    private static final ShipFrame AXIS=ShipFrame.of(9345.5,-2231.5,YAW);
    private static final UUID[] NAMES=new UUID[COUNT];
    static {
        for(int i=0;i<COUNT;i++)NAMES[i]=UUID.nameUUIDFromBytes(
                ("crownatlas/east-bridge/freight/"+i).getBytes(StandardCharsets.UTF_8));
    }
    static UUID identity(int lane){return NAMES[lane];}
    static LakeCourse.Pose at(int tick,int lane){
        if(tick<0||tick>LAST||lane<0||lane>=COUNT)throw new IllegalArgumentException("shoal convoy");
        // A triangular speed ramp eases into and out of the .30 m/t run.
        int t=min(tick,LAST-tick);
        double along=-66+.30*(t<RAMP?t*t/(2.*RAMP):t-RAMP*.5);
        if(tick>LAST/2)along=-along;
        double across=(lane-1.5)*PITCH;
        return new LakeCourse.Pose(AXIS.wx(across,along),AXIS.wz(across,along),YAW,
                .30*min(t/(double)RAMP,1),0);
    }
    private int step;
    private long next;
    private boolean running,locked;
    int step(){return step;}
    boolean moving(){return running;}
    boolean locked(){return locked;}
    boolean release(){
        if(locked||running||step!=0)return false;
        running=true;setDirty();return true;
    }
    boolean advance(boolean clear,long now){
        if(locked||!running||!clear||now<0)return false;
        if(++step==LAST){
            running=false;next=min(now,Long.MAX_VALUE-WAIT)+WAIT;
        }
        setDirty();
        return true;
    }
    // Never reverse a visible group in place. Only after all old ships
    // have left observation may the upstream moorings take a new batch.
    boolean renew(long now,boolean unseen){
        if(locked||step!=LAST||now<next||!unseen)return false;
        step=0;next=0;setDirty();
        return true;
    }
    static ShoalRun read(CompoundTag t){
        var r=new ShoalRun();
        int step=t.getInt("step"),go=t.getByte("go");
        long next=t.getLong("next");
        if(!t.contains("v",Tag.TAG_INT)||t.getInt("v")!=1||!t.contains("step",Tag.TAG_INT)||
                !t.contains("next",Tag.TAG_LONG)||!t.contains("go",Tag.TAG_BYTE)||step<0||step>LAST||
                (go!=0&&go!=1)||(step==LAST?go!=0||next<WAIT:next!=0||step>0&&go==0)){
            r.locked=true;
            return r;
        }
        r.step=step;r.next=next;r.running=go==1;
        return r;
    }
    @Override public CompoundTag save(CompoundTag t){
        if(locked)throw new IllegalStateException("unknown east bridge register");
        t.putInt("v",1);t.putInt("step",step);t.putBoolean("go",running);t.putLong("next",next);
        return t;
    }
}
