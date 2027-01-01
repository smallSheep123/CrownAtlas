package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.ReedPatrol.BANDIT;

/** Borrow only the old service papers and the walk to the fork. The
 * dispatch, pause off the road, login, combat and handover are all live. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokePatrolAdvance implements AtlasSmokeRegional {
    private static final String PREFIX="regional_patrol_advance_";
    private static final List<String> FRAMES=List.of("terms","issue","offer","waiting","again","ahead",
            "march","fight","posted","follow","home").stream().map(s->PREFIX+s).toList();
    private enum Step { START, FORK, ASK, SEND, BANK, WAIT, SAVE, BACK, WEST, SEE, NEAR, MARCH, FIGHT,
        CLEAR, VERGE, POST, RECALL, FOLLOW, ROAD, END, DONE }
    private AtlasSmokePatrolOrder start;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID who;
    private final UUID[] ids=new UUID[4];
    private final Vec3[] feet=new Vec3[2],parked=new Vec3[2],sent=new Vec3[2];
    private final double[] distance=new double[2],follow=new double[2];
    private final float[] hp={20,20,20,20};
    private ServerLevel level;
    private UUID batch;
    private Vec3 previous;
    private double walked;
    private int still,settle;
    private long clock;
    private boolean newHost,hit;
    private volatile UUID run;
    private volatile Step step=Step.START;
    private volatile ReedOrder order;
    private volatile int clicks,signals;
    private volatile boolean shift,waited,joined,ahead,moving,close,posted,recalled,home;
    private int age,metres=60;
    private boolean writing;
    private AtlasSmokeFreeMarchSave reload;
    private static volatile AtlasSmokePatrolAdvance active;

    AtlasSmokePatrolAdvance(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;who=p.getUUID();
        level=p.serverLevel();start=new AtlasSmokePatrolOrder(p,save,scratch,seed);active=this;
    }
    @Override public List<String> frames(){return FRAMES;}
    @SubscribeEvent public static void report(ClientChatReceivedEvent.System event){
        var a=active;
        if(a==null||!(event.getMessage().getContents() instanceof TranslatableContents message))return;
        a.signals|=switch(message.getKey()){
            case "journey.crownatlas.front.patrol.advance.hint" -> 1;
            case "journey.crownatlas.front.patrol.advance.offer" -> 2;
            case "journey.crownatlas.front.patrol.advance.go" -> 4;
            case "journey.crownatlas.front.patrol.advance.wait" -> 8;
            case "journey.crownatlas.front.patrol.advance.arrived" -> 16;
            case "journey.crownatlas.front.patrol.order.follow" -> 32;
            default -> 0;
        };
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void damage(LivingDamageEvent event){
        var a=active;
        if(a==null||a.run==null||event.getEntity().level()!=a.level||event.getAmount()<=0||
                !event.getEntity().getUUID().equals(a.ids[BANDIT]))return;
        check(a.ahead&&a.moving&&!a.posted&&event.getSource().getDirectEntity() instanceof RoadFighter g&&
                a.run.equals(g.run())&&g.owner().equals(a.who)&&g.slot()>=0&&g.slot()<2&&
                g.getUUID().equals(a.ids[g.slot()]),"raider wounded without attacking patrol");
        if(!a.hit)log("ADVANCE_HIT run="+a.run+" target=3 amount="+event.getAmount());
        a.hit=true;
    }
    void checkpoint(ReedFront front,ReedPatrol r){
        check(waited&&!front.locked()&&!r.locked()&&r.inService(front)&&r.advancing()&&
                r.hp(BANDIT)==20&&r.hp(0)==20&&r.hp(1)==20&&batch.equals(front.batch())&&
                who.equals(r.owner())&&run.equals(r.run())&&order.equals(r.order())&&front.service(who,1).merit()==2,
                "lost march, commission or sentry");
        for(int i=0;i<2;i++)check(parked[i].distanceToSqr(r.feet(i))<.04,"parked feet moved "+i);
    }
    private void count(ServerPlayer p,boolean enemy){
        var found=new HashSet<UUID>();
        for(var g:level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(96),
                g->g.isAlive()&&run.equals(g.run()))){
            int i=g.slot();
            check(i>=0&&i<4&&ids[i].equals(g.getUUID())&&found.add(g.getUUID()),"duplicate patrol slot");
        }
        check(found.contains(ids[0])&&found.contains(ids[1])&&found.contains(ids[BANDIT])==enemy,
                "unexpected strength");
    }
    private void observe(ServerPlayer p,ReedFront f,ReedPatrol r){
        boolean present=true,stable=true,formed=true;
        for(int i=0;i<2;i++){
            var actor=level.getEntity(ids[i]);
            if(actor==null){check(newHost&&!joined,"missing infantry "+i);present=false;continue;}
            check(actor instanceof RoadFighter g&&g.isAlive()&&g.detailSide()==1&&g.gear()==1&&
                    g.run().equals(run)&&g.slot()==i&&!g.raider()&&g.owner().equals(who)&&
                    r.hp(i)==g.getHealth()&&r.hp(i)<=hp[i]&&r.hp(i)>4,"lost or healed soldier "+i);
            hp[i]=r.hp(i);
            var pos=actor.position();
            if(feet[i]!=null){
                var delta=pos.subtract(feet[i]);
                double d=delta.horizontalDistance();
                check(d<1.5&&Math.abs(delta.y)<1.5,"jumped "+i+" from "+feet[i]+" to "+pos);
                distance[i]+=d;if(recalled)follow[i]+=d;
                stable&=d<.01;
            }
            feet[i]=pos;
            formed&=actor.onGround()&&order!=null&&pos.distanceToSqr(order.post(i))<.75*.75;
        }
        if(!present)return;
        var enemy=level.getEntity(ids[BANDIT]);
        if(newHost&&!joined){
            if(enemy==null)return;
            checkpoint(f,r);count(p,true);
            for(int i=0;i<2;i++)check(parked[i].distanceToSqr(feet[i])<.04,"moved after rejoin "+i);
            log("ADVANCE_BACK run="+run+" uuid=2 feet=2 marching=true raider=20");
            joined=true;
        }
        if(r.order()!=null&&order==null){
            check(clicks==2&&p.isShiftKeyDown()&&r.advancing()&&ReedAdvance.lane(p.position())&&
                    ReedAdvance.destination(r.order())&&enemy!=null&&p.distanceTo(enemy)>45,
                    "march without local confirmation or raider");
            order=r.order();System.arraycopy(feet,0,sent,0,2);
            log("ADVANCE_GO run="+run+" clicks=2 confirmed=true assigned=2 raider=20");
        }
        if(order==null)return;
        if(!recalled&&r.order()==null){
            check(clicks==3&&posted&&!r.advancing()&&!p.isShiftKeyDown(),"unrequested recall");
            log("ADVANCE_FOLLOW run="+run+" clicks=3 men=2");recalled=true;
        }
        check(recalled?r.order()==null:order.equals(r.order()),"destination changed");
        if(!waited){
            if(step==Step.WAIT&&stable&&!ReedPatrolMarch.path(p.position())&&p.onGround())still++;else still=0;
            if(still>=22){
                count(p,true);
                for(int i=0;i<2;i++){
                    check(sent[i].x-feet[i].x>10&&feet[i].x>1041&&r.advancing()&&
                            feet[i].distanceToSqr(r.feet(i))<.04,"did not advance or wait before contact "+i);
                    parked[i]=feet[i];
                }
                check(feet[1].z-feet[0].z>1.9,"files did not separate");
                log("ADVANCE_WAIT run="+run+" ticks="+still+" first="+(sent[0].x-feet[0].x)+
                        " second="+(sent[1].x-feet[1].x)+" enemy=20");
                waited=true;
            }
        }else if(!ahead){
            for(int i=0;i<2;i++)check(parked[i].distanceToSqr(feet[i])<.04,"followed scout on the bank");
            if(step==Step.SEE&&joined){
                check(!ReedPatrolMarch.path(p.position())&&p.getX()+4<Math.min(feet[0].x,feet[1].x)&&
                        enemy!=null&&enemy.isAlive()&&r.hp(BANDIT)==20&&p.distanceTo(enemy)>15,"no scouting lead");
                log("ADVANCE_AHEAD run="+run+" waiting=2 lead="+(Math.min(feet[0].x,feet[1].x)-p.getX()));
                ahead=true;
            }
        }else if(!moving&&parked[0].x-feet[0].x>1&&parked[1].x-feet[1].x>1){
            check(r.advancing()&&ReedPatrolMarch.path(p.position())&&p.getZ()<30,"no resumed march");
            log("ADVANCE_MARCH run="+run+" resumed=2 z="+p.getZ());
            moving=true;
        }
        if(moving&&!close&&enemy!=null&&enemy.isAlive()&&
                Math.min(feet[0].distanceTo(enemy.position()),feet[1].distanceTo(enemy.position()))<6){
            check(r.advancing()&&p.distanceTo(enemy)>10&&p.hasLineOfSight(enemy),"did not see the clash");
            close=true;
        }
        check(r.hp(BANDIT)<=hp[BANDIT]&&(r.hp(BANDIT)==20||hit&&close),"unattributed damage");
        hp[BANDIT]=r.hp(BANDIT);
        if(!r.advancing()&&!posted){
            check(hit&&close&&hp[BANDIT]==0,"stopped before combat was decided");
            settle=formed&&stable?settle+1:0;
            if(settle>=15){
                count(p,false);
                for(int i=0;i<2;i++)check(sent[i].x-feet[i].x>55&&p.distanceToSqr(feet[i])>9*9,"no independent march");
                log("ADVANCE_POST run="+run+" held=2 enemy=0 hp="+hp[0]+","+hp[1]);
                posted=true;
            }
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.START){
            var lead=start;
            if(lead!=null)lead.sample(p);
            return;
        }
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();
        boolean changed=level!=l;
        if(changed){
            check(!newHost&&waited&&previous.distanceToSqr(p.position())<.04,"wrong reload");
            level=l;newHost=true;
        }
        var front=ReedFront.get(l);var r=ReedPatrol.get(l);var b=VoyageBook.get(l);
        if(batch==null){
            batch=front.batch();
            check(run.equals(ReedPatrol.identity(batch,who,1))&&p.getX()>1108,"missed fork");
            for(int i=0;i<ids.length;i++)ids[i]=RoadFighter.id(l,run,i);
        }
        var officer=front.service(who,1);
        long now=l.getGameTime();
        check(!r.locked()&&!front.locked()&&!b.locked()&&batch.equals(front.batch())&&run.equals(r.run())&&
                front.allegiance(who)==0&&officer.rank()==ReedService.Rank.CAPTAIN&&officer.merit()==2&&
                !r.available(batch)&&!r.bow(1)&&p.isAlive()&&p.getUUID().equals(who)&&!p.isPassenger()&&
                p.getInventory().isEmpty()&&!p.getAbilities().mayfly&&!p.isInWall()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&b.coins(who)==6&&
                b.escorts.live(who)==null&&b.contract(who)==null&&now==l.getDayTime()&&
                (clock==0||changed||clock+1==now),"patrol, captain or clock changed");
        if(previous!=null){
            var delta=p.position().subtract(previous);
            check(delta.horizontalDistance()<1.35&&Math.abs(delta.y)<1.5,"player jumped to "+p.position());
            walked+=delta.horizontalDistance();
        }
        shift=p.isShiftKeyDown();clock=now;previous=p.position();
        if(r.active()){
            check(!home&&r.inService(front),"premature return");
            observe(p,front,r);
        }else{
            check(recalled&&r.view(batch,who,1).state()==ReedPatrol.State.HOME&&
                    !r.advancing()&&r.order()==null&&r.hp(BANDIT)==0&&r.rescue()==ReedPatrol.Rescue.PASSED&&
                    ReedPatrolMarch.arrived(p.position())&&Math.min(distance[0],distance[1])>141&&
                    Math.min(follow[0],follow[1])>58,"short march or invalid release");
            for(var id:ids)check(l.getEntity(id)==null,"ghost patrol");
            if(!home)log("ADVANCE_HOME run="+run+" first="+distance[0]+" second="+distance[1]+" men=2 silver=6");
            home=true;
        }
    }
    private void next(Step s){step=s;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.29)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int d){
        var at=road.at(3,d);return go(mc,at.x(),at.z());
    }
    private RoadFighter body(Minecraft mc,int i){
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter g&&g.isAlive()&&g.getUUID().equals(ids[i]))return g;
        return null;
    }
    private boolean look(Minecraft mc,int slot){
        var g=body(mc,slot);
        return g!=null&&walk.face(mc,g.getX(),g.getY()+1.25,g.getZ());
    }
    private boolean pair(Minecraft mc){
        var one=body(mc,0);var two=body(mc,1);
        if(one==null||two==null)return false;
        var at=one.position().lerp(two.position(),.5);
        return walk.face(mc,at.x,at.y+1,at.z);
    }
    private void click(Minecraft mc,int expected,boolean crouch){
        var p=mc.player;var g=body(mc,0);
        if(g==null||clicks!=expected||age<13)return;
        if(!crouch&&p.distanceTo(g)>2.5){walk.go(mc,g.getX(),g.getZ(),2.05);return;}
        mc.options.keyShift.setDown(crouch);
        if(!look(mc,0)||shift!=crouch||p.isShiftKeyDown()!=crouch||!p.onGround()||
                p.getDeltaMovement().horizontalDistance()>.004||!(mc.hitResult instanceof EntityHitResult hit)||
                hit.getEntity()!=g||!p.hasLineOfSight(g)||!p.getMainHandItem().isEmpty())return;
        clicks++;KeyMapping.click(mc.options.keyUse.getKey());
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+name);return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.START){
            start.drive(mc,(game,key)->shot.test(game,key.replace("regional_patrol_order_",PREFIX)));
            if(start.atFork()!=null){run=start.atFork();next(Step.FORK);start=null;}
            return false;
        }
        if(step==Step.SAVE){if(reload.rejoin(mc))next(Step.BACK);return false;}
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        if(step.ordinal()>=Step.MARCH.ordinal()&&step.ordinal()<=Step.POST.ordinal())
            check(RoadPulse.meter()<0,"captain charged for watching two infantry fight");
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(step==Step.SEND&&clicks==2&&order==null);
        if(++age%200==0)log("ADVANCE_PENDING step="+step+" clicks="+clicks+" signals="+signals+
                " feet="+p.position()+" pair="+feet[0]+"/"+feet[1]+" enemy="+hp[BANDIT]);
        check(age<1450,"advance timeout "+step+" "+p.position());
        switch(step){
            case FORK->{if(road(mc,136))next(Step.ASK);}
            case ASK->{
                click(mc,0,false);
                if(snap(mc,shot,"offer",clicks==1&&(signals&3)==3&&order==null&&look(mc,0)))next(Step.SEND);
            }
            case SEND->{click(mc,1,true);if(order!=null&&(signals&4)!=0)next(Step.BANK);}
            // Take the north bank on foot. No walking goal or live actor is
            // written. Crossing the roadside boundary pauses the advance.
            case BANK->{if(go(mc,1079.5,23))next(Step.WAIT);}
            case WAIT->{if(snap(mc,shot,"waiting",waited&&(signals&8)!=0&&pair(mc))){
                reload=AtlasSmokeFreeMarchSave.advancing(mc,save,scratch,seed,this);
                next(Step.SAVE);
            }}
            case BACK->{if(snap(mc,shot,"again",joined&&age>12&&pair(mc)))next(Step.WEST);}
            case WEST->{if(go(mc,1034.5,23))next(Step.SEE);}
            case SEE->{if(snap(mc,shot,"ahead",ahead&&look(mc,BANDIT)))next(Step.NEAR);}
            case NEAR->{if(go(mc,1034.5,27.5))next(Step.MARCH);}
            case MARCH->{if(snap(mc,shot,"march",moving&&pair(mc)))next(Step.FIGHT);}
            case FIGHT->{if(snap(mc,shot,"fight",look(mc,BANDIT)&&close))next(Step.CLEAR);}
            case CLEAR->{if(snap(mc,shot,"posted",pair(mc)&&posted&&(signals&16)!=0))next(Step.VERGE);}
            case VERGE->{if(go(mc,1034.5,35.5))next(Step.POST);}
            case POST->{if(go(mc,1024.5,35.5))next(Step.RECALL);}
            case RECALL->{click(mc,2,false);if(recalled)next(Step.FOLLOW);}
            case FOLLOW->{if(snap(mc,shot,"follow",age>8&&(signals&32)!=0&&pair(mc)))next(Step.ROAD);}
            case ROAD->{if(road(mc,metres)){if(metres==0)next(Step.END);else metres-=20;}}
            case END->{if(snap(mc,shot,"home",home&&age>12))next(Step.DONE);}
            case DONE->{return age>8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(step==Step.DONE&&waited&&joined&&reload.done()&&ahead&&moving&&close&&hit&&posted&&
                recalled&&home&&clicks==3&&signals==63&&walked>175,"incomplete advance "+signals+" walked="+walked);
        var profile=RoadEffort.profile(p.getPersistentData(),who,false);
        check(profile==null||!profile.contains("field")&&!profile.contains("fight"),"squad used the observer's stamina");
        log("SENTRY_OBSERVER run="+run+" hidden=true spent=0");
        active=null;
        log("REGIONAL_PATROL_ADVANCE_OK batch="+batch+" run="+run+
                " prior=2 clicks=3 signals=63 silver=6 natural=true forkWalk="+walked);
    }
}
