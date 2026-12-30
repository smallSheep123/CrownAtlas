package cn.crownatlas;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.BridgeConsignment.Stage.*;

/** A passer-by on the green verge. Let the first ordinary shipment and its
 * patrol play out in real time. There is no contact, clock or inventory fixture. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrol implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_relief_bend","regional_relief_contact","regional_relief_result");
    private static volatile AtlasSmokePatrol active;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final ServerLevel level;
    private final UUID owner;
    private UUID batch;
    private Vec3 last;
    private double walked;
    private final float health;
    private volatile int actor=-1,guard=-1;
    private volatile boolean close,departed,finished;
    private boolean intercepted;
    private double startX,advance;
    private int saw,banditHits,guardHits;
    private float guardLoss,banditLoss;
    private int phase,age;
    private boolean pending;
    private record Blow(RoadFighter victim,float before,float amount,int attacker,String source,long at){}
    private final ArrayList<Blow> blows=new ArrayList<>();

    AtlasSmokePatrol(ServerPlayer p){
        level=p.serverLevel();owner=p.getUUID();last=p.position();health=p.getHealth();
        check(level.getDayTime()==1500&&FirstStop.MAIN.feet().equals(p.blockPosition())&&RoadCamp.single(level)&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty(),"wrong patrol start");
        active=this;
    }
    @Override public List<String> frames(){return SHOTS;}

    // LOWEST is after armour and resistance. A subsequent health check keeps
    // a cancelled blow, an animation or a change to the remote ledger from counting.
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var run=active;
        if(run==null||event.getAmount()<=0||event.getEntity().level()!=run.level||
                !(event.getEntity() instanceof RoadFighter victim)||
                !(event.getSource().getEntity() instanceof RoadFighter attacker)||
                !(victim.patrolling()&&attacker.raider()||victim.raider()&&attacker.patrolling()))return;
        var patrol=attacker.patrolling()?attacker:victim;
        if(!patrol.run().equals(run.batch)||!run.owner.equals(patrol.owner()))return;
        run.blows.add(new Blow(victim,victim.getHealth(),event.getAmount(),attacker.getId(),
                event.getSource().getMsgId(),run.level.getGameTime()));
    }
    private void injuries(){
        for(var hit:blows){
            var f=hit.victim;
            float loss=Math.min(hit.amount,hit.before-f.getHealth());
            if(loss<=0)continue;
            if(f.patrolling()){banditHits++;guardLoss+=loss;}
            else{guardHits++;banditLoss+=loss;}
            log("PATROL_FIGHT tick="+hit.at+" source="+hit.source+" from="+hit.attacker+" victim="+f.getId()+
                    " side="+(f.patrolling()?"guard":"bandit")+" loss="+loss+" hp="+f.getHealth()+" feet="+f.position());
        }
        blows.clear();
    }
    private void untouched(ServerPlayer p,VoyageBook b){
        var c=b.escorts.live(owner);
        check(p.serverLevel()==level&&owner.equals(p.getUUID())&&p.isAlive()&&p.getHealth()==health&&
                !p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&!p.isInWaterOrBubble()&&p.getInventory().isEmpty()&&
                !b.locked()&&b.coins(owner)==6&&!b.escorts.active(owner)&&b.contract(owner)==null&&
                (c==null||c.delivered==0&&c.failed==0)&&b.land.delivered()==0&&b.land.supplied()==0,
                "passer-by hurt or paid at "+p.position());
    }
    @Override public void sample(ServerPlayer p){
        var b=VoyageBook.get(level);
        untouched(p,b);
        double stride=p.position().subtract(last).horizontalDistance();
        check(stride<1.2&&!RoadWatch.exposed(p.getX(),p.getZ()),"left the verge "+p.position());
        walked+=stride;last=p.position();
        injuries();
        var run=b.bridge.journey;
        var trip=run.trip();
        if(trip==null)return;
        if(batch==null)batch=trip.plan().batch();
        check(batch.equals(trip.plan().batch())&&!trip.plan().woods(),"wrong patrol batch");
        long now=level.getGameTime();
        if(actor<0&&now%4==0){
            for(var w:level.getEntitiesOfClass(Wayfarer.class,p.getBoundingBox().inflate(35,6,18),
                    t->BridgeParty.is(t.identity())))actor=w.getId();
        }
        var camp=RoadCamp.get(level);var duty=camp.patrol;
        if(trip.stage()==INTERCEPTED&&!intercepted){
            check(walked>130&&p.getX()>74&&p.getX()<78&&p.getZ()>2&&trip.side()==BridgeConsignment.Side.SCENE&&
                    level.getEntity(actor) instanceof Wayfarer w&&w.isAlive()&&BridgeParty.is(w.identity())&&
                    !level.getEntitiesOfClass(PackMule.class,w.getBoundingBox().inflate(6),
                            m->m.handler()==actor&&m.grain()).isEmpty(),"unobserved shipment "+p.position());
            intercepted=true;
            log("PATROL_ARRIVE tick="+now+" batch="+batch+" actor="+actor+" ambushers="+camp.count()+
                    " observer="+p.position()+" walked="+walked);
        }
        if(intercepted&&guard<0){
            for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(60,7,16),
                    f->f.patrolling()&&batch.equals(f.run()))){
                check(duty.size()==1&&batch.equals(duty.batch())&&g.isAlive(),"unexpected patrol");
                startX=g.getX();guard=g.getId();
                log("PATROL_MUSTER tick="+now+" guard="+guard+" hp="+g.getHealth()+" feet="+g.position());
            }
        }
        if(guard>=0&&level.getEntity(guard) instanceof RoadFighter g){
            advance=Math.max(advance,startX-g.getX());
            if(p.hasLineOfSight(g))saw++;
            if(duty.fighting(now)&&g.getX()<106)close=true;
        }
        if(intercepted&&trip.stage()!=INTERCEPTED)departed=true;
        if(run.finished()&&!finished){
            check(intercepted&&duty.done()&&(trip.stage()==DELIVERED||trip.stage()==RETREATED),"unexpected shipment "+trip.stage());
            log("PATROL_VERDICT stage="+trip.stage()+" sold="+trip.sold()+" stolen="+trip.stolen()+
                    " guardHp="+duty.hp(0)+" remaining="+camp.count()+" tick="+now);
            finished=true;
        }
    }

    private void next(){phase++;age=0;}
    private void frame(Minecraft mc,BiPredicate<Minecraft,String> capture,int index,boolean ready){
        if(!pending&&!ready)return;
        pending=!capture.test(mc,SHOTS.get(index));
        if(!pending)next();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(mc.screen==null&&++age<3600,"patrol timeout phase="+phase+" screen="+mc.screen);
        if(age%500==0)log("PATROL_WAIT phase="+phase+" age="+age+" actor="+actor+" guard="+guard+" feet="+mc.player.position());
        var w=mc.level.getEntity(actor);
        switch(phase){
            case 0,1,2->{
                double x=phase==0?.5:75.5,z=phase==2?3.25:.5;
                if(walk.go(mc,x,z,.32)&&mc.player.onGround())next();
                else if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)
                    mc.options.keyJump.setDown(true);
            }
            case 3->{
                // Keep the loading post out of sight until the travellers
                // actually enter the observer's section of the road.
                if(w==null)walk.face(mc,100.5,85.5,1.5);
                boolean ready=w!=null&&walk.face(mc,w.getX(),w.getY()+1.14,w.getZ())&&w.getX()>64&&
                        mc.player.hasLineOfSight(w);
                frame(mc,capture,0,ready);
            }
            case 4->{
                var g=mc.level.getEntity(guard);
                boolean ready=g==null?walk.face(mc,99.5,86.1,2.5):walk.face(mc,g.getX(),g.getY()+1.07,g.getZ());
                frame(mc,capture,1,ready&&close&&g!=null&&mc.player.hasLineOfSight(g));
            }
            case 5->{
                boolean ready=w!=null&&walk.face(mc,w.getX(),w.getY()+1.12,w.getZ());
                frame(mc,capture,2,departed&&ready&&mc.player.hasLineOfSight(w));
            }
            case 6->{return finished;}
            default->throw new IllegalStateException("unknown patrol phase");
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var b=VoyageBook.get(level);
        untouched(p,b);injuries();
        check(phase==6&&intercepted&&departed&&finished&&advance>12&&saw>5&&guardLoss+banditLoss>0,
                "no witnessed battle advance="+advance+" seen="+saw+" losses="+guardLoss+"/"+banditLoss);
        var t=b.bridge.journey.trip();
        log("REGIONAL_RELIEF_OK combat=true guardLoss="+guardLoss+" banditLoss="+banditLoss+
                " both="+(guardLoss>0&&banditLoss>0)+" guardHits="+guardHits+" banditHits="+banditHits+
                " advance="+advance+" seen="+saw+" stage="+t.stage()+" sold="+t.sold()+" stolen="+t.stolen()+
                " observerHp="+health+" silver=6 personal=0");
    }
}
