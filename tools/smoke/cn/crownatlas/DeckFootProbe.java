package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerPlayer;
import static java.lang.Math.*;
import static cn.crownatlas.AtlasSmoke.*;

/** Dev only. Reads each thread's own bodies and compares immutable samples.
 * No key input, packets, chunk requests, world edits or production logging. */
final class DeckFootProbe {
    private static final java.lang.reflect.Field POSTS=field(DeckHands.class,"actors"),
        PASSENGER=field(ShipGuest.class,"actor"),PATH=field(ShipGuest.class,"path");
    @SuppressWarnings("unchecked")
    private static final EntityDataAccessor<Long> FOOT=(EntityDataAccessor<Long>)read(field(Wayfarer.class,"FOOT"),null);
    private static java.lang.reflect.Field field(Class<?> type,String name){
        try{var f=type.getDeclaredField(name);f.setAccessible(true);return f;}
        catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
    }
    private static Object read(java.lang.reflect.Field f,Object owner){
        try{return f.get(owner);}
        catch(IllegalAccessException e){throw new IllegalStateException(e);}
    }
    private record Actor(int id,UUID key,double u,double v,boolean bound){}
    private record Frame(int hull,UUID key,boolean turn,Actor[] people){}
    private volatile Frame latest;
    private Frame seen;
    private String phase="";
    private int vessel,stage,serverFrames,clientFrames;
    private float yaw;
    private final int[] same=new int[5],bad=new int[5],entity=new int[5];
    private final boolean[] bound=new boolean[5];
    private int crew,passengers,ashore,turns,tracking,missing;
    private double snap,drift,body,turnDrift;
    private static Actor sample(Windship hull,Wayfarer w,boolean active){
        if(w==null||w.isRemoved())return null;
        var f=hull.frame();
        double u=f.u(w.getX(),w.getZ()),v=f.v(w.getX(),w.getZ());
        long packed=w.getEntityData().get(FOOT);
        if(active){
            check(DeckFoot.vessel(packed)==hull.getId()&&abs(w.getY()-hull.getY())<.002,
                    "server binding "+w.identity());
            check(abs(u-(short)(packed>>>16)/2048.)<.0003&&abs(v-(short)packed/2048.)<.0003,
                    "server mark "+w.identity());
        }else check(packed==0L,"passenger attached on ramp/street "+w.identity());
        return new Actor(w.getId(),w.getUUID(),u,v,active);
    }
    void server(ServerPlayer player,Windship ship,ShipRecord trip){
        var crew=(Wayfarer[])read(POSTS,trip.crew);
        var people=new Actor[5];
        for(int i=0;i<4;i++)people[i]=sample(ship,crew[i],true);
        var passenger=trip.crew.guest;
        var guest=(Wayfarer)read(PASSENGER,passenger);
        var path=(GuestWalk)read(PATH,passenger);
        var where=path!=null&&guest!=null?path.phase().name():"NONE";
        if(guest==null){
            var level=player.serverLevel();
            var other=level.getEntity(Wayfarer.stableId(level,trip.port()==5?GuestRoute.SAILMAKER.id:ShipGuest.ID));
            if(other instanceof Wayfarer w&&ShipGuest.street(w.identity())){guest=w;where="STREET";}
        }
        people[4]=sample(ship,guest,where.equals("DECK"));
        if(!where.equals(phase)||vessel!=ship.getId()){
            phase=where;stage++;
            log("DECK_FOOT_PHASE ship="+ship.getId()+" phase="+where+" guest="+
                    (guest==null?"none":guest.getUUID())+" progress="+(int)trip.course.progress());
        }
        boolean curve=vessel==ship.getId()&&abs(trip.course.speed())>.35&&
                abs(IEEEremainder(ship.getYRot()-yaw,360))>.15;
        yaw=ship.getYRot();vessel=ship.getId();serverFrames++;
        latest=new Frame(vessel,ship.getUUID(),curve,people);
    }
    void client(Minecraft mc){
        var f=latest;
        if(f==null||seen==f||mc.level==null||
                !(mc.level.getEntity(f.hull) instanceof Windship ship)||!ship.getUUID().equals(f.key))return;
        seen=f;clientFrames++;
        var basis=ship.frame();
        for(int i=0;i<5;i++){
            var a=f.people[i];
            if(a==null||!(mc.level.getEntity(a.id) instanceof Wayfarer actor)||!actor.getUUID().equals(a.key)){
                same[i]=0;bad[i]=0;continue;
            }
            if(entity[i]!=a.id||bound[i]!=a.bound){
                entity[i]=a.id;bound[i]=a.bound;same[i]=bad[i]=0;
            }
            if(++same[i]<=8||actor.tickCount<8||ship.tickCount<8)continue;
            long p=actor.getEntityData().get(FOOT);
            boolean ok=a.bound?DeckFoot.vessel(p)==f.hull:p==0;
            double gap=0,angle=0,live=0;
            if(ok&&a.bound){
                double u=basis.u(actor.getX(),actor.getZ()),v=basis.v(actor.getX(),actor.getZ());
                gap=hypot(u-(short)(p>>>16)/2048.,v-(short)p/2048.);
                live=hypot(u-a.u,v-a.v);
                if(actor.activity()==Wayfarer.Activity.TALK&&mc.screen instanceof TravellerClient.Conversation ui&&
                        ui.talkingTo(actor)&&mc.player!=null&&actor.position().subtract(mc.player.position()).horizontalDistanceSqr()>=.04){
                    // Look at the player, allowing exactly the same per-tick turn
                    // as the dialogue controller. Server movement yaw is delayed.
                    double target=toDegrees(atan2(actor.getX()-mc.player.getX(),mc.player.getZ()-actor.getZ()));
                    double torso=net.minecraft.util.Mth.approachDegrees(actor.yBodyRotO,(float)target,15);
                    double head=net.minecraft.util.Mth.approachDegrees(actor.yHeadRotO,(float)target,25);
                    angle=max(abs(IEEEremainder(actor.yBodyRot-torso,360)),
                            abs(IEEEremainder(actor.getYHeadRot()-head,360)));
                }else angle=max(abs(IEEEremainder(actor.yBodyRot-actor.getYRot(),360)),
                        abs(IEEEremainder(actor.getYHeadRot()-actor.yBodyRot,360)));
                snap=max(snap,gap);drift=max(drift,live);body=max(body,angle);
                if(i==4)passengers++;else crew++;
                if(f.turn){turns++;turnDrift=max(turnDrift,live);}
                ok=gap<.36&&angle<1&&abs(actor.getY()-ship.getY())<.02;
            }else if(ok)ashore++;
            if(!ok){
                missing++;
                if(bad[i]++==0)log("DECK_FOOT_WARN post="+i+" bound="+a.bound+" hull="+f.hull+
                        " reported="+DeckFoot.vessel(p)+" gap="+gap+" live="+live+" angle="+angle);
                check(bad[i]<6,"persistent deck mark disagreement post="+i+" gap="+gap+" angle="+angle);
            }else bad[i]=0;
            tracking++;
        }
        if(clientFrames%600==0||f.turn&&turns>0&&turns<=5)report("sample");
    }
    void report(String state){
        log(String.format(Locale.ROOT,"DECK_FOOT_%s server=%d client=%d samples=%d crew=%d guest=%d "+
                "free=%d stages=%d turn=%d packetGap=%.4f liveGap=%.4f turnGap=%.4f head=%.2f warnings=%d",
                state,serverFrames,clientFrames,tracking,crew,passengers,ashore,stage,turns,snap,drift,turnDrift,body,missing));
    }
}
