package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import static cn.crownatlas.CapeConvoy.*;

/** Both firing schedules, other passengers, save/pause, return and prizes. */
public final class CapeRaidCheck {
    private static final UUID OWNER=new UUID(819,133),OTHER=new UUID(819,137);
    private static int checks,reads,corrupt;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private static void bad(CompoundTag nbt){
        var r=LakeLaunch.readSouth(nbt);
        check(r.locked()&&nbt.equals(r.save(new CompoundTag())),"malformed record changed");
        corrupt++;
    }
    private static LakeLaunch sail(){
        var t=LakeLaunch.freshSouth(5569.5,15514.5);
        check(t.startRaid(OWNER)&&t.raid()==0&&t.offshore()&&t.sailing(),"cast off");
        return t;
    }
    private static void abandoned(CompoundTag saved,int score){
        var t=LakeLaunch.readSouth(saved);
        check(!t.locked()&&t.raid()==score&&!t.recall()&&!t.abandon(OTHER)&&
                t.abandon(OWNER)&&t.raid()==-1&&!t.resume(OWNER),"abandon");
        t=LakeLaunch.readSouth(t.save(new CompoundTag()));
        check(!t.locked()&&t.recall()&&t.atCape()&&t.docked()&&t.raid()==-1&&
                t.startRaid(OTHER)&&t.raid()==0,"recall");
    }
    private static void voyage(int plan,int a,int b){
        var t=sail();
        int mask=0,volleys=0;
        for(int i=0;i<LAST;i++){
            check(t.tick()==i&&t.raid()==mask&&t.guard()<0&&t.duel()<0,"clock");
            check(!t.repel(OWNER,0)&&!t.repel(OWNER,-1)&&!t.repel(OWNER,3)&&
                    !t.repel(OTHER,1)&&!t.repel(OTHER,2)&&!t.advance(OTHER),"authority");
            for(int lane=1;lane<=2;lane++){
                boolean waiting=(mask&lane)==0;
                boolean open=waiting&&i>=512&&i<912;
                int start=lane==1?580:630;
                boolean fires=open&&(i==start||i==start+100||i==start+200);
                check(CapeRaid.fires(mask,lane,i)==fires,"volley");
                if(fires)volleys++;
                check(CapeRaid.active(mask,lane,i)==open,"window");
                check(!t.intercept(OWNER,lane),"practice unavailable");
                if(!open)check(!t.repel(OWNER,lane),"closed target");
                int expected=0;
                if(!waiting||i>=912)expected=3;
                else for(int j=0;j<3;j++){
                    int age=i-start-j*100;
                    if(age>=-36&&age<0)expected=1;
                    if(age>=0&&age<10)expected=2;
                }
                check(CapeRaid.phase(mask,lane,i)==expected,"archer posture");
                if((plan&lane)!=0&&i==(lane==1?a:b)){
                    check(t.repel(OWNER,lane)&&!t.repel(OWNER,lane),"double score");
                    mask|=lane;
                }
            }
            if(i==0||i==LAST-1||i>=FORM-1&&i<=BREAK+1){
                var n=t.save(new CompoundTag());
                check(n.getInt("v")==10&&n.getInt("raid")==mask&&!n.contains("guard"),"v10");
                if(i==0||i==FORM||i==BREAK||i==LAST-1){
                    var broken=n.copy();broken.remove("raid");bad(broken);
                    broken=n.copy();broken.putByte("raid",(byte)mask);bad(broken);
                    broken=n.copy();broken.putInt("v",7);bad(broken);
                    broken=n.copy();broken.putInt("v",8);bad(broken);
                    broken=n.copy();broken.putInt("v",9);bad(broken);
                    broken=n.copy();broken.remove("visitor");bad(broken);
                    for(int score=-2;score<=5;score++){
                        if(score>=0&&score<=3&&(score==0||i>=512))continue;
                        broken=n.copy();broken.putInt("raid",score);bad(broken);
                    }
                    abandoned(n,mask);
                }
                t=LakeLaunch.readSouth(n);reads++;
                check(!t.locked()&&!t.sailing()&&!t.repel(OWNER,1)&&!t.repel(OWNER,2)&&
                        t.raid()==mask&&t.tick()==i&&!t.resume(OTHER)&&t.resume(OWNER),"rejoin");
            }
            check(t.advance(OWNER),"advance");
        }
        check(t.atCape()&&mask==plan&&t.raid()<0&&t.docked()&&
                t.save(new CompoundTag()).getInt("v")==6&&t.startCape(OWNER)&&
                t.raid()<0&&t.save(new CompoundTag()).getInt("v")==7,"return");
        if(plan==0)check(volleys==6,"two unstopped attackers");
        if(plan==3&&a<580&&b<630)check(volleys==0,"stopped early");
    }
    private static void rewards(){
        var p=CapeRaid.PRIZE;
        var n=new CompoundTag();
        check(!p.transition(n,OWNER,2)&&!p.transition(n,OWNER,-1)&&
                RiverDuel.transition(n,OWNER,1)&&RiverDuel.transition(n,OWNER,2)&&
                p.status(n,OWNER)==0&&p.transition(n,OWNER,1),"separate receipts");
        n=n.copy();
        check(!p.transition(n,OTHER,2)&&!p.transition(n,OWNER,1)&&p.transition(n,OWNER,2)&&
                !p.transition(n,OWNER,2)&&!p.transition(n,OWNER,1)&&RiverDuel.status(n,OWNER)==2,"claim");
        n.getCompound(p.key()).putInt("mail",0);
        check(p.status(n,OWNER)<0&&!p.transition(n,OWNER,1),"invalid receipt");
    }
    public static void main(String[] args){
        for(int plan=0;plan<4;plan++){
            voyage(plan,512,513);voyage(plan,911,910);voyage(plan,697,620);voyage(plan,635,750);
        }
        rewards();
        System.out.println("CAPE_RAID_OK checks="+checks+" reloads="+reads+" corrupt="+corrupt+" voyages=16");
    }
}
