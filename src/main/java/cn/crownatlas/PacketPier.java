package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import static net.minecraft.world.level.block.Blocks.*;

/** Timetable for one empty packet. The same reaches govern passenger and
 * unattended travel. Indexes below are local, never written to a save. */
enum PacketPier {
    SOUTH("southbay",SouthCourse.BAY_X,SouthCourse.BAY_Z,null),
    GRAPE("vineyard",SouthLanding.X,SouthLanding.Z,RiverReach.BAY),
    SPINDLE("spindle",SpindleLanding.X,SpindleLanding.Z,RiverReach.VINE),
    WEST("west",DeltaLanding.FERRY_X,DeltaLanding.FERRY_Z,RiverReach.WEST),
    CAPE("cape",DeltaLanding.CAPE_X,DeltaLanding.CAPE_Z,RiverReach.CAPE),
    HARBOR("white",LakeSpanLanding.WHITE_X,LakeSpanLanding.WHITE_Z,null),
    POINT("south",LakeSpanLanding.BAY_X,LakeSpanLanding.BAY_Z,RiverReach.SPAN);

    private static final PacketPier[] ALL=values();
    final String key;
    final int x,z;
    private final RiverReach previous;
    PacketPier(String key,int x,int z,RiverReach previous){
        this.key=key;this.x=x;this.z=z;this.previous=previous;
    }
    boolean span(){return this==HARBOR||this==POINT;}
    LakeLaunch saved(ServerLevel level){
        return span()?LakeLaunch.savedSpan(level):LakeLaunch.savedSouth(level);
    }
    static PacketPier berth(LakeLaunch trip){
        if(trip==null||!trip.docked())return null;
        if(trip.span())return trip.atSpanBay()?POINT:HARBOR;
        if(!trip.river())return null;
        return trip.atCape()?CAPE:trip.atFerry()?WEST:trip.atSpindle()?SPINDLE:
                trip.atVineyard()?GRAPE:SOUTH;
    }
    static PacketPier near(double px,double pz,double radius){
        for(var p:ALL){
            double dx=px-p.x-.5,dz=pz-p.z-.5;
            if(dx*dx+dz*dz<=radius*radius)return p;
        }
        return null;
    }
    boolean planks(Level l,BlockPos pos){
        if(pos.getY()!=LakeCourse.PIER_Y-1||Math.abs(pos.getX()-x)>3||Math.abs(pos.getZ()-z)>3)return false;
        var b=l.getBlockState(pos);
        return b.is(SPRUCE_PLANKS)||b.is(OAK_PLANKS);
    }
    boolean ready(ServerLevel l){
        return switch(this){
            case SOUTH -> LakeCourse.southBay(l);
            case GRAPE -> SouthLanding.ready(l);
            case SPINDLE -> SpindleLanding.ready(l);
            case WEST -> DeltaLanding.ready(l,false);
            case CAPE -> DeltaLanding.ready(l,true);
            case POINT,HARBOR -> LakeSpanLanding.ready(l,this==POINT);
        };
    }
    record Run(RiverReach last,boolean up,int ticks){
        LakeCourse.Pose landing(){return last.at(up,last.last(up));}
    }
    Run from(PacketPier origin){
        if(origin==null||origin==this||origin.span()!=span())return null;
        int src=origin.ordinal(),dest=ordinal(),duration=0;
        boolean up=src>dest;
        for(int i=Math.min(src,dest)+1;i<=Math.max(src,dest);i++)
            duration=Math.addExact(duration,ALL[i].previous.last(up));
        return new Run(up?ALL[dest+1].previous:previous,up,duration);
    }
}
