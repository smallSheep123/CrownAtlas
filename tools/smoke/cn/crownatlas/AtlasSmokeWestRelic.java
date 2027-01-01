package cn.crownatlas;

import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestRoute.*;

/** The volunteer route owns the start, commission and real melee strike.
 * Only a successful, witnessed capture can pass this route. A failed
 * engagement stays failed: do not change the outcome to obtain a sample. */
final class AtlasSmokeWestRelic {
    static final List<String> FRAMES=List.of("watch","captain","invite","sworn","ready","strike",
            "victory","return","offer","bow","repeat").stream().map(s->"regional_west_relic_"+s).toList();
    private enum Step { VERGE,WATCH,ROAD,EAST,BACK,HILL,APPROACH,ASK,TAKE,SWITCH,REPEAT,DONE }
    private final AtlasSmokeWestJoin route;
    private final AtlasSmokeTrailWalk walk;
    private final Map<UUID,Integer> arrows=new HashMap<>();
    private final RoadFighter[] fired=new RoadFighter[24];
    private final int[] counts=new int[24],before=new int[24];
    private long first,second,last;
    private int source=-1,giver=-1,clicks;
    private volatile String fault;
    private volatile int hints,offers,given,repeat,unit;
    private volatile boolean won,away,close,delivered;
    private volatile Step step=Step.VERGE;
    private int age;
    private long clicked=-1;

