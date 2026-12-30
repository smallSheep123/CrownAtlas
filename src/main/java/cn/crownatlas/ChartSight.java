package cn.crownatlas;

import static java.lang.Math.*;

/** A missing client chunk is unknown, even along a ray between two known cells. */
final class ChartSight {
    private ChartSight(){}
    interface Loaded { boolean at(int cx,int cz); }
    /** Trace only the crossed chunk columns. Expand the ends as vanilla
     * traverseBlocks does. At a corner guard both possible tie orderings. */
    static boolean loaded(Loaded loaded,double x,double z,double targetX,double targetZ){
        double dx=targetX-x,dz=targetZ-z;
        if(!(dx*dx+dz*dz<=64*64))return false;
        int cx=(int)floor(x-dx*1e-7)>>4,cz=(int)floor(z-dz*1e-7)>>4;
        int endX=(int)floor(targetX+dx*1e-7)>>4,endZ=(int)floor(targetZ+dz*1e-7)>>4;
        int sx=Integer.compare(endX,cx),sz=Integer.compare(endZ,cz);
        if(!loaded.at(cx,cz))return false;
        while(cx!=endX||cz!=endZ){
            double tx=cx==endX?Double.POSITIVE_INFINITY:(((cx+(sx>0?1:0))<<4)-x)/dx;
            double tz=cz==endZ?Double.POSITIVE_INFINITY:(((cz+(sz>0?1:0))<<4)-z)/dz;
            if(abs(tx-tz)<1e-10){
                if(!loaded.at(cx+sx,cz)||!loaded.at(cx,cz+sz))return false;
                cx+=sx;cz+=sz;
            }else if(tx<tz)cx+=sx;
            else cz+=sz;
            if(!loaded.at(cx,cz))return false;
        }
        return true;
    }
}
