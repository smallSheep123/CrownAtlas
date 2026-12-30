package cn.crownatlas;
import java.util.*;
import static cn.crownatlas.ShipWatch.Task.*;
import static java.lang.Math.*;

/** Exercise every deck tick without instantiating entities. */
public final class ShipWatchCheck {
    private static int frames,poses,assists,changes,work,windows,searches;
    private static double nearest=10;
    private final ShipWatch crew=new ShipWatch();
    private final double[] x={1.5,0,-1.5,1.75},z={-6.5,-9.25,3,7.75};
    private final Set<ShipWatch.Task> tasks=EnumSet.noneOf(ShipWatch.Task.class);
    private int showing,age;
    private ShipWatch.Task previous=NONE;
    private static void check(boolean ok,String why){if(!ok)throw new AssertionError(why+" frame="+frames);}
    private static void box(double c,double s,double x,double z,double u,double v,double w,double d){
        double dx=x-u,dz=z-v;
        if(abs(dx*c-dz*s)<.3+abs(c)*w+abs(s)*d&&abs(dx*s+dz*c)<.3+abs(s)*w+abs(c)*d)
            throw new AssertionError("hit "+u+","+v+" at "+x+","+z+" yaw="+toDegrees(atan2(s,c))+" frame="+frames);
    }
    private static void geometry(double a,double b,double c,double s){
        check(abs(a)+.425<ShipFrame.halfWidth(abs(b)+.425),"outside deck");
        for(int side=-1;side<=1;side+=2){
            box(c,s,a,b,0,side*5,.34,.34);
            for(int k=-8;k<=8;k++)box(c,s,a,b,4.38*side,k,.12,.505);
            for(int k=9;k<=12;k++){
                box(c,s,a,b,(12.38-k)*side,k,.18,.51);
                box(c,s,a,b,(12.38-k)*side,-k,.18,.51);
            }
        }
        box(c,s,a,b,0,-8,.52,.16);
        for(int i=0;i<6;i++)box(c,s,a,b,ShipFrame.crateX(i),ShipFrame.crateZ(i),.49,.49);
    }
    private void step(boolean sailing,boolean manual,boolean stop,boolean drill,boolean rain,boolean storm,
                      int port,int sail,double distance,double length,boolean continuous){
        crew.tick(sailing,manual,stop,drill,rain,storm,port,sail,distance,length);
        frames++;age++;
        double r=toRadians((age*17)%360);
        for(int i=0;i<4;i++){
            var actor=crew.hand(i);
            double a=actor.u(),b=actor.v();
            geometry(a,b,cos(r),sin(r));
            double d=hypot(a-x[i],b-z[i]);
            check(d<=.062501,"stride jumped");
            check((d>1e-9)==(actor.pose==ShipWatch.Pose.WALK),"walking without movement");
            if(actor.busy)check(d==0&&actor.pose==ShipWatch.Pose.TALK,"conversation interrupted");
            if(actor.pose==ShipWatch.Pose.WORK)work++;
            x[i]=a;z[i]=b;poses++;
            for(int j=0;j<i;j++){
                nearest=min(nearest,hypot(a-x[j],b-z[j]));
                check(nearest>=.9099,"crew overlap");
            }
        }
        var now=crew.task();
        if(!sailing||stop||drill)check(now==NONE,"work in excluded state");
        if(now!=previous){
            if(previous!=NONE&&continuous){
                check(showing>=400,"short "+previous+" invitation ("+showing+")");windows++;
            }
            previous=now;showing=0;
        }
        if(now!=NONE){tasks.add(now);showing++;}
    }
    private void voyage(int from,int to){
        var lane=SailingLane.between(from,to);
        var course=VesselCourse.start(from,to);
        for(int i=0;i<350;i++)step(false,false,true,false,false,false,from,0,0,lane.length(),false);
        course=course.order(false,2,0,false);
        int elapsed=0,help=0,segment=-1;
        var claim=NONE;
        while(!course.arrived()){
            course=course.tick();elapsed++;
            int stage=ShipWatch.segment(course.progress(),lane.length());
            boolean rainy=stage==2||stage==5;
            int port=lane.length()-course.progress()<=210?to:from;
            step(true,false,false,false,rainy,stage==5,port,2,course.progress(),lane.length(),true);
            if(help>0){check(crew.helping(claim)&&crew.task()==claim,"claim lost");help--;}
            if(crew.task()!=NONE&&stage!=segment&&showing>=14&&help==0){
                claim=crew.task();
                check(crew.help(claim)&&!crew.help(claim),"duplicate acceptance");
                help=60;assists++;segment=stage;
            }
            if(crew.task()==REEF&&crew.hand(2).u()>0&&crew.hand(3).u()<0)changes++;
            check(elapsed<90000,"route timed out");
        }
        check(tasks.containsAll(List.of(LINES,TRIM,EYES,REEF,SPLICE)),"missing tasks "+tasks);
        for(int i=0;i<200;i++)step(false,false,true,false,false,false,to,0,0,lane.length(),false);
        searches+=crew.searches();
    }
    private void disruption(){
        for(int i=0;i<1300;i++){
            boolean drill=i>=550&&i<900;
            crew.hand(2).busy=i>=170&&i<440;
            step(true,i>900,false,drill,false,false,4,2,800,5400,false);
            if(i==150)check(crew.help(TRIM),"could not help trim");
            if(i==190)check(!crew.helping(TRIM)&&crew.task()==NONE,"talk did not preempt");
            if(i==530)check(crew.help(crew.task()),"work never resumed");
            if(i==560)check(!crew.helping(TRIM),"drill did not stop assist");
            if(i==880)for(int j:new int[]{0,2,3})check(abs(crew.hand(j).u())>=2.7,"drill lane occupied");
        }
        for(int i=0;i<250;i++)step(true,false,true,false,true,true,5,0,900,5400,false);
        searches+=crew.searches();
    }
    private void guest(){
        for(int i=0;i<4200;i++){
            crew.clearVisitors();
            // A visitor keeps the usual foremast slot. Find room to work beside them.
            if(i<2500)crew.avoid(-1.5,5);
            step(true,false,false,false,i>=1800,i>=1800,6,2,5500,10000,false);
            if(i<2500)for(int k=0;k<4;k++)check(hypot(x[k]+1.5,z[k]-5)>.9,"ran into passenger");
        }
        check(tasks.contains(TRIM)&&tasks.contains(REEF),"guest blocked watch "+tasks);
        searches+=crew.searches();
    }
    private void crowdedDeck(){
        var rng=new Random(71);
        double firstU=0,firstV=0;
        for(int i=0;i<42000;i++){
            crew.clearVisitors();
            int phase=i%1300;
            boolean drill=phase>950&&phase<1110;
            if(i%100==0){firstU=-2.9+rng.nextDouble()*5.8;firstV=-8.5+rng.nextDouble()*16.5;}
            crew.avoid(firstU,firstV);
            crew.avoid(-1.45,6*sin(.021*i));
            if(drill)crew.avoid(1.54,7*cos(i*.03));
            crew.hand(2).busy=phase>410&&phase<470;
            crew.hand(3).busy=phase>670&&phase<710;
            step(true,phase<200,phase>1140,drill,i%4400<1800,i%6300<450,4,
                    phase>1140?0:i%550<130?1:2,4300,10000,false);
        }
        searches+=crew.searches();
    }
    private void stormWatch(){
        var lane=SailingLane.between(8,7);
        var c=VesselCourse.start(8,7).order(false,2,0,false);
        int count=0,paired=0,arrival=0;
        for(int i=0;i<280;i++)step(false,false,true,false,true,true,8,0,0,lane.length(),false);
        while(!c.arrived()){
            c=c.tick();
            boolean drill=count>955&&count<1310;
            crew.clearVisitors();
            // In the full guard QA a passenger stays on the starboard side of the bow.
            crew.avoid(-1.50,count>1310?7.8:0);
            if(drill)crew.avoid(-1.54,7-abs(1100-count)*.035);
            boolean entering=lane.length()-c.progress()<=210;
            step(true,false,false,drill,true,true,entering?7:8,2,c.progress(),lane.length(),false);
            if(crew.task()==REEF&&x[2]>.45&&x[3]<-.45&&abs(z[2]-5)<1.15&&abs(z[3]-5)<1.15)paired++;
            if(entering&&crew.task()==LINES)arrival++;
            check(++count<90000,"storm timeout");
        }
        check(tasks.containsAll(List.of(LINES,TRIM,SPLICE,EYES,REEF))&&paired>30&&arrival>0,
                "storm watch incomplete "+tasks+" paired="+paired+" arrival="+arrival);
        searches+=crew.searches();
    }
    public static void main(String...args){
        for(int i=0;i<8;i++)check(ShipWatch.segment(i*100d,800)==i&&ShipWatch.segment(i*100+99.99,800)==i,"segment");
        check(ShipWatch.segment(-1,800)==0&&ShipWatch.segment(800,800)==7,"endpoint segment");
        for(var a:Tidewater.cities)for(var b:Tidewater.cities)
            if(SailingLane.between(a.style(),b.style())!=null)new ShipWatchCheck().voyage(a.style(),b.style());
        new ShipWatchCheck().disruption();new ShipWatchCheck().guest();new ShipWatchCheck().crowdedDeck();
        new ShipWatchCheck().stormWatch();
        check(changes>600&&work>6000,"no coordinated change");
        System.out.printf(Locale.ROOT,"ShipWatchCheck PASS frames=%d poses=%d minimumGap=%.3f windows=%d assists=%d stormTicks=%d workTicks=%d searches=%d%n",
                frames,poses,nearest,windows,assists,changes,work,searches);
    }
}
