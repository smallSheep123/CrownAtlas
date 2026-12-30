package cn.crownatlas;

import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortCourse.Phase.BEAM;
import static cn.crownatlas.HookCast.*;
import static cn.crownatlas.SailOrder.UNHOOK;
import static java.lang.Math.*;

/** Full-length watch pass. The player waits until the hook is visible,
 * walks using forward only, then uses each line once with empty hands.
 * No orders or fixture writes here. Keep the one-hook replay check separate. */
final class AtlasSmokeRails extends AtlasSmokeHooks {
    private static final double TRACK=2.62,BOW=7.80,LEAD=.50;
    private static final String[] SHOTS={"fore","waist","aft"};
    private int t,side,station,seen,events,sent,aimed,flights,shots,pressTick;
    private boolean crossed,stopped,receipt,forward,home;
    private long revision;
    private int mask,offers,stored,stable;
    private double previous,travelled,nearest=100;

    @Override void used(){
        if(sent>0)events++;
    }
    @Override boolean beam(Minecraft mc,Windship ship,int flank,Walker walk,BiPredicate<Minecraft,String> photo){
        ++t;
        if(side==0)side=flank;
        check(abs(side)==1&&side==flank&&mc.screen==null,"lost working rail");
        if(station==3){
            home(mc,walk,photo);
            return true;
        }
        var p=mc.player;
        int image=ship.hook();
        var state=received();
        boolean current=state!=null&&state.owner()&&state.ship().equals(ship.getUUID())&&SailClient.current(state);
        if(sent>station){
            check(t-pressTick<24,"no response to hook "+station+" manifest="+state);
            if(current&&image==0&&!state.has(UNHOOK)&&state.escortPay()==sent&&state.revision()>revision){
                check(events==sent,"missing Forge use event for station "+station);
                log("RAIL_ACK station="+station+" t="+t+" age="+(t-pressTick)+" due="+state.escortPay());
                station++;
                seen=aimed=0;
                stopped=false;
            }
            return shots!=0;
        }
        if(image!=0){
            check(Integer.signum(image)==side&&target(image)==station,"wrong station "+image+" expected="+station);
            if(seen==0)seen=t;
            if(travel(image,0)<1)flights|=1<<station;
        }
        if(seen==0)return shots!=0;
        check(image!=0,"missed hook "+station+" t="+t+" since="+(t-seen)+" foot="+p.position());
        // Human reaction time after the projectile comes into view.
        if(t-seen<10)return shots!=0;
        if(!crossed){
            // Cross ahead of the mast before turning down the working side.
            crossed=walk.to(side*TRACK,BOW);
            return shots!=0;
        }
        if(!stopped){
            stopped=walk.to(side*TRACK,v(station)+LEAD);
            if(!stopped)return shots!=0;
        }
        var f=ship.frame();
        double dx=f.wx(side*U,v(station))-p.getX(),dz=f.wz(side*U,v(station))-p.getZ();
        float yaw=(float)toDegrees(atan2(-dx,dz));
        p.setYRot(yaw);p.setYHeadRot(yaw);
        p.setXRot((float)toDegrees(atan2(p.getEyeY()-ship.getY()-Y,hypot(dx,dz))));
        if(++aimed<5||!current||travel(image,0)<1||!state.has(UNHOOK))return shots!=0;
        check(state.escortPay()==station&&EscortWork.aim(p,ship,side,station),"incorrect tally or aim "+station);
        if(!photo.test(mc,SHOTS[station]))return shots!=0;
        shots++;
        revision=state.revision();
        pressTick=t;
        sent++;
        use(mc);
        log("RAIL_INPUT station="+station+" side="+side+" t="+t+" observed="+seen+
                " walkAndAim="+(t-seen-10)+" u="+f.u(p.getX(),p.getZ())+" v="+f.v(p.getX(),p.getZ())+
                " revision="+revision+" key="+mc.options.keyUse.getTranslatedKeyMessage().getString());
        return true;
    }
    /** The walk home can continue during the cutter's break-away. */
    boolean home(Minecraft mc,Walker walk,BiPredicate<Minecraft,String> photo){
        if(home)return true;
        check(station==3,"cutter withdrew before three confirmed removals");
        if(!receipt){receipt=photo.test(mc,"credit");return false;}
        if(!forward){forward=walk.to(side*TRACK,BOW);return false;}
        home=walk.to(-1.7,BOW);
        return home;
    }
    @Override void sample(ServerPlayer player,Windship ship,ShipRecord record){
        var cast=record.guard.cast;
        int bits=cast.paid();
        check((bits&mask)==mask&&record.guard.wage()==Integer.bitCount(bits)&&record.wage()==0,
                "credit lost, duplicated or paid offshore");
        if(record.escort.phase()==BEAM){
            var f=ship.frame();
            double u=f.u(player.getX(),player.getZ()),z=f.v(player.getX(),player.getZ());
            if(bits!=7){
                for(var sailor:player.serverLevel().getEntitiesOfClass(Wayfarer.class,
                        player.getBoundingBox().inflate(2),record.crew::owns)){
                    nearest=min(nearest,player.distanceTo(sailor));
                    check(!player.getBoundingBox().deflate(.01).intersects(sailor.getBoundingBox()),
                            "crossed a crew member "+sailor.role()+" u="+u+" v="+z);
                }
            }
            if(cast.hanging()){
                offers|=1<<cast.zone();
                check(ship.hook()==cast.image(record.escort.side())&&ship.hook()!=0,"untethered hook");
            }
            if(bits!=mask){
                int zone=Integer.bitCount(mask);
                check(zone<3&&cast.zone()==zone&&bits==(mask|(1<<zone))&&ship.hook()==0&&!cast.hanging()&&
                        player.getMainHandItem().isEmpty()&&ship.aboard(player)&&player.onGround()&&
                        EscortWork.aim(player,ship,record.escort.side(),zone),"invalid removal "+zone+" feet="+u+","+z);
                if(zone!=0){
                    check(previous-z>4.2,"did not walk to next station");
                    travelled+=previous-z;
                }
                previous=z;
                mask=bits;
                var reload=new ShipRecord(record.write());
                check(reload.guard.cast.paid()==mask&&reload.guard.wage()==zone+1&&!reload.guard.cast.hanging()&&
                        !reload.escort.active(),"unpaid work did not survive record round-trip");
                stored++;
                log("RAIL_EARN station="+zone+" age="+cast.age()+" remain="+(WINDOW-1-cast.age())+
                        " mask="+mask+" due="+record.guard.wage()+" u="+u+" v="+z+" walk="+travelled);
            }
        }else check(ship.hook()==0,"retained line after leaving");
        if(mask==7)stable++;
    }
    @Override boolean verify(ShipRecord record){
        boolean ok=home&&receipt&&station==3&&events==3&&sent==3&&flights==7&&shots==3&&stored==3&&
                mask==7&&offers==7&&stable>100&&record.guard.wage()==3&&record.guard.cast.paid()==7&&travelled>10;
        log("RAIL_END pass="+ok+" side="+side+" uses="+events+" offers="+offers+" flights="+flights+
                " mask="+mask+" due="+record.guard.wage()+" saved="+stored+" stable="+stable+" return="+home+
                " downRail="+travelled+" nearestCrew="+nearest+" pictures="+shots);
        return ok;
    }
}