    AtlasSmokeWestRelic(AtlasSmokeWestJoin route,AtlasSmokeTrailWalk walk){this.route=route;this.walk=walk;}
    void notice(String key){
        switch(key){
            case "journey.crownatlas.west.relic.hint" -> hints++;
            case "journey.crownatlas.west.relic.offer" -> offers++;
            case "journey.crownatlas.west.relic.given" -> given++;
            case "journey.crownatlas.west.relic.done" -> repeat++;
            case "journey.crownatlas.west.arrows.paid","journey.crownatlas.west.arrows.offer" -> fault="arrow sale";
        }
    }
    void shot(EntityJoinLevelEvent e,WestCampaign c){
        if(!(e.getEntity() instanceof AbstractArrow arrow)||!(arrow.getOwner() instanceof RoadFighter f)||
                !c.scene.belongs(f)||f.gateSide()!=4)return;
        int i=f.sandIndex();
        if(e.loadedFromDisk()||c.phase()!=WestCampaign.Phase.WAR||!SandFront.bow(i)||
                !f.isAlive()||!f.getMainHandItem().is(Items.BOW)||arrow.getDeltaMovement().length()<=.5||
                arrows.putIfAbsent(arrow.getUUID(),i)!=null||fired[i]!=null&&fired[i]!=f){
            fault="not an actual enemy shot";return;
        }
        fired[i]=f;counts[i]++;
    }
    void inspect(ServerPlayer p,WestCampaign c,PlayerInteractEvent.EntityInteract e){
        var f=c.scene.fighter(giver);long now=p.level().getGameTime();
        if(!close||f==null||f.getId()!=unit||f.gateSide()!=3||!p.hasLineOfSight(f)||e.getTarget()!=f||
                p.distanceTo(f)>3.4||!p.getMainHandItem().isEmpty()||e.getHand()!=InteractionHand.MAIN_HAND||
                p.isShiftKeyDown()!=(clicks!=1)||c.fight().relic.claimed()!=(clicks==2)||clicks>=3||
                clicks>0&&(now-last<8||now-last>200)){
            fault="invalid post-battle interaction "+clicks;return;
        }
        if(clicks==0)first=now;
        if(clicks==1)second=now;
        last=now;clicks++;
    }
    private void verifyItem(ServerPlayer p,WestCampaign c){
        var w=c.fight();var bag=p.getInventory();var arm=bag.getItem(0);
        int shots=counts[source],life=64-shots;
        var named=WestCampaign.msg("relic.name",SandColors.name(2));
        var lore=WestCampaign.msg("relic.record",SandColors.name(2),source/6+1,shots);
        var mark=arm.getTagElement(WestRelic.KEY);
        var display=arm.getTagElement("display");
        check(arm.is(Items.BOW)&&bag.countItem(Items.BOW)==1&&arm.getMaxDamage()-arm.getDamageValue()==life&&
                arm.hasCustomHoverName()&&arm.getHoverName().equals(named)&&display!=null&&
                display.getList("Lore",Tag.TAG_STRING).getString(0).equals(Component.Serializer.toJson(lore))&&
                mark!=null&&mark.getUUID("batch").equals(c.batch())&&mark.getUUID("owner").equals(p.getUUID())&&
                mark.getInt("shots")==shots&&mark.getInt("slot")==source&&w.hp(source)==0&&
                ItemStack.matches(arm,ItemStack.of(arm.save(new CompoundTag())))&&w.relic.claimed(),
                "incorrect bow, origin, durability or count");
    }
    void observe(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        check(fault==null&&!w.withdrawn(p.getUUID())&&w.ally(p.getUUID())==1&&p.isAlive(),
                "lost west volunteer: "+fault);
        if(!won){
            if(w.ended()==0)return;
            source=w.relic.source();
            check(w.winner()==1&&!w.pact()&&source>=0,
                    "no relic this battle; replay a fresh fight. winner="+w.winner()+" archer="+source+" arrows="+arrows.size());
            check(w.ended()==now&&w.hp(source)==0&&counts[source]>0&&counts[source]==w.spent(source)&&
                    fired[source]!=null&&fired[source].isDeadOrDying()&&fired[source].getUUID().equals(
                            RoadFighter.id(p.serverLevel(),SandFront.group(c.batch(),source),source%6))&&
                    !w.relic.claimed()&&p.getInventory().countItem(Items.BOW)==0,"no physical archer or prior bow");
            for(int i=0;i<24;i++){
                var body=c.scene.fighter(i);if(body!=null)before[i]=body.getId();
            }
            log("WEST_RELIC_SOURCE batch="+c.batch()+" at="+now+" slot="+source+
                    " actor="+fired[source].getUUID()+" shots="+counts[source]+" hp=0.0 alive=true");
            won=true;
        }
        if(!away&&p.position().distanceTo(CENTER)>82&&c.scene.vacant()){
            check(w.ended()>0&&!w.relic.claimed()&&p.getInventory().countItem(Items.BOW)==0,"premature delivery");
            away=true;
            log("WEST_RELIC_AWAY batch="+c.batch()+" at="+now+" range="+p.position().distanceTo(CENTER)+" visible=0");
        }
        if(away&&!close&&p.distanceToSqr(WATCH)<1.2){
            double best=Double.MAX_VALUE;
            for(int i=0;i<24;i++){
                var f=c.scene.fighter(i);
                if(f==null||before[i]==0||f.getId()==before[i]||!w.relic.present(c,p.getUUID(),i,now)||
                        !p.hasLineOfSight(f)||!WestMelee.inside(f.position()))continue;
                double d=p.distanceToSqr(f);
                if(d<best){giver=i;best=d;unit=f.getId();}
            }
            if(giver>=0){
                var man=c.scene.fighter(giver);
                check(man.getUUID().equals(RoadFighter.id(p.serverLevel(),SandFront.group(c.batch(),giver),giver%6))&&
                        w.hp(giver)>0&&man.getHealth()==w.hp(giver),"replaced survivor");
                log("WEST_RELIC_RETURN batch="+c.batch()+" at="+now+" slot="+giver+
                        " actor="+man.getUUID()+" old="+before[giver]+" new="+unit);
                close=true;
            }
        }
        if(w.relic.claimed()){
            check(clicks>=2,"claimed on inquiry");
            verifyItem(p,c);
            if(!delivered){
                log("WEST_RELIC_BOW batch="+c.batch()+" asked="+first+" given="+second+" source="+
                        source+" by="+giver+" life="+(64-counts[source])+" count=1");
                delivered=true;
            }
        }else check(clicks<2&&p.getInventory().countItem(Items.BOW)==0,"no delivery or stray bow");
    }

