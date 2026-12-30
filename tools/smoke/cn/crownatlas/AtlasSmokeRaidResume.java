package cn.crownatlas;

import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.EntityHitResult;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** A real second shutdown, during the second swing. The saved ledger and
 * level.dat are read-only on this pass. No timer, input or entity is seeded. */
final class AtlasSmokeRaidResume {
    private record Witness(UUID actor,UUID boat,long clock,double along,int age,RaidFight.State fight){}
    private volatile Witness latest;
    private volatile boolean split;
    private volatile UUID replacement;
    private CompoundTag frame;
    private RaidResume saved;
    private boolean moving,shot,started;
    private volatile int protectedTicks;
    private volatile boolean aiming;
    private int unloaded,centred;
    UUID replacement(){return replacement;}
    boolean interrupted(){return split;}
    boolean aiming(){return aiming;}
    boolean leaveNow(){
        var r=latest;
        if(split||r==null||r.fight.windup()<12)return false;
        log("RAID_LOGOUT t="+r.clock+" windup="+r.fight.windup()+" hits="+r.fight.hits()+
                " breath="+r.fight.breath()+" actor="+r.actor);
        split=true;
        return true;
    }
    void disk(CompoundTag ledger,CompoundTag entry,UUID owner,long run){
        var book=VoyageBook.read(ledger);
        var v=book.contract(owner);
        check(split&&saved==null&&!book.locked()&&ledger.getInt("base")==1&&book.coins(owner)==3&&
                book.completed(owner)==1&&v!=null&&v.run==run&&v.raidState==1&&v.raid.waiting(),"lost live interception");
        frame=entry.getCompound("intercept").copy();
        saved=RaidResume.read(v,entry);
        check(saved!=null&&saved.attached(v,1,0)&&saved.duel()!=null&&
                frame.equals(v.write().get("intercept")),"fight did not round-trip");
        var w=latest;
        var a=w.fight;var b=saved.duel();
        long gap=saved.tick()-w.clock;
        // A server tick can finish after the client has begun disconnecting.
        check(gap>=0&&gap<=4&&abs(saved.motion().progress()-w.along-gap*.5)<.001&&saved.mark().ticks()==w.age+gap&&
                b.parries()==1&&b.hits()==1&&b.wounds()==0&&b.windup()>0&&b.windup()==a.windup()-gap&&
                b.u()==a.u()&&b.v()==a.v()&&b.breath()==a.breath()&&b.hit()==a.hit()&&
                b.brain().memory().equals(a.brain().memory())&&b.brain().readyAt()==a.brain().readyAt(),
                "fight changed on shutdown "+a+" -> "+b);
        log("RAID_DISK clock="+saved.tick()+" gap="+gap+" along="+saved.motion().progress()+" duel="+b);
    }
    // Return true during reconstruction: the original fight probe must
    // neither count a new swing nor mistake unloaded actors for a defeat.
    boolean sample(ServerPlayer p,Windship ship,ShipRecord v,VoyageBook book,UUID rider){
        var raid=v.raid;var b=raid.boat();var foe=raid.raider();var f=raid.fight().state();
        check(book.completed(p.getUUID())==1&&book.coins(p.getUUID())==3,"second fare or passage");
        if(saved==null){
            if(!split&&f!=null&&f.hits()==1&&f.parries()==1&&f.windup()>0&&f.wounds()==0)
                latest=new Witness(rider,b.getUUID(),v.sailingTicks,v.course.progress(),raid.course().elapsed(),f);
            return false;
        }
        if(moving)return false;
        var original=saved.duel();
        check(v.raidState==1&&rider.equals(latest.actor),"new encounter before resume");
        if(raid.waiting()){
            check(v.sailingTicks==saved.tick()&&saved.motion().halt().equals(v.course)&&
                    frame.equals(v.write().get("intercept")),"clock advanced in grace");
            if(b==null){check(replacement==null&&++unloaded<=160,"lost cutter");return true;}
            protectedTicks++;
        }
        check(b!=null&&foe!=null&&foe.isAlive()&&foe.onWindship()&&foe.getUUID().equals(rider)&&
                b.company()==saved.company()&&b.getPassengers().size()==2&&ship.aboard(foe)&&
                raid.side()==saved.mark().side()&&foe.activity()==Wayfarer.Activity.WINDUP,"missing restored boarder");
        if(replacement==null){
            check(raid.waiting()&&p.serverLevel().getEntitiesOfClass(EscortBoat.class,ship.getBoundingBox().inflate(30)).size()==1,
                    "duplicate or unprotected cutter");
            replacement=b.getUUID();
            log("RAID_BACK old="+latest.boat+" now="+replacement+" actor="+rider+" waiting="+unloaded);
        }
        check(replacement.equals(b.getUUID()),"replaced cutter twice");
        long gap=v.sailingTicks-saved.tick();
        if(gap==0){
            var deck=ship.frame();
            check(original.equals(f)&&abs(foe.getYRot()-saved.yaw())<.01&&
                    hypot(deck.u(foe.getX(),foe.getZ())-f.u(),deck.v(foe.getX(),foe.getZ())-f.v())<.01&&
                    raid.course().elapsed()==saved.mark().ticks(),"restored combat pose "+f);
            return true;
        }
        check(protectedTicks>=20&&protectedTicks<=140&&gap==1&&!raid.waiting()&&
                abs(v.course.progress()-saved.motion().progress()-.5)<.001&&
                f.windup()==original.windup()-1&&f.hits()==1&&f.parries()==1&&f.breath()==original.breath()&&
                f.brain().tick()==saved.tick()+1&&f.brain().readyAt()==original.brain().readyAt(),
                "bad first live tick grace="+protectedTicks+" gap="+gap+" "+f);
        moving=true;
        log("RAID_THAW grace="+protectedTicks+" windup="+f.windup()+" breath="+f.breath()+" ready="+f.brain().readyAt());
        return false;
    }

