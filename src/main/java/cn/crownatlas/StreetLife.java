package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import java.lang.ref.WeakReference;
import java.util.UUID;

import static cn.crownatlas.StreetLifeRoutes.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** The district keeps one small record per resident. A disposable mob
 * represents that record only while the street is in simulation range. */
final class StreetLife extends SavedData {
    private static final String KEY="crownatlas_street_life_v1";
    private static final int VERSION=1;
    private enum Shift { DAY, RAIN, NIGHT, DANGER }
    private static Resident[] roster(){
        var ports=PortLifeRoutes.workers();
        var workday=PortWorkday.workers();
        var village=GreenWay.locals();
        var market=MarketLife.workers();
        var visitors=FootTraffic.routes();
        var people=new Resident[3+ports.length+workday.length+village.length+market.length+visitors.length+2+PierWatch.ROUNDS.length];
        people[0]=new Resident(NETS);
        people[1]=new Resident(QUAY);
        people[2]=new Resident(RIDGE);
        for(int i=0;i<ports.length;i++)people[i+3]=new Resident(ShoreDelivery.extend(ports[i],4+i));
        for(int i=0;i<workday.length;i++)people[i+3+ports.length]=new Resident(workday[i]);
        for(int i=0;i<village.length;i++)people[i+3+ports.length+workday.length]=new Resident(village[i]);
        int at=3+ports.length+workday.length+village.length;
        for(var r:market)people[at++]=new Resident(r);
        for(var r:visitors)people[at++]=new Resident(r);
        people[at++]=new Resident(salt(SaltStreet.PAN));
        people[at++]=new Resident(salt(SaltStreet.CRANE));
        for(var patrol:PierWatch.ROUNDS)people[at++]=new Resident(patrol.route());
        return people;
    }
    private final Resident[] people=roster();
    private final CounterDistrict stalls=new CounterDistrict();
    static CounterDistrict counters(ServerLevel level){
        var data=level.getDataStorage().get(StreetLife::load,KEY);
        return data==null?null:data.stalls;
    }
    // Only bed placement and use at surveyed street homes enter here. An
    // indoor trip belongs to the existing street resident, never a second mob.
    static void streetBed(ServerLevel level,BlockPos pos,boolean placed){
        if(!HearthRest.streetBed(pos))return;
        var data=level.getDataStorage().computeIfAbsent(StreetLife::load,StreetLife::new,KEY);
        if(!data.supported)return;
        for(var r:data.people)if(r.home!=null&&r.home.bed.owns(pos)){
            var mob=r.body==null?null:r.body.get();
            if(placed){
                r.home.reserve();
                data.setDirty();
            }else if(mob==null||mob.isRemoved()){
                if(r.home.release(level,mob))data.setDirty();
            }else if(mob.isAlive()&&mob.isSleeping()&&r.home.tick(level,mob,true))data.setDirty();
            return;
        }
    }
    private boolean supported=true;

    record Calls(int probes,int scans){}
    // Cumulative, read only when requested. No profiling clock or per-tick allocation.
    static Calls streetCalls(ServerLevel level){
        var ledger=level.getDataStorage().get(StreetLife::load,KEY);
        int probes=0,scans=0;
        if(ledger!=null)for(var r:ledger.people)if(r.errand!=null){
            probes+=r.gait.probes;
            scans+=r.gait.scans;
        }
        return new Calls(probes,scans);
    }

    // A fast settlement may release the ship before the worker's next tick.
    // Queue only a gesture on the existing resident, without spawning a body.
    static void unloaded(ServerLevel level,int port,UUID ship,long run,int delivered){
        var data=level.getDataStorage().computeIfAbsent(StreetLife::load,StreetLife::new,KEY);
        if(!data.supported)return;
        for(var r:data.people)if(r.shore!=null&&r.shore.port==port){
            r.shore.shift.received(ship,run,delivered);
            return;
        }
    }

    static void tick(ServerLevel level){
        boolean empty=level.players().isEmpty();
        var data=level.getDataStorage().computeIfAbsent(StreetLife::load,StreetLife::new,KEY);
        if(!data.supported)return;
        if(data.stalls.tick(level))data.setDirty();
        long slot=level.getGameTime()%20;
        for(var resident:data.people){
            // An absent ordinary resident can only restore on slot zero.
            // Avoid nineteen UUID lookups per second without shifting spawns.
            if(resident.body==null&&(empty||slot!=resident.slot))continue;
            if(resident.tick(level))data.setDirty();
        }
    }

