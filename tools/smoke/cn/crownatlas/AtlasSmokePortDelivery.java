package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Continues the real Twinmast sale. Follow the same foreman, pass
 * him on the spare stair file and wait beside the blue smoking stall.
 * No repositioning, clock, cargo, movement speed or activity overrides. */
final class AtlasSmokePortDelivery {
    private static final HarbourPlan H=HarbourPlan.ALL[7];
    private static final String JOB="harbour/7";
    private static final BlockPos SMOKER=new BlockPos(H.x(-24,141),67,H.z(-24,141));
    private static final Vec3 DESK=new Vec3(H.x(-24,142)+.5,67,H.z(-24,142)+.5);
    private static final String[] SHOTS={"salt_hands","salt_stair","salt_smoker"};
    private static final double[][] ROAD={
            {-25.4,198.95},{-25.4,184.2},{-28,184.2},{-28,170.4},
            {1.42,170.4},{1.92,146.8},{1.92,145.65},{-21.7,145.65},{-21.7,143.1}};
    private Wayfarer foreman;
    private Vec3 last,feet;
    private double carriedDistance,walked;
    private int ticks;
    private boolean tread;
    private volatile UUID id;
    private int body;
    private volatile long serial;
    private volatile int held,placing,released;
    private volatile int shots;
    private int frames,index,aligned;
    private boolean taking;
    long serial(){return serial;}
    private static boolean blue(int mark){
        return Freight.kind(mark,0)==Freight.Good.SALT&&Freight.cord(mark,0)==Freight.Cord.BLUE&&
                Freight.kind(mark,1)==null;
    }
    void sample(ServerPlayer p){
        var level=p.serverLevel();
        var book=VoyageBook.get(level);
        var lot=HarbourGoods.pending(level,7);
        if(foreman==null){
            UUID expected=Wayfarer.stableId(level,JOB);
            check(level.getEntity(expected) instanceof Wayfarer,"no salt buyer after sale");
            foreman=(Wayfarer)level.getEntity(expected);
            check(lot!=null&&lot.serial()>0&&p.distanceToSqr(foreman)<25,"no delivery at counter");
            serial=lot.serial();body=foreman.getId();
            last=foreman.position();feet=p.position();
            log("PORT_DELIVERY_BEGIN serial="+serial+" buyer="+body+" at="+last+" player="+feet);
            id=expected;
        }
        var w=foreman;
        var pos=w.position();
        check(++ticks<3000,"salt delivery timeout "+pos+" viewer="+p.position()+" held="+held);
        check(level.getEntity(id)==w&&w.getId()==body&&JOB.equals(w.identity())&&w.isAlive()&&
                w.role()==Wayfarer.Role.FOREMAN&&!w.noPhysics&&!w.isPassenger()&&!w.isNoAi(),"foreman changed");
        check(!book.locked()&&book.coins(p.getUUID())==16&&book.contract(p.getUUID())==null&&
                book.market().pack(p.getUUID()).isEmpty()&&book.onFoot(p.getUUID())==0,"buyer charged or returned salt");
        double step=pos.subtract(last).horizontalDistance();
        double playerStep=p.position().subtract(feet).horizontalDistance();
        check(step<.18&&abs(pos.y-last.y)<.61&&pos.y>=65.94&&pos.y<=67.06&&!w.isInWaterOrBubble()&&
                !level.getBlockCollisions(w,w.getBoundingBox().deflate(.02)).iterator().hasNext(),
                "salt crossed collision or jumped "+last+" -> "+pos);
        check(playerStep<.92&&abs(feet.y-p.getY())<.61&&p.getY()>=65.94&&p.getY()<=67.06&&
                !p.isInWaterOrBubble()&&!p.isPassenger()&&!p.getAbilities().flying&&
                p.distanceToSqr(w)>.72*.72&&p.distanceToSqr(w)<23*23,"lost pursuit "+p.position()+" carrier="+pos);
        feet=p.position();last=pos;walked+=playerStep;
        if(lot!=null){
            check(released==0&&lot.serial()==serial&&lot.good()==Freight.Good.SALT&&
                    lot.cord()==Freight.Cord.BLUE,"wrong, repeated or replaced lot");
            if(held>0||w.shoreBundle()!=0){
                check(blue(w.shoreBundle())&&w.hauling()&&w.getMainHandItem().isEmpty(),"lost blue salt");
                if(++held==1)log("PORT_DELIVERY_LIFT tick="+ticks+" at="+pos+" code="+w.shoreBundle());
                carriedDistance+=step;
                if(!tread&&pos.y==66.5&&w.onGround()){
                    var stair=new BlockPos(w.getBlockX(),66,H.z(-1,150));
                    var state=level.getBlockState(stair);
                    if(state.is(Blocks.SPRUCE_STAIRS))for(var box:state.getCollisionShape(level,stair).toAabbs()){
                        if(box.maxY==.5&&box.move(stair.getX(),66,stair.getZ()).intersects(
                                w.getBoundingBox().move(0,-.01,0))){
                            tread=true;log("PORT_DELIVERY_STAIR tick="+ticks+" at="+pos+" step="+stair);
                            break;
                        }
                    }
                }
                if(w.activity()==Wayfarer.Activity.WORK&&w.onGround()&&pos.distanceToSqr(DESK)<.25&&
                        level.getBlockState(SMOKER).is(Blocks.SMOKER))placing++;
            }
        }else{
            check(held>0&&tread&&placing>=30&&!w.hauling()&&w.shoreBundle()==0&&
                    level.getBlockState(SMOKER).is(Blocks.SMOKER),"premature receipt or lost smoker");
            if(++released==1){
                check(w.onGround()&&pos.distanceToSqr(DESK)<.25&&w.activity()==Wayfarer.Activity.WORK,
                        "receipt away from smoker "+pos);
                log("PORT_DELIVERY_RELEASE serial="+serial+" tick="+ticks+" at="+pos+" placing="+placing);
            }
        }
        if(ticks%160==1)log("PORT_DELIVERY_WALK tick="+ticks+" buyer="+pos+" player="+feet+
                " action="+w.activity()+" mark="+w.shoreBundle()+" carried="+carriedDistance);
    }

