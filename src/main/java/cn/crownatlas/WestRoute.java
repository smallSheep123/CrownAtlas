package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;
import static java.lang.Math.*;

/** West of Sandstone Ford. The existing coach survey owns the bends.
 * Heights are measured sole hints for unloaded marches. On arrival
 * StreetLifeGround still checks the actual blocks in the loaded chunks. */
final class WestRoute {
    private WestRoute(){}
    enum Plan { PASS, DETOUR, BATTLE }
    static final Vec3 CENTER=new Vec3(11460.5,78.5,8024.5),WATCH=new Vec3(11460.5,76,8008.5);
    // The .275 movement attribute yields a ground stride close to .163.
    private static final double GAP=2.6,PACE=.16;
    private static final int MEN=24;
    // The last three western files use a separate clock. The original
    // BATTLE track still defines every man's formation and rally post.
    static final int REAR=18;
    private static final int LOOKOUT=688,WAIT=220;
    private static final Track[] WINGS=new Track[3];
    private static final int[] ENTRY=new int[WINGS.length];
    private static final Track[][] ROUTES=new Track[Plan.values().length][MEN];
    private static final int[] TICKS=new int[ROUTES.length];
    private static final int[] ROAD_END=new int[ROUTES.length];
    private static final Vec3 EAST=new Vec3(11569.5,70,7987.5),WEST=new Vec3(11353.5,92.5,8019.5);

    static {
        var line=CoachMotion.route(134,123);
        for(var plan:Plan.values())for(int i=0;i<MEN;i++){
            boolean west=SandFront.side(i)==1;
            int slot=slot(i);
            var marks=new ArrayList<Vec3>();
            road(marks,line,west,plan);
            int turn=marks.size()-1;
            if(plan==Plan.BATTLE)deploy(marks,west,i/6,slot%3);
            else settle(marks,west,slot);
            var route=new Track(marks,slot);
            int k=plan.ordinal();
            ROUTES[k][i]=route;
            TICKS[k]=max(TICKS[k],(int)ceil((route.end-route.start)/PACE));
            if(slot==0)ROAD_END[k]=max(ROAD_END[k],(int)ceil((route.metres[turn]-route.start)/PACE));
        }
        for(int j=0;j<WINGS.length;j++){
            int i=REAR+j;
            var marks=new ArrayList<Vec3>();
            westernRoad(marks,line);
            northShelf(marks);
            // The lookout is above the same gap used by the main column.
            // Follow the half-slab rise across the road, then the old slope.
            marks.add(new Vec3(11440.5,80,7992.5));
            marks.add(new Vec3(11440.5,79.5,7993.5));
            marks.add(new Vec3(11440.5,79,7995.5));
            marks.add(new Vec3(11440.5,79,7996.625));
            marks.add(new Vec3(11440.5,79.5,7996.75));
            marks.add(new Vec3(11440.5,79.5,7998.5));
            deploy(marks,true,i/6,slot(i)%3);
            var track=WINGS[j]=new Track(marks,slot(i));
            int t=LOOKOUT+WAIT;
            while(wingAt(i,t).z<8014){
                if(track.station(wingTime(t))>=track.end)throw new IllegalStateException("missing field entrance");
                t++;
            }
            ENTRY[j]=t;
        }
    }
    // SandFront files are shield, foot, bow (copper's bow is slot 4).
    private static int slot(int i){return 3*(i/6)+(SandFront.bow(i)?2:i%3==0?0:1);}
    static Vec3 camp(int side){
        if(side!=1&&side!=2)throw new IllegalArgumentException("banner");
        return side==1?EAST:WEST;
    }
    static float facing(int index){return slot(index)%2==0?0:180;}
    // Time by which both lead files have reached their turn, then time
    // by which the last man has a place in camp or on the field.
    static int roadEnd(Plan plan){return ROAD_END[plan.ordinal()];}
    static int duration(Plan plan){return TICKS[plan.ordinal()];}
    static Vec3 at(int index,Plan plan,int age){
        var route=ROUTES[plan.ordinal()][index];
        return route.point(route.station(age));
    }
    static Vec3 goal(int index,Plan plan,int age,Vec3 actual){
        var route=ROUTES[plan.ordinal()][index];
        return actual==null?route.point(route.station(age)):route.lead(age,actual);
    }

