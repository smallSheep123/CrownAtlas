package cn.crownatlas;

import java.nio.file.Path;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import static cn.crownatlas.SpindleLanding.*;
import static cn.crownatlas.PassageClearance.Status.CLEAR;
import static java.lang.Math.*;

/** Run with no arguments for the dry survey and two sailings. An optional
 * closed QA world's region directory also verifies the built landing,
 * north approach and notices. It never substitutes a plan for missing NBT. */
public final class SpindleCourseCheck implements PassageClearance.Survey {
    private final SouthLandingCheck.Saved saved;
    private final long[] sampled=new long[1<<17];
    private int columns,depth=99,air=999,cells;
    private final SeaMarks.Site[] sites=SeaMarks.sites().stream()
            .filter(s->SpindleCourse.district(s.x(),s.z())).toArray(SeaMarks.Site[]::new);
    private SpindleCourseCheck(SouthLandingCheck.Saved saved){this.saved=saved;}
    private static void check(boolean ok,String why){
        if(!ok)throw new AssertionError(why);
    }
    private static int top(int x,int z){return deck(x,z)?2*Y:tread(x,z);}
    private void walk(){
        var road=RegionalRoads.at(107,Routes.E);
        check(road.to()==115&&road.type()==Routes.KING,"wrong route at Spindle City");
        for(int x=FORK_X-1;x<=FORK_X+1;x++){
            var edge=Atlas.at(x,FORK_Z-1);
            check(edge.road()&&!edge.span()&&edge.route()==Routes.KING&&
                    abs(2*edge.y()+2+(edge.step()?1:0)-tread(x,FORK_Z))<=1,"broken road seam");
        }
        for(int z=FORK_Z;z<=Z;z++){
            int x=centre(z);
            check(abs(x-centre(z-1))<=1,"disconnected trail");
            for(int i=-1;i<=1;i++)check(top(x+i,z)>0,"narrow trail");
        }
        for(int x=FORK_X-1;x<=X;x++)for(int z=FORK_Z;z<=Z+11;z++){
            int h=top(x,z);
            if(h==0)continue;
            var c=Atlas.at(x,z);
            String key=x+","+z;
            check(!c.road()&&!c.span()&&!c.spur()&&!c.quay()&&!c.reserved()&&leaveOpen(x,z),"occupied "+key);
            check(WatchGround.patrolled(x,h/2,z)&&!SpindleLanding.patrolled(x,h/2-8,z),"patrol "+key);
            var river=Outflow.channels[1];
            check(river.distance(x,z)>river.lightOffset(z),"pier enters channel "+key);
            int a=top(x+1,z),b=top(x,z+1);
            check((a==0||abs(a-h)<=1)&&(b==0||abs(b-h)<=1),"step "+key);
            if(!deck(x,z)){
                check(!c.water()&&abs(2*c.y()+2-h)<=2,"excessive cut "+key);
                if(saved!=null){
                    int y=(h-1)/2;
                    String floor=(h&1)!=0?(z>=8435?"smooth_sandstone_slab/bottom":"mud_brick_slab/bottom"):
                            z>=8435?(x==centre(z)?"cut_sandstone":"smooth_sandstone"):
                            x==centre(z)?"packed_mud":"coarse_dirt";
                    check(saved.at(x,y,z).equals(floor),"saved floor "+key);
                    for(int j=1;j<=3;j++)check(saved.read(x,y+j,z)==SouthLanding.Tile.AIR,"saved headroom "+key);
                }
            }else{
                check(c.bed()<=Y-1&&tread(x,z)==0,"jetty seam "+key);
                if(saved!=null)check(saved.read(x,Y-1,z)==(x==X&&abs(z-Z)==9?
                        SouthLanding.Tile.POST:SouthLanding.Tile.DECK),"deck "+key);
            }
            cells++;
        }
        for(int z=Z-13;z<=Z+13;z++)check(63-Atlas.at(X+1,z).bed()>=7,"shallow ladder");
        check(SpindleLanding.patrolled(FORK_X-13,84,FORK_Z)&&SpindleLanding.patrolled(FORK_X,84,8269-40)&&
                SpindleLanding.patrolled(FORK_X-56,84,FORK_Z)&&!SpindleLanding.patrolled(FORK_X,77,FORK_Z),
                "night watch ends before the highway or reaches a cellar");
        check(!SpindleLanding.patrolled(X+6,Y,Z)&&!SpindleLanding.patrolled(FORK_X-57,84,FORK_Z),
                "patrol outside approach");
        if(saved==null)return;
        check(SouthLanding.inspect((x,y,z)->saved.read(x-SouthLanding.X+X,y,z-SouthLanding.Z+Z)),"saved boarding");
        for(int z:new int[]{8276,8353,8441,8513}){
            int x=centre(z)+3,y=tread(centre(z),z)/2+1;
            sign(x,y,z-1,"north","slope","pier");
            sign(x,y,z+1,"south","city");
        }
        sign(ROOT+1,Y+1,Z+2,"west","pier","vineyard");
        check(saved.at(X-4,Y+3,Z-7).equals("red_wool"),"map mark");
    }
    private void sign(int x,int y,int z,String facing,String... keys){
        String text=saved.spindleSigns.get(BlockPos.asLong(x,y,z));
        check(text!=null&&saved.at(x,y,z).equals("spruce_wall_sign/"+facing),"unstamped wayboard "+x+","+z);
        for(String k:keys)check(text.contains("journey.crownatlas.spindle_landing."+k),"notice "+k);
    }