    static StreetLife load(CompoundTag tag){
        StreetLife data=new StreetLife();
        data.supported=tag.getInt("version")==VERSION;
        if(data.supported)data.stalls.read(tag);
        if(data.supported)for(var resident:data.people)
            if(tag.contains(resident.route.id(),Tag.TAG_COMPOUND))resident.read(tag.getCompound(resident.route.id()));
        return data;
    }

    @Override public CompoundTag save(CompoundTag tag){
        tag.putInt("version",VERSION);
        for(var r:people)tag.put(r.route.id(),r.write());
        stalls.write(tag);
        return tag;
    }

    static final class Resident {
        final CounterFolk.Member keeper;
        final CounterErrand order;
        long serving;
        final RoadApproach approach;
        long readyAt=-1;
        final FootTraffic.Purpose errand;
        final Route route;
        final int slot;
        final MarketLife.Job duty;
        final PierWatch.Round patrol;
        final ShoreHaul shore;
        final HearthRest home;
        private boolean loadingHome;
        final StreetLifeGround gait=new StreetLifeGround();
        UUID uuid;
        WeakReference<Wayfarer> body;
        int node,leg,goal,wait;
        long absentUntil,fleeUntil,lastPresent;
        Vec3 saved;
        Shift shift=Shift.DAY;
        boolean yielding,saltBag;

        Resident(Route route){
            home=HearthRest.streetHome(route);
            errand=FootTraffic.job(route.id());
            duty=MarketLife.job(route.id());
            order=duty==MarketLife.Job.FLETCHER?new CounterErrand():null;
            this.route=order==null?route:CounterErrand.branch(route);
            patrol=PierWatch.round(route.id());
            keeper=CounterFolk.member(route.id());
            approach=keeper==null?null:new RoadApproach();
            slot=keeper!=null?keeper.slot():patrol!=null?2+3*(patrol.port()-4):duty!=null?duty.slot:errand!=null?errand.slot:0;
            shore=ShoreHaul.forRoute(route);
            goal=route.outward();
        }

        CompoundTag write(){
            var tag=new CompoundTag();
            tag.putInt("node",node);
            tag.putInt("leg",leg);
            tag.putInt("goal",goal);
            tag.putInt("pause",wait);
            tag.putString("shift",shift.name());
            tag.putBoolean("obstructed",yielding);
            if(shore!=null)shore.delivery.write(tag);
            if(order!=null)order.write(tag);
            if(home!=null)home.write(tag);
            if(saltBag)tag.putBoolean("saltBag",true);
            tag.putLong("absentUntil",absentUntil);
            tag.putLong("fleeUntil",fleeUntil);
            tag.putLong("lastPresent",lastPresent);
            if(saved!=null){
                tag.putDouble("x",saved.x);tag.putDouble("y",saved.y);tag.putDouble("z",saved.z);
            }
            return tag;
        }

        void read(CompoundTag t){
            if(home!=null){home.read(t,false);loadingHome=false;}
            int n=t.getInt("node"),l=t.getInt("leg"),g=t.getInt("goal");
            int size=route.stops().length;
            if(n<0||l<0||g<0||n>=size||l>=size||g>=size||route.next(n,l)!=l)return;
            try{shift=Shift.valueOf(t.getString("shift"));}
            catch(IllegalArgumentException invalid){return;}
            node=n;leg=l;goal=g;
            wait=Mth.clamp(t.getInt("pause"),0,600);
            absentUntil=t.getLong("absentUntil");fleeUntil=t.getLong("fleeUntil");
            lastPresent=t.getLong("lastPresent");
            yielding=t.getBoolean("obstructed");
            if(shore!=null)shore.delivery.read(t);
            if(order!=null)order.read(t);
            saltBag=SaltStreet.SALTER.equals(route.id())&&t.getBoolean("saltBag");
            if(t.contains("x",Tag.TAG_DOUBLE)){
                var a=new Vec3(t.getDouble("x"),t.getDouble("y"),t.getDouble("z"));
                Stop s=route.stops()[node];
                if(a.distanceToSqr(s.x()+.5,s.y(),s.z()+.5)<24*24)saved=a;
            }
            if(home!=null&&shift==Shift.NIGHT){
                if(GreenWay.GREEN.equals(route.id())&&goal==GreenWay.OLD_SHELTER){
                    // An old overnight stop remains a valid first footstep.
                    // Move from there via its parent, never relocate the worker.
                    goal=home.bed.branch();
                    if(route.next(node,goal)!=leg)leg=node;
                    wait=0;yielding=false;
                }else if(node==leg&&node==goal&&goal==home.bed.branch()&&saved!=null&&
                        saved.distanceToSqr(home.bed.way().get(0))<=.05){
                    home.read(t,true);
                    loadingHome=home.active();
                }
            }
        }