    // All ages start at departure, including the shared lookout halt.
    // These methods apply only to the flanking men in a BATTLE.
    static boolean wing(int i){return i>=REAR&&i<REAR+WINGS.length;}
    private static int file(int i){
        if(!wing(i))throw new IllegalArgumentException("western rear file");
        return i-REAR;
    }
    private static int wingTime(int age){
        return age<=LOOKOUT?age:max(LOOKOUT,age-WAIT);
    }
    static int wingEntry(int i){return ENTRY[file(i)];}
    static Vec3 wingAt(int i,int age){
        var track=WINGS[file(i)];
        return track.point(track.station(wingTime(age)));
    }
    static Vec3 wingGoal(int i,int age,Vec3 actual){
        if(actual==null)return wingAt(i,age);
        var track=WINGS[file(i)];
        // lead aims one stride ahead. Keep that stride on the shelf at the halt.
        int step=age>=LOOKOUT&&age<LOOKOUT+WAIT?LOOKOUT-1:wingTime(age);
        return track.lead(step,actual);
    }

    // Alternating metres from the western coach stand and measured height.
    // Narrow the offset only where the railings pinch the sides of the deck.
    private static void lane(List<Vec3> out,CoachMotion.Line line,boolean west,double... profile){
        for(int i=0;i<profile.length;i+=2){
            double s=profile[i];
            var p=line.at(134,s);
            double yaw=toRadians(p.yaw());
            double side=1.13+.30*max(0,min(1,(s-(west?78:23))/11));
            if(west)side=-side;
            out.add(new Vec3(p.x()+side*cos(yaw),profile[i+1],p.z()+side*sin(yaw)));
        }
    }
    private static void westernRoad(List<Vec3> out,CoachMotion.Line line){
        lane(out,line,true,269.6,93.06,241,90,233.8,89.25,210.7,86,191.5,84.34,175,81.75);
    }
    private static void northShelf(List<Vec3> out){
        // Turn up the existing post-house track, then follow the
        // narrow sandstone shelf above the north side of the road.
        out.add(new Vec3(11426.5,82.5,7994.5));
        out.add(new Vec3(11426.5,82.5,7992.5));
        out.add(new Vec3(11433.25,81.5,7992.5));
        out.add(new Vec3(11433.5,81,7992.5));
    }
    private static void road(List<Vec3> out,CoachMotion.Line line,boolean west,Plan plan){
        if(!west){
            lane(out,line,false,12.4,71.31,23,71.25,34,71.5,41,71.25,80.5,71,
                    101.625,70.625,120.5,73.31,121,73.44);
            if(plan!=Plan.BATTLE)lane(out,line,false,161,79.44,175,81.69,199.2,85.25,
                    217.7,86.81,233.8,89.31,241,90);
            return;
        }
        westernRoad(out,line);
        if(plan==Plan.DETOUR){
            northShelf(out);
            out.add(new Vec3(11457.75,76.875,7992.5));
            out.add(new Vec3(11461.625,76,7992.5));
            out.add(new Vec3(11468.25,75,7992.5));
            out.add(new Vec3(11472,74.75,7992.5));
            out.add(new Vec3(11474.125,74,7992.5));
            out.add(new Vec3(11479,73.75,7992.5));
            out.add(new Vec3(11480.5,73,7992.5));
            out.add(new Vec3(11480.5,73,7994.68));
            out.add(new Vec3(11480.5,73.5,7994.93));
        }else{
            lane(out,line,true,161,79.5);
            if(plan==Plan.BATTLE)return;
            lane(out,line,true,122.125,73.5);
        }
        lane(out,line,true,121,73.5,120.5,73.38,99.375,70.5,89,70.75,80.5,71,78,71,41,71.25);
    }

    // The column from the west arrives on the north bank of the road
    // and turns between two rails. The westbound column takes the south
    // slope. Each pair turns off the centre aisle in opposite directions.
    private static void settle(List<Vec3> out,boolean fromWest,int slot){
        int pair=slot/2;
        boolean north=slot%2==0;
        if(fromWest){
            double x=EAST.x+5-2*pair;
            out.add(new Vec3(11560.5,71,7990.5));
            out.add(new Vec3(11560.5,69.5,EAST.z));
            out.add(new Vec3(11561.5,70,EAST.z));
            out.add(new Vec3(x,70,EAST.z));
            out.add(new Vec3(x,north?69.5:71,EAST.z+(north?-2:2)));
        }else{
            double x=WEST.x-5+2*pair;
            out.add(new Vec3(11360.5,90,8013.5));
            out.add(new Vec3(11360.5,92,WEST.z));
            if(pair<5)out.add(new Vec3(11357.5,92,WEST.z));
            if(pair==0)out.add(new Vec3(11349.5,93,WEST.z));
            out.add(new Vec3(x,pair==0?93:pair==5?92:92.5,WEST.z));
            out.add(new Vec3(x,(north?92:93.5)-(pair>=4?.5:0),WEST.z+(north?-2:2)));
        }
    }