    private static boolean look(Minecraft mc,double x,double y,double z){
        var p=mc.player;
        float dir=(float)toDegrees(atan2(p.getX()-x,z-p.getZ()));
        float yaw=Mth.approachDegrees(p.getYRot(),dir,22);
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(p.getEyeY()-y,hypot(x-p.getX(),z-p.getZ()))));
        return abs(Mth.wrapDegrees(dir-yaw))<3;
    }
    boolean client(Minecraft mc,BiPredicate<Minecraft,String> photo){
        mc.options.keyUp.setDown(false);
        mc.options.hideGui=true;
        check(++frames<3000,"salt camera timeout next="+index+" shots="+shots);
        if(id==null||mc.level==null||mc.player==null||mc.screen!=null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        var e=mc.level.getEntity(body);
        check(e instanceof Wayfarer&&e.getUUID().equals(id)&&e.isAlive(),"client lost buyer");
        var w=(Wayfarer)e;
        double u=(w.getX()-H.x-.5)*H.ux,v=(w.getZ()-H.z-.5)*H.vz;
        while(index<ROAD.length){
            var next=ROAD[index];
            double x=H.x+.5+next[0]*H.ux,z=H.z+.5+next[1]*H.vz;
            if(hypot(x-p.getX(),z-p.getZ())>.35)break;
            index++;
        }
        // Let him through first. From the T-head walk ahead on the other
        // side, keeping both the half-step and the final hand-off in view.
        boolean move=switch(index){
            case 0 -> true;
            case 1,2,3 -> held>0&&p.distanceToSqr(w)>4.15*4.15;
            case 4 -> u>-5.5||p.distanceToSqr(w)>4.15*4.15;
            case 5 -> true;
            case 6,7,8 -> shots>=2;
            default -> false;
        };
        boolean snap=switch(shots){
            case 0 -> index>0&&held>=17&&v<=201.5&&p.distanceToSqr(w)<36;
            case 1 -> index>=6&&v<=150.85&&v>=149;
            case 2 -> index==ROAD.length&&placing>=6&&released==0;
            default -> false;
        };
        if(!taking&&!snap&&move){
            aligned=0;
            var next=ROAD[index];
            double x=H.x+.5+next[0]*H.ux,z=H.z+.5+next[1]*H.vz;
            if(look(mc,x,p.getEyeY()-.07*hypot(x-p.getX(),z-p.getZ()),z))mc.options.keyUp.setDown(true);
        }else{
            boolean still=look(mc,w.getX(),w.getY()+1.02,w.getZ()-(shots==2?.34:0));
            if(!still||!p.onGround())aligned=0;
            else aligned++;
            if(!taking&&snap&&aligned>=4&&blue(w.shoreBundle())&&p.hasLineOfSight(w)){
                taking=true;
                log("PORT_DELIVERY_FRAME "+SHOTS[shots]+" at="+w.position()+" player="+p.position());
            }
            if(taking&&photo.test(mc,SHOTS[shots])){taking=false;shots++;aligned=0;}
        }
        return shots==3&&released>=12&&w.shoreBundle()==0&&p.onGround();
    }
    int verify(ServerPlayer p,int photosAdded){
        check(id!=null&&p.serverLevel().getEntity(id)==foreman&&held>600&&tread&&placing>=30&&released>=12&&
                carriedDistance>76&&walked>79&&shots==3&&photosAdded==shots&&p.onGround()&&
                p.hasLineOfSight(foreman)&&p.distanceToSqr(foreman)<40&&foreman.shoreBundle()==0&&
                HarbourGoods.pending(p.serverLevel(),7)==null&&VoyageBook.get(p.serverLevel()).coins(p.getUUID())==16,
                "incomplete salt delivery "+carriedDistance+"/"+walked+" shots="+shots+" added="+photosAdded);
        log("PORT_DELIVERY_END serial="+serial+" buyer="+body+" ticks="+ticks+" held="+held+
                " carried="+carriedDistance+" walked="+walked+" sameBody=true stair=true smoker=true silver=16 shots="+shots);
        return shots;
    }
}
