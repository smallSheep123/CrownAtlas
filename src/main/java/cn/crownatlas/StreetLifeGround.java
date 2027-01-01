package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Short ground legs use the mob's own movement controls, collision and
 * step height. They must never search unloaded chunks or follow a roof. */
final class StreetLifeGround {
    private static final double R=.31;
    private Vec3 around,after,previous;
    private int stalled,retry,yieldTicks;
    private int peer=-1,glance;
    private int visitor=-1;
    private double visitorX,visitorZ;
    private long visitTick;
    int probes,scans;
    Vec3 probe(ServerLevel level,double x,double y,double z){
        probes++;
        return footing(level,x,y,z);
    }

    /** Vanilla MOVE_TO compares a foot with the highest corner of its whole
     * block and jumps on ordinary graded paving. Street steps have already
     * been checked underfoot by advance(). Leave actual step-up, friction,
     * falling and collision to the normal mob travel code. */
    static MoveControl control(Wayfarer actor){
        return new MoveControl(actor){
            @Override public void tick(){
                if(operation!=Operation.MOVE_TO||actor.isInWaterOrBubble()){
                    super.tick();
                    return;
                }
                operation=Operation.WAIT;
                double dx=wantedX-actor.getX(),dz=wantedZ-actor.getZ();
                if(speedModifier==0||dx*dx+dz*dz<1e-5){
                    actor.setSpeed(0);
                    return;
                }
                float yaw=(float)Math.toDegrees(Math.atan2(-dx,dz));
                actor.setYRot(Mth.approachDegrees(actor.getYRot(),yaw,32));
                actor.setSpeed((float)(speedModifier*actor.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            }
        };
    }

    void stop(Wayfarer mob){
        peer=visitor=-1;glance=0;
        around=after=previous=null;
        bypass=null;cornerRetry=0;
        stalled=retry=yieldTicks=0;
        mob.getNavigation().stop();
        mob.getMoveControl().setWantedPosition(mob.getX(),mob.getY(),mob.getZ(),0);
        mob.setZza(0);
        mob.setXxa(0);
    }

    private static boolean loaded(ServerLevel level,double x0,double z0,double x1,double z1){
        var source=level.getChunkSource();
        int xMax=(Mth.floor(x1)+1)>>4,zMax=(Mth.floor(z1)+1)>>4;
        for(int x=(Mth.floor(x0)-1)>>4;x<=xMax;x++)for(int z=(Mth.floor(z0)-1)>>4;z<=zMax;z++)
            if(!source.hasChunk(x,z))return false;
        return true;
    }

    // Resolve the actual collision top, including half-blocks and slanted
    // CrownAtlas paving. Read a narrow vertical window around the route.
    static Vec3 footing(ServerLevel level,double x,double nearY,double z){
        return footing(level,x,nearY,z,R);
    }
    // Use the exact saved body width when resuming on a stair. The normal
    // scout's extra centimetre could otherwise reach a higher half-step.
    static Vec3 resume(ServerLevel level,Vec3 p){
        return footing(level,p.x,p.y,p.z,Travellers.ACTOR.get().getWidth()*.5);
    }
    static Vec3 laden(ServerLevel level,double x,double nearY,double z){
        return footing(level,x,nearY,z,.72);
    }
    private static Vec3 footing(ServerLevel level,double x,double nearY,double z,double r){
        if(!loaded(level,x,z,x,z))return null;
        var sole=new AABB(x-r,nearY-1.12,z-r,x+r,nearY+1.12,z+r);
        double feet=Double.NEGATIVE_INFINITY;
        for(var shape:level.getBlockCollisions(null,sole))for(var box:shape.toAabbs())
            if(box.intersects(sole))feet=Math.max(feet,box.maxY);
        if(Math.abs(feet-nearY)>1.1)return null;
        var space=new AABB(x-r,feet+.001,z-r,x+r,feet+(r>.7?2.15:1.92),z+r);
        if(level.getBlockCollisions(null,space).iterator().hasNext()||level.containsAnyLiquid(space))return null;
        return new Vec3(x,feet,z);
    }

    static boolean visible(ServerLevel level,Vec3 feet){
        var head=feet.add(0,1.5,0);
        for(var p:NearbyPlayers.around(level,head.x,head.z)){
            var eye=p.getEyePosition();
            double d=eye.distanceToSqr(head);
            if(d<9)return true;
            if(d>96*96||p.getLookAngle().dot(head.subtract(eye))<0)continue;
            if(!loaded(level,Math.min(eye.x,head.x),Math.min(eye.z,head.z),
                    Math.max(eye.x,head.x),Math.max(eye.z,head.z)))return true;
            // A loaded wall can hide a doorway. An unloaded patch cannot
            // be used as an excuse to materialise someone in front of us.
            if(level.clip(new ClipContext(eye,head,ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS)return true;
        }
        return false;
    }

    private boolean open(ServerLevel level,Vec3 origin,Vec3 to,boolean passing){
        double y=origin.y;
        int n=Math.max(1,Mth.ceil(origin.distanceTo(to)*2));
        for(int i=1;i<=n;i++){
            var p=origin.lerp(to,(double)i/n);
            Vec3 s=probe(level,p.x,y,p.z);
            if(s==null||Math.abs(s.y-y)>.601||passing&&Math.abs(s.y-origin.y)>.601)return false;
            y=s.y;
        }
        return true;
    }

    // Only the forward strip is a conflict. A player watching the worker
    // from the side does not cause an interruption or a conversation.
    private boolean blocked(ServerLevel level,Vec3 here,Vec3 direction,double distance){
        for(var player:NearbyPlayers.around(level,here.x,here.z)){
            if(crossing(here,direction,distance,player.position(),player.isSpectator()))return true;
        }
        return false;
    }
    static boolean crossing(Vec3 here,Vec3 direction,double distance,Vec3 player,boolean spectator){
        if(spectator||Math.abs(player.y-here.y)>1.65)return false;
        var delta=player.subtract(here);
        double ahead=direction.dot(delta);
        return ahead>.02&&ahead<Math.min(2.35,distance+.35)&&delta.horizontalDistanceSqr()-ahead*ahead<.81;
    }

    // Only RoadFolk use this longer lookahead. Measure the player's own
    // motion over the existing five-tick scan, excluding the walker's speed.
    private int meeting(ServerLevel level,Vec3 here,Vec3 heading){
        net.minecraft.server.level.ServerPlayer nearest=null;
        double ahead=RoadPassing.LOOK,side=0;
        for(var p:NearbyPlayers.around(level,here.x,here.z)){
            if(p.isSpectator()||Math.abs(p.getY()-here.y)>1.65)continue;
            double dx=p.getX()-here.x,dz=p.getZ()-here.z;
            double along=heading.x*dx+heading.z*dz,across=heading.x*dz-heading.z*dx;
            if(along<=.02||along>=ahead||Math.abs(across)>=.90)continue;
            nearest=p;ahead=along;side=across;
        }
        if(nearest==null){visitor=-1;return 0;}
        long elapsed=level.getGameTime()-visitTick;
        double approach=visitor!=nearest.getId()||elapsed<=0||elapsed>6?0:
                ((visitorX-nearest.getX())*heading.x+(visitorZ-nearest.getZ())*heading.z)/elapsed;
        visitTick=level.getGameTime();
        visitor=nearest.getId();visitorX=nearest.getX();visitorZ=nearest.getZ();
        return RoadPassing.choose(ahead,side,approach);
    }

    // Only through traffic looks for pedestrians. Existing residents keep
    // their surveyed short legs, including busy workshop queues and piers.
    private boolean pedestrian(ServerLevel level,Wayfarer mob,Vec3 heading,double look){
        scans++;
        var here=mob.position();
        for(var other:level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,mob.getBoundingBox().inflate(3,1,3),
                e->e instanceof Wayfarer||e instanceof PackMule)){
            if(other==mob||!other.isAlive()||Math.abs(other.getY()-here.y)>1.6)continue;
            double dx=other.getX()-here.x,dz=other.getZ()-here.z;
            double ahead=dx*heading.x+dz*heading.z;
            if(ahead>.02&&ahead<look&&Math.abs(dx*heading.z-dz*heading.x)<(other instanceof PackMule?1.15:.90)){
                peer=other.getId();glance=24;
                return true;
            }
        }
        return false;
    }

    private boolean sidestep(ServerLevel level,Vec3 here,Vec3 heading,double width,boolean street,int passing){
        int first=passing<0?-1:1;
        int sides=RoadPassing.sides(passing);
        for(int attempt=0;attempt<sides;attempt++){
            int sign=attempt==0?first:-first;
            Vec3 side=here.add(-heading.z*width*sign,0,heading.x*width*sign);
            Vec3 far=side.add(heading.scale(2.9));
            boolean taken=false;
            for(var p:NearbyPlayers.around(level,side.x,side.z))if(!p.isSpectator()){
                if(p.distanceToSqr(side)<.95||p.distanceToSqr(far)<.95){taken=true;break;}
                if((street||passing!=0)&&Math.abs(p.getY()-side.y)<1.65){
                    var offset=p.position().subtract(side);
                    double along=heading.dot(offset);
                    if(along>0&&along<2.9&&offset.horizontalDistanceSqr()-along*along<.90){
                        taken=true;break;
                    }
                }
            }
            if(taken||!open(level,here,side,passing!=0)||!open(level,side,far,passing!=0))continue;
            around=side;after=far;
            return true;
        }
        return false;
    }

    private Vec3[] bypass;
    private int bypassIndex,cornerRetry;
    boolean turning(){return bypass!=null;}

    // Query nearby bodies only for an actual obstruction. Both an occupied
    // landing and a person midway along either strip matter.
    private static PierCorner.Free deck(ServerLevel level,Wayfarer walker,Vec3 pivot){
        var box=new AABB(pivot,pivot).inflate(4.8,2,4.8);
        var bodies=level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,box,
                e->e!=walker&&e.isAlive()&&!e.isSpectator()&&e.getY()<pivot.y+1.9&&e.getBoundingBox().maxY>pivot.y);
        PierCorner.Floor floor=(x,z)->{
            var base=new BlockPos(x,Mth.floor(pivot.y)-1,z);
            if(!level.isPositionEntityTicking(base))return false;
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return false;
            var block=chunk.getBlockState(base);
            return block.getFluidState().isEmpty()&&block.isCollisionShapeFullBlock(level,base)&&
                    chunk.getBlockState(base.above()).isAir()&&chunk.getBlockState(base.above(2)).isAir();
        };
        return (a,b)->{
            for(var body:bodies)if(PierCorner.touches(a,b,body.getX(),body.getZ(),.39+body.getBbWidth()*.5))return false;
            return PierCorner.supported(a,b,floor);
        };
    }
    private void holdCorner(Wayfarer walker){
        stalled=yieldTicks=glance=0;
        retry=1;
        walker.setActivity(Wayfarer.Activity.IDLE);
        walker.getMoveControl().setWantedPosition(walker.getX(),walker.getY(),walker.getZ(),0);
    }
    PierCorner.Result roundCorner(ServerLevel level,Wayfarer walker,StreetLifeRoutes.Stop bend,StreetLifeRoutes.Stop exit){
        if(around!=null)return PierCorner.Result.NORMAL;
        if(cornerRetry>0){
            cornerRetry--;
            holdCorner(walker);
            return PierCorner.Result.ACTIVE;
        }
        if(bypass==null&&walker.distanceToSqr(bend.x()+.5,bend.y(),bend.z()+.5)>12.25)return PierCorner.Result.NORMAL;
        var at=walker.position();
        var pivot=new Vec3(bend.x()+.5,bend.y(),bend.z()+.5);
        if(bypass==null){
            boolean taken=false;
            for(var p:NearbyPlayers.around(level,pivot.x,pivot.z)){
                if(!p.isSpectator()&&Math.abs(p.getY()-pivot.y)<1.65&&
                        p.position().subtract(pivot).horizontalDistanceSqr()<.81){taken=true;break;}
            }
            if(!taken)return PierCorner.Result.NORMAL;
            // Let the last stride settle before measuring the width of
            // the turn. Its momentum can exceed a tenth of one plank.
            if(walker.getDeltaMovement().horizontalDistance()>.016){
                holdCorner(walker);
                return PierCorner.Result.ACTIVE;
            }
        }
        var free=deck(level,walker,pivot);
        if(bypass==null){
            var next=new Vec3(exit.x()+.5,exit.y(),exit.z()+.5);
            bypass=PierCorner.route(at,pivot,next,free);
            bypassIndex=0;
        }
        // Reconfirm occupancy and full support before each step. Do not
        // advance the logical node until the detour has physically landed.
        if(bypass==null||Math.abs(at.y-pivot.y)>.01||!walker.onGround()||
                !free.clear(at,bypass[bypassIndex])){
            holdCorner(walker);
            // If another walker comes through, plan again from our real
            // position. A blocked route never consumes a timetable node.
            bypass=null;
            cornerRetry=4;
            return PierCorner.Result.ACTIVE;
        }
        stalled=yieldTicks=glance=0;
        retry=1;
        Vec3 target=bypass[bypassIndex];
        Vec3 delta=target.subtract(at);
        double distance=delta.horizontalDistance();
        if(distance<.105){
            holdCorner(walker);
            if(++bypassIndex<bypass.length)return PierCorner.Result.ACTIVE;
            bypass=null;
            return PierCorner.Result.THROUGH;
        }
        float yaw=(float)Math.toDegrees(Math.atan2(-delta.x,delta.z));
        if(Math.abs(Mth.wrapDegrees(walker.getYRot()-yaw))>22){
            holdCorner(walker);
            walker.setYRot(Mth.approachDegrees(walker.getYRot(),yaw,24));
        }else{
            walker.setActivity(Wayfarer.Activity.WALK);
            // Brake before turning: ground acceleration scales with the
            // square of the modifier and the last step carries friction.
            double pace=Math.min(PierWatch.pace(level.isRaining()),Math.sqrt(distance*2.05));
            walker.getMoveControl().setWantedPosition(target.x,at.y,target.z,pace);
        }
        return PierCorner.Result.ACTIVE;
    }

    // False asks the schedule to backtrack after sustained obstruction.
    boolean advance(ServerLevel level,Wayfarer mob,StreetLifeRoutes.Stop stop,boolean urgent){
        // The two waiting places are clear of the single-file ramp.
        if(stop.x()==1593&&(stop.z()==40||stop.z()==61)&&mob.identity().equals("ridge_traveller")
                &&RoadFolk.inclineBusy(level)){
            stop(mob);
            mob.setActivity(level.isRaining()&&mob.getZ()>64?Wayfarer.Activity.SHELTER:Wayfarer.Activity.IDLE);
            return true;
        }
        // Long errands share the highway's pedestrian yield. Keep the
        // final approach local so a sidestep never overshoots a shop door.
        double x=stop.x()+.5,z=stop.z()+.5;
        if(CounterFolk.member(mob.identity())!=null)
            return advance(level,mob,x,z,urgent,false,false,true);
        boolean through=(FootTraffic.job(mob.identity())!=null||SaltStreet.job(mob.identity())!=null||
                PierWatch.port(mob.identity())!=0||
                ShipGuest.street(mob.identity())&&!ChandlerWay.ramp(stop))&&
                (around!=null||mob.distanceToSqr(x,mob.getY(),z)>12);
        return advance(level,mob,x,z,urgent,through,false,false);
    }
    boolean travel(ServerLevel level,Wayfarer mob,PilgrimWay.Point point){
        return advance(level,mob,point.x(),point.z(),false,true,true,false);
    }
    boolean onSteps(ServerLevel level,Wayfarer mob,PilgrimWay.Point point){
        return advance(level,mob,point.x(),point.z(),false,false,false,true);
    }
    // Only the inn traveller follows the player's real grounded footsteps
    // up or down a one-block woodland bank. A fence or unrelated stump at the
    // same horizontal location is not enough to authorise climbing.
    boolean onFootprint(ServerLevel level,Wayfarer mob,Vec3 print){
        return advance(level,mob,print.x,print.z,false,false,false,true,print.y);
    }
    static boolean supportedStep(double here,double next,double footprint){
        double step=Math.abs(next-here);
        return step<=.601||step<=1.001&&Math.abs(next-footprint)<=.601;
    }
    private boolean advance(ServerLevel level,Wayfarer mob,double x,double z,boolean urgent,boolean road,boolean traveller,boolean narrow){
        return advance(level,mob,x,z,urgent,road,traveller,narrow,Double.NaN);
    }
    private boolean advance(ServerLevel level,Wayfarer mob,double x,double z,boolean urgent,boolean road,boolean traveller,boolean narrow,double footprint){
        var here=mob.position();
        if(previous!=null&&previous.distanceToSqr(here)<.0004)stalled++;
        else stalled=0;
        previous=here;
        if(stalled>65)return false;
        if(around!=null&&around.subtract(here).horizontalDistanceSqr()<.18){
            around=after;after=null;
        }
        Vec3 goal=new Vec3(x,here.y,z);
        var diff=goal.subtract(here);
        var heading=diff.normalize();
        if(around==null&&--retry<=0){
            retry=5;
            peer=-1;glance=0;
            int passing=traveller?meeting(level,here,heading):0;
            boolean visitorAhead=traveller?passing!=0:blocked(level,here,heading,road?3:diff.length());
            if(!road&&visitorAhead&&PierWatch.port(mob.identity())!=0){
                // Wait instead of repeatedly circling a lamp occupied by a player.
                yieldTicks=5;
                stalled=0;
            }else if((narrow||mob.shoreBundle()!=0)&&(visitorAhead||pedestrian(level,mob,heading,narrow?Math.min(2.95,diff.length()+.35):2.95))){
                // Do not swing a load off the plank or into the counter.
                // Retry this leg as soon as the passer-by has cleared it.
                yieldTicks=5;
                stalled=0;
            }else if(!narrow&&(visitorAhead||stalled>=18||road&&pedestrian(level,mob,heading,2.95))){
                // A broad turn can touch a courtyard wall even with a clear
                // lane beside the visitor. Retry on the narrower line only
                // for city errands, with the same body and floor checks.
                boolean visitor=ShipGuest.street(mob.identity());
                // On the narrow plank and at the stall, waiting for a
                // player is deliberate. Keep retrying the same leg while
                // occupied. A missing floor still counts as a real stall.
                if(visitor&&!road&&visitorAhead)stalled=0;
                boolean street=FootTraffic.job(mob.identity())!=null||SaltStreet.job(mob.identity())!=null||
                        PierWatch.port(mob.identity())!=0||visitor;
                if(visitor&&!road||!sidestep(level,here,heading,1.35,street,passing)&&
                        !(street&&sidestep(level,here,heading,1.02,true,0))){
                    if(road)yieldTicks=5;
                    else retry=0;
                }
            }
        }
        var point=around==null?goal:around;
        var v=point.subtract(here).multiply(1,0,1).normalize();
        // The existing avoidance query identified this passer-by. Turn the
        // head briefly only after stepping aside, without steering the feet.
        if(road&&around!=null&&after==null&&glance>0){
            glance--;
            if(level.getEntity(peer) instanceof Wayfarer other&&other.isAlive()&&mob.distanceToSqr(other)<16)
                mob.getLookControl().setLookAt(other,10,5);
        }
        // On a narrow route a short last step can end just before a
        // tabletop. Probe the footfall, not the collision beyond the goal.
        double reach=narrow&&(Double.isFinite(footprint)||CounterFolk.member(mob.identity())!=null)?
                Math.min(.5,diff.horizontalDistance()):.5;
        Vec3 forward=here.add(v.scale(reach));
        // The mob remains on its last support when the next chunk is not
        // ticking or the route has lost its footing. No snapping to a node.
        boolean wait=retry==0||yieldTicks>0||!level.isPositionEntityTicking(BlockPos.containing(forward));
        if(yieldTicks>0)yieldTicks--;
        if(!wait&&mob.onGround()){
            var under=probe(level,forward.x,here.y,forward.z);
            wait=under==null||!supportedStep(here.y,under.y,footprint);
        }
        if(wait){
            mob.setActivity(Wayfarer.Activity.IDLE);
            mob.getMoveControl().setWantedPosition(here.x,here.y,here.z,0);
        }else{
            mob.setActivity(Wayfarer.Activity.WALK);
            double pace=switch(mob.role()){
                case COURIER -> .82;
                case HERB -> .56;
                case TRAVELLER -> PierWatch.port(mob.identity())==0?.72:PierWatch.pace(level.isRaining());
                default -> .72;
            };
            mob.getMoveControl().setWantedPosition(point.x,here.y,point.z,urgent?1.16:pace);
        }
        return true;
    }
}
