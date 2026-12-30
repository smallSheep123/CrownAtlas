package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/** A passenger follows a particular crossing. No orders, rewards, steering,
 * berth reservations or tickets are created by this presentation. */
final class ShipGuest {
    static final String ID="deck/guest/6/7";
    static final String HOME="deck/guest/7/6";
    static final String BANK="quay/7/chandler",SHOP="exchange/7/chandler",PIER="exchange/7/return";
    static boolean street(String id){return GuestRoute.CHANDLER.ashore(id)||GuestRoute.SAILMAKER.ashore(id);}
    static boolean is(String id){return GuestRoute.forActor(id)!=null;}
    static String voice(String id){
        return GuestRoute.forActor(id).voice(id);
    }
    // Never reinterpret the original one-way tag as a homeward seat.
    private static String key(ShipRecord v){
        return GuestRoute.at(v.course.from()).seat(v.course.from());
    }
    private GuestWalk path;
    private Wayfarer actor;
    private ShipFrame pier;
    private int landing;
    private int retry;
    private int origin=6;
    private GuestPresence owner;
    private int mirror(){return origin==GuestRoute.at(origin).home?1:-1;}
    boolean seated(){return path!=null&&path.seat()!=0;}
    private static boolean passage(ShipRecord v){
        int from=v.course.from();
        var route=GuestRoute.at(from);
        return route!=null&&route.serves(from,v.course.to());
    }
    void save(CompoundTag t,ShipRecord v){
        if(passage(v)&&origin==v.course.from()&&seated()&&!v.free())t.putInt(key(v),path.seat());
    }
    void load(CompoundTag t,ShipRecord v){
        if(passage(v)&&!v.free()&&t.contains(key(v),Tag.TAG_INT)){
            origin=v.course.from();
            path=GuestWalk.fromSeat(t.getInt(key(v)));
        }
    }
    boolean present(){return actor!=null&&!actor.isRemoved();}
    private boolean aboard(){return present()&&path!=null&&path.aboard();}
    void avoid(ShipWatch watch){if(aboard())watch.avoid(mirror()*path.u(),path.v());}
    void avoid(SparFloor floor){if(aboard())floor.avoid(mirror()*path.u(),path.v());}
    void dismiss(){
        if(present())actor.discard();
        actor=null;
        if(owner!=null&&owner.ramp!=null)path=null;
        if(owner!=null)owner.detach(this);
        owner=null;
        if(path!=null&&!path.aboard())path=null;
    }
    boolean remember(ShipRecord trip){
        if(owner==null||!owner.owns(this)||owner.city()!=owner.route.market||owner.sailing())return false;
        var crossing=ChandlerRamp.capture(trip,origin,path);
        if(java.util.Objects.equals(crossing,owner.ramp))return false;
        owner.ramp=crossing;
        return true;
    }
    private boolean resumeRamp(ServerLevel level,ShipRecord v,VoyageBook book){
        var person=book.guest(v.port());
        if(person.landCanceled(v)){book.setDirty();return false;}
        var crossing=person.ramp;
        if(crossing==null||level.getEntity(Wayfarer.stableId(level,person.route.id))!=null||
                !clear(level,pier(person.route.market),1,crossing.lane())||
                StreetLifeGround.visible(level,crossing.position())||!person.claimRamp(this,v))return false;
        path=crossing.resume(v);origin=crossing.origin();owner=person;
        return true;
    }
    private ShipFrame pier(int port){
        if(pier==null||landing!=port){
            var p=SailingLane.berth(port);
            pier=ShipFrame.of(p.x(),p.z(),p.yaw());
            landing=port;
        }
        return pier;
    }
    private static boolean clear(ServerLevel level,ShipFrame f,int direction,int lane){
        // A continuous three-wide pier with real headroom, stair and open
        // gate. Older worlds without the finger are not silently patched.
        for(int i=5;i<=13;i++){
            int x=Mth.floor(f.wx(i*direction,lane)),z=Mth.floor(f.wz(i*direction,lane));
            var chunk=level.getChunkSource().getChunkNow(x>>4,z>>4);
            if(chunk==null)return false;
            int y=i>11?66:67;
            var foot=new BlockPos(x,y,z);
            if(!level.isPositionEntityTicking(foot))return false;
            var support=chunk.getBlockState(foot.below());
            if(i==11?!support.is(Blocks.SPRUCE_STAIRS):!support.isSolidRender(chunk,foot.below()))return false;
            var air=chunk.getBlockState(foot);
            if(i==5?!air.is(Blocks.SPRUCE_FENCE_GATE)||!air.getValue(BlockStateProperties.OPEN):!air.isAir())return false;
            if(!chunk.getBlockState(foot.above()).isAir())return false;
        }
        return true;
    }
    private void put(Wayfarer w,ShipFrame frame,float heading){
        w.setPos(frame.wx(mirror()*path.u(),path.v()),path.y(),frame.wz(mirror()*path.u(),path.v()));
        w.setDeltaMovement(Vec3.ZERO);
        if(w.busy())return;
        float yaw=Mth.approachDegrees(w.getYRot(),heading+mirror()*(float)path.yaw,15);
        w.setYRot(yaw);w.setYBodyRot(yaw);w.setYHeadRot(yaw);
        w.setXRot(Mth.approachDegrees(w.getXRot(),(float)path.pitch,4));
        w.setActivity(path.walking?Wayfarer.Activity.WALK:path.sheltered()?Wayfarer.Activity.SHELTER:Wayfarer.Activity.IDLE);
    }
    void tick(ServerLevel level,Windship ship,ShipRecord trip,double[] u,double[] v){
        if(path==null){
            if(!trip.docked()||--retry>0)return;
            retry=10;
            if(trip.port()==7||trip.port()==5){
                var book=VoyageBook.get(level);
                var person=book.guest(trip.port());
                if(person!=null&&person.ramp!=null&&!resumeRamp(level,trip,book))return;
            }
        }
        if(path==null){
            if(!passage(trip)||trip.port()!=trip.course.from())return;
            origin=trip.course.from();
            var ticket=GuestRoute.at(origin);
            if(origin==ticket.market&&trip.stage!=ShipRecord.Stage.SIGNED)return;
            var book=VoyageBook.get(level);
            var person=book.guest(origin);
            if(person==null||person.city()!=origin||book.occupied(ticket.other(origin),trip))return;
            var at=pier(origin);
            boolean close=false;
            for(var p:NearbyPlayers.around(level,at.x(),at.z()))if(!p.isSpectator()&&p.distanceToSqr(at.x(),67,at.z())<29*29){
                close=true;break;
            }
            if(!close||!clear(level,at,-mirror(),1))return;
            var current=level.getEntity(Wayfarer.stableId(level,ticket.id));
            if(person.visit!=null){
                if(origin!=ticket.market||current==null||person.visit.waiting()!=current)return;
                actor=person.board(this,trip,level.getDayTime());
                if(actor==null)return;
                path=GuestWalk.embark(-at.u(actor.getX(),actor.getZ()),at.v(actor.getX(),actor.getZ()));
                book.setDirty();
            }else{
                if(current!=null||!person.offer(this,trip.id,origin,ticket.other(origin),trip.stage==ShipRecord.Stage.SIGNED,
                        level.getDayTime(),GuestPresence.VISIT))return;
                path=new GuestWalk();
            }
            owner=person;
        }
        if(path.ended())return;
        if(owner==null){
            var visitor=VoyageBook.get(level).guest(origin);
            if(visitor==null||trip.free()||!visitor.recover(this,trip)){
                path=null;return;
            }
            owner=visitor;
        }
        var ticket=owner.route;
        int side=mirror(),destination=ticket.other(origin);
        path.berth(destination);
        boolean route=passage(trip)&&trip.course.from()==origin;
        boolean here=trip.docked()&&trip.port()==origin;
        boolean there=trip.docked()&&trip.port()==destination;
        if(here&&origin==ticket.market&&(!route||trip.stage!=ShipRecord.Stage.SIGNED))path.withdraw();
        if(trip.onDuty()&&route&&path.aboard()&&!owner.sailing()&&
                owner.cast(this,trip.id,trip.run,origin,destination,true))VoyageBook.get(level).setDirty();
        if(there&&path.aboard()&&owner.land(this,destination,level.getDayTime(),
                Math.max(0,level.getDayTime()/24000L),ship.mooring()))VoyageBook.get(level).setDirty();
        boolean ashore=path.phase()==GuestWalk.Phase.MISSED||path.phase()==GuestWalk.Phase.LANDED||
                path.phase()==GuestWalk.Phase.LEAVE&&path.u()>4;
        boolean missed=!here&&path.phase()==GuestWalk.Phase.BOARD&&!path.aboard();
        if(!trip.docked()&&!route&&!there&&ashore&&Math.abs(path.u())<5.5){dismiss();path=null;return;}
        var f=ashore||missed?pier(path.outbound()?destination:origin):ship.frame();
        if((ashore||missed)&&ship.distanceToSqr(f.x(),67,f.z())>36*36){dismiss();return;}
        boolean gate=here&&(path.phase()==GuestWalk.Phase.BOARD||origin==ticket.market)&&
                clear(level,pier(origin),-side,1)||there&&(path.phase()==GuestWalk.Phase.LEAVE||
                path.phase()==GuestWalk.Phase.DECK)&&clear(level,pier(destination),side,-side);
        if(!present()&&!path.aboard()&&!gate)return;
        path.clear();
        for(int i=0;!ashore&&!missed&&i<(trip.training()?5:4);i++)path.avoid(side*u[i],v[i]);
        boolean reserve=false,waiting=false;
        for(var p:NearbyPlayers.around(level,f.x(),f.z())){
            if(p.isSpectator()||!p.isAlive()||Math.abs(p.getY()-67)>2.5)continue;
            double a=f.u(p.getX(),p.getZ()),b=f.v(p.getX(),p.getZ());
            if(Math.abs(a)>17||Math.abs(b)>14)continue;
            if(here&&origin==ticket.home&&Math.abs(a)<10)reserve=true;
            // Let the first frost-bound visitor see him on the pier while
            // the opening chunks arrive. The gangway stays clear for early boarding.
            if(here&&origin==4&&trip.run==0&&path.u()<=-12.7&&
                    p.getPersistentData().getBoolean(FirstStop.FROST.seen())&&
                    p.getStats().getValue(net.minecraft.stats.Stats.CUSTOM.get(net.minecraft.stats.Stats.PLAY_TIME))<120)
                waiting=true;
            path.avoid(side*a,b);
        }
        if(!present()&&!path.room())return;
        path.lookOut(trip.crew.alarm(),side);
        path.tick(here,there,!route&&!there&&!here,gate,reserve,waiting||present()&&actor.busy(),level.isRaining(),
                trip.onDuty()&&trip.remaining()<60,trip.escort.side()*side);
        if(path.ended()){dismiss();return;}
        double x=f.wx(side*path.u(),path.v()),z=f.wz(side*path.u(),path.v());
        var pos=BlockPos.containing(x,path.y(),z);
        if(!level.isPositionEntityTicking(pos)){
            if(present())actor.discard();
            actor=null;return;
        }
        float heading=ashore||missed?SailingLane.berth(landing).yaw():ship.getYRot();
        // BOARD/LEAVE can overlap the hull while the passenger is still
        // walking a fixed ramp. Only the DECK phase follows a moving ship.
        Windship aboard=path.phase()==GuestWalk.Phase.DECK?ship:null;
        if(!present()){
            if(level.getEntity(Wayfarer.stableId(level,ticket.id))!=null)return;
            var w=Wayfarer.create(level,Wayfarer.Role.TRAVELLER,origin==ticket.home?ticket.id:ticket.back);
            // The dialogue variant changes. The person and UUID do not.
            if(origin==ticket.market)w.setUUID(Wayfarer.stableId(level,ticket.id));
            w.setNoAi(true);w.setNoGravity(true);w.noPhysics=true;w.setInvulnerable(true);
            w.moveTo(x,path.y(),z,heading+side*(float)path.yaw,0);
            if(aboard!=null)w.deckFoot(aboard,side*path.u(),path.v());
            if(!level.addFreshEntity(w))return;
            actor=w;
        }else actor.deckFoot(aboard,side*path.u(),path.v());
        put(actor,f,heading);
        if(!actor.busy()&&path.beyondGate(origin)&&owner.handOver(this,actor,origin==ticket.market)){
            path=null;actor=null;owner=null;
            VoyageBook.get(level).setDirty();
        }else if(remember(trip))VoyageBook.get(level).setDirty();
    }
}
