package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Runs only after guest_landing has met every one of its original checks.
 * The local player follows the visitor using normal forward movement. */
final class AtlasSmokeChandler {
    private final HarbourPlan H;
    private final GuestRoute route;
    private final int[][] STEPS;
    AtlasSmokeChandler(GuestRoute route){
        this.route=route;
        H=HarbourPlan.ALL[route.market];
        STEPS=route==GuestRoute.CHANDLER
                ?new int[][]{{-26,190},{-26,168},{1,168},{1,147},{13,147},{22,146},{22,139},{20,139},{22,139}}
                :new int[][]{{-25,190},{-26,186},{-26,168},{1,168},{1,147},{-21,146},{-24,141},{-22,141},{-24,141}};
    }
    private volatile boolean release;
    private boolean clear,resumed;
    private int blocked;
    private int clearTick,firstStep=-1,resumeTicks=-1;
    private Vec3 hold;
    private static final String[] VIEWS={"guest_walk","guest_steps","guest_counter","guest_exchange"};
    private volatile UUID id;
    private volatile int settled;
    private Wayfarer guest;
    private int startingPhotos,ticks,index,views,frames,still;
    private boolean taking,stair,counter,rainproof;
    private long purse;
    private double metres,maxStride;
    private Vec3 last,foot;

