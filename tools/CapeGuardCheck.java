package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.CapeConvoy.*;
import static cn.crownatlas.CapeGuard.*;
import static cn.crownatlas.DeckArrow.bit;

public final class CapeGuardCheck {
    private static int checks,restores;
    private static final UUID OWNER=new UUID(73,101),OTHER=new UUID(73,102);
    private static void check(boolean ok,String reason){
        if(!ok)throw new AssertionError(reason);
        checks++;
    }
    private static void damaged(CompoundTag tag){
        var t=LakeLaunch.readSouth(tag);
        check(t.locked()&&tag.equals(t.save(new CompoundTag())),"invalid record lost");
    }
    private static void voyage(int plan,boolean lastChance){
        var t=LakeLaunch.freshSouth(5569.5,15514.5);
        check(t.startCape(OWNER,true)&&t.guard()==0,"departure");
        int expect=0;
        for(int i=0;i<LAST;i++){
            check(t.tick()==i&&t.guard()==expect,"clock");
            int flags=display(expect,i);
            check(valid(expect,i)&&flags>=0&&flags<128&&((i>=START&&i<STOP)==(flags>0)),"main visual");
            for(int lane=1;lane<=2;lane++){
                int bit=bit(lane),start=opens(lane),end=fires(lane),age=i-end;
                boolean done=(expect&bit)!=0;
                boolean open=i>=start&&i<end&&!done;
                check((board(expect,lane,i)==1)==open,"shot window");
                check(!t.intercept(OTHER,lane)&&!t.intercept(OWNER,0),"wrong shooter");
                if(!open)check(!t.intercept(OWNER,lane),"closed target");
                if(!done&&age>=0&&age<FLIGHT){
                    int step=((flags-1)>>2)-1;
                    check(step/FLIGHT+1==lane&&step%FLIGHT==age,"flight");
                    var shot=worldBolt(t.pose().frame(),lane,age);
                    if(age==0)check(shot.distanceToSqr(WingBowman.point(wing(i,lane).frame(),
                            LakeCourse.DECK_Y,DeckArrow.side(lane)))<1e-8,"muzzle");
                    check(shot.y>LakeCourse.DECK_Y+1.4,"low bolt");
                }
                if(flags>0)check(((flags-1&bit)!=0)==(!done&&age>=FLIGHT),"bale");
                check(phase(expect,lane,i)==(done||age>=10?3:age>=0?2:age>=-36?1:0),"action");
                if((plan&bit)!=0&&i==(lastChance?end-1:start+1)){
                    check(t.intercept(OWNER,lane)&&!t.intercept(OWNER,lane),"double");
                    expect|=bit;
                }
            }
            if(i==0||i>=FORM-1&&i<=BREAK+1){
                var tag=t.save(new CompoundTag());
                check(tag.getInt("v")==8&&tag.getInt("guard")==expect,"version");
                t=LakeLaunch.readSouth(tag);restores++;
                check(!t.locked()&&!t.sailing()&&t.guard()==expect&&!t.intercept(OWNER,1)&&
                        !t.resume(OTHER)&&t.resume(OWNER),"rejoin");
                if(i==0){
                    var a=tag.copy();a.remove("guard");damaged(a);
                    for(int g:new int[]{-2,-1,1,2,3,4}){
                        a=tag.copy();a.putInt("guard",g);damaged(a);
                    }
                    a=tag.copy();a.putInt("v",7);damaged(a);
                    a=tag.copy();a.putByte("guard",(byte)0);damaged(a);
                }
            }
            check(t.advance(OWNER),"advance");
        }
        check(expect==plan&&t.guard()<0&&t.docked()&&t.atCape()&&
                t.save(new CompoundTag()).getInt("v")==6&&t.startCape(OWNER)&&
                t.save(new CompoundTag()).getInt("v")==7&&t.guard()<0,"leaked state");
    }
    public static void main(String[] args){
        for(int n=0;n<=3;n++){voyage(n,true);voyage(n,false);}
        var root=new CompoundTag();
        check(!earn(root,OWNER)&&!claim(root,OWNER)&&DeckArrow.credit(root,OWNER,1)&&
                !earn(root,OWNER)&&DeckArrow.credit(root,OWNER,2)&&earn(root,OWNER)&&
                !earn(root,OWNER)&&!claim(root,OTHER)&&stamp(root,OWNER)==1,"qualification");
        root=root.copy();
        check(claim(root,OWNER)&&!claim(root,OWNER)&&!earn(root,OWNER)&&stamp(root,OWNER)==2,"payment");
        root.getCompound(KEY).putInt("shield",3);
        check(!claim(root,OWNER)&&!earn(root,OWNER)&&stamp(root,OWNER)<0,"invalid payout");
        System.out.println("CAPE_GUARD_OK checks="+checks+" restores="+restores+" courses=8");
    }
}
