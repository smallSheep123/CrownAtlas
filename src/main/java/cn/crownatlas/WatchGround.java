package cn.crownatlas;

/** Natural monster rolls on the settled surface only. Uses the same spatial
 * index as the terrain. No level access, entity scan or on-demand chunks. */
final class WatchGround {
    private WatchGround(){}
    private static final int APRON=56;
    private static final int BOUNDS=58;
    private static final class Stands {
        // A few raised stops lie beyond the town survey, especially the
        // crossing on the way out of Greenfields. Keep the walks local.
        static final CoachMotion.Stop[] ALL=CoachMotion.services().stream()
                .map(CoachMotion.Service::stop).toArray(CoachMotion.Stop[]::new);
    }

    static boolean patrolled(int x,int y,int z){
        if(SandColors.guard(x,y,z))return true;
        if(SpindleLanding.patrolled(x,y,z))return true;
        if(DeltaLanding.patrolled(x,y,z))return true;
        if(LakeSpanLanding.patrolled(x,y,z))return true;
        if(CreekLanding.patrolled(x,y,z))return true;
        if(EastQuay.patrolled(x,y,z))return true;
        if(ShoalTrail.patrolled(x,y,z))return true;
        for(var town:Atlas.tile(x,z).towns){
            int dx=x-town.x(),dz=z-town.z(),r=town.edge()+APRON;
            if(dx*dx+dz*dz<=r*r&&y>=town.y()-20&&y<=town.y()+96)return true;
        }
        for(var post:Stands.ALL){
            double dx=x+.5-post.x(),dz=z+.5-post.z();
            if(Math.abs(dx)<=BOUNDS&&Math.abs(dz)<=BOUNDS&&Math.abs(y-post.y())<=20&&
                    dx*dx+dz*dz<=BOUNDS*BOUNDS)return true;
        }
        return false;
    }
}