    boolean active(){return id!=null;}
    void start(ServerPlayer p,Wayfarer woman,int photos){
        var book=VoyageBook.get(p.serverLevel());
        check(woman!=null&&route.bank.equals(woman.identity())&&book.guest(route.home).visit!=null&&
                !woman.isRemoved()&&woman.getUUID().equals(Wayfarer.stableId(p.serverLevel(),route.id)),
                "no physical gangway hand-off");
        guest=woman;purse=book.coins(p.getUUID());startingPhotos=photos;
        last=woman.position();foot=p.position();id=woman.getUUID();
        log("GUEST_MARKET_BEGIN id="+id+" at="+last+" viewer="+foot+" coins="+purse);
    }
    void sample(ServerPlayer p){
        var level=p.serverLevel();
        var book=VoyageBook.get(level);
        var w=guest;
        check(++ticks<3000,"visit timeout at "+w.position()+" viewer="+p.position());
        check(level.getEntity(id)==w&&w.isAlive()&&!w.isPassenger()&&!w.isNoGravity()&&
                !w.noPhysics&&!w.isNoAi()&&GuestProbe.guest(w)&&
                book.guest(route.home)!=null&&book.guest(route.home).city()==route.market&&!book.guest(route.home).sailing()&&book.guest(route.home).visit!=null&&
                book.coins(p.getUUID())==purse&&!book.assigned(p),"lost passenger, authority or wages");
        var way=book.guest(route.home).visit.way;
        check((way.node()<=ChandlerWay.COUNTER?route.shop:route.bank).equals(w.identity()),
                "shop dialogue before counter or lost shore voice");
        Vec3 pos=w.position();
        double stride=pos.subtract(last).horizontalDistance();
        maxStride=max(maxStride,stride);
        check(stride<.18&&abs(pos.y-last.y)<.601&&pos.y>=65.94&&pos.y<=67.06&&
                !w.isInWaterOrBubble()&&!level.getBlockCollisions(w,w.getBoundingBox().deflate(.02)).iterator().hasNext(),
                "guest entered fixture or skipped step "+last+" -> "+pos);
        check(p.position().subtract(foot).horizontalDistance()<.9&&abs(p.getY()-foot.y)<.61&&
                p.getY()>=65.94&&p.getY()<=67.06&&!p.isInWaterOrBubble()&&
                p.distanceToSqr(w)<24*24&&p.distanceToSqr(w)>.7*.7,"lost foot pursuit "+p.position()+" guest="+pos);
        last=pos;foot=p.position();metres+=stride;
        var door=ChandlerWay.centre(route,1);
        if(!release){
            if(way.leg()==1&&way.node()==2&&p.distanceToSqr(door)<.39&&
                    w.distanceToSqr(p)<2.5*2.5&&w.activity()==Wayfarer.Activity.IDLE&&stride<.003){
                if(++blocked==18){
                    hold=pos;release=true;
                    log("GUEST_YIELD tick="+ticks+" waited="+blocked+" actor="+pos+" observer="+foot);
                }
            }else blocked=0;
        }else if(!clear&&p.distanceToSqr(door)>1.23){
            clear=true;clearTick=ticks;
            log("GUEST_CLEAR tick="+clearTick+" actor="+pos+" observer="+foot);
        }
        if(clear&&!resumed){
            int after=ticks-clearTick;
            check(way.node()==2&&way.leg()==1&&H.vz*(pos.z-hold.z)<=.03,
                    "backtracked after player stepped aside at "+pos);
            boolean forward=w.activity()==Wayfarer.Activity.WALK&&stride>.025;
            if(firstStep<0&&forward&&H.vz*(pos.z-hold.z)<-.02)firstStep=after;
            check(firstStep>=0||after<4,"no forward step within four ticks after clearance");
            if(forward&&H.vz*(pos.z-hold.z)<-.45){
                resumed=true;resumeTicks=after;
                log("GUEST_RESUMED tick="+ticks+" firstStep="+firstStep+" resumedIn="+resumeTicks+
                        " actor="+pos+" observer="+foot);
            }
            check(resumed||after<12,"did not walk 0.45 m within twelve ticks after clearance");
        }
        if(route==GuestRoute.SAILMAKER){
            var foreman=level.getEntity(Wayfarer.stableId(level,"harbour/5"));
            if(foreman!=null)check(!foreman.getBoundingBox().intersects(w.getBoundingBox()),"overlapped North Cape foreman");
        }
        if(ticks%10==1){
            int people=0;
            for(var e:level.getAllEntities())if(e instanceof Wayfarer other&&GuestProbe.guest(other)){
                check(other==w,"duplicate chandler "+other.getUUID());people++;
            }
            check(people==1,"missing single guest");
            var restored=GuestPresence.read(book.guest(route.home).write(),route);
            check(restored!=null&&restored.visit!=null&&restored.visit.way.write().equals(way.write()),
                    "visitor cannot be saved "+way.write());
        }
        int v=H.v(w.getBlockX(),w.getBlockZ());
        if(v==150&&pos.y==66.5)stair=true;
        if(way.node()==ChandlerWay.COUNTER&&way.pause()>0)counter=true;
        if(way.node()==ChandlerWay.SHOP&&way.near(pos)){
            boolean sky=level.canSeeSky(w.blockPosition().above());
            check(w.onGround()&&!sky,"missing roof or floor at "+pos+" sky="+sky+" grounded="+
                    w.onGround()+" dy="+w.getDeltaMovement().y);
            if(route==GuestRoute.SAILMAKER){
                var mat=new net.minecraft.core.BlockPos(H.x(-27,142),68,H.z(-27,142));
                check(level.getBlockState(mat).is(net.minecraft.world.level.block.Blocks.WHITE_CARPET)&&
                        w.activity()==Wayfarer.Activity.WORK,"not inspecting the white canvas");
            }
            rainproof=true;settled++;
        }
        if(ticks%150==1)log("GUEST_MARKET_WALK tick="+ticks+" at="+pos+" goal="+way.leg()+
                " activity="+w.activity()+" viewer="+foot+" metres="+metres);
    }
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        check(++frames<3200,"market camera timeout "+views);
        if(mc.player==null||mc.level==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        Wayfarer w=null;
        for(var e:mc.level.entitiesForRendering())if(e instanceof Wayfarer a&&a.getUUID().equals(id))w=a;
        check(w!=null&&(route.bank.equals(w.identity())||route.shop.equals(w.identity())),
                "client lost local visitor");
        double u=(w.getX()-H.x-.5)*H.ux,v=(w.getZ()-H.z-.5)*H.vz;
        boolean frame=switch(views){
            case 0 -> v<185;
            case 1 -> u>0&&v<153;
            case 2 -> route==GuestRoute.CHANDLER?u>27.45&&v<143.5:u< -26.48&&v<144.55;
            case 3 -> settled>22&&index==STEPS.length;
            default -> false;
        };
        while(index<STEPS.length){
            var next=STEPS[index];
            double x=H.x(next[0],next[1])+.5,z=H.z(next[0],next[1])+.5;
            if(hypot(x-p.getX(),z-p.getZ())>.48)break;
            index++;
        }
        boolean follow=index<STEPS.length&&switch(index){
            case 6 -> true;
            case 7 -> release;
            case 8 -> settled>0;
            default -> p.distanceToSqr(w)>4.4*4.4;
        };
        Vec3 target=w.position();
        if(follow&&!taking&&!frame){
            var next=STEPS[index];
            target=new Vec3(H.x(next[0],next[1])+.5,p.getY(),H.z(next[0],next[1])+.5);
        }
        Vec3 d=target.subtract(p.position());
        float yaw=(float)toDegrees(atan2(-d.x,d.z));
        float facing=Mth.approachDegrees(p.getYRot(),yaw,18);
        p.setYRot(facing);p.setYHeadRot(facing);
        p.setXRot((float)toDegrees(atan2(.51+p.getY()-target.y,max(2,d.horizontalDistance()))));
        if(taking||frame){
            if(!taking&&(!p.onGround()||abs(Mth.wrapDegrees(facing-yaw))>3)){still=0;return false;}
            if(!taking&&++still<5)return false;
            taking=true;
            if(photo.test(mc,VIEWS[views])){views++;taking=false;still=0;}
        }else if(follow&&abs(Mth.wrapDegrees(facing-yaw))<5)mc.options.keyUp.setDown(true);
        return views==VIEWS.length&&settled>=126&&p.onGround();
    }
    int verify(ServerPlayer p,int photos){
        log("GUEST_MARKET_END ticks="+ticks+" metres="+metres+" maxStride="+maxStride+
                " stairs="+stair+" counter="+counter+" shelter="+rainproof+" seen="+settled+
                " at="+guest.position()+" viewer="+p.position()+" coins="+purse+" photos="+photos);
        check(release&&clear&&resumed&&blocked>=18&&firstStep>=0&&firstStep<=4&&resumeTicks<=12,
                "incomplete pedestrian yield or slow restart");
        check(photos==startingPhotos+VIEWS.length&&route.shop.equals(guest.identity())&&
                settled>=126&&ticks>500&&metres>96&&
                stair&&counter&&rainproof&&p.onGround()&&p.hasLineOfSight(guest)&&p.distanceToSqr(guest)<30,
                "incomplete local visit");
        return photos;
    }
}
