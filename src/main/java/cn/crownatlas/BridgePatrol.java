package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.Waystation.msg;
import static java.lang.Math.*;

/** The patrol shares the camp's losses. No party slot, personal contract,
 * free loot or extra bandit is created by a fight between two NPCs. */
final class BridgePatrol {
    private final RoadWatch watch;
    private final RoadFighter[] guards=new RoadFighter[2];
    private RoadCamp camp;
    private UUID batch,announced;
    private boolean contact;
    BridgePatrol(RoadWatch watch){this.watch=watch;}

    static boolean due(BridgeConsignment trip){
        if(trip==null)return false;
        if(!trip.plan().woods())return trip.stage()==BridgeConsignment.Stage.INTERCEPTED;
        return trip.stage()==BridgeConsignment.Stage.CLEAR&&trip.progress()>=trip.plan().intercept();
    }
    static Component dispatch(BridgeJourney run,RoadCamp camp,Component freight){
        if(freight==null||run.trip()==null||camp.count()<0)return freight;
        var p=camp.patrol;
        if(!run.trip().plan().batch().equals(p.batch()))return freight;
        int killed=0;
        for(int i=0;i<p.size();i++)if(p.hp(i)<=0)killed++;
        Component line;
        if(!p.done())line=msg("patrol.holding");
        else if(camp.count()==0)line=msg("patrol.clear",killed);
        else if(killed==p.size())line=msg("patrol.loss");
        else line=msg("patrol.toll",camp.count(),killed);
        return freight.copy().append(" ").append(line);
    }
    private static boolean alive(RoadFighter f){
        return f!=null&&f.isAlive()&&!f.isRemoved();
    }
    void retire(){
        contact=false;
        for(int i=0;i<guards.length;i++){
            var f=guards[i];
            if(alive(f))f.discard();
            guards[i]=null;
        }
        batch=null;
    }
    void report(RoadFighter guard){
        if(camp!=null&&guard.slot()<guards.length&&guards[guard.slot()]==guard&&
                guard.run().equals(camp.patrol.batch())&&camp.patrol.report(guard.slot(),guard.getHealth()))
            camp.setDirty();
    }
    boolean opponents(RoadFighter guard,RoadFighter raider){
        return contact&&camp!=null&&!camp.patrol.done()&&guard.slot()<guards.length&&
                guards[guard.slot()]==guard&&batch!=null&&batch.equals(guard.run())&&
                alive(guard)&&alive(raider)&&guard.owner().equals(raider.owner())&&watch.posted(raider);
    }
    private static boolean inSight(RoadFighter a,RoadFighter b){
        double limit=RoadMelee.PURSUIT;
        return a.distanceToSqr(b)<=limit*limit&&
                RoadFooting.loaded((net.minecraft.server.level.ServerLevel)a.level(),a.position(),b.position(),1)&&
                a.hasLineOfSight(b);
    }
    RoadFighter challenge(RoadFighter raider,long now){
        if(!contact||!camp.patrol.fighting(now))return null;
        RoadFighter best=null;
        for(var g:guards)if(alive(g)&&opponents(g,raider)&&inSight(raider,g)&&
                (best==null||g.distanceToSqr(raider)<best.distanceToSqr(raider)))best=g;
        return best;
    }
    private RoadFighter enemy(RoadFighter guard,RoadFighter[] posts){
        RoadFighter best=null;
        for(var r:posts)if(alive(r)&&opponents(guard,r)&&inSight(guard,r)&&
                (best==null||guard.distanceToSqr(r)<guard.distanceToSqr(best)))best=r;
        return best;
    }
    static double approach(long age,int i){
        return 126.5+1.5*i-min(1,max(0,age)/140.0)*26.0;
    }
    private RoadFighter appear(ServerPlayer p,int i,long age){
        // Join the same clock on re-entry. Do not materialise a fresh
        // patrol in front of a stationary observer or inside a building.
        // If the march point lies right in front of a bystander, start
        // behind the relay and walk in instead of consuming the whole
        // encounter while waiting for the traveller to turn around.
        double z=i==0?.65:-.65;
        for(int attempt=0;attempt<4;attempt++){
            double x=attempt==0?approach(age,i):126.5+4*attempt+1.5*i;
            var guard=post(p,i,x,z);
            if(guard!=null)return guard;
        }
        return null;
    }
    private RoadFighter post(ServerPlayer p,int i,double x,double z){
        var l=p.serverLevel();
        if(!l.isPositionEntityTicking(BlockPos.containing(x,84,z)))return null;
        var feet=StreetLifeGround.footing(l,x,84.5,z);
        if(feet==null||p.distanceToSqr(feet)<25||p.tickCount>50&&p.distanceToSqr(feet)<24*24&&
                StreetLifeGround.visible(l,feet))return null;
        var g=RoadFighter.spawn(l,batch,p.getUUID(),i,false,feet,90,camp.patrol.hp(i));
        if(g!=null){
            g.commission(this);
            g.gear(i==0?1:0);
            g.setCustomName(msg("patrol.name"));
        }
        return g;
    }
    // Leave the curved unloading lane AND the south passing bay clear.
    // A survivor stays visible here while the player watches the yard.
    static Vec3 withdrawal(int slot){return new Vec3(132.5+2*slot,84,4.5);}
    private void withdraw(ServerPlayer p,long age){
        // A survivor walks back towards the relay. Never remove a living
        // guard in the traveller's direct view at the end of the exchange.
        contact=false;
        for(int i=0;i<guards.length;i++){
            var g=guards[i];
            if(!alive(g))continue;
            if(!RoadCompany.present(g,p.getUUID(),p)||age>700&&age%10==0&&
                    (p.distanceToSqr(g)>56*56||!StreetLifeGround.visible(p.serverLevel(),g.position()))){
                g.discard();guards[i]=null;continue;
            }
            g.order(p,withdrawal(i),null,true);
        }
    }