    boolean retarget(Minecraft mc,Wayfarer foe){
        if(aiming)return true;
        // Observe the original camera on the supported deck before any
        // intentional turn. Never aim at a sitting rower or a stale entity.
        if(protectedTicks<6||!foe.onWindship()||foe.isPassenger()||foe.activity()!=Wayfarer.Activity.WINDUP||
                !foe.getUUID().equals(latest.actor)||!mc.player.hasLineOfSight(foe))return false;
        var delta=foe.position().subtract(mc.player.position());
        double angle=IEEEremainder(-toDegrees(atan2(delta.x,delta.z))-mc.player.getYRot(),360);
        log("RAID_REAIM grace="+protectedTicks+" actor="+foe.getUUID()+" delta="+delta+" yawCorrection="+angle);
        aiming=true;
        return true;
    }
    boolean client(Minecraft mc,Wayfarer foe,BiPredicate<Minecraft,String> photo){
        if(shot)return true;
        if(!started){
            boolean target=aiming&&foe!=null&&foe.getUUID().equals(latest.actor)&&foe.onWindship()&&!foe.isPassenger()&&
                    foe.activity()==Wayfarer.Activity.WINDUP&&mc.player.hasLineOfSight(foe)&&mc.player.distanceToSqr(foe)<9&&
                    mc.hitResult instanceof EntityHitResult h&&h.getEntity()==foe;
            centred=target?centred+1:0;
            if(centred>=4){
                log("RAID_CENTRED grace="+protectedTicks+" d="+mc.player.distanceTo(foe)+" yaw="+mc.player.getYRot());
                started=true;
            }
        }
        if(started)shot=photo.test(mc,"offing_resume_restored");
        return shot;
    }
    void verify(int clean){
        check(split&&moving&&shot&&aiming&&centred>=4&&protectedTicks>=20&&protectedTicks<=140&&clean>=100,"partial mid-swing rejoin");
        log("RAID_RESUME_OK actor="+latest.actor+" grace="+protectedTicks+" clean="+clean+" silver=3");
    }
}
