package cn.crownatlas;

import java.util.ArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** A single White Sail harbour cruise, independent of the six sea passages.
 * The saved tick is the only navigation state. A held boat does not advance it. */
final class LakeCourse {
    static final double CRUISE_SPEED=.375;
    private LakeCourse(){}
    static final int VERSION=1;
    static final int PIER_X=2371,PIER_Y=66,PIER_Z=62,DECK_Y=67;
    // HarbourPlan[0] faces east. The pier edge is u=-24. Leave 3/8 of a
    // block between deck and planks, clear of the two ladders in u=-23.
    private static final double X=PIER_X+.5, Z=PIER_Z-4.875, SHIFT=18.625;
    static final int LIGHTS,TURN,BACKING,LAST;
    record Pose(double x,double z,float yaw,double speed,int openSide){
        ShipFrame frame(){return ShipFrame.of(x,z,yaw);}
    }
    private static final Pose[] track;
    static Pose at(int tick){
        if(tick<0||tick>LAST)throw new IllegalArgumentException("invalid lake tick");
        return track[tick];
    }

    // Angles here start at east and turn clockwise. Each arc shares both
    // position and tangent with its neighbours, including the stern run.
    private record Arc(double x,double z,double heading,double start,double length,double curvature){
        double angle(double d){return heading+curvature*d;}
        double east(double d){return x+(curvature==0?d*cos(heading):(sin(angle(d))-sin(heading))/curvature);}
        double south(double d){return z+(curvature==0?d*sin(heading):(cos(heading)-cos(angle(d)))/curvature);}
    }
    static final class Path {
        private final ArrayList<Arc> arcs=new ArrayList<>();
        private double x,z,heading,length;
        Path(){this(X,Z,0);}
        Path(double x,double z,double heading){this.x=x;this.z=z;this.heading=heading;}
        double length(){return length;}
        void run(double d,double curve){
            var arc=new Arc(x,z,heading,length,d,curve);
            arcs.add(arc);
            x=arc.east(d);z=arc.south(d);heading=arc.angle(d);length+=d;
        }
        // Symmetric pair of turns to move across the fairway.
        void shift(double forward,double right){
            double angle=2*atan2(right,forward);
            double radius=(forward*forward+right*right)/(4*right);
            run(angle*radius,1/radius);
            run(angle*radius,-1/radius);
        }
        Pose at(double distance,double speed){
            for(var a:arcs)if(distance<=a.start+a.length+1e-8){
                double d=distance-a.start;
                return new Pose(a.east(d),a.south(d),(float)(toDegrees(a.angle(d))-90),speed,0);
            }
            throw new IllegalArgumentException("lake distance");
        }
    }
    // A symmetric trapezoid. Integrate the ramp analytically so the last
    // step arrives at rest without an accumulated rounding correction.
    record Run(int ticks,int ramp,double pace){
        Run(double length,int ramp,double cap){
            this((int)ceil(length/cap)+ramp,ramp,length/ceil(length/cap));
        }
        double speed(int t){return pace*min(1.,min(t,ticks-t)/(double)ramp);}
        double distance(int t){
            if(t<ramp)return speed(t)*t*.5;
            if(t>ticks-ramp)return (ticks-ramp)*pace-distance(ticks-t);
            return (t-ramp*.5)*pace;
        }
        int when(double distance){return (int)round(distance/pace+ramp*.5);}
    }
    static {
        var path=new Path();
        path.run(29,0);          // v=201 to v=230, stay parallel to the ladders
        path.shift(58,-SHIFT);   // centre the hull before reaching the red and green marks
        double lights=path.length+11;
        path.run(32,0);          // v=320, past both harbour lights at v=299
        path.shift(30,-20);
        double turn=path.length+10*PI;
        path.run(20*PI,1./20);   // outside turn, furthest point v=370
        path.shift(30,20);
        path.run(32,0);
        path.shift(33,SHIFT);    // v=255, swing the bow back to the east
        path.run(SHIFT*PI,-1/SHIFT);
        if(hypot(path.x-X-54,path.z-Z)>1e-7||abs(path.heading)>1e-7)
            throw new IllegalStateException("misaligned lake approach");
        var ahead=new Run(path.length,96,CRUISE_SPEED);
        var astern=new Run(54.,52,.2);
        LIGHTS=ahead.when(lights);
        TURN=ahead.when(turn);
        BACKING=ahead.ticks;
        LAST=BACKING+astern.ticks;
        track=new Pose[LAST+1];
        track[0]=track[LAST]=new Pose(X,Z,-90,0,-1);
        for(int i=1;i<=BACKING;i++)track[i]=path.at(ahead.distance(i),ahead.speed(i));
        for(int i=1;i<astern.ticks;i++)
            track[BACKING+i]=new Pose(X+54-astern.distance(i),Z,-90,-astern.speed(i),0);
    }

    /** Cold chunks or a modified pier close the service. Never create a
     * gangway or move a traveller to make an old world fit this course. */
    static boolean landing(ServerLevel level){
        return Pier.WHITE.ready(level);
    }
    static boolean southBay(ServerLevel level){
        return Pier.BAY.ready(level);
    }
    /** The two T-heads share PortQuay's local layout. Apply the quay frame
     * before looking up the chunk, not just when querying the block. */
    private record Pier(boolean south) {
        static final Pier WHITE=new Pier(false),BAY=new Pier(true);
        private BlockState block(ServerLevel level,int x,int y,int z){
            if(south){
                int dx=x-PIER_X,dz=z-PIER_Z;
                x=SouthCourse.BAY_X-dz;
                z=SouthCourse.BAY_Z-dx;
            }
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            return chunk==null?null:chunk.getBlockState(new BlockPos(x,y,z));
        }
        private boolean clear(ServerLevel level,int x,int z){
            for(int y=PIER_Y;y<=DECK_Y+2;y++){
                var state=block(level,x,y,z);
                if(state==null||!state.isAir())return false;
            }
            return true;
        }
        boolean ready(ServerLevel level){
            for(int x=PIER_X-1;x<=PIER_X+1;x++){
                for(int z=PIER_Z;z<=PIER_Z+1;z++){
                    var floor=block(level,x,PIER_Y-1,z);
                    if(floor==null||!(floor.is(SPRUCE_PLANKS)||floor.is(OAK_PLANKS))||!clear(level,x,z))return false;
                }
                if(!clear(level,x,PIER_Z-1))return false;
            }
            for(int x:new int[]{PIER_X+3,PIER_X+9}){
                for(int y=64;y<PIER_Y;y++){
                    var ladder=block(level,x,y,PIER_Z-1);
                    var post=block(level,x,y,PIER_Z);
                    if(ladder==null||post==null||!ladder.is(LADDER)||!post.is(SPRUCE_LOG)
                            ||ladder.getValue(BlockStateProperties.HORIZONTAL_FACING)!=(south?Direction.EAST:Direction.NORTH))return false;
                }
                if(!clear(level,x,PIER_Z)||!clear(level,x,PIER_Z-1))return false;
            }
            // The midships gap is too narrow to swim through. The east
            // ladder lies beside the tapered bow, reachable from open water.
            for(int x=PIER_X+9;x<=PIER_X+13;x++){
                var water=block(level,x,63,PIER_Z-1);
                if(water==null||!water.is(WATER)||!water.getFluidState().isSource())return false;
                if(x==PIER_X+9)continue;
                for(int y=64;y<=66;y++){
                    var head=block(level,x,y,PIER_Z-1);
                    if(head==null||!head.isAir())return false;
                }
            }
            return true;
        }
    }
}
