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
        // Match the actual segments held by the terrain index. Restrict
        // the watch to the surveyed east post road, not its whole valley.
        static final java.util.Set<Routes.Leg> EAST=east();
        private static java.util.Set<Routes.Leg> east(){
            var legs=java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<Routes.Leg,Boolean>());
            for(var c:Atlas.graph.crossings){
                int a=c.from().id(),b=c.to().id();
                if((a==123&&b==134)||(a==134&&b==123))
                    legs.addAll(Atlas.graph.legs.subList(c.outside(),c.limit()));
            }
            return legs;
        }
    }
    // Spawn rolls only. No damage immunity, removal of existing mobs,
    // cover for underground rooms or interference with road encounters.
    static boolean eastPost(int x,int y,int z){
        for(var leg:Atlas.tile(x,z).roads){
            if(leg.type()!=Routes.CART||!Stands.EAST.contains(leg))continue;
            double t=leg.factor(x,z);
            if(leg.distanceSq(x,z,t)>48*48)continue;
            double h=y-leg.level(t);
            if(h>=-12&&h<=22)return true;
        }
        return false;
    }

    static boolean patrolled(int x,int y,int z){
        if(SandColors.guard(x,y,z))return true;
        if(SpindleLanding.patrolled(x,y,z))return true;
        if(DeltaLanding.patrolled(x,y,z))return true;
        if(LakeSpanLanding.patrolled(x,y,z))return true;
        if(CreekLanding.patrolled(x,y,z))return true;
        if(EastQuay.patrolled(x,y,z))return true;
        if(ShoalTrail.patrolled(x,y,z))return true;
        if(eastPost(x,y,z))return true;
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
