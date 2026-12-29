package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Signed, still berthed, before LOAD. The client steers and presses only
 * forward. The server independently witnesses every stop and the half step. */
final class AtlasSmokeParcelWalk {
    private static final int FRONT=1,TOP=2,DOWN=3;
    private static final String[] STOP={"centre","front","on","off","side","abreast","aft","board"};
    private static final double[] U={0,0,0,0,-1.40,-1.40,-1.40,-1.40};
    private static final double[] V={0,-1.8,-3.50,-1.8,-1.8,-3.45,-5.4,0};
    private final Feet local=new Feet("client"),remote=new Feet("server");
    private volatile int phase=-1,witness=-1;
    private UUID hull;
    private int stamp,mask,age,rest;
    private double goal(int n){return n==TOP&&mask==2?-3.10:V[n];}
    private final class Feet {
        private final String side;
        private int seen=-1,ticks,stable,blocked,air,tops,contacts;
        private double u,v,h,metres,peak;
        private boolean above;
        Feet(String side){this.side=side;}
        boolean sample(Player p,Windship ship,int n){
            check(hull.equals(ship.getUUID())&&ship.mooring()&&ship.parcels()==stamp&&ship.cargo()==0,
                    "cargo changed while checking the stowed load");
            check(ship.aboard(p)&&!p.isPassenger()&&!p.isInWaterOrBubble()&&!p.getAbilities().flying&&
                    !p.isSprinting()&&abs(ship.getY()-SailingLane.DECK_Y)<.001,"left the moored deck");
            var f=ship.frame();
            double oldH=h,oldU=u,oldV=v;
            u=f.u(p.getX(),p.getZ());v=f.v(p.getX(),p.getZ());h=p.getY()-ship.getY();
            if(ticks++>0){
                double stride=hypot(u-oldU,v-oldV);
                metres+=stride;peak=max(peak,stride);
                check(stride<(p.level().isClientSide?.35:1.1)&&abs(h-oldH)<.51,"parcel stride "+side+" "+stride);
            }
            check(h>=-.02&&h<=.51,"unexpected foot height "+h);
            if(p.horizontalCollision)blocked++;
            check(blocked<=2&&(!p.horizontalCollision||n==TOP),"blocked at "+STOP[n]+" "+p.position());
            var body=p.getBoundingBox().deflate(.003);
            var toe=body.move(0,-.035,0);
            boolean deck=false;
            int load=0;
            var parts=ship.getParts();
            for(int i=0;i<parts.length;i++){
                var part=parts[i];
                int slot=i-(parts.length-2);
                if(slot>=0)check(part.canBeCollidedWith()==((mask&(1<<slot))!=0),"wrong active personal hold");
                if(!part.canBeCollidedWith())continue;
                var b=part.getBoundingBox();
                check(!body.intersects(b),"inside ship piece "+i+" at "+p.position());
                if(!toe.intersects(b))continue;
                if(abs(b.maxY-ship.getY())<.001)deck=true;
                if(slot>=0&&abs(b.maxY-ship.getY()-ShipFrame.PARCEL_H)<.001)load|=1<<slot;
            }
            boolean atTop=abs(h-ShipFrame.PARCEL_H)<.02&&load!=0;
            boolean floor=abs(h)<.02&&deck;
            if(atTop){
                check(n==TOP||n==DOWN,"stepped on parcel during detour");
                contacts|=load;
                if(p.onGround())tops++;
            }
            if(!floor&&!atTop){
                // Off the leading edge, with no fabricated support in midair.
                check(n==DOWN&&tops>=4&&abs(u)<.5&&v>=-3.95&&v<=-1.3&&h<=oldH+.001&&++air<=12,
                        "unexpected unsupported interval "+side+" "+p.position()+" h="+h);
            }
            above=!floor;
            if(seen!=n){seen=n;stable=0;}
            if(hypot(u-U[n],v-goal(n))<.42&&p.onGround()&&(n==TOP?atTop:floor))stable++;
            else stable=0;
            if(stable==4){
                check(!p.level().getEntityCollisions(p,toe).isEmpty(),"no engine contact "+side+" "+STOP[n]);
                if(n==TOP)check(contacts==mask,"did not traverse all parcels "+contacts+"/"+mask);
                if(n==STOP.length-1)check(metres>14&&tops>=4&&contacts==mask,"short inspection");
                log(String.format(Locale.ROOT,"PARCEL_WALK %s at=%s mask=%d u=%.3f v=%.3f feet=%.3f "+
                        "ground=%s deck=%s top=%d contacts=%d metres=%.2f peak=%.3f blocked=%d air=%d ticks=%d",
                        side,STOP[n],mask,u,v,p.getY(),p.onGround(),deck,load,contacts,metres,peak,blocked,air,ticks));
            }
            return stable>=4;
        }
    }
    /** Invoke every server tick before the existing y=67 pre-logout check.
     * True only for observed top contact and the short descent on this run. */
    boolean server(ServerPlayer p,Windship ship){
        int n=phase;
        if(n<0||n>=STOP.length)return false;
        if(remote.sample(p,ship,n))witness=n;
        return remote.above;
    }
    private static void face(Player p,ShipFrame f,double u,double v,double y){
        double x=f.wx(u,v)-p.getX(),z=f.wz(u,v)-p.getZ();
        float yaw=(float)toDegrees(atan2(-x,z));
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(p.getEyeY()-y,hypot(x,z))));
    }
    boolean client(Minecraft mc,Windship ship,BiPredicate<Minecraft,String> photo){
        mc.options.keyUp.setDown(false);
        if(phase>=STOP.length)return true;
        var p=mc.player;
        check(p!=null&&mc.screen==null&&!mc.options.keyJump.isDown(),"unexpected input during parcel walk");
        if(phase<0){
            hull=ship.getUUID();stamp=ship.parcels();mask=ship.parcelMask();
            check(mask>=1&&mask<=3&&p.onGround(),"no signed load");
            phase=0;
        }
        int n=phase;
        check(++age<110,"parcel timeout "+STOP[n]+" feet="+p.position()+" witness="+witness);
        boolean settled=local.sample(p,ship,n);
        var f=ship.frame();
        if(rest==0&&hypot(local.u-U[n],local.v-goal(n))>=.34){
            face(p,f,U[n],goal(n),p.getEyeY()-.2);
            mc.options.keyUp.setDown(true);
            return false;
        }
        if(n==FRONT){
            mc.options.hideGui=true;
            double target=mask==3?-3.45:ShipFrame.parcelZ(mask==1?0:1);
            face(p,f,0,target,ship.getY()+.39);
        }
        if(++rest<12||!settled||witness!=n)return false;
        if(n==FRONT&&!photo.test(mc,"stowed"))return false;
        rest=age=0;
        phase=n+1;
        if(phase<STOP.length)return false;
        log("PARCEL_WALK_END mask="+mask+" topTicks="+local.tops+" contacts="+local.contacts+
                " lastWitness="+witness+" ground="+p.onGround());
        return true;
    }
}