    private void speak(Minecraft mc,BiPredicate<Minecraft,String> shot,long tick,boolean low){
        var p=mc.player;
        boolean shift=step!=Step.TAKE;
        mc.options.keyShift.setDown(shift);
        if(!(mc.level.getEntity(unit) instanceof RoadFighter f)||!f.isAlive())return;
        if(clicked<0&&p.distanceTo(f)>2.75){walk.go(mc,f.getX(),f.getZ(),1.8);return;}
        boolean aimed=route.face(mc,f);
        if(clicked<0){
            if(!aimed||low!=shift||p.isShiftKeyDown()!=shift||!p.getMainHandItem().isEmpty()||!p.onGround())return;
            check(f.gateSide()==3&&!f.visibleEnemy()&&p.hasLineOfSight(f)&&
                    mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"missed allied soldier");
            clicked=tick;
        }
        int shotId=step==Step.ASK?8:step==Step.TAKE?9:10;
        boolean heard=step==Step.ASK?offers==1&&!delivered:step==Step.TAKE?
                given==1&&delivered&&p.getMainHandItem().is(Items.BOW):repeat==1;
        if(route.photo(mc,shot,shotId,heard&&aimed&&tick-clicked>=10)){
            clicked=-1;
            step=step==Step.ASK?Step.TAKE:step==Step.TAKE?Step.SWITCH:Step.DONE;
        }
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot,long tick,boolean low){
        var p=mc.player;
        if(++age%300==0)log("WEST_RELIC_WALK step="+step+" at="+tick+" feet="+p.position()+" unit="+unit);
        check(age<3600&&tick<21800,"relic stalled "+step+" feet="+p.position());
        switch(step){
            case VERGE->{if(route.go(mc,WATCH.x,WATCH.z))step=Step.WATCH;}
            case WATCH->{
                if(route.photo(mc,shot,6,walk.face(mc,CENTER.x,79.5,CENTER.z)&&won&&hints==1))step=Step.ROAD;
            }
            case ROAD->{if(route.go(mc,WATCH.x,7998.78))step=Step.EAST;}
            case EAST->{if(route.go(mc,11543.5,7996.5)&&away)step=Step.BACK;}
            case BACK->{if(route.go(mc,WATCH.x,7998.78))step=Step.HILL;}
            case HILL->{
                if(route.go(mc,WATCH.x,WATCH.z)&&close){
                    KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());step=Step.APPROACH;
                }
            }
            case APPROACH->{
                if(!(mc.level.getEntity(unit) instanceof RoadFighter f))break;
                if(p.distanceTo(f)>2.6)route.go(mc,f.getX(),f.getZ());
                else if(route.photo(mc,shot,7,route.face(mc,f)&&p.getMainHandItem().isEmpty()&&p.onGround()))step=Step.ASK;
            }
            case ASK,TAKE,REPEAT->speak(mc,shot,tick,low);
            case SWITCH->{KeyMapping.click(mc.options.keyHotbarSlots[2].getKey());step=Step.REPEAT;}
            case DONE->{return true;}
        }
        return false;
    }
    void verify(ServerPlayer p,WestCampaign c,WestCampaign copy){
        verifyItem(p,c);
        check(step==Step.DONE&&fault==null&&won&&away&&close&&delivered&&clicks==3&&hints==1&&offers==1&&
                given==1&&repeat==1&&copy.fight().relic.claimed()&&copy.fight().relic.source()==source&&
                copy.fight().winner()==1&&p.isAlive()&&VoyageBook.get(p.serverLevel()).coins(p.getUUID())==6,
                "missing handover, duplicate prevention or persistent record");
        log("REGIONAL_WEST_RELIC_OK batch="+c.batch()+" at="+p.level().getGameTime()+" repeat="+last+
                " clicks=3 donated=1 count=1 silver=6 roundtrip=true");
    }
}
