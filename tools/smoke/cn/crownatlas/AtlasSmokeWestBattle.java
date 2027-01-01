package cn.crownatlas;

import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.bow;
import static cn.crownatlas.SandFront.side;
import static cn.crownatlas.WestCampaign.Phase;
import static cn.crownatlas.WestRoute.*;
import static java.lang.Math.*;

/** A bystander on the south watch. The sole fixture is the same one-time
 * game clock offset as WestDetour. The ford, dispatch, march, fight and
 * truce must all happen without further intervention. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestBattle implements AtlasSmokeRegional {
    private static volatile WeakReference<AtlasSmokeWestBattle> active=new WeakReference<>(null);
    private static final int SKIP=12000,DETOUR=14400,CALL=16400,OPEN=17400,N=24;
    private static final AABB FIELD=new AABB(11429,63,8011,11492,96,8039);
    private static final List<String> FRAMES=List.of("watch","detour","wheat","copper","ranks","draw",
            "volley","clash","loss","rest").stream().map(n->"regional_west_battle_"+n).toList();
    private enum Step { NORTH,WEST,BEND,HILL,ROAD,PERCH,WATCHING,ROAD_FILE,WHEAT,COPPER,
        RANKS,DRAW,VOLLEY,CLASH,LOSS,REST,DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeWestBypass bypass;
    private final List<String> frames;
    private final ServerLevel level;
    private final UUID owner;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final RoadFighter[] bodies=new RoadFighter[N];
    private final UUID[] ids=new UUID[N];
    private final int[] network=new int[N],launched=new int[N];
    private final Vec3[] last=new Vec3[N];
    private final double[] distance=new double[N];
    private final float[] loss=new float[N];
    private final Set<UUID> files=new HashSet<>(),roster=new HashSet<>();
    private final Map<UUID,Integer> arrows=new HashMap<>();
    private record Hit(RoadFighter from,RoadFighter to,UUID arrow,float hp,float amount){}
    private final List<Hit> hits=new ArrayList<>();
    private Vec3 feet;
    private UUID prior,batch;
    private boolean turn,station,badArrow;
    private double metres;
    private int column,south,seen,hitSides,released;
    private volatile long tick,closed;
    private volatile boolean fixture,passing,formed;
    private volatile int drawn,shots,melee,pierced,deaths;
    private volatile String announced;
    private volatile Step step=Step.NORTH;
    private boolean writing;
    private int age;

    AtlasSmokeWestBattle(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeWestBattle(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeWestBypass bypass){
        this.bypass=bypass;
        frames=bypass==null?FRAMES:bypass.frames(FRAMES);
        level=p.serverLevel();owner=p.getUUID();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){return frames;}

    private void prepare(ServerPlayer p,WestCampaign c){
        var server=level.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();long first=level.getGameTime();
        var f=SandFront.get(level);
        check(Boolean.getBoolean("atlas.smoke")&&server.isSameThread()&&RoadCamp.single(level)&&
                server.isSingleplayerOwner(p.getGameProfile())&&server.getWorldData().getLevelName().equals(scratch)&&
                level.getSeed()==seed&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                root.equals(save)&&home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&
                home.getParent().endsWith(".localbuild")&&home.resolve("saves").resolve(scratch).equals(save)&&
                Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                p.distanceToSqr(11721.5,71,8124.5)<.01&&p.onGround()&&first==level.getDayTime()&&first<400&&
                c.started()<0&&!c.locked()&&c.batch()==null&&f.batch()==null&&!f.locked()&&f.musterAt()==16000,
                "not an isolated new Sandford world");
        server.getWorldData().overworldData().setGameTime(first+SKIP);
        tick=level.getGameTime();
        check(tick==first+SKIP&&level.getDayTime()==first,"fixture changed the sun");
        log("WEST_BATTLE_FIXTURE world="+scratch+" before="+first+" skip=12000 sun="+first+" muster=16000 silver=6");
        active=new WeakReference<>(this);fixture=true;
    }
    private void neutral(VoyageBook b){
        check(!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null,"changed civilian");
    }
    @SubscribeEvent public static void notice(ClientChatReceivedEvent.System e){
        var a=active.get();
        if(a==null||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(a.bypass!=null)a.bypass.notice(msg);
        if(msg.getKey().equals("journey.crownatlas.west.win")||msg.getKey().equals("journey.crownatlas.west.tie"))
            a.announced=e.getMessage().getString();
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launch(EntityJoinLevelEvent event){
        var a=active.get();
        if(a==null||event.getLevel()!=a.level||!(event.getEntity() instanceof AbstractArrow arrow)||
                !(arrow.getOwner() instanceof RoadFighter f)||!a.roster.contains(f.getUUID()))return;
        int i=f.sandIndex();
        if(i<0||i>=N||!bow(i)||a.bodies[i]!=f||event.loadedFromDisk()||arrow.getDeltaMovement().length()<=.5||
                a.arrows.putIfAbsent(arrow.getUUID(),i)!=null){a.badArrow=true;return;}
        a.launched[i]++;a.released|=side(i);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(LivingDamageEvent event){
        var a=active.get();
        if(a==null||event.getEntity().level()!=a.level||event.getAmount()<=0||
                !(event.getEntity() instanceof RoadFighter u)||!a.roster.contains(u.getUUID()))return;
        var src=event.getSource();
        a.hits.add(new Hit(src.getEntity() instanceof RoadFighter f?f:null,u,
                src.getDirectEntity() instanceof AbstractArrow ar?ar.getUUID():null,u.getHealth(),event.getAmount()));
    }
    private void injuries(long now){
        for(var h:hits){
            float lost=min(h.hp-h.to.getHealth(),h.amount);
            if(lost<=0)continue;
            int i=h.from==null?-1:h.from.sandIndex(),j=h.to.sandIndex();
            check(i>=0&&i<N&&j>=0&&j<N&&bodies[i]==h.from&&bodies[j]==h.to&&side(i)!=side(j)&&
                    (h.arrow==null||bow(i)&&arrows.getOrDefault(h.arrow,-1)==i),"unexpected hit "+i+" -> "+j);
            hitSides|=side(i);loss[j]+=lost;
            if(h.arrow==null)melee++;else pierced++;
            if(h.arrow==null?melee==1:pierced==1)log("WEST_BATTLE_HIT batch="+batch+" at="+now+
                    " kind="+(h.arrow==null?"melee":"arrow")+" from="+i+" to="+j+" loss="+lost);
        }
        hits.clear();
    }

    private void passing(ServerPlayer p,WestCampaign c,long now){
        check(c.fight()==null,"early battle");
        if(now<DETOUR)return;
        check(c.started()==DETOUR&&c.plan()==Plan.DETOUR&&c.batch()!=null&&!c.met(owner),"wrong first order");
        if(prior==null)prior=c.batch();
        check(prior.equals(c.batch()),"changed detour");
        if(passing)return;
        for(int i=0;i<N;i++){
            var u=c.scene.fighter(i);
            if(u==null)continue;
            check(SandFront.group(prior,i).equals(u.run())&&u.getHealth()==20&&!u.gateHostile(p),"foreign detour");
            files.add(u.getUUID());
        }
        var a=c.scene.fighter(0);var b=c.scene.fighter(3);
        if(files.size()==N&&a!=null&&b!=null&&abs(a.getX()-WATCH.x)<14&&abs(b.getX()-WATCH.x)<14&&
                a.getZ()<7994&&b.getZ()>7998){
            log("WEST_BATTLE_PASS batch="+prior+" at="+now+" bodies=24 walked="+metres);
            passing=true;
        }
    }
    private void identify(ServerPlayer p,WestCampaign c,int i,RoadFighter u){
        var at=u.position();
        if(bodies[i]==null){
            var group=SandFront.group(batch,i);
            check(c.phase()==Phase.MARCH&&at.z<8005&&owner.equals(u.owner())&&group.equals(u.run())&&
                    RoadFighter.id(level,group,i%6).equals(u.getUUID())&&roster.add(u.getUUID())&&
                    !files.contains(u.getUUID())&&u.getMainHandItem().is(Items.BOW)==bow(i),"wrong arrival "+i+" "+at);
            bodies[i]=u;ids[i]=u.getUUID();network[i]=u.getId();
        }else{
            double d=at.subtract(last[i]).horizontalDistance();
            check(d<(c.phase()==Phase.MARCH?.8:2)&&abs(at.y-last[i].y)<=2,"jumped "+i+" "+last[i]+" -> "+at);
            distance[i]+=d;
        }
        check(bodies[i]==u&&ids[i].equals(u.getUUID())&&network[i]==u.getId()&&level.getEntity(ids[i])==u&&
                u.isAlive()&&u.sandIndex()==i&&u.slot()==i%6&&u.gateSide()==side(i)+2&&
                !u.visibleEnemy()&&!u.gateHostile(p)&&!p.getBoundingBox().intersects(u.getBoundingBox()),
                "hostile or replaced fighter "+i);
        last[i]=at;
    }
    private void count(int expected){
        var found=level.getEntitiesOfClass(RoadFighter.class,FIELD,u->u.isAlive()&&u.gateSide()>=3);
        for(var u:found){
            int i=u.sandIndex();
            check(i>=0&&i<N&&bodies[i]==u,"extra living body "+i);
        }
        check(found.size()==expected,"field roster "+found.size()+" vs "+expected);
    }
    private void muster(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        check(c.phase()==Phase.MARCH&&arrows.isEmpty()&&hits.isEmpty()&&w.ended()==0,"premature contact");
        int placed=0;
        for(int i=0;i<N;i++){
            var u=c.scene.fighter(i);
            if(u==null){check(bodies[i]==null,"dropped marcher "+i);continue;}
            identify(p,c,i,u);
            check(u.getHealth()==20&&w.hp(i)==20&&u.arrowsSpent()==0&&w.spent(i)==0,"early loss "+i);
            var at=last[i];
            if(at.z>=8008&&abs(at.x-(side(i)==1?11440.5:11480.5))<1.2){
                column|=side(i);
                if(at.z>8015)south|=1<<i;
            }
            var end=WestRoute.at(i,Plan.BATTLE,WestRoute.duration(Plan.BATTLE));
            if(at.distanceToSqr(end)<1.6){
                placed++;
                if(seen!=3&&p.hasLineOfSight(u))seen|=side(i);
            }
        }
        if(!formed&&placed==N&&seen==3){
            double least=Arrays.stream(distance).min().orElseThrow();
            check(roster.size()==N&&Integer.bitCount(south)==N&&least>40,"not all 24 walked south "+least);
            count(N);
            for(int i=0;i<N;i++)for(int j=0;j<i;j++)
                check(!bodies[i].getBoundingBox().intersects(bodies[j].getBoundingBox()),"overlapping ranks");
            log("WEST_BATTLE_LINE batch="+batch+" at="+now+" south=24 wheat=12 copper=12 seen=both min="+least);
            formed=true;
        }
    }
    private void combat(ServerPlayer p,WestCampaign c,long now){
        var w=c.fight();
        boolean war=c.phase()==Phase.WAR;
        check(formed&&c.scene.attended(batch)==war&&(war||c.phase()==Phase.REST),"lost deployed line at "+now);
        if(now==OPEN){
            check(war&&w.alive(1)==12&&w.alive(2)==12,"early casualty");
            log("WEST_BATTLE_WAR batch="+batch+" at="+now+" local=true neutral=true");
        }
        if(closed!=0)check(!war&&hits.isEmpty()&&shots==arrows.size()&&closed==w.ended(),"activity after armistice");
        injuries(now);
        int total=0;
        double balance=0;
        for(int i=0;i<N;i++){
            var u=bodies[i];
            float hp=w.hp(i);
            check(abs(20-hp-loss[i])<.01&&u.getHealth()==hp&&w.spent(i)==launched[i]&&
                    u.arrowsSpent()==w.spent(i),"unwitnessed loss "+i+" hp="+hp+" observed="+loss[i]+
                    " arrows="+w.spent(i)+" launched="+launched[i]);
            total+=launched[i];balance+=(side(i)==1?1:-1)*hp;
            if(hp<=0){check(!u.isAlive()&&c.scene.fighter(i)==null,"live casualty "+i);continue;}
            check(u==c.scene.fighter(i),"lost soldier "+i);
            identify(p,c,i,u);
            if(u.isUsingItem()&&u.getUseItem().is(Items.BOW))drawn|=side(i);
        }
        shots=total;
        int wheat=w.alive(1),copper=w.alive(2);
        deaths=N-wheat-copper;
        if(now%30==0||!war&&closed==0)count(wheat+copper);
        if(war||closed!=0)return;
        int expected=wheat!=copper?(wheat>copper?1:2):abs(balance)<.00001?0:balance>0?1:2;
        check(w.ended()==now&&now>OPEN&&now<=OPEN+1500&&!w.pact()&&w.winner()==expected&&
                released==3&&drawn==3&&hitSides==3&&melee>0&&pierced>0&&deaths>0&&arrows.size()==shots,
                "unproven battle result "+w.winner()+" expected="+expected+" at="+now+" shots="+shots+
                " draw="+drawn+" hits="+hitSides+" melee="+melee+" arrow="+pierced+" deaths="+deaths);
        log("WEST_BATTLE_END batch="+batch+" at="+now+" winner="+expected+" wheat="+wheat+" copper="+copper+
                " deaths="+deaths+" shots="+shots+" arrowHits="+pierced+" melee="+melee+" hitSides=3");
        closed=now;
    }
    @Override public void sample(ServerPlayer p){
        var c=WestCampaign.get(level);
        neutral(VoyageBook.get(level));
        double stride=p.position().subtract(feet).horizontalDistance();
        check(p.serverLevel()==level&&p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&
                p.getInventory().isEmpty()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&!p.isPassenger()&&!p.isInWall()&&
                !p.isInWaterOrBubble()&&stride<1.3&&!c.locked()&&!badArrow,"changed witness or invalid arrow");
        if(!fixture){prepare(p,c);return;}
        long now=level.getGameTime();
        check(now-level.getDayTime()==SKIP&&now==tick+1,"clock gap "+tick+" -> "+now);
        metres+=stride;feet=p.position();
        if(p.distanceToSqr(11721.5,p.getY(),7996.5)<1)turn=true;
        if(turn&&p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(now>=DETOUR)check(station&&metres>396&&(p.distanceToSqr(WATCH)<1||
                bypass!=null&&bypass.crossing(feet)),"missed south watch "+feet);
        if(now<CALL)passing(p,c,now);
        else{
            var w=c.fight();
            check(c.plan()==Plan.BATTLE&&w!=null&&c.started()==CALL&&c.batch()!=null&&
                    w.opened()==OPEN&&w.ally(owner)==0&&!w.withdrawn(owner)&&!c.met(owner),
                    "not a neutral onlooker at "+now+" order="+c.plan()+" start="+c.started());
            if(batch==null){
                var f=SandFront.get(level);
                check(passing&&now==CALL&&!prior.equals(c.batch())&&f.opened()==16000&&
                        f.phase()==cn.crownatlas.conflict.Conflict.Phase.STANDOFF,"missing independent call");
                batch=c.batch();
                log("WEST_BATTLE_CALL batch="+batch+" prior="+prior+" at="+now+" muster="+f.opened());
            }
            check(batch.equals(c.batch()),"changed order during battle");
            if(now<OPEN)muster(p,c,now);else combat(p,c,now);
            if(bypass!=null)bypass.sample(p,c,now);
        }
        tick=now;
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,bypass==null?FRAMES.get(n):bypass.label(FRAMES.get(n)));
        return !writing;
    }
    private void next(Step value){step=value;age=0;}
    private boolean ranks(Minecraft mc){
        if(!formed)return false;
        int visible=0;
        for(int i=0;i<N;i++){
            if(!(mc.level.getEntity(network[i]) instanceof RoadFighter u)||!ids[i].equals(u.getUUID())||
                    !u.isAlive()||u.gateSide()!=side(i)+2||u.visibleEnemy())return false;
            if(visible!=3&&mc.player.hasLineOfSight(u))visible|=side(i);
        }
        return visible==3;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(!fixture||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(mc.screen==null&&p.getInventory().isEmpty()&&mc.options.renderDistance().get()>=8,"wrong view or gear");
        if(++age%340==0)log("WEST_BATTLE_WALK step="+step+" at="+tick+" feet="+p.position()+
                " formed="+formed+" shots="+shots+" hits="+pierced+" melee="+melee+" deaths="+deaths);
        check(age<2600&&tick<OPEN+1700,"stalled "+step+" at="+tick+" feet="+p.position());
        boolean aim;
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.BEND);}
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,WATCH.x,7998.78))next(Step.PERCH);}
            case PERCH->{if(go(mc,WATCH.x,WATCH.z))next(Step.WATCHING);}
            case WATCHING->{
                aim=walk.face(mc,CENTER.x,78.7,CENTER.z);
                if(photo(mc,shot,0,aim&&age>=8))next(Step.ROAD_FILE);
            }
            case ROAD_FILE->{
                aim=walk.face(mc,WATCH.x,77.4,7994.5);
                if(photo(mc,shot,1,aim&&passing&&tick>=DETOUR+690))next(Step.WHEAT);
            }
            case WHEAT->{
                aim=walk.face(mc,11440.5,79.5,8013.5);
                if(photo(mc,shot,2,aim&&tick>=CALL+670&&(column&1)!=0))next(Step.COPPER);
            }
            case COPPER->{
                aim=walk.face(mc,11480.5,78,8018.5);
                if(photo(mc,shot,3,aim&&tick>=CALL+730&&(column&2)!=0))next(Step.RANKS);
            }
            case RANKS->{
                aim=walk.face(mc,CENTER.x,79.3,CENTER.z);
                if(photo(mc,shot,4,aim&&tick<OPEN&&ranks(mc))){
                    log("WEST_BATTLE_VIEW batch="+batch+" client=24 neutral=true");next(Step.DRAW);
                }
            }
            case DRAW->{
                aim=walk.face(mc,11450.5,79,8025.5);
                if(photo(mc,shot,5,aim&&drawn==3))next(Step.VOLLEY);
            }
            case VOLLEY->{
                aim=walk.face(mc,CENTER.x,80.2,CENTER.z);
                if(photo(mc,shot,6,aim&&shots>=2))next(Step.CLASH);
            }
            case CLASH->{
                aim=walk.face(mc,CENTER.x,79.1,8021.5);
                if(photo(mc,shot,7,aim&&pierced>0&&melee>0&&tick>=OPEN+170))next(Step.LOSS);
            }
            case LOSS->{
                if(bypass!=null&&!bypass.drive(mc,walk,shot,tick))return false;
                aim=walk.face(mc,11461,79.1,8026.5);
                if(photo(mc,shot,8,aim&&deaths>0&&age>=12))next(Step.REST);
            }
            case REST->{
                aim=walk.face(mc,CENTER.x,79,CENTER.z);
                if(photo(mc,shot,9,aim&&closed>0&&tick>=closed+24&&announced!=null&&
                        (bypass==null||bypass.departed())))next(Step.DONE);
            }
            case DONE->{return age>5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active.clear();
        var c=WestCampaign.get(level);
        neutral(VoyageBook.get(level));
        check(step==Step.DONE&&closed>0&&closed==c.fight().ended()&&c.phase()==Phase.REST&&
                c.result().getString().equals(announced)&&p.distanceToSqr(WATCH)<1&&c.fight().ally(owner)==0&&
                p.getHealth()==20&&p.getInventory().isEmpty(),"lost neutral witness or incorrect message");
        if(bypass!=null)bypass.verify(p,c,tick);
        log("REGIONAL_WEST_BATTLE_OK batch="+batch+" at="+tick+" winner="+c.fight().winner()+
                " stable=24 neutral=true hp=20 silver=6 rest=true announced=true onlyClock=12000");
    }
}
