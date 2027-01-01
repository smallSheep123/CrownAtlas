package cn.crownatlas;

import cn.crownatlas.combat.ArrowForecast;
import cn.crownatlas.combat.ShotLane;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestMelee.*;
import static cn.crownatlas.WestRoute.CENTER;
import static java.lang.Math.*;

/** The input consists of feet, not free hits. Exercise each opening against
 * the actual arrow arc and ally boxes, then test target loss and re-entry. */
final class WestMeleeCheck {
    private static int checks,volley,peak;
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why+" at "+checks);
        checks++;
    }
    private static final class Scene implements View {
        final Vec3[] at=new Vec3[PLAYER+1];
        final boolean[] hidden=new boolean[at.length];
        int joined,casts;
        public Vec3 feet(int i){return at[i];}
        public boolean hostile(int i,int j){
            // Deliberately do not protect allied files in the fixture.
            // The selector must exclude them independently.
            return j!=PLAYER||joined!=0&&joined!=SandFront.side(i);
        }
        public boolean visible(int i,int j){
            check(at[j]!=null&&hostile(i,j),"ray to inactive unit");
            peak=max(peak,++casts);
            check(casts<=3,"unbounded visibility scan");
            return !hidden[j];
        }
        int pick(int i,long t,boolean bow,int old,boolean locked,int hit){
            casts=0;
            int j=target(i,t,bow,old,locked,hit,this);
            if(j!=NONE)check(inside(at[j])&&hostile(i,j)&&!hidden[j]&&
                    (j==PLAYER||SandFront.side(i)!=SandFront.side(j))&&at[i].distanceToSqr(at[j])<=19*19,
                    "impossible target");
            return j;
        }
    }
    private static ShotLane.Point pt(ArrowForecast.Point v){return new ShotLane.Point(v.x(),v.y(),v.z());}
    private static boolean clear(Scene scene,int i,int j){
        var a=scene.at[i];var b=scene.at[j];
        var start=new ArrowForecast.Point(a.x,a.y+1.52,a.z);
        var target=new ArrowForecast.Sight(new UUID(0,j+1),j+1,new ArrowForecast.Point(b.x,b.y+1.08,b.z));
        var shot=ArrowForecast.empty().sample(100,Optional.of(target),start,1.8f).forecast().orElseThrow();
        var boxes=new ArrayList<ShotLane.Box>();
        for(int k=0;k<=PLAYER;k++){
            var f=scene.at[k];
            if(f==null||k==i||k==j)continue;
            // The .60-wide body plus RoadArcher's .38 protection margin.
            boxes.add(new ShotLane.Box(new ShotLane.Point(f.x-.68,f.y-.38,f.z-.68),
                    new ShotLane.Point(f.x+.68,f.y+2.18,f.z+.68)));
        }
        var legs=new ArrayList<ShotLane.Leg>();
        for(int n=1;n<shot.path().size();n++)legs.add(new ShotLane.Leg(pt(shot.path().get(n)),true,boxes));
        var frame=new ShotLane.Frame(new UUID(1,i),100,1);
        return new ShotLane(frame,pt(start),legs).assess(frame)==ShotLane.Verdict.CLEAR;
    }
    private static void approach(){
        var s=new Scene();
        var first=new int[PLAYER];var prior=new int[PLAYER];Arrays.fill(prior,NONE);
        var plan=WestRoute.Plan.BATTLE;
        for(int i=0;i<PLAYER;i++){
            s.at[i]=post(i);
            check(s.at[i].equals(WestRoute.at(i,plan,WestRoute.duration(plan)))&&
                    post(i).equals(goal(i,-1,true))&&inside(post(i)),"march handover");
            check(post(i).x==CENTER.x+(SandFront.side(i)==1?-1:1)*(SandFront.bow(i)?20:i%3==0?12:16),
                    "file or arms changed");
            check(s.pick(i,-1,SandFront.bow(i),NONE,false,NONE)==NONE,"marching attack");
        }
        for(int tick=0;tick<=180;tick++){
            for(int i=0;i<PLAYER;i++){
                boolean bow=SandFront.bow(i);
                int j=s.pick(i,tick,bow,prior[i],false,NONE);
                if(j!=NONE&&first[i]==0){
                    first[i]=tick;
                    if(bow){
                        check(tick>=60&&tick<95&&s.at[i].distanceTo(s.at[j])<=14,"premature or late bow");
                        check(i/6==j/6&&j%3==0&&clear(s,i,j),"no clean opening");
                        volley++;
                    }else{
                        int ready=(i%3==0?146:166)+i/6*2;
                        check(tick>=ready&&tick<ready+4,"broken charge line");
                    }
                }
                prior[i]=j;
            }
            // Simulate the uncontested walk only. Actual exchanges belong to
            // RoadFighter. Hold the end of the approach for firing checks.
            if(tick>=145)continue;
            for(int i=0;i<PLAYER;i++){
                var goal=goal(i,tick,SandFront.bow(i));
                var p=s.at[i];
                double d=hypot(goal.x-p.x,goal.z-p.z);
                if(d>=.32)s.at[i]=p.lerp(goal,.16/d);
                var a=s.at[i];
                check(inside(a)&&a.x>=11439&&a.x<11489&&a.z>=8014&&a.z<8035,"left measured field");
                var tile=Atlas.at((int)floor(a.x),(int)floor(a.z));
                check(!tile.reserved()&&!tile.road()&&!tile.span()&&!tile.water()&&!tile.quay()&&!tile.spur(),"bad ground");
                for(int k=0;k<i;k++)check(a.distanceToSqr(s.at[k])>1.8*1.8,"ranks collided");
            }
        }
        check(volley==8,"missing opposing archers");
        for(int i=0;i<PLAYER;i++){
            check(first[i]>0,"no enemy");
            var at=goal(i,350,false);
            check(inside(at),"charge off road");
            for(int k=0;k<i;k++)check(at.distanceToSqr(goal(k,350,false))>1.4*1.4,"duplicate exhausted position");
        }
    }
    private static void targeting(){
        var s=new Scene();s.at[0]=CENTER;s.at[1]=CENTER.add(.9,0,0);
        s.at[PLAYER]=CENTER.add(2,0,0);
        for(int t=0;t<=200;t++)check(s.pick(0,t,false,PLAYER,true,PLAYER)==NONE,"neutral was attacked");
        s.joined=1;
        check(s.pick(0,0,false,PLAYER,true,PLAYER)==NONE,"own soldier was attacked");
        s.joined=2;
        check(s.pick(0,1,false,NONE,false,PLAYER)==PLAYER,"no immediate self defence");
        s.at[3]=CENTER.add(2.5,0,0);
        check(s.pick(0,2,false,3,true,PLAYER)==3,"changed committed blow");
        check(s.pick(0,3,false,3,false,PLAYER)==PLAYER,"ignored attacker");
        s.at[PLAYER]=WestRoute.WATCH;
        check(!inside(WestRoute.WATCH)&&s.pick(0,4,false,PLAYER,true,PLAYER)==3,"chased onto road");
        s.at[9]=CENTER.add(3,0,-1);s.at[15]=CENTER.add(3,0,1);
        s.hidden[3]=s.hidden[9]=true;
        check(s.pick(0,8,false,3,true,9)==15,"third visible enemy ignored");
        s.hidden[15]=true;
        check(s.pick(0,12,false,NONE,false,NONE)==NONE,"attacked through cover");
        s.at[3]=null;s.at[9]=null;s.at[15]=null;
        check(s.pick(0,13,false,3,true,3)==NONE,"stale body");
        s.at[0]=CENTER.add(25,0,0);s.at[PLAYER]=CENTER.add(25,0,1);
        check(s.pick(0,20,false,PLAYER,true,PLAYER)==NONE,"kept pressing on rim");
        check(!inside(null)&&!inside(CENTER.add(0,8.1,0))&&!inside(CENTER.add(0,0,12.1))&&
                !inside(CENTER.add(26.1,0,0))&&!inside(new Vec3(Double.NaN,77,8024)),"bad field edge");
    }
    private static void blocked(){
        var s=new Scene();s.at[2]=CENTER.add(-8,0,0);s.at[3]=CENTER.add(4,0,0);
        s.at[9]=CENTER.add(4,0,4);
        check(s.pick(2,102,true,NONE,false,NONE)==3&&clear(s,2,3),"unopposed flight");
        for(int obstacle:new int[]{0,PLAYER}){
            s.at[obstacle]=CENTER.add(-2,0,0);
            check(!clear(s,2,3)&&clear(s,2,9),"screen did not obstruct first lane");
            check(s.pick(2,102,true,NONE,false,NONE)==9,"did not use open lane");
            s.hidden[9]=true;
            check(s.pick(2,102,true,NONE,false,NONE)==3&&!clear(s,2,3),"bypassed real clearance");
            s.hidden[9]=false;s.at[obstacle]=null;
        }
        s.at[3]=s.at[2].add(1,0,0);
        check(s.pick(2,7,true,NONE,false,3)==3,"archer ignored melee threat");
        s.at[3]=s.at[2].add(19.1,0,0);s.at[9]=null;
        check(s.pick(2,202,true,3,true,3)==NONE,"engaged beyond pursuit limit");
    }
    public static void main(String[] args){
        approach();targeting();blocked();
        System.out.println("WEST_MELEE_OK checks="+checks+" volley="+volley+" probes="+peak+
                " neutral=true obstruction=true dead=true");
    }
}