    // The first file wheels into the farthest row. Each man turns only
    // after reaching his own row, leaving the bow on the approach line.
    private static void deploy(List<Vec3> out,boolean west,int group,int rank){
        double x=west?11440.5:11480.5,z=8030.5-4*group;
        int sign=west?1:-1;
        if(west){
            out.add(new Vec3(x,79.25,8007));
            out.add(new Vec3(x,78.75,8013));
            out.add(new Vec3(x,78,8015.125));
            out.add(new Vec3(x,77.625,8017.25));
        }else{
            out.add(new Vec3(x,73,8001.625));
            out.add(new Vec3(x,74,8005.625));
            out.add(new Vec3(x,74.25,8009.125));
        }
        out.add(new Vec3(x,west?77:77.5,8018.5));
        if(group<3)out.add(new Vec3(x,west?77:78.5,8022.5));
        if(group<2){
            if(!west)out.add(new Vec3(x,79,8024.75));
            out.add(new Vec3(x,west?78.5:79,8026.5));
        }
        if(group==0){
            out.add(new Vec3(x,west?79:80,west?8028.75:8029.25));
            out.add(new Vec3(x,west?79:80,z));
        }
        if(rank==2)return;
        double foot=west?min(78,78.5-.5*group):group==0?80:79.5-.5*group;
        out.add(new Vec3(x+4*sign,foot,z));
        if(rank==0)out.add(new Vec3(x+8*sign,west||group>=2?78:79,z));
    }

    private static final class Track {
        final Vec3[] nodes;
        final double[] metres;
        final boolean[] bend;
        final double start,end;
        Track(List<Vec3> points,int slot){
            nodes=points.toArray(Vec3[]::new);
            metres=new double[nodes.length];
            bend=new boolean[nodes.length];
            for(int j=1;j<nodes.length;j++){
                var a=nodes[j-1];var b=nodes[j];
                metres[j]=metres[j-1]+hypot(b.x-a.x,b.z-a.z);
                if(j>=2){
                    var p=nodes[j-2];
                    bend[j-1]=(a.x-p.x)*(b.x-a.x)+(a.z-p.z)*(b.z-a.z)
                            <.7*(metres[j]-metres[j-1])*(metres[j-1]-metres[j-2]);
                }
            }
            start=(11-slot)*GAP;
            end=metres[metres.length-1];
        }
        double station(int age){return min(end,start+max(0,age)*PACE);}
        Vec3 point(double s){
            for(int j=1;j<nodes.length;j++)if(s<metres[j])
                return nodes[j-1].lerp(nodes[j],(s-metres[j-1])/(metres[j]-metres[j-1]));
            return nodes[nodes.length-1];
        }
        Vec3 lead(int age,Vec3 actual){
            // Find the man's own progress, even if a passer-by delayed him.
            // Give a short lead, but do not aim across a turn or pull a man
            // backwards through the file because he overshot by one stride.
            double nearest=0,best=Double.POSITIVE_INFINITY;
            for(int j=1;j<nodes.length;j++){
                var a=nodes[j-1];var b=nodes[j];
                double x=actual.x-a.x,z=actual.z-a.z,dx=b.x-a.x,dz=b.z-a.z;
                double u=clamp((x*dx+z*dz)/(dx*dx+dz*dz));
                x-=u*dx;z-=u*dz;
                if(x*x+z*z<best){
                    best=x*x+z*z;
                    nearest=metres[j-1]+u*(metres[j]-metres[j-1]);
                }
            }
            double ahead=min(end,min(station(age)+PACE,nearest+1.25));
            if(nearest>ahead&&ahead<end)return best<.10?actual:point(nearest);
            for(int j=1;j<nodes.length-1;j++)if(bend[j]&&metres[j]>nearest+.35&&metres[j]<ahead)
                return nodes[j];
            return point(ahead);
        }
        private static double clamp(double f){return max(0,min(1,f));}
    }
}
