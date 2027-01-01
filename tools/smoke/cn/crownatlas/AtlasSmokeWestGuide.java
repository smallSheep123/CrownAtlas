package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.*;
import java.util.*;
import java.util.function.BiPredicate;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.Plan;
import static java.lang.Math.*;

/** The entire existing field dressing, including its first disk audit.
 * Only a living patient can continue. Skip one uneventful wait AT the
 * station, never a leg, an active battle, a wound, a meeting or a march. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestGuide implements AtlasSmokeRegional {
    private enum Step { AID,VERIFY,ROAD,NORTH,WEST,CLOCK,LISTEN,DESK,NEWS,BEND,HILL,BRIDGE,RISE,
        MEET,ASK,OFFER,CONFIRM,ACCEPT,FORK,VERGE,TRAIL,FIND,WAITING,TURN,PAIR,MERGE,FOLLOW,
        RETURN,CAMP,SAVE,BACK,HOME,DONE }
    private static final String PREFIX="regional_west_guide_",KEY="journey.crownatlas.west.guide.";
    private static final List<String> EXTRA=List.of("driver","news","captain","offer","accepted","waiting",
            "turn","pair","merge","home","again");
    private static final int TAIL=WestGuide.TAIL;
    private static volatile WeakReference<AtlasSmokeWestGuide> active=new WeakReference<>(null);
    private final UUID who;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final List<String> frames;
    private AtlasSmokeSandAid aid;
    private AtlasSmokeFreeMarchSave reload;

    private volatile Step step=Step.AID;
    private volatile UUID patient,coach,officer;
    private volatile int slot=-1,notes,aidNumber=-1;
    private UUID origin,march;
    private float health;
    private int spent,driver=-1,total,visits;
    private volatile int bed=-1,head=-1;
    private long due,skip;
    private volatile long now,elapsed=-1,quote=-1;
    private Vec3 last,rear;
    private double walked,followed;
    private volatile boolean start,fixture,shift,met,accepted,full,arrived,resumed;
    private boolean northern,waiting,turn,saved;
    private volatile boolean merged;
    private volatile String failure;
    private CompoundTag orders,receipt;
    private int age;
    private boolean writing,quoted;
    private String word;
    private int seconds;
    private int officerClicks;

    AtlasSmokeWestGuide(ServerPlayer p,Path save,String scratch,long seed){
        who=p.getUUID();this.save=save;this.scratch=scratch;this.seed=seed;
        aid=new AtlasSmokeSandAid(p,save,scratch,seed);
        frames=Stream.concat(aid.frames().stream(),EXTRA.stream().map(s->PREFIX+s)).toList();
        active=new WeakReference<>(this);
    }
    @Override public List<String> frames(){return frames;}

    private static int arg(TranslatableContents t,int i){
        Object a=t.getArgs()[i];
        return Integer.parseInt(a instanceof Component c?c.getString():a.toString());
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents t))return;
        if(t.getKey().equals("journey.crownatlas.sand.aid.done")){
            for(var s:e.getMessage().getSiblings())if(s.getContents() instanceof TranslatableContents n&&
                    n.getKey().equals(KEY+"name"))a.aidNumber=arg(n,0);
            return;
        }
        if(!t.getKey().startsWith(KEY))return;
        a.word=t.getKey().substring(KEY.length());a.notes++;
        if(!a.word.equals("waiting")&&!a.word.equals("home")&&
                (t.getArgs().length==0||arg(t,0)!=a.aidNumber))a.failure="wrong soldier in "+a.word;
        if(a.word.equals("notice")||a.word.equals("offer"))a.seconds=arg(t,1);
    }
    @SubscribeEvent(receiveCanceled=true) public static void attack(AttackEntityEvent e){
        var a=active.get();
        if(a!=null&&e.getEntity() instanceof ServerPlayer p&&a.who.equals(p.getUUID()))a.failure="attacked during pickup";
    }
    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void touch(PlayerInteractEvent.EntityInteract e){
        var a=active.get();
        if(a==null||!a.start||!(e.getEntity() instanceof ServerPlayer p)||!a.who.equals(p.getUUID()))return;
        var target=e.getTarget();var l=p.serverLevel();var c=WestCampaign.get(l);
        if(l.getEntity(target.getUUID())!=target||!target.isAlive()||!p.hasLineOfSight(target)||
                e.getHand()!=InteractionHand.MAIN_HAND||!p.getMainHandItem().isEmpty()||p.distanceToSqr(target)>20.25)
            a.failure="remote click";
        if(target instanceof Wayfarer w){
            String id=Waystation.id(134,123);
            if(!a.fixture||a.coach!=null||!id.equals(w.identity())||!w.getUUID().equals(Wayfarer.stableId(l,id))||
                    p.isShiftKeyDown()||l.getGameTime()>=a.due)a.failure="not the western coach";
            a.coach=w.getUUID();return;
        }
        if(target==c.scene.fighter(0)&&c.guide()!=null&&a.coach!=null&&c.phase()==Phase.MARCH&&c.plan()==Plan.PASS){
            boolean low=++a.officerClicks==2;
            if(a.officerClicks>2||p.isShiftKeyDown()!=low||!target.getUUID().equals(a.officer)||
                    low&&(l.getGameTime()<a.quote+8||l.getGameTime()>a.quote+200))a.failure="wrong captain confirmation";
            if(!low)a.quote=l.getGameTime();
            return;
        }
        if(target!=c.scene.fighter(TAIL)||!target.getUUID().equals(a.patient)||p.isShiftKeyDown()||
                !a.accepted||++a.visits>2||(a.visits==1?target.distanceToSqr(WestGuide.WAIT)>.16:!a.resumed))
            a.failure="wrong patient";
    }

    private void aid(ServerPlayer p){
        aid.sample(p);
        var f=SandFront.get(p.serverLevel());
        var d=f.dressing();
        if(d!=null&&patient==null){
            slot=d.patient();origin=d.batch();
            var man=f.scene.fighter(slot);
            check(man!=null&&man.isAlive()&&man.sandIndex()==slot&&d.helper().equals(who)&&
                    man.getUUID().equals(RoadFighter.id(p.serverLevel(),SandFront.group(origin,slot),slot%6)),
                    "lost original living casualty");
            patient=man.getUUID();
        }
        if(step!=Step.VERIFY)return;
        aid.verify(p);aid=null;
        check(patient!=null&&f.hp(slot)>0&&aidNumber==WestGuide.number(slot)&&WestGuide.survivor(f)!=null,
                "no surviving treated soldier, do not fabricate a replacement: slot="+slot+" hp="+f.hp(slot)+" name="+aidNumber);
        receipt=f.save(new CompoundTag());health=f.hp(slot);spent=f.spent(slot);
        last=p.position();now=p.serverLevel().getGameTime();due=WestGuide.departure(f.tick());
        check(due==26400&&now<due-4000,"wrong departure");
        log("GUIDE_WOUND battle="+origin+" slot="+slot+" name="+aidNumber+" uuid="+patient+" hp="+health+
                " spent="+spent+" due="+due+" silver=5");
        start=true;
    }
    private void shortenWait(ServerPlayer p,WestCampaign c,SandFront f){
        var l=p.serverLevel();var server=l.getServer();
        var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(l)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                l.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.isRegularFile(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                l.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11601.5,71.5,7996.5)<1.45&&p.onGround()&&now==l.getDayTime()&&
                c.phase()==Phase.REST&&c.fight()==null&&c.guide()==null&&
                walked>330&&northern&&receipt.equals(f.save(new CompoundTag()))&&now<due-1320,
                "not a quiet QA stop at the western driver, phase="+c.phase()+" feet="+last+" walked="+walked);
        long before=now;
        skip=due-1320-now;
        server.getWorldData().overworldData().setGameTime(now+skip);now=l.getGameTime();
        check(now==due-1320&&l.getDayTime()==before,"changed daylight or departure");
        log("GUIDE_WAIT world="+scratch+" before="+before+" after="+now+" skip="+skip+" sun="+l.getDayTime()+
                " walked="+walked+" location=134");
        fixture=true;
    }
    private void observe(ServerPlayer p,WestCampaign c){
        var l=p.serverLevel();
        if(march==null){
            check(c.started()==due&&now-due<=1&&c.guide()!=null&&!c.guide().north()&&c.plan()==Plan.PASS&&
                    c.guide().matches(SandFront.get(l))&&c.fight()==null&&coach!=null&&
                    p.distanceToSqr(11386.5,86.5,8000.88)<1.5,"missed offered departure "+now+" "+last);
            march=c.batch();
            log("GUIDE_MARCH batch="+march+" depart="+due+" planned=PASS feet="+p.position());
        }
        long age=now-due;
        var g=c.guide();
        check(march.equals(c.batch())&&c.fight()==null&&g!=null&&origin.equals(g.source)&&g.patient==slot&&
                g.helper.equals(who)&&c.plan()==(g.north()?Plan.DETOUR:Plan.PASS),"wrong order or company");
        if(c.met(who)&&!met){
            check(officerClicks==1&&quote>=due&&quote<=due+370&&!g.north(),"captain was not asked first");
            met=true;
        }
        if(g.north()&&!accepted){
            check(met&&officerClicks==2&&now>=quote+8&&age<=WestGuide.DEADLINE,"no choice of route");
            log("GUIDE_ORDER batch="+march+" quote="+quote+" confirmed="+now+" officer="+officer+" planned=DETOUR");
            accepted=true;
        }
        check(g.north()==accepted,"lost the captain's order");
        int west=0,east=0;
        for(int i=0;i<24;i++){
            var f=c.scene.fighter(i);
            if(f==null)continue;
            int raw=i==TAIL?slot:i;UUID source=i==TAIL?origin:march;
            var group=SandFront.group(source,raw);
            check(f.sandIndex()==raw&&f.run().equals(group)&&f.getUUID().equals(RoadFighter.id(l,group,raw%6))&&
                    l.getEntity(f.getUUID())==f&&f.owner().equals(who)&&f.gateSide()==2+SandFront.side(raw)&&
                    !f.visibleEnemy()&&!f.gateHostile(p)&&!f.swinging,"extra or hostile body "+i);
            if(f.gateSide()==3)west++;else east++;
            if(i==0||i==3)check(f.getCustomName()!=null&&f.getCustomName().getContents() instanceof TranslatableContents t&&
                    t.getKey().equals("journey.crownatlas.west.captain"),"officer renamed as an evacuee");
            if(i==0){
                head=f.getId();officer=f.getUUID();
                if(f.getZ()<7993.3&&f.getX()<11460)turn=true;
            }
            if(i==TAIL){
                check(patient.equals(f.getUUID())&&f.getHealth()==health&&f.arrowsSpent()==spent&&
                        f.getCustomName()!=null&&f.getCustomName().getContents() instanceof TranslatableContents name&&
                        name.getKey().equals(KEY+"name")&&arg(name,0)==aidNumber,"patient replaced, healed or rearmed");
                if(!resumed&&bed>0){
                    double stride=f.position().subtract(rear).horizontalDistance();
                    check(f.getId()==bed&&stride<.75&&abs(f.getY()-rear.y)<=1,"skipped an actual step "+rear+" -> "+f.position());
                    followed+=stride;
                }
                bed=f.getId();rear=f.position();
                if(age<=813){
                    check(f.position().distanceToSqr(WestGuide.WAIT)<.16,"did not wait for the file");
                    waiting=true;
                }
                if(!merged&&rear.x>11460&&rear.x<11478&&abs(rear.z-7992.5)<.6){
                    var before=c.scene.fighter(TAIL-1);
                    check(waiting&&turn&&full&&before!=null&&before.getX()>rear.x+.6&&
                            !f.getBoundingBox().intersects(before.getBoundingBox())&&age>813&&visits==1,
                            "no physical join after the last measured soldier");
                    log("GUIDE_MERGE uuid="+patient+" after="+before.getUUID()+" at="+now+" feet="+rear);
                    merged=true;
                }
                if(c.phase()==Phase.REST&&f.distanceToSqr(WestRoute.at(TAIL,Plan.DETOUR,WestRoute.duration(Plan.DETOUR)))<.5){
                    if(!arrived){
                        check(merged&&followed>106&&walked>700&&p.distanceToSqr(f)<36,"incomplete eastbound walk");
                        orders=c.save(new CompoundTag());
                        log("GUIDE_CAMP batch="+march+" uuid="+patient+" followed="+followed+" walked="+walked+" hp="+health);
                        arrived=true;
                    }
                    if(saved){
                        check(orders.equals(c.save(new CompoundTag()))&&patient.equals(f.getUUID()),"order changed after reload");
                        resumed=true;
                    }
                }
            }else check(f.getHealth()==20&&f.arrowsSpent()==0,"unrelated soldier changed");
        }
        if(!full&&west==12&&east==12){
            var bodies=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(82),
                    u->u.isAlive()&&u.gateSide()>=3);
            check(accepted&&waiting&&bodies.size()==24&&bodies.stream().allMatch(c.scene::belongs)&&
                    bodies.stream().map(RoadFighter::getUUID).distinct().count()==24,
                    "no open place in column or cloned body");
            log("GUIDE_LINE batch="+march+" march=11 waiting=1 copper=12 total=24 age="+age);
            full=true;
        }
        check(west<=12&&east<=12,"over the troop cap");
        if(age==750)check(full&&waiting&&turn,"never saw all 24 or no northern turn");
        if(!saved&&waiting)check(c.scene.fighter(TAIL)!=null,"lost sight of the same man");
        total=max(total,west+east);elapsed=age;
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        if(aid!=null){aid(p);return;}
        var l=p.serverLevel();var c=WestCampaign.get(l);var f=SandFront.get(l);
        var book=VoyageBook.get(l);long t=l.getGameTime();
        double stride=last.subtract(p.position()).horizontalDistance();
        check(failure==null&&p.isAlive()&&who.equals(p.getUUID())&&p.getInventory().isEmpty()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.getAbilities().invulnerable&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.isPassenger()&&
                !c.locked()&&book.contract(who)==null&&f.hp(slot)==health&&f.spent(slot)==spent&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==t-skip&&
                (saved&&!resumed?t>now&&t-now<300:t==now+1)&&stride<1.35&&abs(p.getY()-last.y)<2,
                "non-walking or altered world "+t+" at "+p.position()+" "+failure);
        AtlasSmokeSandAid.account(book,f,who,t);
        now=t;last=p.position();walked+=stride;shift=p.isShiftKeyDown();
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)northern=true;
        if(step==Step.CLOCK&&!fixture&&p.onGround()&&c.phase()==Phase.REST&&p.getDeltaMovement().horizontalDistance()<.02)shortenWait(p,c,f);
        if(now>=due)observe(p,c);
    }
    void disk(CompoundTag west,CompoundTag original,long time){
        var c=WestCampaign.read(west);
        check(!c.locked()&&c.phase()==Phase.REST&&march.equals(c.batch())&&c.guide().north()&&c.guide().patient==slot&&
                c.guide().matches(SandFront.read(original))&&orders.equals(west)&&receipt.equals(original)&&
                c.met(who)&&time>=now&&time>=due+1662,"lost orders or changed field on disk");
        log("GUIDE_DISK world="+scratch+" batch="+march+" uuid="+patient+" plan=DETOUR silver=5");
        saved=true;
    }

    private void next(Step s){age=0;step=s;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,String id,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,PREFIX+id);
        return !writing;
    }
    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private RoadFighter actor(Minecraft mc,boolean captain){
        var id=captain?officer:patient;
        return id!=null&&mc.level.getEntity(captain?head:bed) instanceof RoadFighter f&&
                f.getUUID().equals(id)&&f.isAlive()?f:null;
    }
    private boolean face(Minecraft mc,RoadFighter f){
        return f!=null&&walk.face(mc,f.getX(),f.getEyeY()-.23,f.getZ())&&mc.player.hasLineOfSight(f);
    }
    private boolean talk(Minecraft mc,boolean captain,boolean low){
        var f=actor(mc,captain);var p=mc.player;
        mc.options.keyShift.setDown(low);
        if(!face(mc,f)||p.distanceToSqr(f)>3.05*3.05||low!=shift||p.isShiftKeyDown()!=low||
                !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=f)return false;
        check(mc.gameMode.interact(p,f,InteractionHand.MAIN_HAND).consumesAction(),"no reply from "+f.getUUID());
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.AID){
            if(aid.drive(mc,shot))next(Step.VERIFY);
            return false;
        }
        if(step==Step.SAVE){
            if(reload.rejoin(mc)){bed=-1;rear=null;next(Step.BACK);}
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyShift.setDown(false);mc.options.keyJump.setDown(false);
        mc.options.keySprint.setDown(false);
        check(failure==null&&mc.options.renderDistance().get()>=8,"check west view or click "+failure);
        if(++age%160==0)log("GUIDE_WALK step="+step+" at="+now+" elapsed="+elapsed+" feet="+p.position()+
                " head="+head+" patient="+bed+" reply="+word);
        check(age<1800&&elapsed<2500,"west guide stalled "+step+" at="+now+" feet="+p.position()+" reply="+word);
        switch(step){
            case VERIFY->{if(start)next(Step.ROAD);}
            case ROAD->{if(go(mc,11721.5,8209.5))next(Step.NORTH);}
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.CLOCK);}
            case CLOCK->{if(fixture)next(Step.LISTEN);}
            case LISTEN->{
                var w=AtlasSmokeMarchRide.approach(mc,walk,Waystation.id(134,123));
                if(w!=null){driver=w.getId();next(Step.DESK);}
            }
            case DESK->{
                if(!(mc.screen instanceof WaystationClient.Desk ui)||age<8)break;
                var o=ui.offer;var news=ui.newsButton();
                check(driver==o.actor()&&o.npc().equals(coach)&&ui.actor.getUUID().equals(coach)&&
                        o.from()==134&&o.to()==123&&o.cash()==5&&!o.busy()&&news!=null&&news.active&&news.visible&&
                        ui.getChildAt(news.getX()+news.getWidth()/2,news.getY()+news.getHeight()/2).orElse(null)==news,
                        "hidden news or wrong coach");
                if(photo(mc,shot,"driver",true)){next(Step.NEWS);AtlasSmokeHunt.press(ui,news);}
            }
            case NEWS->{
                if(photo(mc,shot,"news",mc.screen==null&&"notice".equals(word)&&age>=10)){
                    check(seconds>60&&seconds<=75&&notes==1,"mistimed invitation");
                    log("GUIDE_NEWS battle="+origin+" name="+aidNumber+" coach=134-123 seconds="+seconds+" silver=5");
                    next(Step.BEND);
                }
            }
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.BRIDGE);}
            case BRIDGE->{if(go(mc,11460.55,7998.78))next(Step.RISE);}
            case RISE->{if(go(mc,11440.58,7999.85))next(Step.MEET);}
            case MEET->{if(go(mc,11386.5,8000.88))next(Step.ASK);}
            case ASK->{
                var f=actor(mc,true);
                if(f==null){walk.face(mc,11372.5,89.5,8003);break;}
                if(photo(mc,shot,"captain",face(mc,f)&&p.distanceTo(f)<12))next(Step.OFFER);
            }
            case OFFER->{if(talk(mc,true,false))next(Step.CONFIRM);}
            case CONFIRM->{
                var f=actor(mc,true);
                face(mc,f);
                if(!"offer".equals(word)||!met)break;
                check(seconds==10&&notes==2,"wrong quote");
                if(!quoted)quoted=photo(mc,shot,"offer",true);
                if(f!=null&&f.getX()>p.getX()+2.3){
                    go(mc,f.getX()+3,f.getZ()-1.3);
                }else if(quoted&&now>=quote+9&&talk(mc,true,true))next(Step.ACCEPT);
            }
            case ACCEPT->{
                face(mc,actor(mc,true));
                if(photo(mc,shot,"accepted",accepted&&"taken".equals(word)))next(Step.FORK);
            }
            case FORK->{if(go(mc,11420.5,7998))next(Step.VERGE);}
            case VERGE->{if(go(mc,11453.5,7997.3))next(Step.TRAIL);}
            case TRAIL->{if(go(mc,11456.5,7996.85))next(Step.FIND);}
            case FIND->{if(talk(mc,false,false))next(Step.WAITING);}
            case WAITING->{
                face(mc,actor(mc,false));
                if(photo(mc,shot,"waiting","waiting".equals(word)))next(Step.TURN);
            }
            case TURN->{
                var f=actor(mc,true);
                if(photo(mc,shot,"turn",face(mc,f)&&f.getZ()<7993.3&&f.getX()>11437))next(Step.PAIR);
            }
            case PAIR->{
                boolean aim=walk.face(mc,11447,79.5,7996.35);
                if(photo(mc,shot,"pair",aim&&full&&elapsed>=696))next(Step.MERGE);
            }
            case MERGE->{
                var f=actor(mc,false);
                if(photo(mc,shot,"merge",face(mc,f)&&merged&&f.getX()>11462))next(Step.FOLLOW);
            }
            case FOLLOW->{
                if(elapsed<937){face(mc,actor(mc,false));break;}
                if(go(mc,11475.55,7995.55))next(Step.RETURN);
            }
            case RETURN->{if(go(mc,11484.55,7997.5))next(Step.CAMP);}
            case CAMP->{
                var f=actor(mc,false);
                if(f==null)break;
                if(p.getX()<11561.2){
                    if(f.getX()>p.getX()+2.25)go(mc,11561.5,7996.5);
                    else face(mc,f);
                    break;
                }
                if(!go(mc,11564.5,7991.55))break;
                if(photo(mc,shot,"home",face(mc,f)&&arrived)){
                    reload=AtlasSmokeFreeMarchSave.guide(mc,save,scratch,seed,this);
                    next(Step.SAVE);
                }
            }
            case BACK->{if(resumed&&age>10&&talk(mc,false,false))next(Step.HOME);}
            case HOME->{
                if(photo(mc,shot,"again",face(mc,actor(mc,false))&&"home".equals(word)))next(Step.DONE);
            }
            case DONE->{return age>=8;}
            default->throw new AssertionError(step);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var c=WestCampaign.get(p.serverLevel());
        check(step==Step.DONE&&start&&fixture&&met&&accepted&&waiting&&turn&&full&&merged&&arrived&&
                resumed&&saved&&reload.done()&&total==24&&officerClicks==2&&visits==2&&notes==5&&
                failure==null&&p.distanceToSqr(c.scene.fighter(TAIL))<12&&c.met(who)&&p.getInventory().isEmpty()&&
                c.guide().north()&&origin.equals(c.guide().source)&&health>0,"incomplete west escort "+failure);
        log("REGIONAL_WEST_GUIDE_OK battle="+origin+" batch="+march+" uuid="+patient+" slot="+slot+
                " name="+aidNumber+" officers=2 patientTalks=2 seen=24 reloads=2 silver=5 waitingOnly="+skip+" walked="+walked);
    }
}
