package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Only guest_round or sailmaker_round, after all arrival and exchange checks. Advance the
 * calendar, never the actor, the player or the course. The same passenger
 * must wait for a signed sailing, then walk back out on cancellation. */
final class AtlasSmokeChandlerReturn {
    private final GuestRoute route;
    private final HarbourPlan H;
    private final double[][] ROUTE;
    private boolean pastDoor;

    AtlasSmokeChandlerReturn(){this(GuestRoute.CHANDLER);}
    AtlasSmokeChandlerReturn(GuestRoute route){
        this.route=route;H=HarbourPlan.ALL[route.market];
        ROUTE=route==GuestRoute.CHANDLER
                ?new double[][]{{18,145},{13,147},{1,147},{1,168},{-26,168},{-26,190},{-26.5,199.40},{-14,199.40}}
                :new double[][]{{-20,145},{-11,147},{1,147},{1,168},{-26,168},{-26,190},{-26.5,199.40},{-14,199.40}};
    }
    private static final String[] SHOTS={"guest_homebound","guest_waiting","guest_canceled"};
    private volatile UUID id;
    private UUID vessel;
    private Wayfarer guest;
    private long money;
    private Vec3 at,past;
    private int ticks,frames,base,index,still,stood,ashore;
    private double metres;
    private boolean stair,entered,exited,taking;
    private volatile boolean tomorrow,returning,waiting,signed,aboard,refunded,missed;
    private volatile int views;

