package cn.crownatlas;

import java.lang.reflect.Field;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.HitResult;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortCourse.Phase.BEAM;
import static cn.crownatlas.HookCast.*;
import static cn.crownatlas.SailOrder.UNHOOK;
import static java.lang.Math.*;

/** Integrated-client watch drill. The only interaction is the bound use
 * key. The read-only client probe inspects what arrived over the wire. */
class AtlasSmokeHooks {
    interface Walker { boolean to(double u,double v); }
    private static final Field MANIFEST=manifest();
    private static Field manifest(){
        try{
            var field=SailClient.class.getDeclaredField("state");
            field.setAccessible(true);
            return field;
        }catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    static SailState received(){
        try{return (SailState)MANIFEST.get(null);}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }

    private int beamTicks,flight,aimed,events,pressed,again,confirmed;
    private long offerRevision,clearedRevision;
    private boolean onRail,beamShot,creditShot,back;
    private int side;
    private int served,offered,creditTicks,credits;
    private double startU,startV,displacement;
    private boolean stored;

    void used(){
        if(pressed!=0)events++;
    }
    static void use(Minecraft mc){
        var p=mc.player;
        check(p.getMainHandItem().isEmpty()&&p.getOffhandItem().isEmpty()&&mc.screen==null&&
                mc.hitResult!=null&&mc.hitResult.getType()==HitResult.Type.MISS&&mc.crosshairPickEntity==null&&
                SailClientPosts.aimed()==null,"use would target a deck post, object or person");
        KeyMapping.click(mc.options.keyUse.getKey());
    }
    private void click(Minecraft mc,int image,SailState state){
        use(mc);
        var p=mc.player;
        log("HOOK_INPUT t="+beamTicks+" key="+mc.options.keyUse.getTranslatedKeyMessage().getString()+
                " image="+image+" yaw="+p.getYRot()+" pitch="+p.getXRot()+" revision="+state.revision()+
                " credit="+state.escortPay()+" offered="+state.has(UNHOOK));
    }
    boolean beam(Minecraft mc,Windship ship,int flank,Walker walk,BiPredicate<Minecraft,String> photo){
        ++beamTicks;
        if(side==0)side=flank;
        check(abs(side)==1&&side==flank&&mc.screen==null,"lost the line of sight");
        if(back)return true;
        if(creditShot){
            back=walk.to(-1.7,7.8);
            return true;
        }
        var p=mc.player;
        var state=received();
        int image=ship.hook();
        if(image!=0&&pressed==0){
            check(Integer.signum(image)==side&&target(image)==0,"first hook not at bow: "+image);
            if(travel(image,0)<1)flight++;
        }
        check(pressed!=0||beamTicks<78,"missed first hook image="+image+" aim="+aimed+" state="+state);
        // Stay forward of the mast even if we must cross the full deck.
        if(!onRail&&!walk.to(side*2.52,6.15))return false;
        onRail=true;
        if(again!=0&&beamTicks-again>=8){
            check(events==2&&state!=null&&state.escortPay()==1&&state.revision()==clearedRevision&&
                    !state.has(UNHOOK)&&image==0,"repeat use changed the manifest, or input missing: "+events+" "+state);
            creditShot=photo.test(mc,"credit");
            return beamShot;
        }
        var f=ship.frame();
        double dx=f.wx(side*U,v(0))-p.getX(),dz=f.wz(side*U,v(0))-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(p.getEyeY()-ship.getY()-Y,hypot(dx,dz))));
        if(state==null||!state.owner()||!state.ship().equals(ship.getUUID())||!SailClient.current(state))return beamShot;
        check(EscortWork.aim(p,ship,side,0),"bow rail is out of reach");
        if(pressed==0){
            if(image==0||travel(image,0)<1||!state.has(UNHOOK)||++aimed<4)return false;
            check(state.escortPay()==0,"credit before use");
            if(!photo.test(mc,"beam"))return false;
            beamShot=true;
            offerRevision=state.revision();
            pressed=beamTicks;
            click(mc,image,state);
        }else if(again==0){
            check(beamTicks-pressed<30,"hook not cleared: "+state+" image="+image+" inputs="+events);
            if(state.escortPay()!=1||state.has(UNHOOK)||image!=0||beamTicks-pressed<8)return beamShot;
            check(events==1&&state.revision()>offerRevision,"no accepted first key press");
            clearedRevision=state.revision();
            confirmed=beamTicks;
            again=beamTicks;
            click(mc,image,state);
        }
        return beamShot;
    }

    void sample(ServerPlayer player,Windship ship,ShipRecord record){
        var cast=record.guard.cast;
        int mask=cast.paid();
        check((mask==0||mask==1)&&record.guard.wage()==mask&&mask>=credits,
                "lost or repeated credit: "+mask+" wage="+record.guard.wage());
        if(record.escort.phase()==BEAM){
            var f=ship.frame();
            double u=f.u(player.getX(),player.getZ()),z=f.v(player.getX(),player.getZ());
            if(served++==0){startU=u;startV=z;}
            if(cast.zone()==0&&cast.hanging()){
                offered++;
                check(ship.hook()==cast.image(record.escort.side())&&ship.hook()!=0,"missing hook from hull");
            }
            if(mask==1&&credits==0){
                displacement=hypot(u-startU,z-startV);
                check(offered>0&&cast.zone()==0&&!cast.hanging()&&ship.hook()==0&&displacement>1&&
                        player.getMainHandItem().isEmpty()&&player.onGround()&&ship.aboard(player)&&
                        EscortWork.aim(player,ship,record.escort.side(),0),"invalid unhook u="+u+" v="+z);
                credits=mask;
                log("HOOK_CREDIT age="+cast.age()+" feet="+u+","+z+" walk="+displacement+
                        " paidMask="+mask+" due="+record.guard.wage()+" revision="+record.revision);
            }
        }else check(ship.hook()==0,"line retained outside beam");
        if(mask==1){
            check(credits==1&&record.wage()==0,"unexpected payment away from port");
            creditTicks++;
            if(!stored){
                var saved=new ShipRecord(record.write());
                check(saved.guard.cast.paid()==1&&saved.guard.wage()==1&&!saved.guard.cast.hanging()&&
                        !saved.escort.active(),"credit or actor persisted incorrectly");
                stored=true;
            }
        }
    }
    boolean verify(ShipRecord record){
        boolean pass=back&&flight>0&&offered>0&&beamShot&&creditShot&&events==2&&credits==1&&
                creditTicks>=100&&stored&&record.guard.cast.paid()==1&&record.guard.wage()==1;
        log("HOOK_END pass="+pass+" flight="+flight+" offered="+offered+" walk="+displacement+
                " first="+pressed+" confirmed="+confirmed+" events="+events+" due="+record.guard.wage()+
                " stored="+stored+" stableTicks="+creditTicks+" back="+back);
        return pass;
    }
}
