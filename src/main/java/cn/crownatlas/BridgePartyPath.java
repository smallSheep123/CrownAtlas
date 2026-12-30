package cn.crownatlas;

import static java.lang.Math.*;

/** An arc length is always measured from Greenfields. Keep each actor on the
 * same side of the rope when turning back: the drover walks behind on return.
 * A caller may try a step and decline it if either footprint is obstructed. */
record BridgePartyPath(boolean woods,boolean returning,double metres,int side,double yard) {
    static final double STRIDE=.14;
    private static final double HALF=1.24,SOUTH=29;

    BridgePartyPath(boolean woods,boolean returning,double metres,int side){
        this(woods,returning,metres,side,0);
    }
    BridgePartyPath {
        if(!Double.isFinite(metres)||abs((long)side)>PackRoad.SHOULDER||
                !Double.isFinite(yard)||yard<0||yard>SOUTH||yard>0&&(metres!=0||returning))
            throw new IllegalArgumentException("bridge party mark");
        metres=max(0,min(metres,EscortTrail.route(woods).length()));
    }
    // The straight, paved southern approach ends at the loading post.
    // Its distance is local scenery only, never part of freight mileage.
    static BridgePartyPath south(boolean woods){return new BridgePartyPath(woods,false,0,0,SOUTH);}
    boolean assembling(){return yard>0;}
    private EscortTrail.Path route(){return EscortTrail.route(woods);}
    int sign(){return returning?-1:1;}

    // Never estimate a finished step by projecting body coordinates back
    // onto the curve. The last stride assigns the caller's exact request.
    static boolean onMark(EscortTrail.Point mark,double x,double z){
        double dx=x-mark.x(),dz=z-mark.z();
        return dx*dx+dz*dz<1e-8;
    }

    // Endpoints are real stopping places. Ease both actors onto the road
    // there, without clipping the two feet onto the same clamped coordinate.
    EscortTrail.Point mark(boolean mule){
        if(assembling()){
            double south=yard-(mule?0:2*HALF);
            if(south<=0)return route().at(-south,side*PackRoad.WIDTH);
            var post=EscortTrail.START;
            // This one-metre rise is only a first-footfall hint. The
            // walking code measures the actual block shapes on each step.
            return new EscortTrail.Point(post.x()+side*PackRoad.WIDTH,post.y()+south/SOUTH,
                    post.z()+south,post.yaw());
        }
        double length=route().length();
        double centre=metres+HALF*(max(0,1-metres/6)-max(0,1-(length-metres)/6));
        var feet=route().at(centre+(mule?-HALF:HALF),side*PackRoad.WIDTH);
        return returning?new EscortTrail.Point(feet.x(),feet.y(),feet.z(),feet.yaw()+180):feet;
    }

    // Only common stretches admit a change of itinerary. The same place
    // beyond the junction has different mileages on the two versions.
    BridgePartyPath align(boolean detour,boolean back){
        if(woods==detour&&returning==back)return this;
        if(assembling())return back?null:new BridgePartyPath(detour,false,0,side,yard);
        double d=metres;
        if(woods!=detour){
            if(d>=route().merge())d=EscortTrail.route(detour).merge()+(d-route().merge());
            else if(d>route().fork())return null;
        }
        return new BridgePartyPath(detour,back,d,side);
    }

    // Allow a short shoulder on the straight paved sections only. Leave
    // enough distance to file back in before bends and the forest track.
    private boolean wide(double d){
        return d>4&&d<34||d>54&&d<route().fork()-3||
                !woods&&d>route().fork()+6&&d<route().merge()-6||
                d>route().merge()+3&&d<route().length()-11;
    }
    BridgePartyPath step(double requested,int shoulder){
        if(assembling()){
            double left=max(0,yard-STRIDE);
            int aim=left>4?shoulder:0;
            return new BridgePartyPath(woods,false,0,side+Integer.compare(aim,side),left);
        }
        double remaining=(requested-metres)*sign();
        if(remaining<=0)return this;
        double d=remaining<=STRIDE?requested:metres+sign()*STRIDE;
        int aim=wide(d)?sign()*shoulder:0;
        return new BridgePartyPath(woods,returning,d,side+Integer.compare(aim,side));
    }
    BridgePartyPath sidestep(BridgePartyPath next){
        return next.side==side?this:new BridgePartyPath(woods,returning,metres,next.side,yard);
    }

    // A newly loaded trip can start inside the 3 m gap between tracking
    // and retirement. Sample it immediately, even with no previous range.
    // Continue each tick only while approaching this narrow seam. At close
    // range a visibility check is mandatory for BOTH members of the pair.
    static final class Approach {
        private long next=Long.MIN_VALUE;
        boolean due(long now){return now>=next;}
        RoadApproach.Entry entry(long now,double nearest2,double spectator2,int tracking){
            next=now+20;
            if(nearest2>117*117||nearest2<1.5*1.5)return RoadApproach.Entry.WAIT;
            double limit=(double)tracking*tracking;
            boolean outside=tracking>0&&nearest2>limit&&spectator2>limit;
            next=now+(outside?1:5);
            if(nearest2>(RoadApproach.ACTIVE-1)*(RoadApproach.ACTIVE-1))return RoadApproach.Entry.WAIT;
            return outside?RoadApproach.Entry.OUTSIDE_TRACKING:RoadApproach.Entry.NORMAL_VIEW;
        }
    }
}