    @Override public PassageClearance.Status column(int x,int z,boolean keel){
        int i=(x*39143+z*61997)&(sampled.length-1);
        long key=((long)x<<32)|((long)z<<1);
        if((sampled[i]&~1L)==key&&(!keel||(sampled[i]&1L)!=0))return CLEAR;
        var c=Atlas.at(x,z);
        if(c.bed()>61||c.reserved()||c.quay()||c.spur()||c.span()!=c.road())
            throw new AssertionError("ground "+x+","+z);
        if(keel)depth=min(depth,63-c.bed());
        if(c.span()){
            int y=RiverSpan.air(x,z,c);
            if(y<23)throw new AssertionError("bridge "+x+","+z);
            air=min(air,y);
        }
        for(var lamp:Atlas.tile(x,z).lights)
            if(max(abs(lamp.x()-x),abs(lamp.z()-z))<=(lamp.kind()<2?1:4))throw new AssertionError("lamp "+lamp);
        for(var p:Atlas.tile(x,z).places)
            if(max(abs(p.x()-x),abs(p.z()-z))<=34)throw new AssertionError("landmark "+p);
        for(var p:sites)if(abs(p.x()-x)<=p.rx()&&abs(p.z()-z)<=p.rz())throw new AssertionError("rock "+p);
        if(saved!=null&&abs(z-Z)<=13){
            if(keel)for(int y=62;y<=63;y++)check(saved.read(x,y,z)==SouthLanding.Tile.WATER,"keel");
            for(int y=keel?64:71;y<=86;y++){
                var t=saved.read(x,y,z);
                check(t==SouthLanding.Tile.AIR||x==X+1&&abs(z-Z)==9&&y<=65&&t==SouthLanding.Tile.RUNG,
                        "saved obstruction "+x+","+y+","+z);
            }
        }
        sampled[i]=key|(keel?1:0);columns++;
        return CLEAR;
    }
    private void sweep(LakeCourse.Pose p){
        var hull=new PassageClearance.Footprint(p.frame());
        check(SpindleCourse.district(p.x(),p.z())&&SailingLane.safe(p.x(),p.z(),p.yaw())&&
                hull.scan(this)==CLEAR,"unsafe water");
        if(abs(p.z()-Z)<=30)lip(hull,X,Z);
        if(abs(p.z()-SouthLanding.Z)<=30)lip(hull,SouthLanding.X,SouthLanding.Z);
    }
    private static void lip(PassageClearance.Footprint hull,int x,int z){
        check(!hull.overlaps(x-1.5,z+.5,2.5,11.5,false),"timber");
        for(int side:new int[]{-9,9})
            check(!hull.overlaps(x+1+3./32,z+.5+side,3./32,.5,false),"rung");
    }
    private void sail(boolean upstream){
        var first=SpindleCourse.at(upstream,0);
        int n=SpindleCourse.last(upstream);
        check(SpindleCourse.nearBank(first.x(),first.z(),6)&&
                SpindleCourse.nearSpindle(first.x(),first.z(),6)==upstream,"starting bank");
        check(SpindleCourse.at(upstream,n).equals(SpindleCourse.at(!upstream,0)),"turnaround");
        var prev=first;
        double distance=0,turn=0;
        for(int i=0;i<=n;i++){
            var p=SpindleCourse.at(upstream,i);
            double d=hypot(p.x()-prev.x(),p.z()-prev.z()),angle=IEEEremainder(p.yaw()-prev.yaw(),360);
            distance+=d;turn=max(turn,abs(angle));
            check(d<=LakeCourse.CRUISE_SPEED+1e-7&&abs(angle)<1&&abs(p.speed()-prev.speed())<.005,"speed or turn");
            check(i==0||i==n?p.openSide()==-1&&p.speed()==0:p.openSide()==0&&d>0,"rail or motion");
            sweep(new LakeCourse.Pose((p.x()+prev.x())*.5,(p.z()+prev.z())*.5,
                    (float)(prev.yaw()+angle*.5),p.speed(),0));
            sweep(p);prev=p;
        }
        int a=SpindleCourse.bridge(upstream,0),b=SpindleCourse.bridge(upstream,1);
        check(a>140&&b>a+140&&b<n,"bridge order");
        for(int i:new int[]{a,b}){
            var p=SpindleCourse.at(upstream,i);
            check(abs(p.z()-((i==a)!=upstream?5815.5:8311.5))<.25&&Atlas.at((int)p.x(),(int)p.z()).span(),"bridge");
        }
        check(n==(upstream?17085:16522)&&abs(distance-(upstream?6331.48:6159.73))<.05,"timetable v1");
        System.out.printf(Locale.ROOT,"SPINDLE_ROUTE upstream=%s ticks=%d metres=%.2f turn=%.3f bridges=%d/%d%n",
                upstream,n,distance,turn,a,b);
    }
    public static void main(String...args){
        var c=new SpindleCourseCheck(args.length==0?null:new SouthLandingCheck.Saved(Path.of(args[0])));
        c.walk();
        check(SpindleCourse.at(false,0).equals(SouthCourse.at(true,0))&&
                SpindleCourse.at(false,0).equals(SouthCourse.at(false,SouthCourse.last(false))),"Vineyard transfer");
        c.sail(false);c.sail(true);
        check(c.air>=23&&c.air<999&&c.depth>=2,"draught");
        System.out.printf("SPINDLE_OK path+deck=%d columns=%d depth=%d air=%d survey=%s%n",
                c.cells,c.columns,c.depth,c.air,c.saved==null?"chart":"saved landing");
    }
}