    void prepare(ServerPlayer p,BridgeJourney run,RoadCamp area,boolean takeover,boolean near,long now,RoadFighter[] posts){
        var log=area.patrol;
        if(camp!=area){retire();camp=area;}
        if(area.count()<0){retire();return;}
        var trip=run.trip();
        if(log.done()&&!takeover&&area.count()>0&&due(trip)&&
                log.deploy(trip.plan().batch(),now,trip.plan().woods()))area.setDirty();
        if(batch!=null&&!batch.equals(log.batch()))retire();
        if(log.batch()==null)return;
        long age=log.age(now);
        // Only the actual fight delegates these bodies to EscortMarch.
        // Signing a contract elsewhere or taking the woods changes nothing.
        if(takeover||area.count()==0){
            if(log.finish())area.setDirty();
        }
        if(log.done()&&batch==null)return;
        if(!near){
            if(batch!=null)retire();
            if(log.update(now,area,false))area.setDirty();
            return;
        }
        if(!log.done()){
            if(batch==null)batch=log.batch();
            // A near encounter never takes simulated damage off camera.
            if(log.update(now,area,true))area.setDirty();
        }
        if(log.done()){withdraw(p,age);return;}
        contact=log.fighting(now);
        for(int i=0;i<log.size();i++){
            var g=guards[i];
            if(g!=null&&!alive(g)){
                if(g.isDeadOrDying())report(g);
                guards[i]=g=null;
            }
            if(log.hp(i)<=0)continue;
            if(g==null&&age%5==0)guards[i]=g=appear(p,i,age);
            if(g==null)continue;
            if(!batch.equals(announced)&&p.distanceToSqr(g)<40*40&&p.hasLineOfSight(g)&&
                    StreetLifeGround.visible(p.serverLevel(),g.position())){
                p.displayClientMessage(msg(log.size()==1?"patrol.rally":"patrol.pair"),false);
                announced=batch;
            }
            var foe=contact?enemy(g,posts):null;
            // Even before the first blow there is a visible walk from
            // the east. The first swing uses the normal AI and its timing.
            g.order(p,new Vec3(approach(age,i),84.5,i==0?.65:-.65),foe,false);
        }
    }
}