    boolean active(){return id!=null;}
    void start(ServerPlayer p,Wayfarer body,int photos,UUID hull){
        var book=VoyageBook.get(p.serverLevel());
        check(body!=null&&route.shop.equals(body.identity())&&book.guest(route.home).visit.way.node()==0&&
                book.find(hull)!=null&&book.find(hull).free(),"invalid return fixture");
        at=body.position();past=p.position();money=book.coins(p.getUUID());
        guest=body;base=photos;vessel=hull;id=body.getUUID();
        log("GUEST_ROUND_START shop="+at+" coins="+money+" guest="+id+" hull="+vessel);
    }
    private Vec3 goal(int step){
        var a=ROUTE[step];
        return new Vec3(H.x+.5+H.ux*a[0],a[1]<150?67:66,H.z+.5+H.vz*a[1]);
    }
    private static void order(ServerPlayer p,Windship ship,ShipRecord trip,SailOrder cmd){
        long rev=trip.revision;
        Voyages.order(p,ship,cmd,rev,false);
        check(trip.revision==rev+1,"could not "+cmd+" at "+p.position());
    }
    void sample(ServerPlayer p){
        var level=p.serverLevel();var book=VoyageBook.get(level);
        check(++ticks<3500&&level.getEntity(id)==guest&&GuestProbe.guest(guest)&&guest.isAlive()&&
                !guest.isPassenger()&&book.guest(route.home)!=null&&book.guest(route.home).city()==route.market&&!book.guest(route.home).sailing()&&
                book.coins(p.getUUID())==money-(signed&&!refunded?VoyageBook.FARE:0),
                "identity, visit or wallet changed");
        var trip=book.find(vessel);
        check(trip!=null&&trip.docked()&&trip.port()==route.market&&trip.course.to()==route.home&&
                level.getEntity(vessel) instanceof Windship,"lost home service");
        var ship=(Windship)level.getEntity(vessel);
        var pos=guest.position();double stride=pos.subtract(at).horizontalDistance();
        check(stride<.18&&abs(pos.y-at.y)<.601&&pos.y>=65.94&&pos.y<=67.06&&
                !guest.isInWaterOrBubble()&&!level.getBlockCollisions(guest,guest.getBoundingBox().deflate(.02)).iterator().hasNext(),
                "return obstacle or jump "+at+" -> "+pos);
        check(!p.isInWaterOrBubble()&&p.position().subtract(past).horizontalDistance()<.9&&
                abs(p.getY()-past.y)<.61&&p.distanceToSqr(guest)<26*26&&p.distanceToSqr(guest)>.7*.7,
                "bad return pursuit "+p.position()+" visitor="+pos);
        at=pos;past=p.position();metres+=stride;
        if(ticks%20==1){
            int n=0;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer other&&GuestProbe.guest(other))n++;
            check(n==1,"duplicate passenger on return");
        }
        var local=book.guest(route.home).visit;
        if(!tomorrow){
            check(route.shop.equals(guest.identity())&&local!=null&&local.way.node()==0&&
                    !ChandlerWay.due(level.getDayTime(),book.guest(route.home).arrivedTick()),"walked off early");
            if(p.distanceToSqr(goal(0))<1.1&&p.onGround()){
                long date=level.getDayTime();
                level.setDayTime(date+GuestPresence.VISIT);
                tomorrow=true;
                log("GUEST_CALENDAR only=true from="+date+" to="+level.getDayTime());
            }
        }else if(!signed){
            check(local!=null&&!ship.aboard(guest)&&!trip.crew.guest.seated()&&trip.free(),"unsigned boarding");
            if(route.pier.equals(guest.identity()))returning=true;
            // Descending, the heel can still touch the low tread after
            // the centre of the traveller has crossed into the next block.
            if(!stair&&guest.getY()==66.5&&guest.onGround()){
                var tread=new net.minecraft.core.BlockPos(guest.getBlockX(),66,H.z(1,150));
                var state=level.getBlockState(tread);
                if(state.is(net.minecraft.world.level.block.Blocks.SPRUCE_STAIRS))
                    for(var box:state.getCollisionShape(level,tread).toAabbs())
                        if(box.maxY==.5&&box.move(tread.getX(),66,tread.getZ()).intersects(
                                guest.getBoundingBox().move(0,-.01,0))){
                            stair=true;
                            log("GUEST_LOWER_TREAD at="+pos+" support="+tread);
                            break;
                        }
            }
            if(local.waiting()==guest){
                check(stair&&returning&&metres>100,"return shortcut "+pos+" stair="+stair+
                        " homeward="+returning+" metres="+metres);
                waiting=true;stood++;
                if(stood>35&&views>=2&&ship.aboard(p)&&p.onGround()&&p.distanceToSqr(goal(7).add(0,1,0))<1){
                    order(p,ship,trip,SailOrder.PASSAGE);
                    check(book.coins(p.getUUID())==money-VoyageBook.FARE,"unpaid booking");
                    signed=true;log("GUEST_BOARD_ORDER at="+pos+" waited="+stood+" viewer="+p.position());
                }
            }
        }else{
            var f=ship.frame();
            double u=f.u(pos.x,pos.z);
            if(abs(u-5)<.35){
                check(ship.mooring(),"boat moved under gangway");
                if(refunded)exited=true;else entered=true;
            }
            if(!refunded&&trip.crew.guest.seated()&&ship.aboard(guest)&&u<=3.02){
                check(entered&&local==null&&route.back.equals(guest.identity()),"wrong return seat");
                aboard=true;
                order(p,ship,trip,SailOrder.CANCEL);
                check(book.coins(p.getUUID())==money&&trip.free(),"refund or berth lost");
                refunded=true;log("GUEST_REFUND whileAboard=true coins="+money+" feet="+pos);
            }else if(refunded&&local!=null){
                check(exited&&route.bank.equals(guest.identity())&&!trip.crew.guest.seated()&&
                        !ship.aboard(guest)&&trip.free(),"did not walk off the canceled sailing");
                if(u>12&&abs(pos.y-66)<.01&&++ashore>=45)missed=true;
            }
        }
        if(ticks%175==1)log("GUEST_ROUND_WALK tick="+ticks+" at="+pos+" visitor="+guest.identity()+
                " goal="+(local==null?-1:local.way.leg())+" viewer="+p.position()+" metres="+metres);
    }
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        check(++frames<3650,"return camera timeout "+index+" views="+views);
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        var p=mc.player;Wayfarer w=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer a&&a.getUUID().equals(id))w=a;
        check(w!=null&&ShipGuest.is(w.identity()),"missing return visitor");
        double u=(w.getX()-H.x-.5)*H.ux,v=(w.getZ()-H.z-.5)*H.vz;
        while(index<ROUTE.length&&goal(index).subtract(p.position()).horizontalDistance()<.45)index++;
        if(returning&&(route==GuestRoute.CHANDLER?u<14:u> -12))pastDoor=true;
        boolean snap=switch(views){
            case 0 -> pastDoor&&v>145;
            case 1 -> waiting&&index>=7;
            case 2 -> missed;
            default -> false;
        };
        boolean walk=index<ROUTE.length&&(index==0||waiting||pastDoor&&p.distanceToSqr(w)>4.5*4.5);
        Vec3 aim=walk&&!snap&&!taking?goal(index):w.position();
        Vec3 d=aim.subtract(p.position());float yaw=(float)toDegrees(atan2(-d.x,d.z));
        float facing=Mth.approachDegrees(p.getYRot(),yaw,16);
        p.setYRot(facing);p.setYHeadRot(facing);
        p.setXRot((float)toDegrees(atan2(.55+p.getY()-aim.y,max(2,d.horizontalDistance()))));
        if(snap||taking){
            if(!taking&&(!p.onGround()||abs(Mth.wrapDegrees(facing-yaw))>3)){still=0;return false;}
            if(!taking&&++still<5)return false;
            taking=true;
            if(photo.test(mc,SHOTS[views])){views++;taking=false;still=0;}
        }else if(walk&&abs(Mth.wrapDegrees(facing-yaw))<4)mc.options.keyUp.setDown(true);
        return views==SHOTS.length&&p.onGround();
    }
    int verify(ServerPlayer p,int photos){
        check(tomorrow&&returning&&stair&&waiting&&signed&&entered&&aboard&&refunded&&exited&&missed&&
                views==SHOTS.length&&photos==base+views&&p.onGround()&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==money,"incomplete return observation");
        log("GUEST_ROUND_END sameBody=true metres="+metres+" ticks="+ticks+" booked=true canceled=true"+
                " coins="+money+" photos="+photos+" guest="+guest.position()+" player="+p.position());
        return photos;
    }
}