        Shift shift(ServerLevel level){
            if(level.getGameTime()<fleeUntil)return Shift.DANGER;
            long clock=Math.floorMod(level.getDayTime(),24000);
            // Preserve the old ledger's active (DAY) and resting (NIGHT)
            // states. The lamp watch works the opposite hours.
            if(keeper!=null&&keeper.closed(clock))return Shift.NIGHT;
            if(patrol!=null)return PierWatch.duty(clock,level.isRaining())?Shift.DAY:Shift.NIGHT;
            if(keeper==null&&(duty==null?clock>=12500&&clock<23000:duty.closed(clock)))return Shift.NIGHT;
            return level.isRaining()?Shift.RAIN:Shift.DAY;
        }

        private static boolean near(ServerLevel level,Vec3 at,int radius){
            for(var viewer:NearbyPlayers.around(level,at.x,at.z))if(viewer.distanceToSqr(at)<radius*radius)return true;
            return false;
        }

        boolean tick(ServerLevel level){return tick(level,false);}
        boolean tick(ServerLevel level,boolean opening){
            // Dormant keepers outside the tracking band have no UUID,
            // entity, ticket, ground or ray queries on this pass.
            boolean edge=false;
            if(keeper!=null&&body==null){
                var entry=keeperEntry(level);
                if(entry==RoadApproach.Entry.WAIT)return false;
                edge=entry==RoadApproach.Entry.OUTSIDE_TRACKING;
            }
            if(uuid==null)uuid=Wayfarer.stableId(level,route.id());
            long now=level.getGameTime();
            var entity=level.getEntity(uuid);
            if(entity==null){
                // A section can become hidden between two ticks. A noSave
                // body may then exist outside the level's visible UUID index.
                // Release it without fetching a chunk or retaining the level.
                var retired=body==null?null:body.get();
                boolean released=home!=null&&home.release(level,retired);
                body=null;
                if(retired!=null&&!retired.isRemoved())retired.discard();
                return !level.players().isEmpty()&&now>=absentUntil&&(keeper!=null||duty!=null||errand!=null||patrol!=null||now%20==0)&&restore(level,opening,edge)||released;
            }
            if(!(entity instanceof Wayfarer mob)||!route.id().equals(mob.identity()))return false;
            if(!mob.isAlive()){
                if(absentUntil>now)return false;
                if(home!=null){home.release(level,mob);home.reset();}
                // Death must not be mistaken for a routine unload. Leave at
                // least a day before a recovery, and only return out of sight.
                absentUntil=now+24000;
                saved=null;node=leg=wait=0;goal=route.outward();shift=Shift.DAY;saltBag=false;
                gait.stop(mob);
                return true;
            }
            if(level.players().isEmpty()||!mob.busy()&&!near(level,mob.position(),100)){
                gait.stop(mob);
                if(home!=null)home.release(level,mob);
                mob.discard();
                body=null;
                return true;
            }
            if(!level.isPositionEntityTicking(mob.blockPosition()))return false;
            lastPresent=now;
            // Keep the street anchor outside. HearthRest records exact progress
            // on the reversible indoor leg, never the mattress coordinates.
            boolean inside=home!=null&&home.active();
            if(!inside&&mob.onGround()&&!mob.isInWaterOrBubble())saved=mob.position();
            if(mob.hurtTime>0||mob.isOnFire())fleeUntil=now+140;
            if(mob.busy()&&now>=fleeUntil){
                serving=0;
                // Speaking suspends both kinds of transport. Keep the
                // load in his hands until he can actually put it down.
                gait.stop(mob);
                mob.setActivity(TALK);
                return false;
            }
            var current=shift(level);
            if(inside)return home.tick(level,mob,current!=Shift.NIGHT);
            if(serving>0&&serving>=now&&current==Shift.DAY&&current==shift){
                gait.stop(mob);mob.setActivity(IDLE);
                return true;
            }
            if(order!=null&&CounterErrand.shop(goal)&&!order.valid(level.getDayTime()))
                order.cancel(this,mob);
            // Finish the current carry before taking another assignment.
            // The two jobs never share a bundle, a price or an unload count.
            boolean handling=shore!=null&&shore.delivery.active();
            boolean called=shore!=null&&!handling&&shore.needed(level,mob)&&current!=Shift.DANGER;
            int destination=shore!=null&&!called&&current!=Shift.DANGER?shore.dispatch(level,mob,route):-1;
            if(called||destination>=0)current=Shift.DAY;
            else if(shore!=null){mob.shoreBundle(0);mob.setHauling(false);}
            if(shift!=current||handling&&!shore.delivery.active()){
                shift=current;
                goal=switch(current){
                    case NIGHT -> route.night();
                    case RAIN -> keeper==null?0:keeper.wet();
                    case DANGER -> node==0?(keeper==null?route.outward():keeper.far()):0;
                    case DAY -> nextWork();
                };
                if(route.next(node,goal)!=leg)leg=node;
                wait=0;yielding=false;
                gait.stop(mob);
            }
            if(destination>=0){
                if(goal!=destination){
                    goal=destination;
                    if(route.next(node,goal)!=leg)leg=node;
                    wait=0;yielding=false;
                    gait.stop(mob);
                }
                if(shore.lift(mob,gait))return true;
            }else if(called){
                if(goal!=route.outward()){
                    goal=route.outward();
                    if(route.next(node,goal)!=leg)leg=node;
                    wait=0;yielding=false;
                    gait.stop(mob);
                }
                if(node==goal&&leg==node){
                    shore.advance(level,mob,gait);
                    return true;
                }
            }
            // A bucket goes out empty. Filling and putting it down follow
            // the surveyed cistern and porch stops, including a resumed walk.
            if(errand==FootTraffic.Purpose.WATER)mob.setHauling(shift==Shift.DAY&&
                    (goal==0&&node!=0||goal==route.outward()&&node==goal&&wait<=route.pause(node)-20));
            boolean hauler=route.role()==Wayfarer.Role.PORTER&&route!=QUAY;
            boolean salt=SaltStreet.SALTER.equals(route.id());
            if(hauler&&shift!=Shift.DAY&&(!salt||shift==Shift.DANGER))mob.setHauling(false);
            Stop target=route.stops()[leg];
            // Stop on the aisle centre before turning into a one-block
            // recess. Advancing every leg as a broad street cuts the corner.
            boolean browsing=order!=null&&CounterErrand.inLane(this);
            boolean doorstep=home!=null&&leg==home.bed.branch();
            boolean reached=keeper!=null||browsing||doorstep?closeToCounter(mob,target):close(mob,target);
            // A passer-by may stand on an unmarked turn indefinitely.
            // Cut the corner on foot only after checking the whole detour.
            // Never count an occupied light or a rest stop as inspected.
            if(patrol!=null&&(!reached||gait.turning())&&node!=leg&&leg!=goal&&leg!=0&&!patrol.path()[leg].inspect()){
                int onward=route.next(leg,goal);
                var turn=gait.roundCorner(level,mob,target,route.stops()[onward]);
                if(turn==PierCorner.Result.ACTIVE)return true;
                reached=turn==PierCorner.Result.THROUGH;
            }
            if(reached){
                if(node!=leg){
                    node=leg;
                    if(route==QUAY&&node==route.outward())WhiteSailRelay.porter(level,mob,node);
                    if(node==goal)wait=pause(level);
                }
                if(yielding&&wait>0){
                    mob.setActivity(IDLE);wait--;
                    return true;
                }
                yielding=false;
                if(node==goal){
                    if(doorstep&&shift==Shift.NIGHT){
                        gait.stop(mob);
                        mob.setDeltaMovement(Vec3.ZERO);
                        mob.setActivity(IDLE);
                        if(mob.onGround()&&mob.distanceToSqr(home.bed.way().get(0))<=.05){
                            wait=0;
                            saved=mob.position();
                            home.start(saved);
                            return true;
                        }
                        return false;
                    }
                    // A pre-lighting world, a missing post or an unavailable
                    // neighbour is never an invitation to work in thin air.
                    if(patrol!=null&&shift==Shift.DAY&&node!=0&&wait>0&&!patrol.lit(level,node))wait=0;
                    if(destination>=0){
                        if(shore.handoff(level,mob,gait,target)){
                            goal=0;wait=0;
                        }
                        return true;
                    }
                    if(order!=null&&shift==Shift.DAY&&CounterErrand.shop(node)){
                        order.waitAt(level,this,mob);
                        return true;
                    }
                    if(shift!=Shift.DAY||wait>0){
                        if(salt){
                            saltBag=shift==Shift.DAY&&SaltStreet.bundleAt(node,wait,saltBag);
                            mob.setHauling(saltBag);
                        }
                        else if(hauler)mob.setHauling(shift==Shift.DAY&&(node==0?wait<=18:
                                node==route.outward()&&wait>(duty==null?route.pause(node):duty.pause(node))-16));
                        rest(level,mob,target);
                        if(wait>0)wait--;
                        return wait>0||now%20==0;
                    }
                    goal=order!=null&&CounterErrand.initial(this,level)?CounterErrand.WOOD:nextWork();
                }
                if(route==QUAY&&node==0&&shift==Shift.DAY&&goal==route.outward())
                    WhiteSailRelay.porter(level,mob,node);
                leg=route.next(node,goal);
                target=route.stops()[leg];
            }
            // Salt comes back from the beds. When it rains, finish carrying
            // any real bundle to the warehouse before taking shelter.
            if(salt){
                if(node==0||shift==Shift.DANGER||shift==Shift.DAY&&goal!=0)saltBag=false;
                mob.setHauling(saltBag);
            }
            else if(hauler)mob.setHauling(shift==Shift.DAY&&goal==route.outward());
            boolean moving=order!=null&&CounterErrand.inLane(this)?
                    order.advance(level,this,mob,target,shift==Shift.DANGER):gait.advance(level,mob,target,shift==Shift.DANGER);
            if(!moving){
                // A blocked doorstep is not permission to warp. Return to the
                // previous stop and retry after a short pause.
                gait.stop(mob);
                leg=node;wait=65;yielding=true;
            }
            return true;
        }

