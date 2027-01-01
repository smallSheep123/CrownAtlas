package cn.crownatlas;

import cn.crownatlas.conflict.Conflict.Phase;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SandFront.*;
import static cn.crownatlas.SandMarch.*;

/** Isolated Sandford fixture. Only the two PRECEDING contests are scripted.
 * Walk to the standards, watch the live reinforcement battle as a civilian,
 * save during combat and again after the survivors have marched away. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeSandRelief implements AtlasSmokeRegional {
    private static final String PREFIX="regional_sand_relief_";
    private final AtlasSmokeArrowExit arrowExit;
    private static final Vec3 WATCH=SandField.watch(), CENTER=SandField.center();
    private static final AABB YARD=new AABB(CENTER,CENTER).inflate(64);
    private static final long SKIP=2L*(MUSTER+BATTLE+REST)-100;
    private enum View { ROAD,EAST,NORTH,SOUTH,HALT_LINE,TURN_IN,WHEAT,COPPER,RANKS,DRAW,VOLLEY,
        CLASH,SAVE,RETURN,FIGHT,RETIRE,LEAVE,LEDGER,QUIET,DONE }
    private static volatile AtlasSmokeSandRelief active;
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID player;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final RoadFighter[] bodies=new RoadFighter[MAX];
    private final UUID[] identity=new UUID[MAX];
    private final int[] runtime=new int[MAX];
    private final Vec3[] last=new Vec3[MAX],exit=new Vec3[MAX];
    private final double[] distance=new double[MAX];
    private final float[] loss=new float[MAX];
    private final int[] launches=new int[MAX];
    private final boolean[] leaving=new boolean[MAX];
    private final Set<UUID> arrows=new HashSet<>();
    private record Blow(RoadFighter from,RoadFighter to,boolean arrow,float hp,float amount){}
    private final List<Blow> hits=new ArrayList<>();
    private ServerLevel level;
    private Vec3 feet;
    private UUID batch;
    private double metres;
    private int settled,visibility,hitSides;
    private volatile int released,departed,afterLogin;
    private boolean badFlight;
    private long opening,battle,closed;
    private volatile View view=View.ROAD;
    private volatile Phase phase=Phase.PEACE;
    private volatile long elapsed,now;
    private volatile boolean fixture,north,south,halted,formed,back,empty;
    private volatile int drawn,shots,melee,pierced,owner=-1;
    private int go,announced=-1,age;
    private boolean writing;
    private AtlasSmokeFreeMarchSave reload;
    private volatile CompoundTag combatDisk,result;
    private volatile long diskAt;
    private long prevFrame,peakGap,frames,longFrames,prevTick,budget,worst20,worstTick;
    private int span,windows;

    AtlasSmokeSandRelief(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeSandRelief(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeArrowExit arrowExit){
        this.arrowExit=arrowExit;
        this.save=save;this.scratch=scratch;this.seed=seed;
        level=p.serverLevel();player=p.getUUID();feet=p.position();
    }
    @Override public List<String> frames(){
        if(arrowExit!=null)return AtlasSmokeArrowExit.FRAMES;
        return List.of("north","south","halt","turn","wheat","copper","ranks","draw","volley","clash",
                "return","fight","retire","quiet").stream().map(v->PREFIX+v).toList();
    }

    // Restrict both the two hold decisions and the one clock jump to this
    // untouched, randomly named, survival-only test world. Never change sun.
    private void prepare(ServerPlayer p,SandFront f,long first){
        var server=level.getServer();var root=server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        var home=root.getParent().getParent();
        check(Boolean.getBoolean("atlas.smoke")&&RoadCamp.single(level)&&server.isSingleplayerOwner(p.getGameProfile())&&
                server.getWorldData().getLevelName().equals(scratch)&&level.getSeed()==seed&&
                scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&root.equals(save)&&
                home.getFileName().toString().matches("atlas-qa(?:-[a-zA-Z0-9]+)?")&&home.getParent().endsWith(".localbuild")&&
                home.resolve("saves").resolve(scratch).equals(save)&&Files.isDirectory(save,LinkOption.NOFOLLOW_LINKS)&&
                Files.notExists(save.resolve(".atlas-sand"),LinkOption.NOFOLLOW_LINKS)&&
                level.getChunkSource().getGenerator() instanceof MapGenerator map&&map.start==FirstStop.SANDFORD&&
                first==level.getDayTime()&&first<FIRST&&f.phase()==Phase.PEACE&&!f.scene.active()&&!f.locked()&&
                f.incumbent()==0&&f.batch()==null&&Companion.get(level).pact().equals(CompanionPact.FREE)&&
                p.onGround()&&p.distanceToSqr(11721.5,71,8124.5)<.01,"not a fresh Sandford QA witness");
        long t=first;
        for(int round=1;round<=2;round++){
            check(f.step(t,true,0)&&f.phase()==Phase.STANDOFF&&f.count()==24&&!f.relief(),"bad fixture muster");
            t+=MUSTER+BATTLE;
            check(f.step(t,true,1)&&f.phase()==Phase.TRUCE&&f.tick()==t&&f.owner()==1&&
                    !f.scene.active()&&f.alive(1)==12&&f.alive(2)==12&&f.nextRelief()==(round==2),
                    "bad prior Wheat hold "+round);
            var reopened=SandFront.read(f.save(new CompoundTag()));
            check(!reopened.locked()&&reopened.nextRelief()==(round==2),"prior campaigns failed to roundtrip "+round);
            t+=REST;
        }
        opening=t;
        server.getWorldData().overworldData().setGameTime(t-100);
        check(level.getGameTime()==first+SKIP&&level.getDayTime()==first&&f.remaining(t-100)==100,"fixture clock");
        log("RELIEF_FIXTURE world="+scratch+" localQA=true previous=1,1 start="+first+
                " skipped="+SKIP+" daylight="+first+" next="+opening+" silver=6");
        now=t-100;active=this;fixture=true;
    }
    private void neutral(VoyageBook b,SandFront f){
        check(!b.locked()&&b.elapsed==0&&b.coins(player)==6&&b.contract(player)==null&&
                b.escorts.live(player)==null&&b.mounts.owned(player)==null&&!f.locked()&&
                f.allegiance(player)==0&&f.dressing()==null&&!f.agreed()&&f.reserve.side()==0&&
                f.supply.current()==null&&f.supply.queued()==null&&!b.wages.paid(player,f.batch())&&
                !b.wages.earned(player,f.batch(),1)&&!b.wages.earned(player,f.batch(),2),"changed civilian account");
    }
    @SubscribeEvent public static void note(ClientChatReceivedEvent.System event){
        var a=active;
        if(a==null||!(event.getMessage().getContents() instanceof TranslatableContents msg))return;
        switch(msg.getKey()){
            case "journey.crownatlas.sand.go"->a.go++;
            case "journey.crownatlas.sand.tie","journey.crownatlas.sand.outcome"->{
                for(int i=0;i<=2;i++)if(SandColors.result(i).getString().equals(event.getMessage().getString()))a.announced=i;
            }
        }
    }
    boolean approveExit(){return arrowExit==null||arrowExit.ready(level,batch,arrows);}
    @SubscribeEvent public static void stop(ServerStoppingEvent e){
        var a=active;
        if(a!=null&&a.arrowExit!=null&&a.level!=null&&a.level.getServer()==e.getServer())
            a.arrowExit.stopping(a.level,a.arrows);
    }
    @SubscribeEvent public static void untrack(EntityLeaveLevelEvent e){
        var a=active;
        if(a!=null&&a.arrowExit!=null&&a.level==e.getLevel())a.arrowExit.leaving(a.level,e.getEntity());
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void launched(EntityJoinLevelEvent event){
        var a=active;
        if(a!=null&&a.arrowExit!=null&&event.loadedFromDisk()&&event.getEntity() instanceof AbstractArrow)
            a.arrowExit.loaded(event.getEntity());
        if(a==null||event.getLevel()!=a.level||!(event.getEntity() instanceof AbstractArrow arrow)||
                !(arrow.getOwner() instanceof RoadFighter f)||f.sandIndex()<0)return;
        int i=f.sandIndex();
        if(i>=MAX||a.bodies[i]!=f||!bow(i)||!a.arrows.add(arrow.getUUID())||
                event.loadedFromDisk()||arrow.getDeltaMovement().length()<=.5){a.badFlight=true;return;}
        a.launches[i]++;a.released|=side(i);
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void impact(LivingDamageEvent event){
        var a=active;
        if(a==null||event.getEntity().level()!=a.level||event.getAmount()<=0||
                !(event.getEntity() instanceof RoadFighter b)||b.sandIndex()<0)return;
        var source=event.getSource();
        a.hits.add(new Blow(source.getEntity() instanceof RoadFighter f?f:null,b,
                source.getDirectEntity() instanceof AbstractArrow,b.getHealth(),event.getAmount()));
    }
    private void strikes(long at){
        for(var h:hits){
            float amount=Math.min(h.amount,h.hp-h.to.getHealth());
            if(amount<=0)continue;
            int i=h.from==null?-1:h.from.sandIndex(),j=h.to.sandIndex();
            check(i>=0&&i<MAX&&j>=0&&j<MAX&&bodies[i]==h.from&&bodies[j]==h.to&&side(i)!=side(j)&&
                    (!h.arrow||bow(i)&&launches[i]>0),"unexplained or friendly damage "+i+" -> "+j);
            loss[j]+=amount;hitSides|=side(i);
            if(h.arrow)pierced++;else melee++;
            if(back)afterLogin++;
            if(h.arrow?pierced==1:melee==1)log("RELIEF_HIT batch="+batch+" kind="+(h.arrow?"arrow":"sword")+
                    " from="+i+" to="+j+" loss="+amount+" at="+at);
        }
        hits.clear();
    }

    private void count(int expected){
        int n=0;
        for(var u:level.getEntitiesOfClass(RoadFighter.class,YARD,b->b.isAlive()&&b.gateSide()>=3)){
            int i=u.sandIndex();
            check(i>=0&&i<MAX&&bodies[i]==u,"duplicate or foreign fighter "+i);n++;
        }
        check(n==expected,"found "+n+" expected "+expected);
    }
    private void identity(int i,RoadFighter u,boolean joining){
        UUID group=group(batch,i),id=RoadFighter.id(level,group,i%6);
        boolean lead=i%6==0||i%6==3;
        String key="journey.crownatlas.sand."+(side(i)==1?"wheat":"copper")+(bow(i)?"Bow":"Foot");
        check(u!=null&&u.isAlive()&&u.run().equals(group)&&u.sandIndex()==i&&u.slot()==i%6&&
                u.getUUID().equals(id)&&level.getEntity(id)==u&&u.owner().equals(player)&&u.gateSide()==2+side(i)&&
                u.hasCustomName()&&u.getCustomName().getContents() instanceof TranslatableContents m&&m.getKey().equals(key)&&
                (joining?id.equals(identity[i])&&u.getId()!=runtime[i]:identity[i]==null),"wrong fighter "+i);
        if(!joining)check(u.getMainHandItem().is(lead?Items.IRON_SWORD:bow(i)?Items.BOW:Items.STONE_SWORD)&&
                u.getOffhandItem().is(Items.SHIELD)==lead&&u.getItemBySlot(EquipmentSlot.CHEST).is(Items.IRON_CHESTPLATE)==lead,
                "wrong arms "+i);
        identity[i]=id;runtime[i]=u.getId();bodies[i]=u;
    }
    private void separate(){
        for(int i=0;i<MAX;i++)for(int j=0;j<i;j++)
            check(!bodies[i].getBoundingBox().intersects(bodies[j].getBoundingBox()),"overlapping ranks "+i+","+j);
    }
    private void track(int i,boolean march){
        var at=bodies[i].position();
        if(last[i]!=null){
            double d=at.subtract(last[i]).horizontalDistance();
            if(d>=(march?.85:2)||Math.abs(at.y-last[i].y)>(march?1.01:2))
                throw new IllegalStateException("jumping soldier "+i+" "+last[i]+" -> "+at);
            distance[i]+=d;
        }
        last[i]=at;
    }
    private void muster(ServerPlayer p,SandFront f,long t){
        boolean first=identity[0]==null;
        long n=t-opening;
        check(f.alive(1)==24&&f.alive(2)==24&&f.arrows(1)==64&&f.arrows(2)==64&&hits.isEmpty()&&arrows.isEmpty(),
                "short unengaged army");
        if(!f.scene.active()){
            check(first&&n<STEP,"missing columns at "+n);return;
        }
        boolean rest=remaining(n)==HALT,ranked=n>RESUME;
        boolean wheat=true,copper=true;
        double nearest=99;
        for(int i=0;i<MAX;i++){
            var u=f.scene.fighter(i);
            if(first){
                identity(i,u,false);
                check(n<STEP&&u.position().distanceToSqr(point(i,OUT))<.01,"wrong marching origin "+i+" "+u.position());
                nearest=Math.min(nearest,p.distanceTo(u));
            }
            if(u==null||bodies[i]!=u||!u.isAlive()||u.getHealth()!=20||f.hp(i)!=20||
                    f.spent(i)!=0||u.gateHostile(p)||u.visibleEnemy()||!f.deployment(i,u.position()))
                throw new IllegalStateException("lost file "+i);
            track(i,true);
            double progress=Math.abs(last[i].z-point(i,OUT).z);
            if(side(i)==1)wheat&=progress>1;else copper&=progress>1;
            rest&=u.onGround()&&last[i].distanceToSqr(point(i,HALT))<1.5&&f.last(i)!=null&&
                    last[i].distanceToSqr(f.last(i))<.001;
            ranked&=u.onGround()&&last[i].distanceToSqr(SandField.post(i))<1.5&&distance[i]>30&&progress>30;
            if(t%12==0&&n>=STEP&&p.distanceToSqr(WATCH)<1&&p.hasLineOfSight(u))
                visibility|=side(i)<<(i<LIMIT?0:2);
        }
        if(first||t%20==0)count(MAX);
        if(first){
            var groups=new HashSet<UUID>();for(var u:bodies)groups.add(u.run());
            check(MAX==48&&nearest>=35&&groups.size()==8&&new HashSet<>(Arrays.asList(identity)).size()==48,
                    "missing, duplicate or near column "+nearest);
            separate();
            log("RELIEF_ENTER batch="+batch+" at="+t+" bodies=48 groups=8 wheat=24 copper=24 shields=16 blades=16 bows=16 nearest="+nearest);
        }
        north=wheat;south=copper;
        settled=rest?settled+1:0;
        if(!halted&&settled>=10){
            separate();log("RELIEF_HALT batch="+batch+" at="+t+" bodies=48 depth="+HALT);halted=true;
        }
        if(!formed&&ranked&&visibility==15){
            check(halted,"did not halt before forming up");separate();
            log("RELIEF_RANKS batch="+batch+" at="+t+" bodies=48 lines=8 bothWings=true shortest="+
                    Arrays.stream(distance).min().orElseThrow());formed=true;
        }
        if(n==MUSTER-1)check(formed&&ranked,"not formed at the signal, visibility="+visibility);
    }
    private void fares(SandFront f,long t,int winner){
        for(int s=1;s<=2;s++){
            int stop=s==1?123:135,regular=Waystation.fare(134,stop);
            check(regular==(s==1?3:4)&&Waystation.sandQuote(134,stop,f,t)==regular-(s==winner?1:0)&&
                    Waystation.sandQuote(stop,134,f,t)==regular,"wrong relief fare "+stop);
        }
    }
    private void returned(SandFront f,long t){
        var prior=SandFront.read(combatDisk);
        int count=0;
        for(int i=0;i<MAX;i++){
            var u=f.scene.fighter(i);
            if(prior.hp(i)==0){
                check(u==null&&f.hp(i)==0,"revived casualty "+i);bodies[i]=null;continue;
            }
            identity(i,u,true);
            // Saved feet can overlap by centimetres in a melee. The live
            // placement pass may use the nearest free shoulder on either
            // of two one-block rings, then finds its actual floor.
            var offset=u.position().subtract(prior.last(i));
            check(Math.abs(offset.x)<=2.001&&Math.abs(offset.z)<=2.001&&Math.abs(offset.y)<=2.101&&
                    f.hp(i)==prior.hp(i)&&f.spent(i)==prior.spent(i)&&f.effort(i)!=null&&
                    f.effort(i).save()[2]>=prior.effort(i).save()[2],"reset battlefield body "+i);
            last[i]=u.position();count++;
        }
        count(count);
        if(arrowExit!=null)arrowExit.resumed(level,f,arrows);
        log("RELIEF_BACK batch="+batch+" at="+t+" bodies="+count+" sameIds=true wounds=true quivers=true");
        back=true;
    }
    private void clash(ServerPlayer p,SandFront f,long t){
        if(battle==0){
            check(formed&&t==opening+MUSTER&&f.phase()==Phase.WAR&&p.distanceToSqr(WATCH)<1,"early battle");
            battle=t;count(MAX);fares(f,t,0);
            log("RELIEF_WAR batch="+batch+" at="+t+" bodies=48 neutral=true");
        }
        if(combatDisk!=null&&!back){
            check(t>=diskAt&&t<diskAt+100&&f.phase()==Phase.WAR,"late return");
            if(!f.scene.active())return;
            returned(f,t);
        }
        check(f.scene.active()==(f.phase()==Phase.WAR),"lost local authority");
        strikes(t);
        int total=0;
        for(int i=0;i<MAX;i++){
            var u=bodies[i];
            float hp=f.hp(i);
            if(Math.abs(20-hp-loss[i])>.01||f.spent(i)!=launches[i]||f.spent(i)>8)
                throw new IllegalStateException("unaccounted damage or arrow "+i+" hp="+hp+" loss="+loss[i]+
                        " quiver="+f.spent(i)+" launched="+launches[i]);
            total+=f.spent(i);
            if(hp<=0){
                if(u!=null&&u.isAlive())throw new IllegalStateException("living casualty "+i);
                continue;
            }
            boolean gone=f.phase()==Phase.TRUCE&&u.isRemoved()&&!StreetLifeGround.visible(level,u.position());
            if(!(gone||u.isAlive()&&f.scene.fighter(i)==u&&level.getEntity(identity[i])==u)||u.getHealth()!=hp||
                    u.arrowsSpent()!=f.spent(i)||u.visibleEnemy()||u.gateHostile(p))
                throw new IllegalStateException("wrong live soldier "+i);
            if(u.isUsingItem()&&u.getUseItem().is(Items.BOW))drawn|=side(i);
            if(!gone)track(i,false);
        }
        shots=total;
        if(f.phase()==Phase.WAR){if(t%20==0)count(f.alive(1)+f.alive(2));return;}
        closed=t;owner=f.owner();result=f.save(new CompoundTag());
        int alive=f.alive(1)+f.alive(2);
        check(back&&afterLogin>0&&t>battle&&t<=battle+BATTLE&&f.tick()==t&&f.phase()==Phase.TRUCE&&
                !f.nextRelief()&&alive<48&&hitSides==3&&released==3&&drawn==3&&melee>0&&pierced>0&&
                !SandFront.read(result).locked(),"incomplete relief battle or invalid truce");
        int held=result.getInt("holder");
        double wheat=0,copper=0;
        for(int i=0;i<MAX;i++)if(side(i)==1)wheat+=f.hp(i);else copper+=f.hp(i);
        check(owner==(held>0?held:wheat==copper?0:wheat>copper?1:2),"wrong result for ending strength");
        fares(f,t,owner);System.arraycopy(last,0,exit,0,MAX);
        log("RELIEF_END batch="+batch+" at="+t+" owner="+owner+" wheat="+f.alive(1)+" copper="+f.alive(2)+
                " deaths="+(MAX-alive)+" melee="+melee+" pierced="+pierced+" shots="+shots+" resumed="+afterLogin);
    }
    private void retreat(ServerPlayer p,SandFront f,long t){
        check(f.phase()==Phase.TRUCE&&f.owner()==owner&&!f.scene.active()&&hits.isEmpty()&&arrows.size()==shots,
                "fighting after truce");
        if(empty){count(0);return;}
        for(int i=0;i<MAX;i++){
            var u=bodies[i];
            if(u==null||!u.isAlive())continue;
            check(f.hp(i)==u.getHealth()&&!u.visibleEnemy()&&!u.gateHostile(p),"hostile survivor "+i);
            track(i,false);
            double away=(last[i].z-exit[i].z)*(side(i)==1?-1:1);
            if(!leaving[i]&&u.retreating()&&away>1.5){leaving[i]=true;departed++;}
        }
        if(t==closed+110)log("RELIEF_RETIRE batch="+batch+" moved="+departed);
    }

    // The integrated server continues for the last logout and first login
    // ticks. Check monotonic receipts on both sides of the disk read, then
    // independently match each physical returning actor against that file.
    private void checkpoint(VoyageBook b,SandFront f,CompoundTag prior,boolean end){
        neutral(b,f);
        check(batch.equals(f.batch())&&f.relief()&&f.count()==MAX&&f.opened()==opening,"changed muster");
        if(end){
            check(result.equals(f.save(new CompoundTag()))&&(prior==null||prior.equals(result)),"altered truce");return;
        }
        var old=prior==null?null:SandFront.read(prior);
        check(f.phase()==Phase.WAR&&f.tick()==battle&&f.alive(1)>0&&f.alive(2)>0&&
                (old==null||!old.locked()&&batch.equals(old.batch())),"not the ongoing battle");
        int worn=0,spent=0;
        for(int i=0;i<MAX;i++){
            if(f.hp(i)<20)worn++;
            spent+=f.spent(i);
            if(old!=null)check(f.hp(i)<=old.hp(i)&&f.spent(i)>=old.spent(i),"healed or rearmed "+i);
            if(f.hp(i)==0)continue;
            var e=f.effort(i);
            check(f.last(i)!=null&&e!=null&&(old==null||e.save()[2]>=old.effort(i).save()[2]),"lost position or effort "+i);
        }
        // A quit on the first volley may precede the first impact.
        if(arrowExit!=null)check(spent>0,"saved before any arrow was fired");
        else check(worn>0&&spent>0,"saved before first arrows");
    }
    CompoundTag inspect(ServerPlayer p,VoyageBook b,SandFront f,boolean end,boolean login){
        check(p.getUUID().equals(player)&&p.getHealth()==20&&p.getInventory().isEmpty()&&p.distanceToSqr(WATCH)<1&&
                p.serverLevel().getGameTime()==p.serverLevel().getDayTime()+SKIP,"changed saved observer");
        checkpoint(b,f,login?(end?result:combatDisk):null,end);
        if(login)check(end?empty:back,"scene did not resume");
        return f.save(new CompoundTag());
    }
    void disk(CompoundTag world,CompoundTag p,VoyageBook b,SandFront f,CompoundTag prior,boolean end){
        long t=world.getLong("Time");
        check(t==world.getLong("DayTime")+SKIP&&p.getFloat("Health")==20&&p.getList("Inventory",Tag.TAG_COMPOUND).isEmpty(),
                "changed saved daylight, inventory or health");
        // The integrated server can finish a real strike after the witness
        // disconnects, when sample() no longer runs. Reconcile it while
        // identities still refer to this world, before dropping all actors.
        int late=hits.size();
        if(!end)strikes(t);
        check(hits.isEmpty(),"unsettled post-battle hit");
        checkpoint(b,f,prior,end);
        int spent=0;
        for(int i=0;i<MAX;i++){
            check(Math.abs(20-f.hp(i)-loss[i])<=.01,"disk health receipt "+i);
            check(f.spent(i)==launches[i],"disk shot receipt "+i);
            spent+=f.spent(i);
        }
        if(late>0)log("RELIEF_LOGOUT_HITS count="+late+" at="+t);
        if(arrowExit!=null)arrowExit.disk(f,t);
        if(!end){diskAt=t;combatDisk=f.save(new CompoundTag());}
        // The save lock is released before this callback. Retain only
        // numbers and UUIDs while reloading, not a second integrated world.
        Arrays.fill(bodies,null);level=null;
        log("RELIEF_DISK world="+scratch+" batch="+batch+" phase="+f.phase()+" at="+t+" bodies="+(f.alive(1)+f.alive(2))+
                " spent="+spent+" silver=6");
    }
    private boolean recording(){
        return view!=View.SAVE&&view!=View.LEDGER&&(phase==Phase.STANDOFF||phase==Phase.WAR);
    }
    @SubscribeEvent public static void frame(TickEvent.RenderTickEvent e){
        var a=active;if(a==null||e.phase!=TickEvent.Phase.END)return;
        if(!a.recording()){a.prevFrame=0;return;}
        long n=System.nanoTime();
        if(a.prevFrame!=0){
            long gap=n-a.prevFrame;a.peakGap=Math.max(gap,a.peakGap);
            if(gap>100_000_000)a.longFrames++;
        }
        a.prevFrame=n;a.frames++;
    }
    private void time(long at){
        if(!recording()){prevTick=0;span=0;budget=0;return;}
        long n=System.nanoTime();
        if(prevTick!=0){
            long cost=n-prevTick;budget+=cost;worstTick=Math.max(worstTick,cost);
            if(++span==20){
                windows++;worst20=Math.max(worst20,budget);
                log("RELIEF_INTERVAL at="+at+" phase="+phase+" ticks=20 wallMs="+budget/1_000_000);
                span=0;budget=0;
            }
        }
        prevTick=n;
    }
    @Override public void sample(ServerPlayer p){
        if(p.isRemoved()||p.hasDisconnected())return;
        check(!badFlight,"fake or duplicate arrow");
        boolean returning=p.serverLevel()!=level;
        if(returning){
            check(phase==Phase.WAR&&view==View.SAVE&&combatDisk!=null&&!back||
                    phase==Phase.TRUCE&&view==View.LEDGER&&back&&!empty,"unexpected witness change");
            level=p.serverLevel();
            if(phase==Phase.TRUCE)empty=true;
        }
        long t=level.getGameTime();
        var b=VoyageBook.get(level);var f=SandFront.get(level);
        neutral(b,f);
        double step=p.position().subtract(feet).horizontalDistance();
        check(p.getUUID().equals(player)&&p.isAlive()&&p.getHealth()==20&&p.getInventory().isEmpty()&&step<1.3&&
                !p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&!p.getAbilities().invulnerable&&
                !p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT),"changed civilian at "+p.position());
        if(!fixture){prepare(p,f,t);return;}
        if(!returning&&t==now&&(view==View.SAVE||view==View.LEDGER))return;
        check(t==level.getDayTime()+SKIP&&(returning?t>=now&&t-now<100:t==now+1),"clock jump "+now+" -> "+t);
        feet=p.position();metres+=step;
        if(t<opening){
            check(f.phase()==Phase.TRUCE&&f.owner()==1&&f.nextRelief()&&!f.scene.active(),"wrong prior truce");now=t;return;
        }
        if(batch==null){
            check(t==opening&&f.phase()==Phase.STANDOFF&&f.remaining(t)==MUSTER,"missed live mobilisation");
            batch=f.batch();fares(f,t,0);
        }
        check(f.opened()==opening&&batch.equals(f.batch())&&f.count()==48&&f.relief(),"wrong engagement");
        if(f.phase()==Phase.STANDOFF)muster(p,f,t);
        else if(closed==0)clash(p,f,t);
        else retreat(p,f,t);
        phase=f.phase();elapsed=t-opening;now=t;time(t);
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.32)&&mc.player.onGround())return true;
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&mc.player.horizontalCollision)mc.options.keyJump.setDown(true);
        return false;
    }
    private void next(View v){view=v;age=0;}
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> put,String label,boolean ready){
        if(!writing&&!ready)return false;
        writing=!put.test(mc,(arrowExit==null?PREFIX:AtlasSmokeArrowExit.PREFIX)+label);
        return !writing;
    }
    private boolean assembled(Minecraft mc){
        var units=mc.level.getEntitiesOfClass(RoadFighter.class,YARD,a->a.isAlive()&&a.gateSide()>=3);
        if(units.size()!=MAX)return false;
        var ids=new HashSet<>(Arrays.asList(identity));
        for(var u:units)if(!u.hasCustomName()||!ids.remove(u.getUUID()))return false;
        return ids.isEmpty();
    }
    private void save(Minecraft mc,boolean end){
        reload=AtlasSmokeFreeMarchSave.relief(mc,save,scratch,seed,this,end);
        next(end?View.LEDGER:View.SAVE);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> put){
        if(view==View.SAVE||view==View.LEDGER){
            if(reload.rejoin(mc))next(view==View.SAVE?View.RETURN:View.QUIET);
            return false;
        }
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null||!fixture)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%300==0)log("RELIEF_WAIT view="+view+" at="+now+" elapsed="+elapsed+" phase="+phase+
                " formed="+formed+" seen="+visibility+" shots="+shots+" arrowHits="+pierced+" melee="+melee);
        check(age<2000,"relief timed out at "+view+" phase="+phase+" t="+elapsed);
        boolean aim;
        switch(view){
            case ROAD->{if(go(mc,11721.5,WATCH.z))next(View.EAST);}
            case EAST->{if(go(mc,WATCH.x,WATCH.z))next(View.NORTH);}
            case NORTH->{
                aim=walk.face(mc,11772.5,72.8,8168.5);
                if(photo(mc,put,"north",north&&aim&&elapsed>=STEP+16))next(View.SOUTH);
            }
            case SOUTH->{
                aim=walk.face(mc,11778.5,68.4,8247.5);
                if(photo(mc,put,"south",south&&aim&&elapsed>=STEP+68))next(View.HALT_LINE);
            }
            case HALT_LINE->{
                aim=walk.face(mc,11774.5,72.3,8178.5);
                if(photo(mc,put,"halt",halted&&aim))next(View.TURN_IN);
            }
            case TURN_IN->{
                aim=walk.face(mc,11782.5,69.2,8231.5);
                if(photo(mc,put,"turn",elapsed>=RESUME+47&&aim))next(View.WHEAT);
            }
            case WHEAT->{
                aim=walk.face(mc,11765.5,71.7,8194.5);
                if(photo(mc,put,"wheat",aim&&formed&&age>=25))next(View.COPPER);
            }
            case COPPER->{
                aim=walk.face(mc,11768.5,69.4,8226.5);
                if(photo(mc,put,"copper",aim&&age>=34))next(View.RANKS);
            }
            case RANKS->{
                aim=walk.face(mc,11772.5,70.35,CENTER.z);
                if(photo(mc,put,"ranks",aim&&age>=22&&phase==Phase.STANDOFF&&assembled(mc))){
                    log("RELIEF_VIEW batch="+batch+" client=48 names=48");next(View.DRAW);
                }
            }
            case DRAW->{
                aim=walk.face(mc,11769.5,70,8202.5);
                if(photo(mc,put,"draw",aim&&phase==Phase.WAR&&go==1&&drawn==3)){
                    if(arrowExit!=null)save(mc,false);else next(View.VOLLEY);
                }
            }
            case VOLLEY->{
                aim=walk.face(mc,11769.5,69.9,CENTER.z);
                if(photo(mc,put,"volley",aim&&released==3&&shots>0))next(View.CLASH);
            }
            case CLASH->{
                aim=walk.face(mc,CENTER.x,69,CENTER.z);
                if(photo(mc,put,"clash",aim&&melee>0&&pierced>0&&elapsed>=MUSTER+170))save(mc,false);
            }
            case RETURN->{
                aim=walk.face(mc,11762.5,69,CENTER.z);
                if(photo(mc,put,"return",aim&&back&&phase==Phase.WAR&&age>=20))next(View.FIGHT);
            }
            case FIGHT->{
                aim=walk.face(mc,11780.5,68.8,8210.5);
                if(photo(mc,put,"fight",aim&&age>=50&&afterLogin>0&&phase==Phase.WAR))
                    next(arrowExit==null?View.RETIRE:View.DONE);
            }
            case RETIRE->{
                aim=walk.face(mc,11769.5,69.5,CENTER.z);
                if(photo(mc,put,"retire",aim&&phase==Phase.TRUCE&&now-closed>=27&&announced==owner&&departed>0))next(View.LEAVE);
            }
            case LEAVE->{if(now-closed>=130)save(mc,true);}
            case QUIET->{
                aim=walk.face(mc,11769.5,69.5,CENTER.z);
                if(photo(mc,put,"quiet",aim&&empty&&age>30&&mc.level.getEntitiesOfClass(RoadFighter.class,YARD,
                        a->a.isAlive()&&a.gateSide()>=3).isEmpty()))next(View.DONE);
            }
            case DONE->{return age>=12&&mc.screen==null;}
            default->throw new AssertionError(view);
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        var f=SandFront.get(p.serverLevel());neutral(VoyageBook.get(p.serverLevel()),f);
        if(arrowExit!=null){
            check(view==View.DONE&&fixture&&reload.done()&&back&&phase==Phase.WAR&&
                    batch.equals(f.batch())&&f.count()==MAX&&metres>103&&metres<114&&p.distanceToSqr(WATCH)<1,
                    "incomplete arrow exit observation");
            count(f.alive(1)+f.alive(2));fares(f,now,0);
            arrowExit.verify(p.serverLevel(),f,afterLogin,shots);
            return;
        }
        count(0);fares(f,now,owner);
        check(view==View.DONE&&fixture&&reload.done()&&back&&empty&&phase==Phase.TRUCE&&
                result.equals(f.save(new CompoundTag()))&&owner==announced&&afterLogin>0&&departed>0&&
                metres>103&&metres<114&&p.distanceToSqr(WATCH)<1,"incomplete relief observation");
        log("RELIEF_TIMING intervals="+windows+" worst20ms="+worst20/1_000_000+" worstTickMs="+worstTick/1_000_000+
                " frames="+frames+" maxGapMs="+peakGap/1_000_000+" over100ms="+longFrames+" excludesSaves=true");
        log("REGIONAL_SAND_RELIEF_OK batch="+batch+" owner="+owner+" wheat="+f.alive(1)+" copper="+f.alive(2)+
                " fare123="+Waystation.sandQuote(134,123,f,now)+" fare135="+Waystation.sandQuote(134,135,f,now)+
                " groups=8 neutral=true silver=6 hp=20 saved=2 priorFixture=true walked="+metres);
    }
}
