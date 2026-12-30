package cn.crownatlas;

import static java.lang.Math.*;

/** An arc length is always measured from Greenfields. Keep each actor on the
 * same side of the rope when turning back: the drover walks behind on return.
 * A caller may try a step and decline it if either footprint is obstructed. */
record BridgePartyPath(boolean woods,boolean returning,double metres,int side) {
    static final double STRIDE=.14;
    private static final double HALF=1.24;

    BridgePartyPath {
        if(!Double.isFinite(metres)||abs((long)side)>PackRoad.SHOULDER)
            throw new IllegalArgumentException("bridge party mark");
        metres=max(0,min(metres,EscortTrail.route(woods).length()));
    }
    private EscortTrail.Path route(){return EscortTrail.route(woods);}
    int sign(){return returning?-1:1;}

    // Endpoints are real stopping places. Ease both actors onto the road
    // there, without clipping the two feet onto the same clamped coordinate.
    EscortTrail.Point mark(boolean mule){
        double length=route().length();
        double centre=metres+HALF*(max(0,1-metres/6)-max(0,1-(length-metres)/6));
        var feet=route().at(centre+(mule?-HALF:HALF),side*PackRoad.WIDTH);
        return returning?new EscortTrail.Point(feet.x(),feet.y(),feet.z(),feet.yaw()+180):feet;
    }

    // Only common stretches admit a change of itinerary. The same place
    // beyond the junction has different mileages on the two versions.
    BridgePartyPath align(boolean detour,boolean back){
        if(woods==detour&&returning==back)return this;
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
        double remaining=(requested-metres)*sign();
        if(remaining<=0)return this;
        double d=remaining<=STRIDE?requested:metres+sign()*STRIDE;
        int aim=wide(d)?sign()*shoulder:0;
        return new BridgePartyPath(woods,returning,d,side+Integer.compare(aim,side));
    }
    BridgePartyPath sidestep(BridgePartyPath next){
        return next.side==side?this:new BridgePartyPath(woods,returning,metres,next.side);
    }
}
