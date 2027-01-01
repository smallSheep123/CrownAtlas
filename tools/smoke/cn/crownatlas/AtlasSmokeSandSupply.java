package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.conflict.Conflict.Phase.*;

/** Full live hunt, two real logins and rear sale, then stay by the
 * coachman for the next battle. The only fixture skips part of the
 * truce AFTER verifying both the purse and the dispatch on rejoin. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandSupply implements AtlasSmokeRegional {
    private static final String ROOT="journey.crownatlas.sand.",NEWS=ROOT+"news.",PAD=ROOT+"supply.";
    private static final String FRAME="regional_sand_supply_";
    private static volatile WeakReference<AtlasSmokeSandSupply> active=new WeakReference<>(null);
    private enum Step { SELL, CHECK, WAIT, SPEAK, DESK, READ, FINISH }
    private final AtlasSmokeFleece journey;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID who;
    private final List<String> frames;
    private final HashSet<Long> tokens=new HashSet<>();
    private volatile Step step=Step.SELL;
    private volatile long clock,closed;
    private volatile SandSupply.Use used;
    private volatile SandSupply.Shipment shipment;
    private volatile boolean offered,tooltip;
    private volatile TranslatableContents ready,news,fares,benefit;
    private volatile int winner;
    private UUID batch;
    private Vec3 previous;
    private long first,delta,silver;
    private int arrows,meat;
    private Wayfarer actor;
    private int age,question,lines;

    AtlasSmokeSandSupply(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;who=p.getUUID();
        journey=new AtlasSmokeFleece(p,save,scratch,seed,new AtlasSmokeSandWagon());
        frames=Stream.concat(journey.frames().stream(),Stream.of("muster","used","result").map(k->FRAME+k)).toList();
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return frames;}
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents text))return;
        var key=text.getKey();
        if(a.step==Step.SELL){
            if(key.equals(PAD+"tip"))a.offered=true;
            if(key.equals(PAD+"ready")&&a.offered&&a.tooltip)a.ready=text;
        }else if(a.step==Step.READ){
            if(key.equals(NEWS+"fare"))a.fares=text;
            else if(key.startsWith(NEWS))a.news=text;
            else if(key.startsWith(PAD))a.benefit=text;
            else return;
            a.lines++;
        }
    }
    private static String arg(TranslatableContents text,int i){
        var item=text.getArgs()[i];
        return item instanceof Component c?c.getString():item.toString();
    }
    private boolean faction(TranslatableContents text){
        return text!=null&&arg(text,0).equals(SandColors.name(shipment.side()).getString());
    }
    private void skipTruce(ServerPlayer p){
        journey.verify(p);
        var l=p.serverLevel();var server=l.getServer();var f=SandFront.get(l);var b=VoyageBook.get(l);
        var home=save.getParent().getParent();
        long before=l.getGameTime();
        shipment=f.supply.queued();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(l)&&
                server.isSingleplayerOwner(p.getGameProfile())&&l==server.overworld()&&l.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                save.equals(home.resolve("saves").resolve(scratch))&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                scratch.equals(server.getWorldData().getLevelName())&&
                l.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.SANDFORD&&
                before==l.getDayTime()&&who.equals(p.getUUID())&&!b.locked()&&!f.locked()&&
                f.phase()==TRUCE&&f.remaining(before)>240&&shipment!=null&&shipment.matches(f)&&
                who.equals(shipment.source().owner())&&shipment.source().write().equals(b.save(new CompoundTag()).getCompound("sandFleece"))&&
                f.supply.current()==null&&f.supply.use()==null&&offered&&tooltip&&faction(ready),
                "requires clean isolated reloaded sale, buyer warning and receipt");
        previous=p.position();silver=b.coins(who);
        arrows=p.getInventory().countItem(Items.ARROW);meat=p.getInventory().countItem(Items.MUTTON);
        first=f.tick()+REST;clock=first-160;delta=clock-before;
        server.getWorldData().overworldData().setGameTime(clock);
        check(l.getGameTime()==clock&&l.getDayTime()==before&&f.remaining(clock)==160&&delta>0,
                "truce clock changed more than once");
        log("SUPPLY_DEPOT world="+scratch+" source="+shipment.source().batch()+" to="+shipment.post()+
                " side="+shipment.side()+" silver="+silver+" tip=true tooltip=true receipt=true before="+before+
                " at="+clock+" first="+first);
        step=Step.WAIT;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SELL){journey.sample(p);return;}
        if(p.isRemoved())return;
        if(step==Step.CHECK){skipTruce(p);return;}
        var l=p.serverLevel();var f=SandFront.get(l);var b=VoyageBook.get(l);var bag=p.getInventory();
        long t=l.getGameTime(),war=first+MUSTER;
        var stop=CoachMotion.station(shipment.post(),134);
        check(t>=clock&&t-clock<=1&&t==l.getDayTime()+delta&&l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&
                RoadCamp.single(l)&&p.isAlive()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.isPassenger()&&!p.getAbilities().mayfly&&!p.isInWall()&&p.distanceToSqr(stop.x(),stop.y(),stop.z())<36&&
                p.position().distanceToSqr(previous)<1.7&&who.equals(p.getUUID())&&b.coins(who)==silver&&
                !b.locked()&&!f.locked()&&f.allegiance(who)==0&&!f.scene.active()&&f.dressing()==null&&
                !b.wages.earned(who,f.batch(),1)&&!b.wages.earned(who,f.batch(),2)&&bag.countItem(Items.BOW)==1&&
                bag.countItem(Items.BROWN_WOOL)==0&&bag.countItem(Items.ARROW)==arrows&&bag.countItem(Items.MUTTON)==meat,
                "changed goods, allegiance, station or clock "+t);
        previous=p.position();
        if(t<first){
            check(f.phase()==TRUCE&&f.remaining(t)==first-t&&shipment.equals(f.supply.queued())&&
                    b.fleece.filled(f)&&f.supply.current()==null,"premature issue");
            clock=t;return;
        }
        if(batch==null){
            check(t==first&&f.phase()==STANDOFF&&f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32&&
                    !shipment.source().batch().equals(f.batch()),"no new formation");
            batch=f.batch();
            log("SUPPLY_FORM source="+shipment.source().batch()+" batch="+batch+" tick="+t+" men=12/12 west=3");
        }
        check(f.opened()==first&&batch.equals(f.batch())&&f.supply.queued()==null&&
                shipment.equals(f.supply.current())&&!b.fleece.filled(f),"duplicate supply or charge");
        // The original new-world spawn is near the hollow. Vanilla may
        // retain its spawn chunks, but must never run a distant formation.
        for(int i=0;i<LIMIT;i++)check(f.scene.fighter(i)==null&&f.last(i)==null,"distant body "+i);
        if(t<war+100){
            check(f.phase()==(t<war?STANDOFF:WAR)&&f.supply.use()==null,"used before combat");
        }else if(used==null){
            var hit=f.supply.use();
            check(t==war+100&&f.phase()==WAR&&hit!=null&&hit.slot()==(shipment.side()==1?0:3)&&
                    hit.before()==20&&hit.raw()>0&&hit.raw()<=16&&f.hp(hit.slot())==hit.after()&&
                    hit.after()-hit.raw()==Math.min(4,(hit.before()-hit.raw())*.5f),
                    "no matching physical damage reduction");
            log("SUPPLY_HIT batch="+batch+" tick="+t+" slot="+hit.slot()+" before="+hit.before()+
                    " raw="+hit.raw()+" after="+hit.after()+" pad="+(hit.after()-hit.raw()));
            used=hit;
        }else check(used.equals(f.supply.use()),"pad reused or lost");
        if(f.phase()==TRUCE&&closed==0){
            check(t==f.tick()&&t<=war+BATTLE&&used!=null&&f.alive(1)<12&&f.alive(2)<12&&
                    b.fleece.quote(b,f,who,t)!=null,"next truce cannot accept a new order");
            winner=f.owner();
            log("SUPPLY_TRUCE batch="+batch+" tick="+t+" winner="+winner+" spent=1 men="+f.alive(1)+"/"+f.alive(2));
            closed=t;
        }
        clock=t;
    }
    private void go(Step s){age=0;step=s;}
    private void answer(){
        String expected=switch(question){
            case 0->"muster";
            case 1->"battle";
            default->winner==1?"wheat":winner==2?"copper":"draw";
        };
        var pad=question==0?"waiting":"used";
        int west=Integer.parseInt(arg(fares,0)),south=Integer.parseInt(arg(fares,1));
        check(news.getKey().equals(NEWS+expected)&&benefit.getKey().equals(PAD+pad)&&faction(benefit)&&
                lines==(question+1)*3&&west==(winner==1?2:3)&&south==(winner==2?3:4),
                "misleading military report "+news+" "+benefit);
        if(question>0){
            var hit=used;
            check(hit!=null&&Double.parseDouble(arg(benefit,1))==hit.before()-hit.raw()&&
                    Double.parseDouble(arg(benefit,2))==hit.before()-hit.after(),"false pad figures");
        }
        log("SUPPLY_REPORT n="+(question+1)+" key="+expected+" benefit="+pad+" tick="+clock+
                " west="+west+" south="+south+" silver="+silver);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SELL){
            if(mc.screen instanceof WaystationClient.Desk ui&&ui.woolButton()!=null&&ui.woolButton().getTooltip()!=null)
                tooltip=true;
            if(journey.drive(mc,capture))step=Step.CHECK;
            return false;
        }
        if(step==Step.CHECK||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        check(++age<(step==Step.WAIT?2300:480)&&!mc.options.hideGui,"supply timeout "+step+" "+question+" "+clock);
        switch(step){
            case WAIT->{
                if(question==0?clock>=first+45:question==1?clock>=first+MUSTER+440:closed!=0&&clock>=closed+45)
                    go(Step.SPEAK);
            }
            case SPEAK->{
                var w=AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(shipment.post(),134));
                if(w==null)break;
                check(actor==null||actor==w,"changed receiving coachman");
                actor=w;go(Step.DESK);
            }
            case DESK->{
                if(age<10||!(mc.screen instanceof WaystationClient.Desk ui))break;
                var o=ui.offer;var ask=ui.newsButton();
                check(o.from()==shipment.post()&&o.to()==134&&o.cash()==silver&&o.wool()==0&&
                        o.fare()==Waystation.fare(o.from(),o.to())&&ui.woolButton()==null&&ui.actor==actor&&
                        actor.getUUID().equals(o.npc())&&ask!=null&&ask.active&&ask.visible&&tokens.add(o.token())&&
                        ui.getChildAt(ask.getX()+ask.getWidth()/2,ask.getY()+ask.getHeight()/2).orElse(null)==ask,
                        "wrong desk, stale buyer or inaccessible news");
                news=fares=benefit=null;
                go(Step.READ);AtlasSmokeHunt.press(ui,ask);
            }
            case READ->{
                if(age>=12&&mc.screen==null&&news!=null&&fares!=null&&benefit!=null&&
                        capture.test(mc,frames.get(frames.size()-3+question))){
                    answer();go(++question==3?Step.FINISH:Step.WAIT);
                }
            }
            case FINISH->{return age>=10&&mc.screen==null;}
            default->{}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        check(active.get()==this&&question==3&&tokens.size()==3&&lines==9&&closed>0&&
                step==Step.FINISH&&p.isAlive()&&used!=null&&actor!=null&&
                VoyageBook.get(p.serverLevel()).coins(who)==silver,"incomplete supply report");
        active.clear();
        log("REGIONAL_SAND_SUPPLY_OK source="+shipment.source().batch()+" batch="+batch+" post="+shipment.post()+
                " side="+shipment.side()+" winner="+winner+" asks=3 silver="+silver+
                " spent=1 neutral=true bodies=0 reloads=2 truceSkip="+delta);
    }
}