        private static boolean closeToCounter(Wayfarer mob,Stop to){
            double dx=mob.getX()-to.x()-.5,dz=mob.getZ()-to.z()-.5;
            return dx*dx+dz*dz<.018&&Math.abs(mob.getY()-to.y())<1.1;
        }
        private int nextWork(){
            if(keeper!=null)return keeper.next(node);
            return patrol==null?route.dayGoal(node):patrol.next(node);
        }
        private int pause(ServerLevel level){
            if(keeper!=null)return keeper.pause(node);
            if(patrol!=null)return PierWatch.pause(node,level.isRaining());
            return duty==null?route.pause(node):duty.pause(node);
        }
        private static boolean close(Wayfarer mob,Stop to){
            double dx=mob.getX()-to.x()-.5,dz=mob.getZ()-to.z()-.5;
            return dx*dx+dz*dz<.13&&Math.abs(mob.getY()-to.y())<1.1;
        }

        private void rest(ServerLevel level,Wayfarer mob,Stop stop){
            gait.stop(mob);
            mob.setActivity(switch(shift){
                case RAIN -> keeper!=null&&!keeper.roof()?WORK:SHELTER;
                case NIGHT -> duty==MarketLife.Job.WATCH?GUARD:REST;
                case DANGER -> IDLE;
                case DAY -> keeper!=null?keeper.at(node):patrol!=null?(node!=0?WORK:level.isRaining()?SHELTER:IDLE):
                        duty==null?route.atWork(node):duty.atWork(node);
            });
            if(duty!=null&&mob.activity()==WORK&&duty.beat()>0&&wait%duty.beat()==12)
                mob.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            // The loom faces west, but the lane opens north. At the hill
            // refuge the trail is north too. The stall opens to the east.
            float facing=shift==Shift.RAIN&&(route==NETS||route==RIDGE)?172:stop.facing();
            float look=Mth.approachDegrees(mob.getYRot(),facing,12);
            mob.setYRot(look);mob.setYBodyRot(look);
            // The head may be following a passer-by while the body stays at work.
            if(mob.watchingStreet())return;
            mob.setYHeadRot(Mth.approachDegrees(mob.getYHeadRot(),look,8));
        }

