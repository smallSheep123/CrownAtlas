package cn.crownatlas;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.check;
import static cn.crownatlas.AtlasSmoke.log;
import static cn.crownatlas.EscortLedger.*;

/** Isolated survival QA. Four empty-handed woodland deliveries, then back
 * to the original house. Only the existing game menus can change money. */
final class AtlasSmokeHouseEarned {
    private static final List<String> RECEIPTS=List.of("regional_house_earn_1","regional_house_earn_2",
            "regional_house_earn_3","regional_house_earn_4");
    private static final List<Stage> ORDER=List.of(Stage.ROAD,Stage.FORK,Stage.WOODS,Stage.CLEAR,Stage.ARRIVED,Stage.HOME);
    private enum Step { STREET, FARM, TALK, START, NORTH, FORK, FOREST, SHELTER, KEEPER, GIVE,
        RECEIPT, REOPEN, CHECK, BACK, BEND, SOUTH, POST, WAIT }
    final AtlasSmokeHouseSteps steps;
    private final UUID owner;
    private final long started;
    private final HashSet<UUID> runs=new HashSet<>();
    private final HashSet<Long> offers=new HashSet<>();
    private volatile Stage stage=Stage.HOME;
    private volatile int merchant=-1,keeper=-1,paid;
    private volatile double metres;
    private volatile boolean home;
    private UUID active;
    private int transitions,still,lowestFood=20;
    private float lowestHealth=20;
    private AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(true);
    private Step step=Step.STREET;
    private int age,round=1;
    private double returning=Double.NaN;

    AtlasSmokeHouseEarned(ServerPlayer p){
        owner=p.getUUID();
        started=p.serverLevel().getGameTime();
        clock(p);
        steps=new AtlasSmokeHouseSteps(p);
        log("HOUSE_EARN_BEGIN balance=6 started="+started+" day="+p.serverLevel().getDayTime()+
                " health="+p.getHealth()+" food="+p.getFoodData().getFoodLevel());
    }
    List<String> frames(List<String> original){
        var shots=new ArrayList<>(original);
        shots.addAll(1,RECEIPTS);
        return List.copyOf(shots);
    }
    void observe(ServerPlayer p,Vec3 last){steps.end(p,last,paid==3&&stage==Stage.WOODS);}
    void clock(ServerPlayer p){
        var level=p.serverLevel();
        check(level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&level.getDayTime()==level.getGameTime(),
                "non-natural clock day="+level.getDayTime()+" game="+level.getGameTime());
        lowestFood=Math.min(lowestFood,p.getFoodData().getFoodLevel());
        lowestHealth=Math.min(lowestHealth,p.getHealth());
        check(p.isAlive()&&lowestFood>0,"unfit for delivery health="+lowestHealth+" food="+lowestFood);
    }
    // Server player END. Never create a ledger row for a player without a contract.
    boolean sample(ServerPlayer p,VoyageBook book){
        var level=p.serverLevel();long now=level.getGameTime();
        if(now%5==0){
            if(level.getEntity(Wayfarer.stableId(level,EscortMarch.FARM)) instanceof Wayfarer m)merchant=m.getId();
            if(level.getEntity(Wayfarer.stableId(level,EscortMarch.INN)) instanceof Wayfarer k)keeper=k.getId();
        }
        check(!book.house.sold()&&p.getInventory().isEmpty()&&!p.isInWaterOrBubble(),
                "unexpected property, inventory or movement on foot "+p.position());
        var c=book.escorts.live(owner);
        if(c==null){
            check(transitions==0&&book.coins(owner)==6,"lost orders or early credit");
            return false;
        }
        if(stage!=c.stage){
            check(transitions<24&&ORDER.get(transitions%6)==c.stage,"unexpected escort stage "+stage+" -> "+c.stage);
            if(c.stage==Stage.ROAD){
                check(c.run!=null&&runs.add(c.run),"repeated contract");
                active=c.run;
            }
            if(c.stage==Stage.HOME){
                check(active!=null&&c.run==null&&c.last==Result.DELIVERED&&c.delivered==paid+1,
                        "not a single completed contract");
                paid++;
            }
            log("HOUSE_EARN_STAGE tick="+now+" order="+active+" stage="+c.stage+" paid="+paid+
                    " silver="+book.coins(owner)+" revision="+c.revision+" at="+p.position()+
                    " health="+p.getHealth()+" food="+p.getFoodData().getFoodLevel());
            transitions++;stage=c.stage;
        }
        check(c.delivered==paid&&c.failed==0&&c.count()==0&&c.food==0&&c.dead==0&&
                book.coins(owner)==6+6L*paid&&(!c.active()||active.equals(c.run)&&c.hp[MULE]>0),
                "wrong receipt count, wallet, mule or company");
        if(c.stage==Stage.WOODS||c.stage==Stage.CLEAR||c.stage==Stage.ARRIVED)
            check(c.woods,"took the exposed road");
        metres=c.metres;
        if(!home)return false;
        check(paid==4&&transitions==24&&runs.size()==4&&c.stage==Stage.HOME&&book.coins(owner)==30,
                "incomplete natural earnings");
        still=p.onGround()&&HouseOffer.local(p)&&p.getDeltaMovement().horizontalDistanceSqr()<.00004?still+1:0;
        if(still<6)return false;
        steps.finish(p);
        log("HOUSE_EARN_HOME silver=30 jobs=4 elapsed="+(now-started)+" feet="+p.position()+
                " minFood="+lowestFood+" minHealth="+lowestHealth);
        return true;
    }

