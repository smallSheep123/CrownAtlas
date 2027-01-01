package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import cn.crownatlas.conflict.Conflict.Phase;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.AtlasSmokeHunt.press;
import static cn.crownatlas.ReedPatrol.BANDIT;

/** Short route with an explicit historical commission only. The road, time,
 * current battle, issue, orders, bandit, strikes and handover are all live. */
final class AtlasSmokePatrolOrder implements AtlasSmokeRegional {
    private static final String PREFIX="regional_patrol_order_";
    private enum Step { STREET, CENTRE, EAST, ROAD, WAIT, TURN, ARCH, POST, OPEN, FILE, CANCEL,
        TERMS, ISSUE, NORTH, FORK, COLUMN, AIM, HOLD, SETTLE, AWAY, SAVE, BACK, BAIT, RETURN,
        FIGHT, REFORM, RECALL, FOLLOW, END, HOME, DONE }
    private final Path save;
    private final boolean mixed;
    private boolean cancelled;
    private final String scratch;
    private final long seed;
    private final UUID who,batch;
    private final CoachMotion.Line road=CoachMotion.route(3,158);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID[] actors=new UUID[4];
    private final Vec3[] feet=new Vec3[2],posted=new Vec3[2];
    private final double[] travel=new double[2],after=new double[2];
    private final float[] hp={20,20};
    private final long started;
    private ServerLevel level;
    private Vec3 previous;
    private int settled,seen;
    private long postedAt;
    private volatile float enemy=20;
    private double distance,sally;
    private volatile double away;
    private boolean newHost,hit;
    private volatile Step step=Step.STREET;
    private volatile long clock;
    private volatile UUID run;
    private volatile boolean truce,out,shift,ready,held,rejoined,engaged,cleared,recalled,home;
    private volatile ReedOrder order;
    private AtlasSmokeFreeMarchSave reload;
    private int age,metres=20;
    private volatile int clicks;
    private volatile boolean signed;
    private boolean writing;