        private boolean restore(ServerLevel level,boolean opening,boolean edge){
            // A brief chunk unload preserves the exact pause and route leg.
            // After a long absence a changed shift may have brought them
            // indoors. Do not simulate that journey in unloaded chunks.
            var now=shift(level);
            if(home!=null&&home.active())return place(level,node,home.feet(),opening,edge);
            boolean resume=returning(level,now);
            int origin=resume?node:now==Shift.NIGHT?route.night():0;
            if(place(level,origin,resume?saved:null,opening,edge))return true;
            // A newcomer approaching the stall can already see the counter.
            // On the very first day the worker may also be at the far end,
            // but only if it too is inside ticking range and out of sight.
            Stop home=route.stops()[0];
            if(saved!=null||now!=Shift.DAY||!level.isPositionEntityTicking(new BlockPos(home.x(),home.y(),home.z())))return false;
            int work=route.outward();
            if((keeper==null||work!=origin)&&place(level,work,null,false,false))return true;
            return keeper!=null&&keeper.far()!=work&&place(level,keeper.far(),null,false,false);
        }

        private boolean returning(ServerLevel level,Shift now){
            return saved!=null&&(level.getGameTime()-lastPresent<1200||now==shift||
                    shore!=null&&shore.delivery.active()&&HarbourGoods.pending(level,shore.port)!=null);
        }