    private void next(){step=Step.values()[step.ordinal()+1];age=0;}
    private boolean meet(Minecraft mc,int id,String key){
        if(mc.screen!=null||!(mc.level.getEntity(id) instanceof Wayfarer person)||!key.equals(person.identity())||
                !walk.face(mc,person.getX(),person.getY()+1.17,person.getZ())||
                !(mc.hitResult instanceof EntityHitResult target)||target.getEntity()!=person)return false;
        check(mc.gameMode.interact(mc.player,person,InteractionHand.MAIN_HAND).consumesAction(),
                "conversation refused at "+mc.player.position());
        return true;
    }
    private EscortClient.Panel panel(Minecraft mc,Place at,Stage when,int completed){
        if(!(mc.screen instanceof EscortClient.Panel ui)||offers.contains(ui.offer.token()))return null;
        var v=ui.offer;
        check(v.place()==at&&v.team().stage==when&&v.team().delivered==completed&&
                v.team().failed==0&&v.team().count()==0&&v.cash()==6+6L*completed,
                "unexpected menu "+step+" "+v.place()+" "+v.team().stage+" "+v.cash());
        return ui;
    }
    private void click(Minecraft mc,Place at,Stage when,Act act){
        var ui=panel(mc,at,when,round-1);
        if(ui==null)return;
        var b=ui.button(act,0);
        check(b!=null&&b.active&&b.visible,"no active "+act);
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(ui.getChildAt(x,y).orElse(null)==b&&offers.add(ui.offer.token())&&ui.mouseClicked(x,y,0),
                "covered, repeated or ignored "+act);
        ui.mouseReleased(x,y,0);next();
    }
    private void receipt(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean again){
        if(age<10||paid!=round)return;
        var ui=panel(mc,Place.SHELTER,Stage.HOME,round);
        if(ui==null)return;
        check(ui.offer.team().last==Result.DELIVERED&&ui.button(Act.GIVE,0)==null,"second payment offered");
        if(!again&&!photo.test(mc,RECEIPTS.get(round-1)))return;
        check(offers.add(ui.offer.token()),"stale receipt");
        log("HOUSE_EARN_RECEIPT n="+round+" reopened="+again+" silver="+ui.offer.cash()+" give=false");
        ui.onClose();next();
    }
    private boolean back(Minecraft mc){
        var p=mc.player;
        if(p.getX()<77)return walk.go(mc,5.5,.5,.44);
        var path=EscortTrail.route(true);
        returning=path.project(p.getX(),p.getZ(),Double.isNaN(returning)?path.length():returning);
        var aim=path.at(returning-2.7);
        walk.go(mc,aim.x(),aim.z(),.35);
        return false;
    }
    void drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        walk.stop(mc);
        int limit=switch(step){
            case NORTH,FOREST->2800;
            case BACK->1600;
            default->520;
        };
        check(++age<limit,"earn timeout "+step+" n="+round+" stage="+stage+" player="+mc.player.position()+
                " metres="+metres+" screen="+mc.screen+" aim="+mc.hitResult);
        switch(step){
            case STREET->{if(walk.go(mc,.5,47.5,.26))next();}
            case FARM->{if(walk.go(mc,2.34,47.35,.35))next();}
            case TALK->{if(meet(mc,merchant,EscortMarch.FARM))next();}
            case START->click(mc,Place.FARM,Stage.HOME,Act.START);
            case NORTH->{
                if(stage==Stage.FORK)next();
                else if(stage==Stage.ROAD)walk.follow(mc,metres,5.65,.48);
            }
            case FORK->{
                if(mc.screen==null&&age%15==1)KeyMapping.click(EscortClient.PARTY.getKey());
                if(age>=8)click(mc,Place.FIELD,Stage.FORK,Act.WOODS);
            }
            case FOREST->{
                if(stage==Stage.ARRIVED)next();
                else if(stage==Stage.WOODS||stage==Stage.CLEAR){
                    if(metres<EscortTrail.route(true).fork()+20)walk.follow(mc,metres,5.5,.68);
                    else walk.follow(mc,metres,5.3,.6);
                }
            }
            case SHELTER->{if(walk.go(mc,132.7,-.25,.46))next();}
            case KEEPER->{if(meet(mc,keeper,EscortMarch.INN))next();}
            case GIVE->click(mc,Place.SHELTER,Stage.ARRIVED,Act.GIVE);
            case RECEIPT->receipt(mc,photo,false);
            case REOPEN->{if(age>=16&&meet(mc,keeper,EscortMarch.INN))next();}
            case CHECK->receipt(mc,photo,true);
            case BACK->{if(back(mc))next();}
            case BEND->{if(walk.go(mc,1,4.8,.45))next();}
            case SOUTH->{
                if(round==4){if(walk.go(mc,.5,47.5,.26))next();}
                else if(walk.go(mc,2.34,46.9,.28)){
                    round++;returning=Double.NaN;walk=new AtlasSmokeTrailWalk(true);
                    step=Step.TALK;age=0;
                }
            }
            case POST->{
                if(walk.go(mc,-10.15,47.5,.26)&&mc.player.onGround()){
                    check(offers.size()==20,"missing fresh menu or receipt");
                    home=true;next();
                }
            }
            case WAIT->{}
        }
    }
    void verify(VoyageBook book){
        var c=book.escorts.live(owner);
        check(home&&runs.size()==4&&paid==4&&transitions==24&&c!=null&&c.delivered==4&&c.failed==0&&
                c.last==Result.DELIVERED&&c.stage==Stage.HOME&&c.run==null&&c.count()==0&&
                book.coins(owner)==0&&book.ownsHouse(owner),"earnings or purchase changed on reload");
    }
}
