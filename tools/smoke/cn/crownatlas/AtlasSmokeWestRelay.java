package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** A bystander on the real second march. As in west_detour the only
 * fixture is +12000 gameTime at birth. Walk back, ask, save, ask again,
 * then let the clock run past the original sighting's expiry. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestRelay implements AtlasSmokeRegional {
    private static final String KEY="journey.crownatlas.west.relay.",GATE=Waystation.id(134,123);
    private static final int START=14400;
    private static final double X=11460.55,Z=7994.70;
    private static volatile AtlasSmokeWestRelay active;
    private enum Step { NORTH, WEST, BEND, HILL, ROAD, PERCH, AWAY, FLAG, OUT, RISETOP, EAST,
        STATION, ASK, DESK, ANSWER, SAVE, AGAIN, WAIT, DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final HashSet<Long> tokens=new HashSet<>();
    private ServerLevel level;
    private Vec3 feet;
    private double walked;
    private UUID batch,coach;
    private volatile int network=-1,hidden;
    private volatile long now;
    private volatile WestRelay.Note seen;
    private volatile boolean filed,back,expired;
    private volatile Step step=Step.NORTH;
    private int age,query,driver=-1,saw,registered,reads,replies;
    private long reported;
    private boolean writing,station;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeWestRelay(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();level=p.serverLevel();feet=p.position();
    }
    @Override public List<String> frames(){
        return List.of("regional_west_relay_flag","regional_west_relay_desk","regional_west_relay_filed",
                "regional_west_relay_read","regional_west_relay_expired");
    }

    private static String value(Object arg){return arg instanceof Component c?c.getString():arg.toString();}
    @SubscribeEvent public static void received(ClientChatReceivedEvent.System event){
        var a=active;
        if(a==null||event.isCanceled()||!(event.getMessage().getContents() instanceof TranslatableContents msg))return;
        String key=msg.getKey();
        if(key.startsWith("journey.crownatlas.sand.news.")&&!key.endsWith(".fare")&&a.step==Step.ANSWER)a.replies++;
        if(!key.startsWith(KEY))return;
        var args=msg.getArgs();
        if(key.equals(KEY+"saw")){
            check(++a.saw==1&&args.length==1&&value(args[0]).equals(SandColors.name(1).getString())&&
                    a.step==Step.FLAG,"invented or repeated sighting");
        }else if(key.equals(KEY+"filed")){
            check(++a.registered==1&&a.step==Step.ANSWER&&a.query==0,"repeated or remote report");
        }else if(key.equals(KEY+"read")){
            check(++a.reads==1&&a.step==Step.ANSWER&&a.query==1&&a.back&&args.length==3&&
                    Integer.parseInt(value(args[1]))==a.seen.west()&&value(args[2]).equals(SandColors.name(1).getString()),
                    "expired, changed or premature location");
            a.reported=Long.parseLong(value(args[0]));
            check(a.reported>20&&abs(a.reported*20-(a.now-a.seen.seen()))<45,"age reset at the station");
        }
    }

    CompoundTag snapshot(VoyageBook b,WestCampaign c,CompoundTag tag,long tick,long sun){
        var n=WestRelay.note(tag,owner,c,tick);
        check(seen!=null&&n!=null&&n.filed()&&n.seen()==seen.seen()&&n.west()==seen.west()&&!n.river()&&
                !b.locked()&&b.coins(owner)==6&&b.contract(owner)==null&&b.escorts.live(owner)==null&&
                tick-sun==12000&&batch.equals(c.batch())&&!c.met(owner),"changed party, purse, or deposited note");
        return n.tag();
    }

    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var b=VoyageBook.get(l);var c=WestCampaign.get(l);
        check(p.isAlive()&&p.getHealth()==20&&p.getUUID().equals(owner)&&p.getInventory().isEmpty()&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!c.locked()&&RoadCamp.single(l)&&
                !b.locked()&&b.coins(owner)==6&&b.contract(owner)==null&&b.escorts.live(owner)==null&&
                SandFront.get(l).allegiance(owner)==0,"not an ordinary civilian");
        if(now==0){
            now=AtlasSmokeWestDetour.departure(p,c,save,scratch,seed,"WEST_RELAY");
            coach=Wayfarer.stableId(l,GATE);active=this;return;
        }
        long tick=l.getGameTime();
        double d=feet.subtract(p.position()).horizontalDistance();
        check(tick-l.getDayTime()==12000&&d<1.3&&abs(feet.y-p.getY())<2,"clock or walk skipped");
        if(l!=level){
            check(!back&&filed&&p.position().distanceToSqr(feet)<.04&&tick>now&&tick-now<260,"wrong login");
            snapshot(b,c,p.getPersistentData(),tick,l.getDayTime());
            level=l;back=true;
        }else check(tick==now+1,"skipped world time");
        now=tick;feet=p.position();walked+=d;
        if(p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(tick<START)return;
        var note=WestRelay.note(p.getPersistentData(),owner,c,tick);
        if(seen!=null&&tick-seen.seen()>=WestRelay.LIFE){
            check(note==null&&back&&filed,"stale report remained visible");
            expired=true;return;
        }
        if(batch==null){
            check(tick<=START+2&&station&&walked>388&&p.distanceToSqr(X,p.getY(),Z)<1,"missed lookout");
            batch=c.batch();
        }
        check(batch!=null&&batch.equals(c.batch())&&c.plan()==WestRoute.Plan.DETOUR&&!c.met(owner),
                "changed batch or officer interaction");
        if(seen==null){
            var f=c.scene.fighter(1);
            if(f==null){check(tick<START+515&&note==null,"missing actual bearer");return;}
            check(f.getHealth()==20&&owner.equals(f.owner())&&c.scene.belongs(f)&&!f.gateHostile(p)&&
                    WestStandard.bearer(f.gateSide(),f.slot(),f.getCustomName())&&
                    RoadFighter.id(l,SandFront.group(batch,1),1).equals(f.getUUID()),"wrong standard");
            if(network<0)network=f.getId();
            check(network==f.getId(),"replaced flag");
            if(step==Step.AWAY&&WestRelay.shelf(f.position())&&p.hasLineOfSight(f)&&p.distanceTo(f)<=26&&
                    p.getLookAngle().dot(f.position().subtract(feet))<0){
                check(note==null,"news from behind");hidden++;
            }
            if(note!=null){
                check(!note.river()&&!note.filed()&&note.seen()>=tick-1&&hidden>=12&&step==Step.FLAG&&
                        p.hasLineOfSight(f)&&p.distanceTo(f)<=28&&WestRelay.shelf(f.position())&&
                        abs(note.west()-(11601.5-f.getX()))<1.0&&p.getLookAngle().dot(f.position().subtract(feet))>0,
                        "unseen, delayed or fabricated observation");
                seen=note;
                log("WEST_RELAY_SEEN batch="+batch+" hidden="+hidden+" at="+note.seen()+" west="+note.west()+" flag=1 neutral=true");
            }
        }else{
            check(note!=null&&note.seen()==seen.seen()&&note.west()==seen.west()&&(!filed||note.filed()),"lost sighting");
            if(note.filed()&&!filed){
                check(step==Step.ANSWER&&query==0&&walked>525&&p.distanceToSqr(11601.5,71.5,7996.5)<25,
                        "delivery without a return walk");
                filed=true;
            }
        }
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private void next(Step value){step=value;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,frames().get(n));return !writing;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.AGAIN);
            return false;
        }
        if(active!=this||mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%420==0)log("WEST_RELAY_WALK step="+step+" at="+now+" feet="+mc.player.position());
        check(!mc.options.hideGui&&mc.options.renderDistance().get()>=8&&age<2400&&now<18200,
                "stuck at "+step+" "+now+" q="+query+" replies="+replies);
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.BEND);}
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,X,7998.78))next(Step.PERCH);}
            case PERCH->{if(go(mc,X,Z))next(Step.AWAY);}
            case AWAY->{
                walk.face(mc,X+12,76,Z);
                if(hidden>=12&&now>=START+575)next(Step.FLAG);
            }
            case FLAG->{
                if(mc.level.getEntity(network) instanceof RoadFighter f&&f.isAlive()&&mc.player.hasLineOfSight(f)&&
                        WestStandard.bearer(f.gateSide(),f.slot(),f.getCustomName())){
                    boolean aim=walk.face(mc,f.getX()-.55,f.getY()+3.25,f.getZ());
                    if(photo(mc,shot,0,aim&&seen!=null&&saw==1))next(Step.OUT);
                }
            }
            case OUT->{if(go(mc,X,7998.78))next(Step.RISETOP);}
            case RISETOP->{if(go(mc,11481.5,7997.65))next(Step.EAST);}
            case EAST->{if(go(mc,11521.5,7996.5))next(Step.STATION);}
            case STATION->{if(go(mc,11601.5,7996.5))next(Step.ASK);}
            case ASK->{
                var w=AtlasSmokeMarchRide.approach(mc,walk,GATE);
                if(w!=null){driver=w.getId();next(Step.DESK);}
            }
            case DESK->{
                if(!(mc.screen instanceof WaystationClient.Desk ui)||age<8)break;
                var offer=ui.offer;var news=ui.newsButton();
                check(offer.from()==134&&offer.to()==123&&coach.equals(offer.npc())&&offer.actor()==driver&&
                        offer.cash()==6&&!offer.busy()&&ui.actor.getUUID().equals(coach)&&GATE.equals(ui.actor.identity())&&
                        news!=null&&news.active&&news.visible&&
                        ui.getChildAt(news.getX()+news.getWidth()/2,news.getY()+news.getHeight()/2).orElse(null)==news,
                        "wrong driver or hidden question");
                if(query==0&&!photo(mc,shot,1,true))break;
                check(tokens.add(offer.token()),"reused desk exchange");
                next(Step.ANSWER);AtlasSmokeHunt.press(ui,news);
            }
            case ANSWER->{
                if(query==0&&!filed||mc.screen!=null||age<12||replies!=query+1)break;
                if(!photo(mc,shot,2+query,registered==1&&reads==(query==0?0:1)))break;
                log("WEST_RELAY_ASK n="+(query+1)+" at="+now+" gate=134-123 filed="+registered+
                        " read="+reads+" age="+reported+" expired="+expired+" silver=6");
                query++;
                if(query==1){reload=AtlasSmokeFreeMarchSave.westRelay(mc,save,scratch,seed,this);next(Step.SAVE);}
                else next(query==2?Step.WAIT:Step.DONE);
            }
            case AGAIN->{if(back&&age>20)next(Step.ASK);}
            case WAIT->{if(expired)next(Step.ASK);}
            case DONE->{return age>12;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        check(step==Step.DONE&&back&&expired&&seen!=null&&saw==1&&registered==1&&reads==1&&
                tokens.size()==3&&replies==3&&reload.done()&&walked>525&&p.distanceToSqr(11601.5,71.5,7996.5)<25&&
                VoyageBook.get(level).coins(owner)==6,"incomplete personal report");
        log("REGIONAL_WEST_RELAY_OK batch="+batch+" walked="+walked+" flag=1 save=true ttl=2400 reports=1 silver=6");
    }
}
