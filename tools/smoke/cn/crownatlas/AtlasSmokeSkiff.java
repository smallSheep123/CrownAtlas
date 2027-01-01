package cn.crownatlas;

import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.FerryTrail.*;
import static java.lang.Math.*;

/** Walk from the default spawn and borrow at both real posts. No boat
 * fixture, forced boarding, time change, hull writes or server steering. */
final class AtlasSmokeSkiff implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_skiff_trail","regional_skiff_west",
            "regional_skiff_arch","regional_skiff_east","regional_skiff_return","regional_skiff_home");
    @Override public List<String> frames(){return SHOTS;}

    private final BridgeSkiff[] rides=new BridgeSkiff[2];
    private Vec3 previous;
    private int strokes;
    private double distance;
    private volatile int mounted,landed,crossed;

    AtlasSmokeSkiff(ServerPlayer p){
        previous=p.position();
        check(p.getInventory().isEmpty()&&VoyageBook.get(p.serverLevel()).coins(p.getUUID())==6,"wrong start");
    }
    @Override public void sample(ServerPlayer p){
        var level=p.serverLevel();
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                p.isAlive()&&!p.isInWall()&&!p.isUnderWater()&&p.getInventory().isEmpty()&&
                VoyageBook.get(level).coins(p.getUUID())==6,"unsafe river trip "+p.position());
        var at=p.position();
        double moved=at.subtract(previous).horizontalDistance();
        if(p.getVehicle() instanceof BridgeSkiff boat){
            check(boat.getFirstPassenger()==p&&boat.getPassengers().size()==1&&!boat.shouldBeSaved()&&
                    boat.getPickResult().isEmpty(),"invalid loan");
            if(landed==mounted){
                check(mounted<2&&moved<=3.25,"wrong embarkation");
                var d=mounted==0?WEST:EAST;
                check(FerryCharter.protects(level,d.post(),List.of())&&
                        FerryCharter.protects(level,d.placard(),List.of())&&
                        FerryCharter.protects(level,d.berth().below(),List.of())&&
                        !FerryCharter.protects(level,d.berth().offset(0,-1,4),List.of()),
                        "missing ferry signature, landing or river boundary at "+d.post());
                log("SKIFF_CHARTER post="+d.post()+" deck=true berth=true outside=false");
                check(boat.position().distanceToSqr(Vec3.atBottomCenterOf(d.berth()))<.8,"wrong berth");
                rides[mounted++]=boat;
                log("SKIFF_BOARD leg="+mounted+" at="+at+" id="+boat.getId());
            }else{
                check(boat==rides[mounted-1]&&moved<2,"jump or boat replacement "+at);
                distance+=moved;
            }
            if(boat.getPaddleState(0)&&boat.getPaddleState(1))strokes++;
            if(crossed<mounted&&abs(at.z-.5)<1.1&&abs(at.x-245.5)<4&&at.y<65){
                crossed++;
                log("SKIFF_ARCH leg="+mounted+" at="+at+" metres="+distance);
            }
        }else if(mounted>landed){
            var d=mounted==1?EAST:WEST;
            check(crossed==mounted&&!p.isPassenger()&&moved<2.1&&d.board(p.getBlockX(),p.getBlockZ())&&
                    abs(p.getY()-64.5)<.1&&!p.isInWater(),"missed jetty at "+at);
            log("SKIFF_LAND leg="+mounted+" at="+at+" dry=true");
            landed++;
        }else check(moved<1.5&&!p.isPassenger(),"unexpected travel "+at);
        previous=at;
    }
    @Override public void verify(ServerPlayer p){
        check(mounted==2&&landed==2&&crossed==2&&strokes>600&&distance>296&&distance<420&&
                p.onGround()&&!p.isInWater()&&!p.isPassenger()&&p.getInventory().isEmpty()&&
                VoyageBook.get(p.serverLevel()).coins(p.getUUID())==6,"incomplete crossing");
        for(var boat:rides){
            check(boat.isRemoved()&&p.serverLevel().getEntity(boat.getUUID())==null,"loan not returned");
            check(p.serverLevel().getEntitiesOfClass(ItemEntity.class,boat.getBoundingBox().inflate(2)).isEmpty(),
                    "drop at jetty");
        }
        log("REGIONAL_SKIFF_OK board=2 arches=2 dry=2 silver=6 empty=true ghost=false fixture=false metres="+
                distance+" strokes="+strokes);
    }

    private enum Step { CROSS,FORK,WOODS,TURN,MARK,PATH,LIP,USE,BEGIN,ROW,LEAVE,SHORE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private double path=EscortTrail.route(true).fork();
    private Step step=Step.CROSS;
    private int age,leg,shot;
    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.25);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean capture(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(!photo.test(mc,SHOTS.get(shot)))return false;
        shot++;
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        mc.options.keyShift.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
        mc.options.keyJump.setDown(false);
        walk.stop(mc);
        if(++age%180==0)log("SKIFF_WAIT leg="+leg+" step="+step+" feet="+p.position()+" hit="+mc.hitResult);
        check(age<(step==Step.ROW?1100:800),"skiff timeout "+step+" "+p.position()+" hit="+mc.hitResult);
        var d=leg==0?WEST:EAST;
        switch(step){
            case CROSS->{if(go(mc,.5,.5))next();}
            case FORK->{if(go(mc,73.5,.5))next();}
            case WOODS->{
                var trail=EscortTrail.route(true);
                path=trail.project(p.getX(),p.getZ(),path);
                var aim=trail.at(min(path+2.4,trail.merge()));
                if(go(mc,aim.x(),aim.z())&&path>=trail.merge()-.5)next();
            }
            case TURN->{if(go(mc,WEST.turn()+.5,.5))next();}
            case MARK->{
                if(walk.face(mc,175,78.5,-6)&&age>20&&capture(mc,photo))next();
            }
            case PATH->{
                int i=min(57,(int)floor(.5-p.getZ())+4);
                if(go(mc,WEST.centre(i)+.5,.5-i)&&i==57)next();
            }
            case LIP->{if(go(mc,d.lip()+.5,d.z()+.5))next();}
            case USE->{
                var post=d.post();
                if(!walk.face(mc,post.getX()+.5,post.getY()+.5,post.getZ()+.5)||age<12)break;
                if(!(mc.hitResult instanceof BlockHitResult hit)||!hit.getBlockPos().equals(post))break;
                if(leg==0&&!capture(mc,photo))break;
                mc.gameMode.useItemOn(p,InteractionHand.MAIN_HAND,hit);
                next();
            }
            case BEGIN->{
                if(p.getVehicle() instanceof BridgeSkiff boat&&age>=9){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    segment=1;lastTurn=0;lag=0;yaw=boat.getYRot();next();
                }
            }
            case ROW->{
                check(p.getVehicle() instanceof BridgeSkiff,"lost borrowed boat");
                var skiff=(BridgeSkiff)p.getVehicle();
                if(shot==2+2*leg&&((leg==0?skiff.getZ():-skiff.getZ())>-25))capture(mc,photo);
                if(row(mc,skiff))next();
            }
            case LEAVE->{
                if(p.isPassenger())mc.options.keyShift.setDown(true);
                else if(landed==leg+1&&p.onGround()){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    next();
                }
            }
            case SHORE->{
                if(!walk.face(mc,d.lip()+.5,72,0)||age<28||!capture(mc,photo))break;
                if(leg==1)return true;
                leg++;step=Step.LIP;age=0;
            }
        }
        return false;
    }

    // Yard-wide aimpoints, not position updates. Like AtlasSmokeLake,
    // anticipate the helm's drag and the possible extra queued input tick.
    private static final double[][] OUT={{189.5,-56.5},{205,-56.5},{216,-40},{237,-19},
            {245.5,.5},{247,10.5},{267,43.5},{278,61.5},{301.25,61.5}};
    private static final double[][] BACK={{300.5,61.5},{278,61.5},{267,43.5},{247,10.5},
            {245.5,.5},{237,-19},{218,-43},{207,-55},{188.75,-56.5}};
    private int segment,lastTurn,lag;
    private double yaw;
    private boolean row(Minecraft mc,BridgeSkiff boat){
        var route=leg==0?OUT:BACK;
        double[] a=route[segment-1],b=route[segment];
        double len=hypot(b[0]-a[0],b[1]-a[1]);
        double tx=(b[0]-a[0])/len,tz=(b[1]-a[1])/len;
        double dx=b[0]-boat.getX(),dz=b[1]-boat.getZ();
        double along=tx*dx+tz*dz,cross=tz*dx-tx*dz;
        double rate=Mth.wrapDegrees(boat.getYRot()-yaw);
        yaw=boat.getYRot();
        if(age==2)lag=boat.getDeltaMovement().horizontalDistance()<.001?1:0;
        boolean end=segment==route.length-1;
        double reach=end?min(8,max(2,along)):max(5,min(9,along));
        double aim=-toDegrees(atan2(tx*reach+tz*cross,tz*reach-tx*cross));
        double err=Mth.wrapDegrees(aim-yaw-9*rate-10*lastTurn*lag);
        int turn=err>5.5?1:err< -5.5?-1:0;
        boolean up=true;
        if(!end&&along<3)segment++;
        if(end&&along<7){
            if(along<4)turn=0;
            var v=boat.getDeltaMovement();
            up=along+9*(v.x*tx+v.z*tz)>.12;
            if(along<.22)return true;
        }
        var p=mc.player;
        p.setYRot((float)yaw);p.setYHeadRot((float)yaw);p.setXRot(9);
        mc.options.keyLeft.setDown(turn<0);
        mc.options.keyRight.setDown(turn>0);
        mc.options.keyUp.setDown(up);
        lastTurn=turn;
        return false;
    }
}
