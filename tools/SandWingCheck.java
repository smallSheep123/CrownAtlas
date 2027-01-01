package cn.crownatlas;

import java.nio.file.Path;
import java.util.*;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.SandField.*;
import static cn.crownatlas.SandMarch.*;
import static java.lang.Math.*;

/** Survey the entire line, including its original centre. Optional arguments
 * are closed Sandstone Ford world region directories, opened read-only. */
public final class SandWingCheck {
    private static final int N=SandFront.MAX, RES=8;
    private final SandFieldCheck ground;
    private final Map<Integer,Double> top=new HashMap<>();
    private int checks;
    private double step,postRadius,least=99,rejoin=99,close=99,aim=99;
    private final Vec3[][] track=new Vec3[N][OUT*RES+1];

    private SandWingCheck(String region){
        ground=new SandFieldCheck(region==null?null:new SandFieldCheck.Saved(Path.of(region)));
    }
    private void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
        checks++;
    }
    private double sole(int x,int z){
        return top.computeIfAbsent(x*65536+z,k->ground.marchFeet(x,z));
    }
    private static double gap(Vec3 a,Vec3 b){
        return hypot(a.x-b.x,a.z-b.z);
    }
    private void pace(double y,double prior,int i){
        step=max(step,abs(y-prior));
        if(step>.6)throw new AssertionError("steep path for slot "+i+": "+prior+" to "+y);
        checks++;
    }
    private void arrivals(int i){
        var out=point(i,OUT);var wait=point(i,HALT);var turn=point(i,TURN);
        check(!inside(out)&&lane(i,out)&&out.z-post(i).z==(i%6<3?-OUT:OUT)&&out.x>11755,"wrong approach");
        check(!lane(i,out.add(0,3,0))&&!lane(i,out.add(3,0,0))&&
                !lane(i,point((i+6)%N,OUT)),"march lane widened");
        check(order(i,STEP-1,out).equals(out)&&order(i,STEP,out).equals(wait)&&
                order(i,RESUME-1,wait).equals(wait)&&order(i,RESUME,wait).equals(turn)&&
                order(i,RESUME,turn).equals(post(i)),"formation signals");
        for(int t=0;t<=SandFront.MUSTER;t++){
            int d=remaining(t);
            var pos=point(i,d);
            check(arrive(i,t,null).equals(pos)&&arrive(i,t,pos).equals(pos),"late observer or reload");
            check(arrive(i,t,post(i)).equals(post(i)),"posted unit sent backwards");
            if(d+4<=OUT)check(arrive(i,t,point(i,d+4)).equals(pos),"stale position reused");
        }
        double prior=out.y;
        for(int q=OUT*RES;q>=0;q--){
            int d=q/RES;
            var p=point(i,d).lerp(point(i,min(OUT,d+1)),(q%RES)/(double)RES);
            track[i][q]=p;
            double y=sole((int)p.x,(int)p.z);
            pace(y,prior,i);prior=y;
            check(abs(y-p.y)<=1.01&&(q%RES!=0||d<TURN||y==p.y),"wrong placement height");
            check(inside(p)||lane(i,p),"unrecoverable approach");
            // A centred sample alone misses projecting stones on the turn.
            if(i>=SandFront.LIMIT)for(int k=0;k<4;k++){
                double h=sole((int)(p.x+((k&1)==0?-.31:.31)),(int)(p.z+(k<2?-.31:.31)));
                check(abs(h-y)<=.6,"obstructed wing turn");
            }
        }
    }
    private void spacing(){
        // Three metres of individual saved progress may survive a remote
        // advance. Try both orders, including mixed files near the turn.
        for(int i=1;i<N;i++)for(int j=0;j<i;j++)for(int q=0;q<=OUT*RES;q++){
            var p=track[i][q];
            least=min(least,gap(p,track[j][q]));
            for(int d=1;d<=3&&q+d*RES<=OUT*RES;d++){
                rejoin=min(rejoin,gap(p,track[j][q+d*RES]));
                rejoin=min(rejoin,gap(track[i][q+d*RES],track[j][q]));
            }
        }
        check(least>=2.99&&rejoin>=.99,"march files overlap");
    }
    private void pressure(){
        // Before the individual melee starts, the shields move up, the
        // reserve closes behind them, and archers step into the open strip.
        // Reverse to the fallback posts from the same compressed line.
        var bodies=new Vec3[N];
        for(int q=-32;q<=32;q++)for(int i=0;i<N;i++){
            int k=i%6;
            double depth=k==2||k==4?7.2:k==0||k==3?4:6.5;
            var line=new Vec3(post(i).x,post(i).y,center().z+(k<3?-depth:depth));
            var pos=line.lerp(q<0?post(i):approach(i),abs(q)/32.);
            bodies[i]=pos;
            check(inside(pos),"compression or withdrawal left field");
            for(int j=0;j<i;j++)close=min(close,gap(pos,bodies[j]));
        }
        check(close>=1.99,"ranks cross before contact");
    }
    private void ranks(){
        var occupied=new HashSet<Vec3>();
        for(int i=0;i<N;i++){
            int k=i%6,side=k<3?-1:1;
            int distance=k==2||k==4?20:k==0||k==3?12:16;
            var p=post(i);var a=approach(i);
            check(p.x==11759.5+4*(i/6)+(distance==20?2:0)&&p.z-center().z==distance*side&&
                    p.x==a.x&&a.z-p.z==5*side,"wrong rank");
            for(var v:List.of(p,a)){
                postRadius=max(postRadius,gap(v,center()));
                check(inside(v)&&gap(v,center())<35&&occupied.add(v)&&v.y==sole((int)v.x,(int)v.z),
                        "invalid or occupied post");
            }
            // The charge and withdrawal use the same strip of ground.
            double y=a.y;
            for(int d=distance+5;d>=0;d--){
                double h=sole((int)p.x,(int)center().z+side*d);
                pace(h,y,i);y=h;
            }
        }
        // Include two metres of clearance for combat and recovery.
        for(int x=11757;x<=11791;x++)for(int z=8183;z<=8235;z++){
            double y=sole(x,z);
            check((x==11757||abs(y-sole(x-1,z))<=1.01)&&(z==8183||abs(y-sole(x,z-1))<=1.01),
                    "impassable shoulder");
        }
        for(int g=0;g<N/6;g++){
            int x=(int)post(g*6+2).x;
            for(int i=0;i<N;i++)if(i%6!=2&&i%6!=4)
                check(abs((int)post(i).x-x)>=2,"shield in shooting lane");
            for(int range:new int[]{20,8,7,6,5,4,3}){
                int z=(int)center().z;
                double north=sole(x,z-range),south=sole(x,z+range);
                for(int d=-range;d<=range;d++)for(int dx=-1;dx<=1;dx++){
                    double ray=north+1.5+(south-north)*(d+range)/(2*range);
                    aim=min(aim,ray-sole(x+dx,z+d));
                }
            }
        }
        check(aim>.3,"bow screened by ground");
    }
    private int visible(int d){
        int seen=0;
        next:for(int i=0;i<N;i++){
            var p=point(i,d);
            for(int j=1;j<100;j++){
                var q=watch().lerp(p,j*.01);
                if(sole((int)q.x,(int)q.z)>=q.y+1.5)continue next;
            }
            seen++;
        }
        return seen;
    }
    private void run(String region){
        check(N==48&&STEP==500&&RESUME==805&&HALT==15&&TURN==5&&OUT==32&&
                remaining(SandFront.MUSTER-350)==0,"changed muster");
        for(int i=0;i<N;i++)arrivals(i);
        spacing();ranks();pressure();
        int start=visible(OUT),halt=visible(HALT),formed=visible(0);
        check(start<halt&&halt<formed&&formed==N,"bad sightline from standards");
        System.out.printf(Locale.ROOT,"SAND_WING_OK source=%s slots=%d checks=%d cells=%d walk=%.2f "+
                "gap=%.2f rejoin=%.2f closing=%.2f radius=%.3f shot=%.3f visible=%d/%d/%d%n",
                region==null?"survey":"region",N,checks,top.size(),step,least,rejoin,close,postRadius,aim,start,halt,formed);
    }
    public static void main(String[] args){
        if(args.length==0)new SandWingCheck(null).run(null);
        for(String region:args)new SandWingCheck(region).run(region);
    }
}