        // Only sample the primary stop. Switching endpoints in the same
        // tick would manufacture a closing speed on a stationary street.
        private RoadApproach.Entry keeperEntry(ServerLevel level){
            var start=route.stops()[0];
            boolean keep=saved!=null&&returning(level,shift(level));
            double x=keep?saved.x:start.x()+.5,z=keep?saved.z:start.z()+.5;
            double nearest=Double.POSITIVE_INFINITY,spectator=Double.POSITIVE_INFINITY;
            for(var p:NearbyPlayers.around(level,x,z)){
                double dx=p.getX()-x,dz=p.getZ()-z,d=dx*dx+dz*dz;
                if(p.isSpectator())spectator=Math.min(spectator,d);
                else nearest=Math.min(nearest,d);
            }
            int range=level.getServer().getScaledTrackingDistance(Travellers.ACTOR.get().clientTrackingRange()*16);
            return approach.entry(level.getGameTime()+20-slot,nearest,spectator,Math.max(96,range));
        }

        private boolean place(ServerLevel level,int origin,Vec3 resume,boolean opening,boolean edge){
            Stop base=route.stops()[origin];
            Vec3 desired=resume==null?new Vec3(base.x()+.5,base.y(),base.z()+.5):resume;
            boolean inside=home!=null&&home.active();
            boolean counter=keeper!=null,continuing=(counter||inside)&&resume!=null;
            if(!near(level,desired,edge?100:counter?88:80)||!level.isPositionEntityTicking(BlockPos.containing(desired)))return false;
            Vec3 at=continuing?StreetLifeGround.resume(level,desired):StreetLifeGround.footing(level,desired.x,desired.y,desired.z);
            if(at==null||inside&&!home.mayResume(at)||edge&&!near(level,at,100))return false;
            // No onlooker may see a fresh admission. Only restore the
            // original feet during initial load, never another endpoint.
            boolean rejoin=(opening||inside&&loadingHome)&&continuing&&at.distanceToSqr(resume)<1e-6&&!near(level,at,1);
            if(!rejoin&&StreetLifeGround.visible(level,at))return false;
            var mob=Wayfarer.create(level,route.role(),route.id());
            mob.setPersistenceRequired();
            mob.moveTo(at.x,at.y,at.z,inside?home.resumeYaw(base.facing()):base.facing(),0);
            if((counter||inside)&&!level.getEntities(mob,mob.getBoundingBox(),e->
                    e instanceof net.minecraft.world.entity.LivingEntity&&e.isAlive()&&!e.isSpectator()).isEmpty())return false;
            if(!level.noCollision(mob)||!level.addFreshEntity(mob))return false;
            body=new WeakReference<>(mob);
            gait.stop(mob);
            if(resume==null){
                saltBag=false;
                node=leg=origin;
                shift=shift(level);
                goal=shift==Shift.DAY&&origin==0?route.outward():origin;
                wait=origin==0?0:route.pause(origin);
                if(keeper!=null){
                    // An unloaded, dry shop does not silently claim a covered stop.
                    goal=shift==Shift.RAIN?keeper.wet():shift==Shift.NIGHT?0:origin;
                    wait=shift==Shift.DAY?keeper.pause(origin)/2+keeper.number()%43:0;
                }else if(patrol!=null&&shift==Shift.DAY){
                    goal=origin==0?nextWork():origin;
                    wait=origin==0?0:pause(level);
                }else if(duty!=null&&shift==Shift.DAY){
                    goal=origin;
                    wait=origin==0?duty.first:duty.pause(origin);
                }else if(errand!=null&&shift==Shift.DAY){
                    goal=origin;
                    wait=origin==0?errand.first:errand.away;
                }
                yielding=false;
            }
            if(saltBag)mob.setHauling(true);
            if(inside){
                loadingHome=false;
                home.tick(level,mob,shift(level)!=Shift.NIGHT);
            }else saved=at;
            lastPresent=level.getGameTime();
            return true;
        }
    }
}
