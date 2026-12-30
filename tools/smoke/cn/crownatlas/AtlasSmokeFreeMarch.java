package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Walk, fight and change from a voluntary detail to a paid escort.
 * All movements are ordinary W presses. Only the NPC or K panel issues orders.
 * No progress, loot, skill, damage, tick or position is written by the test. */
final class AtlasSmokeFreeMarch implements AtlasSmokeRegional {
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final boolean patrol;
    private final int hires;
    private final Act follow,stand;
    private final Predicate<EscortWire.View> following;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private final AtlasSmokeMarchSight sight=new AtlasSmokeMarchSight();
    private final AtlasSmokeVeterans veterans=new AtlasSmokeVeterans();
    private final UUID[] guardId=new UUID[GUARDS];
    private final int[] bodyId=new int[GUARDS];
    private final Vec3[] previous=new Vec3[GUARDS];
    private final List<String> orders=new ArrayList<>();
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile int merchant=-1,keeper=-1,dead,alive,group,silver;
    private volatile boolean formed,quiet,hit,injured,woodland,paid,convoy;
    private volatile float[] savedHealth;
    private volatile int sentries=3;
    private boolean contactShot,contactPending,refused,outsideReload;
    private volatile boolean recalling;
    private boolean recalled;
    private volatile double metres;
    private volatile Stage stage=Stage.HOME;
    private volatile int step;
    private int age;
    private double woodPosition=EscortTrail.route(true).fork();
    private long token;
    private Vec3 feet;
    private double walked,peak;
    private UUID job;
    private final List<String> frames;

