package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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

/** From Wheat's east gate, observe an entire distant engagement by asking
 * the same coachman four times. Never pre-create troops or set the result. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandNews implements AtlasSmokeRegional {
    private enum Step { WALK,WAIT,TALK,DESK,ANSWER,EXIT }
    private static final String KEY="journey.crownatlas.sand.news.",GATE="coach/115/123";
    private static final long WAR=FIRST+MUSTER,END=WAR+BATTLE;
    private static final long[] ASK={FIRST-450,FIRST+45,WAR+900,END+24,END+110};
    private static volatile AtlasSmokeSandNews active;
    private final ServerLevel level;
    private final UUID actor;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final CoachMotion.Stop stop=CoachMotion.station(115,123);
    private final HashSet<Long> tokens=new HashSet<>();
    private final long offset;
    private UUID batch;
    private Vec3 previous;
    private double walked;
    private Wayfarer driver;
    private Step step=Step.WALK;
    private int age,question,lines;
    private TranslatableContents answer,cost;
    private volatile int wheat,copper,winner;
    private volatile long clock;
    private boolean sampling;
    AtlasSmokeSandNews(ServerPlayer p,Path save,String scratch,long seed){
        level=p.serverLevel();actor=p.getUUID();previous=p.position();
        var home=save.getParent().getParent();var s=level.getServer();var f=SandFront.get(level);
        long before=level.getGameTime();
        check(Boolean.getBoolean("atlas.smoke")&&active==null&&s.isSameThread()&&RoadCamp.single(level)&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&level.getSeed()==seed&&
                home.getParent().endsWith(".localbuild")&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                save.equals(home.resolve("saves").resolve(scratch))&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                scratch.equals(s.getWorldData().getLevelName())&&
                level.getChunkSource().getGenerator() instanceof MapGenerator g&&g.start==FirstStop.WHEAT&&
                FirstStop.WHEAT.feet().equals(p.blockPosition())&&p.getPersistentData().getBoolean(FirstStop.WHEAT.seen())&&
                before>0&&before<2000&&before==level.getDayTime()&&FIRST==16000&&
                !f.locked()&&f.phase()==Phase.PEACE&&f.batch()==null&&VoyageBook.get(level).coins(actor)==6,
                "requires a fresh isolated Wheat world");
        // This is the only fixture, before any journey, ticket or conflict.
        // Daylight is intentionally left alone to catch a dayTime scheduler.
        clock=FIRST-460;offset=clock-before;
        s.getWorldData().overworldData().setGameTime(clock);
        check(level.getGameTime()==clock&&level.getDayTime()==before,"unexpected clock change");
        active=this;
        log("ALARM_CLOCK world="+scratch+" localQA=true before="+before+" at="+clock+" first="+FIRST+" silver=6");
    }
    @Override public List<String> frames(){
        return List.of("regional_alarm_ask","regional_alarm_march","regional_alarm_muster",
                "regional_alarm_battle","regional_alarm_fares","regional_alarm_ticket");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!(e.getMessage().getContents() instanceof TranslatableContents text)||
                !text.getKey().startsWith(KEY))return;
        if(text.getKey().equals(KEY+"fare"))a.cost=text;
        else a.answer=text;
        a.lines++;
    }
    private static int arg(TranslatableContents t,int i){
        var value=t.getArgs()[i];
        return Integer.parseInt(value instanceof Component c?c.getString():value.toString());
    }
    @Override public void sample(ServerPlayer p){
        var f=SandFront.get(level);var b=VoyageBook.get(level);
        long n=level.getGameTime();var pos=p.position();
        check(level==p.serverLevel()&&actor.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.getInventory().isEmpty()&&RoadCamp.single(level)&&
                !b.locked()&&b.coins(actor)==6&&b.elapsed==0&&!b.charts(actor).bought(115)&&
                !b.parcels.carrying(actor)&&!f.locked()&&!f.scene.active()&&f.allegiance(actor)==0&&
                level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&n>=clock&&(sampling?n<=clock+1:n<FIRST)&&
                n==level.getDayTime()+offset&&pos.distanceToSqr(stop.x(),stop.y(),stop.z())<70,
                "remote question moved the passenger, purse or calendar");
        sampling=true;
        double stride=pos.subtract(previous).horizontalDistance();
        check(stride<1.1&&Math.abs(previous.y-pos.y)<=1,"jumped to the gate");
        previous=pos;walked+=stride;
        var center=SandField.center();var chunks=level.getChunkSource();
        for(int x=(int)center.x/16-3;x<=(int)center.x/16+3;x++)
            for(int z=(int)center.z/16-3;z<=(int)center.z/16+3;z++)
                check(chunks.getChunkNow(x,z)==null,"distant field loaded");
        var expected=n<FIRST?Phase.PEACE:n<WAR?Phase.STANDOFF:n<END?Phase.WAR:Phase.TRUCE;
        check(f.phase()==expected,"unexpected phase "+n+" "+f.phase());
        if(n>=FIRST){
            if(batch==null){
                check(n==FIRST&&f.alive(1)==12&&f.alive(2)==12&&f.arrows(1)==32&&f.arrows(2)==32,
                        "missed the fresh muster");
                batch=f.batch();log("ALARM_MUSTER batch="+batch+" tick="+n+" alive=12/12");
            }
            check(batch.equals(f.batch())&&f.opened()==FIRST,"changed battle");
            for(int i=0;i<LIMIT;i++)check(f.scene.fighter(i)==null&&f.last(i)==null,"spawned distant fighter "+i);
            wheat=f.alive(1);copper=f.alive(2);
            if(n==WAR)log("ALARM_WAR batch="+batch+" tick="+n+" troops="+wheat+"/"+copper);
            if(n>=END){
                winner=f.owner();
                check((winner==1||winner==2)&&f.tick()==END&&f.remaining(n)==END+REST-n&&
                        f.arrows(1)==0&&f.arrows(2)==0&&wheat<12&&copper<12,"wrong result");
                if(n==END)log("ALARM_TRUCE batch="+batch+" tick="+n+" winner="+winner+
                        " alive="+wheat+"/"+copper+" remaining="+f.remaining(n));
            }
        }
        clock=n;
    }
    private void go(Step next){age=0;step=next;}
    private void reply(){
        var name=switch(question){
            case 0->"march";
            case 1->"muster";
            case 2->"battle";
            default->winner==1?"wheat":"copper";
        };
        check(answer.getKey().equals(KEY+name)&&lines==2*(question+1)&&cost.getArgs().length==2,
                "missing or duplicated answer "+answer.getKey());
        if(question<2){
            long left=(question==0?FIRST:WAR)-clock;
            check(left>0&&answer.getArgs().length==1&&Math.abs(arg(answer,0)*20-left)<80,"stale muster time");
        }else if(question==2){
            check(wheat>0&&copper>0&&wheat<12&&copper<12&&answer.getArgs().length==2&&
                    arg(answer,0)==wheat&&arg(answer,1)==copper,"coachman invented casualties");
        }else check(winner!=0,"no winner");
        int west=arg(cost,0),south=arg(cost,1);
        check(west==(winner==1?2:3)&&south==(winner==2?3:4),"wrong departures from Sandford");
        log("ALARM_NEWS n="+(question+1)+" key="+name+" gate="+GATE+" tick="+clock+
                " troops="+wheat+"/"+copper+" west="+west+" south="+south+" silver=6");
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        check(!mc.options.hideGui&&++age<(step==Step.WAIT?3000:450),"news timeout "+step+" #"+question+" "+clock);
        switch(step){
            case WALK->{if(walk.go(mc,stop.x(),stop.z(),.4)&&p.onGround())go(Step.WAIT);}
            case WAIT->{if(age>=15&&clock>=ASK[question])go(Step.TALK);}
            case TALK->{
                var w=AtlasSmokeMarchRide.approach(mc,walk,GATE);
                if(w!=null){
                    check(driver==null||driver==w,"changed driver");
                    driver=w;go(Step.DESK);
                }
            }
            case DESK->{
                if(!(mc.screen instanceof WaystationClient.Desk ui)||age<8)return false;
                var o=ui.offer;var news=ui.newsButton();
                check(ui.actor==driver&&driver.getUUID().equals(o.npc())&&o.actor()==driver.getId()&&
                        o.from()==115&&o.to()==123&&o.fare()==3&&o.cash()==6&&!o.busy()&&!o.sandFare()&&
                        ui.ride()!=null&&ui.ride().active&&news!=null&&news.active&&news.visible&&
                        ui.getChildAt(news.getX()+news.getWidth()/2,news.getY()+news.getHeight()/2).orElse(null)==news&&
                        news.getMessage().getContents() instanceof TranslatableContents t&&t.getKey().equals(KEY+"ask"),
                        "wrong speaker, ticket, or hidden question");
                if((question==0||question==4)&&!capture.test(mc,frames().get(question==0?0:5)))return false;
                check(tokens.add(o.token()),"reused offer");
                if(question==4){ui.onClose();go(Step.EXIT);}
                else{
                    answer=cost=null;go(Step.ANSWER);
                    AtlasSmokeHunt.press(ui,news);
                }
            }
            case ANSWER->{
                if(mc.screen==null&&answer!=null&&cost!=null&&age>=9&&capture.test(mc,frames().get(question+1))){
                    reply();question++;go(Step.WAIT);
                }
            }
            case EXIT->{return age>=12&&mc.screen==null;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var f=SandFront.get(level);
        check(active==this&&question==4&&step==Step.EXIT&&tokens.size()==5&&lines==8&&walked>5&&walked<9&&
                p.onGround()&&driver!=null&&VoyageBook.get(level).coins(actor)==6&&f.owner()==winner&&
                f.phase()==Phase.TRUCE&&batch.equals(f.batch()),"unfinished distant report");
        active=null;
        log("REGIONAL_SAND_NEWS_OK batch="+batch+" winner="+winner+" asks=4 offers=5 ticket=3 silver=6"+
                " loaded=0 bodies=0 walked="+walked);
    }
}
