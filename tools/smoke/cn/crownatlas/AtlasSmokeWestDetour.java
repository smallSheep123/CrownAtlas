package cn.crownatlas;

import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The second departure is just before the frontier muster. Only gameTime
 * advances in the fixture. No assignment, soldier, battle, purse or movement
 * is supplied by the test. Reopen the save while both columns are in sight. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeWestDetour implements AtlasSmokeRegional {
    private static volatile AtlasSmokeWestDetour active;
    private static final int SKIP=12000,START=14400,N=24;
    private static final double X=11460.55,Z=7994.70;
    private static final AABB CUT=new AABB(11320,50,7980,11602,110,8020);
    private static final String PREFIX="regional_west_detour_";
    private static final List<String> FRAMES=List.of(PREFIX+"turn",PREFIX+"road",PREFIX+"officer",
            PREFIX+"return",PREFIX+"south",PREFIX+"merge");
    private enum Step { NORTH, WEST, BEND, HILL, ROAD, PERCH, TURN, MAIN, ASK, ANSWER, SAVE, BACK, SOUTH, MERGE, DONE }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final UUID[] ids=new UUID[N];
    private final RoadFighter[] actors=new RoadFighter[N];
    private final Vec3[] last=new Vec3[N];
    private final double[] walkedBy=new double[N];
    private final int[] network=new int[N];
    private final HashSet<UUID> known=new HashSet<>();
    private ServerLevel level;
    private UUID batch;
    private Vec3 feet;
    private double metres,nearest=100,maxReturn;
    private int northern,southern,merged;
    private long tick,gap;
    private boolean corner,station,approach,changed;
    private volatile boolean fixture,split,asked,spoken,back,joined;
    private volatile Step step=Step.NORTH;
    private volatile long elapsed=-1;
    private boolean writing,reply;
    private int age,heard,hints;
    private AtlasSmokeFreeMarchSave reload;

    AtlasSmokeWestDetour(ServerPlayer p,Path save,String scratch,long seed){
        owner=p.getUUID();level=p.serverLevel();feet=p.position();
        this.save=save;this.scratch=scratch;this.seed=seed;
    }
    @Override public List<String> frames(){return FRAMES;}
    @SubscribeEvent public static void conversation(ClientChatReceivedEvent.System e){
        var a=active;
        if(a==null||!a.asked||e.isCanceled()||!(e.getMessage().getContents() instanceof TranslatableContents msg))return;
        if(msg.getKey().equals("journey.crownatlas.west.detour")){
            a.heard++;a.reply=AtlasSmokeWestPass.details(msg,1,134);
        }else if(msg.getKey().equals("journey.crownatlas.west.hub"))a.hints++;
    }

    static long departure(ServerPlayer p,WestCampaign c,Path save,String scratch,long seed,String label){
        var level=p.serverLevel();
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
        long tick=level.getGameTime();
        check(tick==first+SKIP&&level.getDayTime()==first,"fixture changed the sun");
        log(label+"_FIXTURE world="+scratch+" before="+first+" skip=12000 sun="+first+" muster=16000 silver=6");
        return tick;
    }
    private void neutral(VoyageBook b){
        check(!b.locked()&&b.coins(owner)==6&&b.escorts.live(owner)==null&&b.contract(owner)==null,"changed civilian");
    }
    private void order(WestCampaign c){
        check(!c.locked()&&c.started()==START&&c.plan()==WestRoute.Plan.DETOUR&&
                c.phase()==WestCampaign.Phase.MARCH&&batch!=null&&batch.equals(c.batch()),"different western order");
    }
    // Shared by the dedicated server audit before quitting, the raw on-disk
    // check at the title screen and the new integrated server after login.
    CompoundTag snapshot(VoyageBook b,WestCampaign c,long now,long sun){
        neutral(b);order(c);
        check(c.met(owner)&&now-sun==SKIP&&now>=START+570&&now<START+1110,"lost officer or route clock");
        return c.save(new CompoundTag());
    }
    private void body(int i,RoadFighter u,ServerPlayer p){
        boolean wheat=i%6<3;
        check(u.sandIndex()==i&&u.slot()==i%6&&u.gateSide()==(wheat?3:4)&&u.isAlive()&&u.getHealth()==20&&
                !u.visibleEnemy()&&!u.gateHostile(p)&&!u.swinging&&u.arrowsSpent()==0&&owner.equals(u.owner())&&
                level.getEntity(u.getUUID())==u&&!p.getBoundingBox().intersects(u.getBoundingBox()),"not neutral "+i);
        var v=u.position();
        if(actors[i]==null){
            var group=SandFront.group(batch,i);
            check(group.equals(u.run())&&u.getUUID().equals(RoadFighter.id(level,group,i%6)),"foreign file "+i);
            if(!changed){
                check(known.add(u.getUUID()),"cloned soldier");ids[i]=u.getUUID();
            }else{
                check(u.getUUID().equals(ids[i])&&last[i]!=null,"replacement after login");
                double d=last[i].subtract(v).horizontalDistance();
                maxReturn=max(maxReturn,d);
                check(d<=gap*.19+4,"unexplained position change across login "+i+" d="+d+" gap="+gap);
            }
            actors[i]=u;network[i]=u.getId();
        }else{
            check(actors[i]==u&&network[i]==u.getId(),"replacement in view "+i);
            double d=last[i].subtract(v).horizontalDistance();
            check(d<.75&&abs(last[i].y-v.y)<=1,"jumped "+i+" "+last[i]+" -> "+v);
            walkedBy[i]+=d;
        }
        last[i]=v;
        if(i==0&&v.x<11424&&v.z>7997)approach=true;
        if(i==0&&approach&&abs(v.x-11426.5)<1.4&&v.z<7996&&v.z>7993)corner=true;
        if(v.x>11432&&v.x<11476){
            if(wheat){
                check(abs(v.z-7992.5)<1.25,"ignored northern trail "+i+" "+v);
                northern|=1<<i;
            }else{
                check(v.z>7998.5&&v.z<8003.5,"missed main road "+i+" "+v);
                southern|=1<<i;
            }
        }
        if(wheat&&v.x>11481.9&&(northern&(1<<i))!=0&&v.z>7994&&v.z<7997.2)merged|=1<<i;
    }
    private void observe(WestCampaign c,ServerPlayer p,long t){
        int live=0;
        for(int i=0;i<N;i++){
            var u=c.scene.fighter(i);
            if(u==null){check(actors[i]==null,"lost man in sight "+i);continue;}
            body(i,u,p);live++;
            for(int j=0;j<i;j++)if(actors[j]!=null){
                var other=actors[j];
                check(!u.getBoundingBox().intersects(other.getBoundingBox()),"overlap "+i+"/"+j);
                nearest=min(nearest,u.position().subtract(other.position()).horizontalDistance());
            }
        }
        if(t%16==0||live==N&&(!split||changed&&!back)){
            int count=0;
            for(var u:level.getEntitiesOfClass(RoadFighter.class,CUT,m->m.isAlive()&&m.gateSide()>=3)){
                int i=u.sandIndex();
                check(i>=0&&i<N&&actors[i]==u&&c.scene.fighter(i)==u,"stray rank "+i);count++;
            }
            check(count==live,"extra soldiers");
        }
        if(live<N){check(!changed?t<510:!back&&t<910,"late pass "+t+" present="+live);return;}
        if(!split&&corner&&northern!=0&&southern!=0){
            check(known.size()==24&&t<610,"missed split");
            log("DETOUR_SPLIT batch="+batch+" elapsed="+t+" turn=0 road=3 bodies=24");
            split=true;
        }
        if(changed&&!back){
            log("DETOUR_BACK batch="+batch+" elapsed="+t+" identities=24 gap="+gap+" furthest="+maxReturn);
            back=true;
        }
        if(!joined&&Integer.bitCount(merged)==12){
            double least=Arrays.stream(walkedBy).min().orElseThrow();
            check(back&&Integer.bitCount(northern)==12&&Integer.bitCount(southern)==12&&
                    nearest>.60&&least>65,"incomplete split "+least);
            log("DETOUR_MERGE batch="+batch+" elapsed="+t+" northern=12 southern=12 returned=12"+
                    " shortest="+least+" spacing="+nearest);
            joined=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        if(step==Step.SAVE||p.isRemoved())return;
        boolean rejoin=level!=p.serverLevel();
        if(rejoin){
            check(!changed&&spoken&&p.position().distanceToSqr(feet)<.04,"lost observer at rejoin");
            level=p.serverLevel();changed=true;Arrays.fill(actors,null);
        }
        var c=WestCampaign.get(level);neutral(VoyageBook.get(level));
        double stride=p.position().subtract(feet).horizontalDistance();
        check(p.getUUID().equals(owner)&&p.isAlive()&&p.getHealth()==20&&p.getInventory().isEmpty()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isPassenger()&&!p.isInWall()&&!p.isInWaterOrBubble()&&stride<1.3,"observer moved or harmed");
        if(!fixture){tick=departure(p,c,save,scratch,seed,"DETOUR");active=this;fixture=true;return;}
        long now=level.getGameTime();
        if(rejoin)gap=now-tick;
        check(now-level.getDayTime()==SKIP&&(rejoin?gap>0&&gap<230:now==tick+1),"clock gap "+tick+" -> "+now);
        tick=now;metres+=stride;feet=p.position();
        if(p.distanceToSqr(11601.5,71.5,7996.5)<1.45)station=true;
        if(now<START){check(c.phase()==WestCampaign.Phase.IDLE,"unauthorized earlier march");return;}
        long t=now-START;
        if(batch==null){
            batch=c.batch();
            check(t<=2&&station&&metres>388&&p.distanceToSqr(X,p.getY(),Z)<1&&
                    SandFront.get(level).musterAt()==16000&&!c.met(owner),"not the second departure");
            log("DETOUR_START batch="+batch+" plan="+c.plan()+" at="+now+" walked="+metres);
        }
        order(c);
        if(c.met(owner)&&!spoken){
            var lead=c.scene.fighter(0);
            check(split&&asked&&lead!=null&&actors[0]==lead&&p.distanceToSqr(lead)<16&&
                    p.hasLineOfSight(lead),"captain not seen");
            log("DETOUR_MET batch="+batch+" elapsed="+t+" index=0 range="+p.distanceTo(lead));
            spoken=true;
        }
        if(spoken)check(c.met(owner),"officer forgotten");
        observe(c,p,t);elapsed=t;
    }

    private boolean go(Minecraft mc,double x,double z){
        if(walk.go(mc,x,z,.26)&&mc.player.onGround())return true;
        mc.options.keyJump.setDown(mc.options.keyUp.isDown()&&mc.player.horizontalCollision&&mc.player.onGround());
        return false;
    }
    private RoadFighter visible(Minecraft mc,int i){
        return mc.level.getEntity(network[i]) instanceof RoadFighter u&&ids[i].equals(u.getUUID())&&
                u.isAlive()&&mc.player.hasLineOfSight(u)?u:null;
    }
    private boolean face(Minecraft mc,RoadFighter u){
        return u!=null&&walk.face(mc,u.getX(),u.getEyeY()-.25,u.getZ());
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> shot,int n,boolean ready){
        if(!writing&&!ready)return false;
        writing=!shot.test(mc,FRAMES.get(n));
        return !writing;
    }
    private void next(Step value){step=value;age=0;}
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> shot){
        if(step==Step.SAVE){
            if(reload.rejoin(mc))next(Step.BACK);
            return false;
        }
        if(!fixture||mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        check(mc.screen==null&&RoadPulse.meter()<0&&p.getInventory().isEmpty()&&mc.options.renderDistance().get()>=8,
                "wrong view, gear or encounter");
        if(++age%320==0)log("DETOUR_WALK step="+step+" elapsed="+elapsed+" feet="+p.position());
        check(age<1600&&elapsed<1110,"stall at "+step+" time="+elapsed+" feet="+p.position());
        switch(step){
            case NORTH->{if(go(mc,11721.5,7996.5))next(Step.WEST);}
            case WEST->{if(go(mc,11601.5,7996.5))next(Step.BEND);}
            case BEND->{if(go(mc,11521.5,7996.5))next(Step.HILL);}
            case HILL->{if(go(mc,11481.5,7997.65))next(Step.ROAD);}
            case ROAD->{if(go(mc,X,7998.78))next(Step.PERCH);}
            case PERCH->{if(go(mc,X,Z))next(Step.TURN);}
            case TURN->{
                if(photo(mc,shot,0,split&&face(mc,visible(mc,0))))next(Step.MAIN);
            }
            case MAIN->{
                if(photo(mc,shot,1,elapsed>=525&&face(mc,visible(mc,3))))next(Step.ASK);
            }
            case ASK->{
                var leader=visible(mc,0);
                if(face(mc,leader)&&p.distanceTo(leader)<3.1&&p.getMainHandItem().isEmpty()&&
                        mc.hitResult instanceof EntityHitResult hit&&hit.getEntity()==leader){
                    asked=true;
                    check(mc.gameMode.interact(p,leader,InteractionHand.MAIN_HAND).consumesAction(),"officer refused");
                    next(Step.ANSWER);
                }
            }
            case ANSWER->{
                face(mc,visible(mc,0));
                if(heard>0)check(reply&&heard==1&&hints<=1,"wrong detour strength or destination");
                if(photo(mc,shot,2,age>=4&&spoken&&reply&&hints==1)){
                    reload=AtlasSmokeFreeMarchSave.detour(mc,save,scratch,seed,this);
                    next(Step.SAVE);
                }
            }
            case BACK->{
                if(photo(mc,shot,3,back&&face(mc,visible(mc,0))))next(Step.SOUTH);
            }
            case SOUTH->{
                if(photo(mc,shot,4,back&&face(mc,visible(mc,22))))next(Step.MERGE);
            }
            case MERGE->{
                boolean aim=back&&face(mc,visible(mc,20));
                if(photo(mc,shot,5,joined&&aim))next(Step.DONE);
            }
            case DONE->{return age>6;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        check(step==Step.DONE&&back&&spoken&&joined&&heard==1&&reply&&hints==1&&reload.done()&&
                p.distanceToSqr(X,p.getY(),Z)<1&&elapsed<WestRoute.duration(WestRoute.Plan.DETOUR),
                "did not finish in the returning file");
        snapshot(VoyageBook.get(level),WestCampaign.get(level),level.getGameTime(),level.getDayTime());
        log("REGIONAL_WEST_DETOUR_OK batch="+batch+" elapsed="+elapsed+
                " wheat=12 destination=134 hint=1 restored=true hp=20 silver=6 onlyClock=12000");
    }
}