    AtlasSmokePatrolOrder(ServerPlayer p,Path save,String scratch,long seed){this(p,save,scratch,seed,false);}
    AtlasSmokePatrolOrder(ServerPlayer p,Path save,String scratch,long seed,boolean mixed){
        this.mixed=mixed;
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();who=p.getUUID();previous=p.position();started=level.getGameTime();
        var root=save.toAbsolutePath().normalize();
        var old=ReedFront.get(level);
        check(Boolean.getBoolean("atlas.smoke")&&level.getServer().isSingleplayerOwner(p.getGameProfile())&&
                level.getServer().getPlayerCount()==1&&level==level.getServer().overworld()&&
                level.getChunkSource().getGenerator() instanceof MapGenerator generator&&generator.start==FirstStop.REED&&
                level.getServer().getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(root)&&
                root.getFileName().toString().equals(scratch)&&scratch.matches("AtlasQA-[a-f0-9-]{36}")&&
                root.getParent().endsWith("saves")&&root.getParent().getParent().getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                root.getParent().getParent().getParent().endsWith(".localbuild")&&
                Files.notExists(root.resolve("data/crownatlas_reed_front.dat"))&&
                Files.notExists(root.resolve("data/crownatlas_reed_patrol.dat"))&&
                !old.locked()&&old.phase()==Phase.PEACE&&old.batch()==null&&
                p.distanceToSqr(746.5,70,42.5)<.01&&p.getInventory().isEmpty()&&VoyageBook.get(level).coins(who)==6,
                "captain papers require the isolated new Reed Bay world");
        var front=PatrolOrderFixture.prior(who,1,started);
        batch=front.batch();
        check(ReedPatrol.get(level).available(batch),"already issued");
        front.setDirty();
        level.getDataStorage().set("crownatlas_reed_front",front);
        log("ORDER_PAPERS batch="+batch+" at="+started+" fixture=priorRank merit=2 active=false supply=0 silver=6");
    }
    @Override public List<String> frames(){
        return List.of(PREFIX+"terms",PREFIX+"issue",PREFIX+"file",PREFIX+"held",PREFIX+"away",
                PREFIX+"return",PREFIX+"fight",PREFIX+"reform",PREFIX+"follow",PREFIX+"home");
    }
    // Optional handover after the same historical papers, live desk order and march north.
    UUID atFork(){return step==Step.COLUMN?run:null;}
    void checkpoint(ReedFront front,ReedPatrol r){
        check(!front.locked()&&!r.locked()&&batch.equals(front.batch())&&batch.equals(r.batch())&&
                r.inService(front)&&who.equals(r.owner())&&run.equals(r.run())&&order!=null&&order.equals(r.order())&&
                r.hp(0)==20&&r.hp(1)==20&&r.hp(BANDIT)==20&&front.service(who,1).merit()==2,
                "changed watch, officer or wounds");
        for(int i=0;i<2;i++)check(posted[i]!=null&&r.feet(i).distanceToSqr(posted[i])<.04,"saved post drift "+i);
    }
    private RoadFighter live(int i){
        var e=level.getEntity(actors[i]);
        if(e==null||!e.isAlive())return null;
        check(e instanceof RoadFighter u&&u.run().equals(run)&&u.owner().equals(who)&&u.slot()==i&&
                (i==BANDIT?u.raider():!u.raider()&&u.detailSide()==1&&!u.courier()&&
                        (mixed&&i==1?u.getMainHandItem().is(net.minecraft.world.item.Items.BOW):u.gear()==1)),
                "wrong physical patrol body "+i);
        return (RoadFighter)e;
    }
    private void count(){
        var found=new HashSet<UUID>();
        var box=new AABB(previous,previous).inflate(96);
        for(var u:level.getEntitiesOfClass(RoadFighter.class,box,g->g.isAlive()&&g.run().equals(run))){
            int i=u.slot();
            check(i>=0&&i<4&&actors[i].equals(u.getUUID())&&found.add(u.getUUID()),"duplicate or foreign soldier");
        }
        check(found.contains(actors[0])&&found.contains(actors[1])&&found.contains(actors[BANDIT]),"missing original patrol");
    }
    private void observe(ServerPlayer p,ReedFront front,ReedPatrol r,long now){
        var v=r.view(batch,who,1);
        if(v.state()==ReedPatrol.State.NONE){check(run==null&&!r.active(),"lost commission");return;}
        if(run==null){
            check(signed&&truce&&r.active()&&r.run().equals(ReedPatrol.identity(batch,who,1))&&
                    r.order()==null&&r.hp(0)==20&&r.hp(1)==20,"issued without confirmation");
            for(int i=0;i<actors.length;i++)actors[i]=RoadFighter.id(level,r.run(),i);
            run=r.run();
            log("ORDER_ISSUE batch="+batch+" run="+run+" at="+now+" men=2 silver=6");
        }
        check(run.equals(r.run())&&r.hp(0)<=hp[0]&&r.hp(1)<=hp[1]&&r.hp(BANDIT)<=enemy,"revived body or new run");
        if(v.state()==ReedPatrol.State.HOME){
            if(!home){
                check(recalled&&!r.active()&&r.order()==null&&v.living()>0&&r.hp(BANDIT)==0&&
                        ReedPatrolMarch.arrived(p.position())&&!r.available(batch),"premature or repeatable handover");
                for(int i=0;i<2;i++)if(r.hp(i)>0)
                    check(travel[i]>154&&after[i]>73&&p.position().distanceToSqr(r.feet(i))<13*13,
                            "did not follow to the stand "+i+" "+travel[i]+" "+after[i]);
                log("ORDER_HOME run="+run+" living="+v.living()+" first="+travel[0]+" second="+travel[1]+
                        " follow="+Math.max(after[0],after[1])+" silver=6");
                home=true;
            }
            for(var id:actors)check(level.getEntity(id)==null,"ghost patrol");
            return;
        }
        check(r.inService(front)&&!home&&truce,"expired commission");
        var bandit=live(BANDIT);
        if(bandit!=null&&seen==0){
            check(!held&&bandit.getHealth()==20&&p.distanceTo(bandit)>32,"late bandit");
            seen=1;log("ORDER_BANDIT run="+run+" gap="+p.distanceTo(bandit)+" hp=20");
        }
        if(r.order()!=null&&order==null){
            order=r.order();var mid=order.first().lerp(order.second(),.5);
            check(clicks==1&&p.isShiftKeyDown()&&p.getMainHandItem().isEmpty()&&
                    Math.hypot(mid.x-p.getX(),mid.z-p.getZ())<.08&&bandit!=null&&p.distanceTo(bandit)>12,
                    "hold without the captain's gesture");
            postedAt=now;
            log("ORDER_HOLD run="+run+" mid="+mid+" gap="+p.distanceTo(bandit)+" crouch=true");
        }
        if(order!=null&&!recalled&&r.order()==null){
            check(clicks==2&&!p.isShiftKeyDown()&&p.getMainHandItem().isEmpty()&&rejoined&&cleared&&ready,
                    "recall without the captain's gesture");
            log("ORDER_FOLLOW run="+run+" shift=false issued=1 recalled=1");
            recalled=true;
        }
        check(recalled?r.order()==null:java.util.Objects.equals(order,r.order()),"order moved or expired");
        boolean atPosts=r.order()!=null;
        boolean present=true;
        if(rejoined&&!engaged&&bandit!=null&&p.distanceTo(bandit)<9.25){
            check(ready&&p.hasLineOfSight(bandit),"missed the waiting line");engaged=true;
            log("ORDER_LURE run="+run+" gap="+p.distanceTo(bandit)+" stationed=2");
        }
        for(int i=0;i<2;i++){
            var g=live(i);
            if(r.hp(i)==0){hp[i]=0;continue;}
            if(g==null){check(newHost&&!rejoined,"missing guard "+i);present=false;atPosts=false;continue;}
            check(g.getHealth()==r.hp(i)&&!g.visibleEnemy(),
                    "wrong gear or health "+i);
            var pos=g.position();
            if(feet[i]!=null){
                double d=pos.subtract(feet[i]).horizontalDistance();
                check(d<1.5,"guard jumped "+i+" from="+feet[i]+" to="+pos);
                travel[i]+=d;if(recalled)after[i]+=d;
            }
            feet[i]=pos;hp[i]=r.hp(i);
            if(r.order()!=null){
                double delta=pos.distanceTo(order.post(i));
                atPosts&=g.onGround()&&delta<.85&&r.feet(i).distanceToSqr(pos)<.0001;
                if(held&&!engaged)check(delta<1,"followed on solo errand "+i);
                if(engaged&&!cleared)sally=Math.max(sally,delta);
            }
        }
        if(!out&&present)out=true;
        if(newHost&&!rejoined&&present&&bandit!=null){
            checkpoint(front,r);count();
            for(int i=0;i<2;i++)check(feet[i].distanceToSqr(posted[i])<.04,"soldier moved on reload "+i);
            log("ORDER_BACK run="+run+" uuid=2 feet=2 raider=20");
            rejoined=true;
        }
        settled=atPosts?settled+1:0;ready=settled>=16;
        if(ready&&!held){
            check(now>postedAt&&seen>0,"no real hold");
            count();System.arraycopy(feet,0,posted,0,2);
            log("ORDER_STAND run="+run+" ticks="+(now-postedAt)+" sentries=2");
            held=true;
        }
        if(held&&!engaged)away=Math.max(away,p.position().distanceTo(order.first().lerp(order.second(),.5)));
        if(r.hp(BANDIT)<enemy){
            check(engaged&&!recalled&&sally>.6&&r.order()!=null,"no contact at the post");
            if(!hit)log("ORDER_INTERCEPT run="+run+" sally="+sally+" enemy="+r.hp(BANDIT));
            hit=true;
        }
        enemy=r.hp(BANDIT);
        if(!cleared&&enemy==0){
            check(hit&&r.order()!=null,"no live defence");
            log("ORDER_CLEAR run="+run+" hp="+hp[0]+","+hp[1]+" enemy=0");cleared=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        boolean changed=level!=p.serverLevel();
        if(changed){
            check(!newHost&&held&&p.position().distanceToSqr(previous)<.04,"wrong player reload");
            newHost=true;level=p.serverLevel();
        }
        long now=level.getGameTime();
        var front=ReedFront.get(level);var r=ReedPatrol.get(level);var book=VoyageBook.get(level);
        var officer=front.service(who,1);
        double stride=p.position().subtract(previous).horizontalDistance();
        check(!front.locked()&&!r.locked()&&!book.locked()&&batch.equals(front.batch())&&front.allegiance(who)==0&&
                front.orderSide()==0&&officer.rank()==ReedService.Rank.CAPTAIN&&officer.merit()==2&&!officer.pending()&&
                who.equals(p.getUUID())&&p.isAlive()&&p.getInventory().isEmpty()&&!p.isPassenger()&&!p.isInWall()&&
                !p.getAbilities().mayfly&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&stride<1.35&&
                book.coins(who)==6&&book.escorts.live(who)==null&&book.contract(who)==null&&
                now==level.getDayTime()&&(clock==0||changed||clock+1==now),"commission, observer or clock changed at "+p.position());
        previous=p.position();distance+=stride;
        truce=front.phase()==Phase.TRUCE;
        observe(p,front,r,now);
        shift=p.isShiftKeyDown();clock=now;
    }
    private void move(Step next){step=next;age=0;}
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.30)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private boolean road(Minecraft mc,int d){var a=road.at(3,d);return go(mc,a.x(),a.z());}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String name,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+name);
        return !writing;
    }
    private RoadFighter body(Minecraft mc,int i){
        for(var e:mc.level.entitiesForRendering())if(e instanceof RoadFighter g&&g.isAlive()&&g.getUUID().equals(actors[i]))return g;
        return null;
    }
    private boolean look(Minecraft mc,int i){
        var g=body(mc,i);
        return g!=null&&walk.face(mc,g.getX(),g.getY()+1.3,g.getZ());
    }
    private int guard(Minecraft mc){return body(mc,0)!=null?0:1;}
    private static boolean usable(Button b){return b!=null&&b.active&&b.visible;}
    private void desk(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(age<6)return;
        if(step==Step.POST){
            var pos=ReedGate.post(1);
            if(mc.screen==null&&walk.face(mc,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5)&&
                    mc.hitResult instanceof BlockHitResult hit&&hit.getBlockPos().equals(pos)){
                mc.gameMode.useItemOn(mc.player,InteractionHand.MAIN_HAND,hit);move(Step.OPEN);
            }
            return;
        }
        if(!(mc.screen instanceof ReedGateClient ui))return;
        check(ui.side()==1&&ui.truce()&&ui.rank()==ReedService.Rank.CAPTAIN&&ui.merit()==2,"wrong gate register");
        switch(step){
            case OPEN->{if(usable(ui.fileButton())){move(Step.FILE);press(ui,ui.fileButton());}}
            case FILE->{if(usable(ui.patrolButton())){
                check(ui.patrol().state()==ReedPatrol.State.NONE,"duplicate issue");
                if(mixed&&!cancelled){
                    if(photo(mc,shot,"choice",usable(ui.patrolBowButton()))){
                        move(Step.CANCEL);press(ui,ui.patrolButton());
                    }
                }else if(!mixed||usable(ui.patrolBowButton())){
                    move(Step.TERMS);press(ui,mixed?ui.patrolBowButton():ui.patrolButton());
                }
            }}
            case CANCEL->{if(usable(ui.confirmButton())&&usable(ui.backButton())){
                check(!signed&&run==null,"issued before signature");
                cancelled=true;move(Step.FILE);press(ui,ui.backButton());
                log("PBOW_CANCEL batch="+batch+" issued=false");
            }}
            case TERMS->{if(photo(mc,shot,"terms",usable(ui.confirmButton()))){
                signed=true;move(Step.ISSUE);press(ui,ui.confirmButton());
            }}
            case ISSUE->{if(photo(mc,shot,"issue",out&&ui.patrol().state()==ReedPatrol.State.OUT)){
                ui.onClose();move(Step.NORTH);
            }}
            default->throw new AssertionError(step);
        }
    }
    private void point(Minecraft mc,boolean hold){
        int i=guard(mc);var g=body(mc,i);var p=mc.player;
        if(g==null||clicks==(hold?1:2))return;
        if(p.distanceTo(g)>2.45){
            walk.go(mc,g.getX(),g.getZ(),2.05);return;
        }
        mc.options.keyShift.setDown(hold);
        if(!look(mc,i)||p.isShiftKeyDown()!=hold||shift!=hold||!p.onGround()||
                p.getDeltaMovement().horizontalDistance()>.004||!(mc.hitResult instanceof EntityHitResult hit)||
                hit.getEntity()!=g||!p.hasLineOfSight(g)||!p.getMainHandItem().isEmpty())return;
        clicks++;
        KeyMapping.click(mc.options.keyUse.getKey());
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))move(Step.BACK);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);mc.options.keySprint.setDown(false);
        mc.options.keyShift.setDown(step==Step.HOLD&&clicks==1&&order==null);
        if(++age%250==0)log("ORDER_WAIT step="+step+" at="+clock+" feet="+mc.player.position()+
                " ready="+ready+" hp="+enemy+" clicks="+clicks);
        check(age<(step==Step.WAIT?5300:1700),"patrol timeout "+step+" at "+mc.player.position());
        switch(step){
            case STREET->{if(go(mc,746.5,38.5))move(Step.CENTRE);}
            case CENTRE->{if(go(mc,800.5,38.5))move(Step.EAST);}
            case EAST->{if(road(mc,0)){metres=20;move(Step.ROAD);}}
            case ROAD->{if(road(mc,metres)&&(metres+=20)>160)move(Step.WAIT);}
            case WAIT->{walk.face(mc,1109.5,ReedGate.center().getY()+2,75.5);if(truce)move(Step.TURN);}
            case TURN->{if(go(mc,1109.5,65.5))move(Step.ARCH);}
            case ARCH->{if(go(mc,1109.5,76.5))move(Step.POST);}
            case POST,OPEN,FILE,CANCEL,TERMS,ISSUE->desk(mc,shot);
            case NORTH->{if(go(mc,1109.5,65.5))move(Step.FORK);}
            case FORK->{if(road(mc,160)){metres=140;move(Step.COLUMN);}}
            case COLUMN->{if(road(mc,metres)){
                if(metres==95)move(Step.AIM);else metres=Math.max(95,metres-20);
            }}
            case AIM->{if(photo(mc,shot,"file",age>=12&&look(mc,0)))move(Step.HOLD);}
            case HOLD->{point(mc,true);if(order!=null)move(Step.SETTLE);}
            case SETTLE->{if(photo(mc,shot,"held",held&&look(mc,0)))move(Step.AWAY);}
            case AWAY->{if(road(mc,114)&&photo(mc,shot,"away",away>12&&ready&&look(mc,1))){
                reload=AtlasSmokeFreeMarchSave.patrol(mc,save,scratch,seed,this);move(Step.SAVE);
            }}
            case BACK->{if(photo(mc,shot,"return",rejoined&&ready&&age>=12&&look(mc,1)))move(Step.BAIT);}
            case BAIT->{if(!engaged)road(mc,85);else move(Step.RETURN);}
            case RETURN->{if(road(mc,102))move(Step.FIGHT);}
            case FIGHT->{if(photo(mc,shot,"fight",engaged&&(look(mc,BANDIT)||cleared&&look(mc,guard(mc)))))move(Step.REFORM);}
            case REFORM->{if(photo(mc,shot,"reform",cleared&&ready&&look(mc,guard(mc))))move(Step.RECALL);}
            case RECALL->{point(mc,false);if(recalled)move(Step.FOLLOW);}
            case FOLLOW->{if(photo(mc,shot,"follow",age>=15&&look(mc,guard(mc)))){metres=80;move(Step.END);}}
            case END->{if(road(mc,metres)){if(metres==0)move(Step.HOME);else metres-=20;}}
            case HOME->{if(photo(mc,shot,"home",home&&age>=15))move(Step.DONE);}
            case DONE->{return age>=8&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(home&&rejoined&&reload.done()&&recalled&&cleared&&away>12&&distance>560&&clicks==2&&
                p.getInventory().isEmpty()&&p.isAlive()&&step==Step.DONE,"incomplete patrol");
        log("REGIONAL_PATROL_ORDER_OK batch="+batch+" run="+run+" owner=true prior=2 posted=true returned=true"+
                " clicks=2 orders=2 silver=6 natural=true walked="+distance);
    }
}