    AtlasSmokeFreeMarch(ServerPlayer p,Path save,String scratch,long seed,boolean patrol,
                        Act follow,Act stand,Predicate<EscortWire.View> following){
        owner=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        this.patrol=patrol;hires=patrol?1:3;
        this.follow=follow;this.stand=stand;this.following=following;
        var photos=new ArrayList<>(List.of("regional_march_hires","regional_march_line"));
        if(!patrol)photos.add("regional_march_woods");
        photos.addAll(List.of("regional_march_contact","regional_march_stop","regional_march_back",
                patrol?"regional_march_escort":"regional_march_delivery"));
        if(!patrol)photos.add("regional_march_veterans");
        frames=List.copyOf(photos);
        feet=p.position();
        var b=VoyageBook.get(p.serverLevel());
        check(follow.name().equals("FOLLOW")&&stand.name().equals("STAND_DOWN")&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.serverLevel().getDifficulty()==Difficulty.NORMAL&&
                p.getInventory().isEmpty()&&!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null,
                "expected survival, Normal difficulty and a fresh purse");
    }
    @Override public List<String> frames(){return frames;}
    private static final AABB REGION=new AABB(-20,58,-42,156,113,82);
    private void freeBodies(ServerPlayer p,Company c){
        var l=p.serverLevel();
        int mask=0;
        boolean close=true,eastOfBend=true;
        for(var g:l.getEntitiesOfClass(RoadFighter.class,REGION,f->f.isAlive()&&!f.raider())){
            int i=g.slot();
            sight.observe(p,g);
            if(!patrol)veterans.rookie(g,c);
            check(owner.equals(g.owner())&&i<hires&&(mask&(1<<i))==0&&!g.isInWall()&&c.hp[i]>0&&
                    g.freelance()&&!g.isPushable()&&!RoadCompany.hostile(g,p)&&
                    g.getHealth()==c.hp[i]&&g.gear()==(c.kit(i)?1:0),"duplicate, obstructed or stale guard "+i);
            mask|=1<<i;
            if(guardId[i]==null){
                guardId[i]=g.getUUID();bodyId[i]=g.getId();
                check(p.distanceToSqr(g)>=2*2,"materialised on top of the player");
            }else if(recalling&&!recalled){
                // Reloading the level creates a new transient actor, but the
                // deterministic volunteer UUID still identifies the same hire.
                check(patrol&&i==0&&p.distanceToSqr(g)>=2*2,"bad second call");
                bodyId[i]=g.getId();previous[i]=null;recalled=true;
            }
            check(guardId[i].equals(g.getUUID())&&bodyId[i]==g.getId(),"replaced rather than walked "+i);
            if(previous[i]!=null){
                var delta=g.position().subtract(previous[i]);
                check(delta.horizontalDistance()<.72&&Math.abs(delta.y)<1.15,"guard teleported "+delta);
            }
            previous[i]=g.position();
            if(g.distanceToSqr(p)>100)close=false;
            if(g.getX()<21||Math.abs(g.getZ())>4)eastOfBend=false;
            if(g.getLastHurtByMob() instanceof RoadFighter r&&r.raider()&&g.getHealth()<FULL)injured=true;
        }
        for(var r:l.getEntitiesOfClass(RoadFighter.class,REGION,RoadFighter::raider)){
            if(r.getLastHurtByMob() instanceof RoadFighter g&&!g.raider()&&owner.equals(g.owner())&&
                    g.getUUID().equals(guardId[g.slot()])&&r.getHealth()<FULL)hit=true;
        }
        group=Integer.bitCount(mask);
        if(!formed&&group==hires&&close&&eastOfBend&&p.getX()>29)formed=true;
        quiet=close&&group==c.count();
        var free=VoyageBook.get(l).march.free;
        if(group==0)check(!free.accompanied(p),"menu toggle counted as a physical defender");
        if(formed&&quiet&&group>0)check(free.accompanied(p)&&free.gathered(p)==group,
                "formed detail missing from the party");
        if(formed&&(step>=9&&step<=18||step>=37&&step<=39||step==44)){
            check(group==hires&&c.dead==0,"lost a guard before stand-down: present="+group+" dead="+c.dead);
            if(step<=12||step==15||step==16)check(!injured&&!hit,"premature fight");
        }
        if(c.dead>0)injured=true;
        if(!patrol&&p.getX()>=94&&p.getZ()<-15){
            var sentries=l.getEntitiesOfClass(RoadFighter.class,REGION,f->f.raider()&&f.isAlive());
            check(sentries.size()==3&&sentries.stream().allMatch(f->f.getHealth()==FULL&&f.arrowsSpent()==0)
                    &&RoadCamp.state(l)==3&&!injured&&!hit,"forest path drew the camp into combat");
            woodland=true;
        }
    }
    private void unchanged(Company c){
        check(savedHealth!=null&&c.count()==hires&&c.dead==0,"lost part of the roster");
        for(int i=0;i<GUARDS;i++)check(c.issue[i]==(i<hires?1:0)&&c.hp[i]==savedHealth[i],
                "replaced or healed guard "+i+" hp="+Arrays.toString(c.hp));
    }
    private void convoy(ServerPlayer p,Company c){
        var l=p.serverLevel();
        check(reload!=null&&reload.done()&&c.failed==0&&c.stage!=Stage.FIGHT&&c.hp[MULE]==FULL,
                "unexpected convoy or combat");
        unchanged(c);
        if(job==null)job=c.run;
        check(job!=null&&job.equals(c.run),"duplicate job");
        for(int i=0;i<hires;i++)check(guardId[i]!=null&&l.getEntity(guardId[i])==null,
                "old guard survived into the convoy");
        if(c.metres<12)return;
        var actual=l.getEntitiesOfClass(RoadFighter.class,REGION,f->f.isAlive()&&!f.raider());
        var mules=l.getEntitiesOfClass(RoadMule.class,REGION,f->f.isAlive());
        check(actual.size()==hires&&mules.size()==1&&mules.get(0).getUUID().equals(RoadMule.id(l,job)),
                "wrong number of escorts on the road");
        for(int i=0;i<hires;i++)check(l.getEntity(RoadFighter.id(l,job,i)) instanceof RoadFighter g&&
                actual.contains(g)&&g.slot()==i&&owner.equals(g.owner())&&job.equals(g.run())&&!g.freelance()&&
                g.getHealth()==savedHealth[i]&&g.isAlive()&&!g.isInWall(),"lost guard "+i+" at handoff");
        if(c.stage==Stage.FORK)check(!patrol&&c.ate&&c.food==0&&c.morale==75,"wrong meal at fork");
        if(!convoy&&c.metres>=15){
            convoy=true;
            log("FREE_MARCH_CONVOY id="+job+" hires="+hires+" bodies="+actual.size()+" hp="+
                    Arrays.toString(savedHealth)+" metres="+c.metres);
        }
    }
    @Override public void sample(ServerPlayer p){
        var gate=reload;
        if(gate!=null&&!gate.done())return;
        if(!owner.equals(p.getUUID())||p.isRemoved())return;
        check(p.isAlive()&&!p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall(),"lost player");
        double stride=p.position().subtract(feet).horizontalDistance();
        check(stride<.72&&Math.abs(p.getY()-feet.y)<1.15,"observer discontinuity "+feet+" -> "+p.position());
        walked+=stride;peak=Math.max(peak,stride);feet=p.position();
        var l=p.serverLevel();
        if(l.getEntity(Wayfarer.stableId(l,EscortMarch.FARM)) instanceof Wayfarer a)merchant=a.getId();
        if(l.getEntity(Wayfarer.stableId(l,EscortMarch.INN)) instanceof Wayfarer a)keeper=a.getId();
        var b=VoyageBook.get(l);
        var c=b.escorts.live(owner);
        check(!b.locked(),"purse locked");
        silver=(int)b.coins(owner);
        if(c==null)return;
        stage=c.stage;metres=c.metres;alive=c.count();dead=c.dead;
        if(!c.active()&&c.delivered==0){
            check(c.stage==Stage.HOME&&c.last==Result.NONE&&c.run==null&&c.failed==0&&c.hp[MULE]==0&&
                    c.metres==0&&!c.spoils&&c.recovered.isEmpty()&&b.escorts.tomorrow(l.getDayTime())==2&&
                    l.getEntitiesOfClass(RoadMule.class,REGION).isEmpty(),"free walk silently took a contract");
            freeBodies(p,c);
            sentries=RoadCamp.state(l);
            if(savedHealth!=null)unchanged(c);
        }else if(c.active()){
            convoy(p,c);
        }else{
            paid=c.delivered==1&&c.failed==0&&c.last==Result.DELIVERED&&silver==7;
            if(!patrol&&step>=45){
                unchanged(c);
                veterans.sample(p,c,guardId,job);
            }
        }
    }
    private EscortClient.Panel panel(Minecraft mc){
        return mc.screen instanceof EscortClient.Panel ui&&ui.offer.token()!=token?ui:null;
    }
    private void k(Minecraft mc){if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());}
    private boolean talk(Minecraft mc,int id){
        if(!(mc.level.getEntity(id) instanceof Wayfarer w)||!walk.face(mc,w.getX(),w.getY()+1.17,w.getZ())||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=w)return false;
        return mc.gameMode.interact(mc.player,w,InteractionHand.MAIN_HAND).consumesAction();
    }
    private void press(EscortClient.Panel ui,Act act,int i){
        var b=ui.button(act,i);
        check(b!=null&&b.visible&&b.active,"missing order "+act);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(x>=0&&y>=0&&x<ui.width&&y<ui.height&&ui.getChildAt(x,y).orElse(null)==b,"covered order "+act);
        token=ui.offer.token();
        check(ui.mouseClicked(x,y,0),"rejected order "+act);
        ui.mouseReleased(x,y,0);orders.add(act.name());
        log("FREE_MARCH_CLICK act="+act+" slot="+i);
    }
    private void next(){step++;age=0;}
    private void jumpTo(int phase){step=phase;age=0;}
    private boolean woods(Minecraft mc,boolean returning){
        var p=mc.player;
        var path=EscortTrail.route(true);
        woodPosition=path.project(p.getX(),p.getZ(),woodPosition);
        if(returning?p.getX()<=76:p.getX()>=95.5)return true;
        var next=path.at(woodPosition+(returning?-2.25:2.25),returning?-.6:.3);
        walk.go(mc,next.x(),next.z(),.3);
        return false;
    }
    private boolean acknowledged(Minecraft mc,boolean expected){
        if(age<10)return false;
        if(mc.screen==null)return true;
        var ui=panel(mc);
        if(ui==null)return false;
        check(following.test(ui.offer)==expected,"follow toggle not acknowledged");
        ui.onClose();return true;
    }
    // Frame both sides under the actual client camera during a live exchange.
    private void contact(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        check(p.getHealth()>5&&alive==hires,"party overrun before a safe withdrawal");
        RoadFighter friend=null,foe=null;
        double closest=5*5;
        var enemies=mc.level.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(13),
                f->f.isAlive()&&f.raider()&&p.hasLineOfSight(f));
        for(int i=0;i<hires;i++){
            if(!(mc.level.getEntity(bodyId[i]) instanceof RoadFighter g)||!g.isAlive()||g.raider()||
                    !g.getUUID().equals(guardId[i])||!p.hasLineOfSight(g))continue;
            for(var r:enemies)if(g.distanceToSqr(r)<closest){
                friend=g;foe=r;closest=g.distanceToSqr(r);
            }
        }
        boolean aligned=sight.aim(mc,walk,enemies,hit&&injured);
        if(aligned&&friend!=null&&age>=6&&friend.freelance()&&!foe.freelance()&&
                friend.hasCustomName()&&foe.hasCustomName()&&
                !friend.getName().getString().equals(foe.getName().getString()))contactPending=true;
        if(contactPending&&!contactShot)contactShot=capture.test(mc,"regional_march_contact");
        if(age%50==0)log("FREE_MARCH_FIGHT age="+age+" allies="+group+" sentries="+enemies.size()+
                " injured="+injured+" hit="+hit+" photo="+contactShot+" feet="+p.position()+" "+sight.combat());
        if(hit&&injured&&contactShot&&sight.complete()){
            log("FREE_MARCH_AIM hires="+hires+" "+sight.combat());
            next();
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(reload!=null&&!reload.done()){
            if(reload.rejoin(mc)){merchant=-1;next();}
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        check(++age<(step==30||step==32?2300:620),
                "free march phase="+step+" group="+group+" at="+mc.player.position()+" stage="+stage+
                        " quiet="+quiet+" hit="+hit+" injured="+injured+" guardFeet="+Arrays.toString(previous));
        var ui=panel(mc);
        switch(step){
            case 0->{if(age>20&&walk.go(mc,2.34,47.35,.35))next();}
            case 1->{if(talk(mc,merchant))next();}
            case 2->{
                if(ui==null||age<6)break;
                var v=ui.offer;
                check(v.place()==Place.FARM&&!following.test(v)&&!v.team().active(),"unexpected farm offer");
                if(v.team().count()<hires){press(ui,Act.HIRE,v.team().count());age=0;}
                else if(patrol&&v.cash()==5){press(ui,Act.WEAPON,0);age=0;}
                else{
                    check(v.cash()==(patrol?1:3),"wrong starting spend");
                    ui.onClose();next();
                }
            }
            case 3->{
                k(mc);
                if(ui==null||age<9)break;
                check(!following.test(ui.offer)&&ui.offer.place()==Place.FIELD,"unexpected march");
                if(capture.test(mc,frames.get(0))){press(ui,follow,0);next();}
            }
            case 4->{if(acknowledged(mc,true))next();}
            case 5->{if(walk.go(mc,.95,5.5,.4))next();}
            case 6->{if(walk.go(mc,1.8,1.8,.4))next();}
            case 7->{if(walk.go(mc,5.5,.65,.4))next();}
            case 8->{if(walk.go(mc,36,.75,.4)&&formed&&quiet)jumpTo(patrol?9:44);}
            case 9->{
                if(walk.face(mc,patrol?29:33.6,83.9,.65)&&age>15&&capture.test(mc,frames.get(1)))next();
            }
            case 10->{if(walk.go(mc,68.6,1.95,.35))next();}
            case 11->{if(walk.go(mc,77,.5,.4))next();}
            case 12->{
                if(patrol)next();
                else if(woods(mc,false))jumpTo(15);
            }
            case 13->{if(walk.go(mc,84.85,2.25,.35))next();}
            case 14->{if(walk.go(mc,81.55,.45,.35))jumpTo(17);}
            case 15->{
                if(woodland&&quiet&&walk.face(mc,90,85.6,2.7)&&age>12&&capture.test(mc,"regional_march_woods"))next();
            }
            case 16->{if(woods(mc,true))jumpTo(13);}
            case 17->contact(mc,capture);
            case 18->{
                if(patrol){
                    // Just beyond the front guard's post radius. The blades
                    // have stopped, but the 80-tick pursuit still bars recall.
                    if(walk.go(mc,65,.55,.4))jumpTo(37);
                }else if(walk.go(mc,55,.55,.4))next();
            }
            case 19->{
                if(age<115||!quiet||group!=alive)break;
                k(mc);
                if(ui==null||age<124)break;
                check(ui.offer.team().count()==hires&&ui.offer.team().dead==0&&following.test(ui.offer),
                        "wrong free roster");
                if(!capture.test(mc,"regional_march_stop"))break;
                savedHealth=Arrays.copyOf(ui.offer.team().hp,GUARDS);
                unchanged(ui.offer.team());
                boolean wounded=false;
                for(int i=0;i<hires;i++)if(savedHealth[i]<FULL)wounded=true;
                check(wounded,"no visible wound on the party screen");
                log("FREE_MARCH_STAND hires="+hires+" hp="+Arrays.toString(savedHealth)+" foes="+sentries);
                press(ui,stand,0);
                next();
            }
            case 20->{if(acknowledged(mc,false)&&group==0)next();}
            case 21->{
                if(age>=12&&group==0)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,false);
            }
            case 22->{
                k(mc);
                if(ui==null||age<10)break;
                unchanged(ui.offer.team());
                check(!following.test(ui.offer)&&group==0&&ui.offer.cash()==(patrol?1:3),"unexpected release on rejoin");
                if(!capture.test(mc,"regional_march_back"))break;
                if(patrol){
                    recalling=true;press(ui,follow,0);jumpTo(40);
                }else{ui.onClose();next();}
            }
            case 23->{if(walk.go(mc,5.5,.5,.44))next();}
            case 24->{if(walk.go(mc,1,4.8,.45))next();}
            case 25->{if(walk.go(mc,2.34,46.9,.28))next();}
            case 26->{if(talk(mc,merchant))next();}
            case 27->{if(ui!=null&&age>=8){if(!patrol)press(ui,Act.FOOD,0);next();}}
            case 28->{
                if(ui!=null&&age>=8){
                    unchanged(ui.offer.team());
                    check(ui.offer.cash()==1&&ui.offer.team().food==(patrol?0:3)&&!following.test(ui.offer),
                            "wrong supplies before signing");
                    press(ui,Act.START,0);jumpTo(30);
                }
            }
            case 30->{
                walk.follow(mc,metres,5.65,.48);
                if(patrol&&convoy&&capture.test(mc,"regional_march_escort")){walk.stop(mc);jumpTo(36);}
                else if(stage==Stage.FORK){walk.stop(mc);next();}
            }
            case 31->{
                k(mc);
                if(ui!=null&&age>18){
                    check(!patrol&&ui.offer.team().stage==Stage.FORK&&ui.offer.camp()==sentries&&
                            !following.test(ui.offer),"wrong fork");
                    press(ui,Act.WOODS,0);next();
                }
            }
            case 32->{walk.follow(mc,metres,5.5,.68);if(stage==Stage.ARRIVED){walk.stop(mc);next();}}
            case 33->{if(walk.go(mc,132.7,-.25,.46))next();}
            case 34->{if(talk(mc,keeper))next();}
            case 35->{
                if(ui==null||age<8)break;
                if(!paid){press(ui,Act.GIVE,0);age=0;}
                else if(ui.offer.cash()==7&&capture.test(mc,"regional_march_delivery")){ui.onClose();jumpTo(45);}
            }
            case 36->{if(age>=12&&mc.screen==null)return true;}
            case 37->{
                k(mc);
                if(ui==null||age<6)break;
                check(following.test(ui.offer)&&group==1,"lost guard in retreat");
                press(ui,stand,0);next();
            }
            case 38->{
                if(ui==null||age<5)break;
                check(following.test(ui.offer)&&group==1&&!ui.offer.team().active()&&
                        Waystation.msg("party.busy").equals(ui.offer.message()),"stood down or stale in combat");
                log("FREE_MARCH_REFUSED fighting=true hires=1 retained=1 contract=false");
                refused=true;ui.onClose();next();
            }
            case 39->{if(walk.go(mc,55,.55,.4))jumpTo(19);}
            case 40->{if(acknowledged(mc,true))next();}
            case 41->{if(walk.go(mc,34,.55,.4)&&group==1&&quiet)next();}
            case 42->{
                if(age>18&&group==1&&quiet)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,true);
            }
            case 43->{
                k(mc);
                if(ui==null||age<10)break;
                unchanged(ui.offer.team());
                check(!following.test(ui.offer)&&ui.offer.gathered()==0&&group==0&&ui.offer.cash()==1&&
                        ui.button(follow,0)!=null,"unexpected active detail on second rejoin");
                outsideReload=true;ui.onClose();jumpTo(23);
            }
            // Take two steps to the shoulder so the lead guard does not
            // obscure the two behind him in the evidence photograph.
            case 44->{if(walk.go(mc,36.5,3.15,.3)&&quiet)jumpTo(9);}
            case 45->{
                if(age<10)break;
                k(mc);
                if(ui==null||age<23)break;
                check(!following.test(ui.offer)&&ui.offer.cash()==7,"charged before recall");
                AtlasSmokeVeterans.record(ui.offer.team());
                press(ui,follow,0);next();
            }
            case 46->{if(acknowledged(mc,true))next();}
            // Continue away from the old picket along the clear eastern street.
            case 47->{if(walk.go(mc,147.5,.5,.4)&&veterans.ready())next();}
            case 48->{
                k(mc);
                if(ui==null||age<12)break;
                check(following.test(ui.offer)&&ui.offer.gathered()==3&&ui.offer.cash()==7,
                        "wrong veteran detail");
                unchanged(ui.offer.team());
                AtlasSmokeVeterans.record(ui.offer.team());
                if(veterans.hovered(ui)&&capture.test(mc,"regional_march_veterans")){
                    veterans.close();press(ui,stand,0);next();
                }
            }
            case 49->{if(acknowledged(mc,false))jumpTo(36);}
            default->throw new IllegalStateException("invalid phase "+step);
        }
        // The posed look back at the column (9) and the forest panorama
        // (15) are intentionally excluded from movement obstruction.
        boolean marching=step>=5&&step<=8||step>=10&&step<=14||step==16||step==18||
                step==39||step==41||step==44;
        sight.follow(mc,marching&&group>0&&mc.options.keyUp.isDown());
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var book=VoyageBook.get(p.serverLevel());
        var c=book.escorts.live(owner);
        check(formed&&reload!=null&&reload.done()&&alive==hires&&dead==0&&c!=null&&
                c.failed==0&&job!=null&&convoy&&group==0&&peak<.72&&walked>(patrol?257:465)&&
                contactShot&&hit&&injured,"unfinished free march");
        unchanged(c);
        sight.verify(p,hires);
        String actual=String.join(",",orders);
        if(patrol){
            String wanted="HIRE,WEAPON,FOLLOW,STAND_DOWN,STAND_DOWN,FOLLOW,START";
            check(actual.equals(wanted)&&refused&&recalled&&outsideReload&&
                    silver==1&&c.delivered==0&&!c.spoils&&c.stage==Stage.ROAD&&
                    c.recovered.isEmpty()&&job.equals(c.run)&&c.metres>=15&&p.getInventory().countItem(Items.IRON_SWORD)==1,
                    "failed free combat");
        }else{
            veterans.verify(p,guardId);
            check(actual.equals("HIRE,HIRE,HIRE,FOLLOW,STAND_DOWN,FOOD,START,WOODS,GIVE,FOLLOW,STAND_DOWN")&&woodland&&
                    !c.active()&&c.run==null&&paid&&c.delivered==1&&book.coins(owner)==7&&p.getInventory().isEmpty()&&
                    AtlasSmokeCamp.released(p.serverLevel(),owner,job),"failed handoff to normal escort");
            for(int i=0;i<GUARDS;i++)check(c.trips[i]==1,"wrong veteran");
        }
        log("FREE_MARCH_OK mode="+(patrol?"patrol":"march")+" rejoin=true hires="+hires+" dead="+dead+
                " injured="+injured+" counter="+hit+" convoy="+convoy+" deliveries="+c.delivered+" silver="+silver+
                " distance="+walked+" peak="+peak+" orders="+actual);
    }
}
