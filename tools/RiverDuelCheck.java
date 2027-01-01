package cn.crownatlas;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.RiverDuel.*;

public final class RiverDuelCheck {
    private static int checks,restored;
    private static final UUID OWNER=new UUID(327,479), OTHER=new UUID(555,777);
    private static void test(boolean ok,String name){
        if(!ok)throw new AssertionError(name);
        checks++;
    }
    private static void reject(CompoundTag t){
        var restored=LakeLaunch.readSouth(t);
        test(restored.locked()&&t.equals(restored.save(new CompoundTag())),"corrupted route changed");
    }
    private static void fight(int wounds){
        var trip=LakeLaunch.freshSouth(false);
        test(trip.atBay()&&trip.startDuel(OWNER)&&trip.duel()==0,"start");
        int expected=0,volleys=0;
        for(int i=0;i<SouthCourse.last(false);i++){
            test(trip.convoy()&&!trip.offshore()&&trip.sailing()&&trip.owns(OWNER)&&trip.tick()==i,"state");
            test(!trip.wound(OTHER)&&!trip.intercept(OWNER,2)&&!trip.startDuel(OWNER),"wrong route");
            if(active(expected,i)&&fires(i))volleys++;
            if(i<OPEN||i>=CLOSE||expected==2)test(!trip.wound(OWNER),"early or late");
            if(i==OPEN+88&&wounds>0||i==OPEN+126&&wounds>1){
                test(trip.wound(OWNER),"body");expected++;
            }
            test(trip.duel()==expected&&valid(expected,i)&&trip.guard()<0,"marks");
            if(i==0||i==OPEN-1||i==trip.length()-1||i>=OPEN&&i<=CLOSE+1){
                var saved=trip.save(new CompoundTag());
                test(saved.getInt("v")==9&&saved.getInt("skirmish")==expected,"guard save");
                var bad=saved.copy();bad.putInt("skirmish",3);reject(bad);
                bad=saved.copy();bad.putString("skirmish","1");reject(bad);
                bad=saved.copy();bad.remove("visitor");reject(bad);
                bad=saved.copy();bad.putInt("v",4);reject(bad);
                bad=saved.copy();bad.putBoolean("upstream",true);reject(bad);
                if(i<OPEN){bad=saved.copy();bad.putInt("skirmish",1);reject(bad);}
                trip=LakeLaunch.readSouth(saved);
                test(!trip.sailing()&&!trip.locked()&&trip.duel()==expected&&trip.tick()==i&&
                      trip.owns(OWNER)&&!trip.wound(OWNER)&&!trip.resume(OTHER)&&trip.resume(OWNER),"resume");
                restored++;
            }
            test(trip.advance(OWNER),"sail");
        }
        test(volleys==(wounds==2?1:3),"volley count "+volleys+" "+CLOSE);
        var dock=trip.save(new CompoundTag());
        test(trip.atVineyard()&&trip.docked()&&trip.duel()<0&&!trip.convoy()&&
                dock.getInt("v")==3&&!dock.contains("skirmish")&&!trip.startDuel(OWNER),"dock");
        test(LakeLaunch.readSouth(dock).start(OWNER),"return");
    }
    private static void ordinary(){
        for(var t:new LakeLaunch[]{LakeLaunch.freshSouth(true),LakeLaunch.freshSouth(5569.,15514.),
                LakeLaunch.fresh(),LakeLaunch.freshSpan(true)})
            test(!t.startDuel(OWNER)&&t.docked(),"wrong pier");
        for(boolean convoy:new boolean[]{false,true}){
            var s=LakeLaunch.freshSouth(false);
            test(s.start(OWNER,convoy),"old ticket");
            for(int t=0;t<CLOSE;t++)test(s.advance(OWNER)&&!s.wound(OWNER)&&s.duel()==-1,"ordinary");
            var tag=s.save(new CompoundTag());
            test(tag.getInt("v")== (convoy?4:3)&&!LakeLaunch.readSouth(tag).locked(),"legacy");
        }
        var t=LakeLaunch.freshSouth(false);
        test(t.startDuel(OWNER)&&t.stop(OWNER)&&t.abandon(OWNER)&&t.duel()<0,"leave");
        test(!LakeLaunch.readSouth(t.save(new CompoundTag())).locked()&&t.recall()&&t.atBay(),"recall");
        test(t.startDuel(OWNER),"fresh contract");
        while(t.tick()<t.length()-1)test(t.advance(OWNER),"last turn");
        test(t.missBerth(OWNER)&&t.duel()<0&&t.upstream()&&!t.convoy(),"blocked dock");
    }
    private static void aim(){
        int shots=0;
        for(int n=OPEN;n<CLOSE;n++){
            if(!fires(n))continue;
            shots++;
            test(phase(0,n-DRAW)==1&&phase(0,n)==2&&phase(2,n)==3,"pose");
            var pose=SouthConvoy.wing(n-1,LANE);
            var start=WingBowman.point(pose.frame(),LakeCourse.DECK_Y,DeckArrow.side(LANE));
            var dst=SouthCourse.at(false,n-1+FLIGHT).frame();
            for(double u=-3;u<=3;u+=.5)for(double v=-8;v<=8;v+=.5){
                var to=new Vec3(dst.wx(u,v),LakeCourse.DECK_Y+1.15,dst.wz(u,v));
                var speed=velocity(start,to,FLIGHT);
                var p=start;
                for(int i=0;i<FLIGHT;i++){
                    p=p.add(speed);
                    speed=speed.scale(.99f).add(0,-.05f,0);
                }
                test(p.distanceTo(to)<.0001,"drag or gravity");
            }
            test(Math.abs(pose.x()-5718)<220&&Math.abs(pose.z()-2637)<180,"not under arch");
        }
        test(shots==3,"volley calendar");
    }
    private static void claim(){
        var book=new CompoundTag();
        test(!transition(null,OWNER,1)&&!transition(book,OWNER,2)&&!transition(book,OWNER,0),"no advance");
        test(transition(book,OWNER,1)&&status(book,OWNER)==1&&!transition(book,OTHER,2),"owner");
        test(!transition(book,OWNER,1)&&transition(book,OWNER,2)&&!transition(book,OWNER,2)&&
                !transition(book,OWNER,1),"duplicate");
        var broken=book.copy();
        broken.getCompound("crownatlas:river_guard").putLong("bow",2L);
        test(status(broken,OWNER)==-1&&!transition(broken,OWNER,1),"tamper");
    }
    public static void main(String[] args){
        claim();ordinary();aim();
        for(int score=0;score<=2;score++)fight(score);
        System.out.println("RIVER_DUEL_OK checks="+checks+" restores="+restored+
                " first="+OPEN+" last="+CLOSE+" arrows=3 lanes=4");
    }
}
