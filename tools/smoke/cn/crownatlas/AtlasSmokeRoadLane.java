package cn.crownatlas;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** A controlled encounter, separate from the paid journey. The fixture supplies
 * only targets and positions to the production controllers, never an aim,
 * visibility verdict, draw, projectile, hit, inventory or contract. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRoadLane {
    static final List<String> FRAMES=List.of("rye_entry","rye_lane_draw","rye_lane_walker",
            "rye_lane_ally","rye_lane_wall","rye_lane_blade","rye_result");
    private static final String[] CASES={"WALKER","ALLY","WALL"};
    private static volatile AtlasSmokeRoadLane active;
    private final ServerLevel level;
    private final ServerPlayer owner;
    private final UUID run=UUID.randomUUID();
    private final HashSet<UUID> fired=new HashSet<>();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeWinded winded=new AtlasSmokeWinded();
    private RoadFighter shooter,mate;
    private Wayfarer traveller;
    private Vec3 station,cross,last;
    private volatile BlockPos wall;
    private volatile int bowId,allyId,walkerId,show,requested;
    private volatile boolean ready,charge,close;
    private String fault;
    private long first=-1,redraw=-1,covered=-1,clear=-1;
    private int blocks,round,impacts,ticks;
    private UUID flying;
    private float health,beforeHit;
    private double metres;
    private volatile int saved;
    private int step,age,pending;

    AtlasSmokeRoadLane(ServerPlayer p,Path save,String scratch){
        level=p.serverLevel();owner=p;last=p.position();
        var server=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&scratch.matches("AtlasQA-[a-f0-9-]{36}")&&
                save.getFileName().toString().equals(scratch)&&server.getWorldPath(LevelResource.ROOT)
                .toAbsolutePath().normalize().equals(save)&&server.getWorldData().getLevelName().equals(scratch)&&
                server.getPlayerCount()==1&&server.isSingleplayerOwner(p.getGameProfile())&&
                server.overworld()==level&&level.getDifficulty()==Difficulty.NORMAL,"not an isolated lane world");
        active=this;
    }
    private Vec3 road(double x,double z){
        var p=StreetLifeGround.footing(level,x,82.65,z);
        check(p!=null&&level.isPositionEntityTicking(BlockPos.containing(p)),"unusable lane "+x+","+z);
        return p;
    }
    private void place(){
        station=road(35.5,.5);cross=road(29.5,.5);
        var a=road(30.5,2.25);
        var w=road(28.5,-1.25);
        for(double z=-1.25;z<=2.25;z+=.25){road(w.x,z);road(a.x,z);}
        wall=BlockPos.containing(cross.x,ceil(cross.y),cross.z);
        check(level.getBlockState(wall).is(Blocks.AIR)&&level.getBlockState(wall.above()).is(Blocks.AIR),"occupied wall");
        shooter=RoadFighter.spawn(level,run,owner.getUUID(),4,true,station,90,20);
        mate=RoadFighter.spawn(level,run,owner.getUUID(),3,true,a,180,20);
        traveller=Wayfarer.create(level,Wayfarer.Role.TRAVELLER,"lane/"+run);
        traveller.moveTo(w.x,w.y,w.z,0,0);
        check(shooter!=null&&mate!=null&&level.noCollision(traveller,traveller.getBoundingBox())&&
                level.addFreshEntity(traveller)&&shooter.hasLineOfSight(owner),"lane placement");
        bowId=shooter.getId();allyId=mate.getId();walkerId=traveller.getId();
        log("LANE_FIXTURE archer="+shooter.getUUID()+" run="+run+" at="+station+" player="+owner.position()+" wall="+wall);
    }
    private void erect(){
        check(level.getEntities(null,new AABB(wall).expandTowards(0,1,0)).isEmpty(),"wall intersects actor");
        for(int i=0;i<2;i++){
            var pos=wall.above(i);
            check(level.getBlockState(pos).is(Blocks.AIR)&&
                    level.setBlock(pos,Blocks.CHISELED_STONE_BRICKS.defaultBlockState(),18),"wall placement");
            blocks++;
        }
    }
    private void restore(){
        while(blocks>0){
            var pos=wall.above(blocks-1);
            check(level.getChunkSource().hasChunk(pos.getX()>>4,pos.getZ()>>4)&&level.getBlockState(pos).is(Blocks.CHISELED_STONE_BRICKS)&&
                    level.setBlock(pos,Blocks.AIR.defaultBlockState(),18),"wall restoration");
            blocks--;
        }
    }
    private void dispose(){
        if(shooter!=null&&!shooter.isRemoved())shooter.discard();
        if(mate!=null&&!mate.isRemoved())mate.discard();
        if(traveller!=null&&!traveller.isRemoved())traveller.discard();
        restore();
    }
    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event){
        var g=active;
        if(g!=null&&event.getServer()==g.level.getServer()){
            active=null;g.dispose();
        }
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void shot(EntityJoinLevelEvent event){
        var g=active;
        if(g==null||event.getLevel()!=g.level||event.isCanceled()||!(event.getEntity() instanceof Arrow a)||
                !(a.getOwner() instanceof RoadFighter f)||!g.run.equals(f.run()))return;
        long now=g.level.getGameTime();
        if(g.round>=3||f!=g.shooter||g.clear<0||g.redraw<g.clear||now-g.redraw<20||
                g.flying!=null||g.fired.size()!=g.round||!g.fired.add(a.getUUID())||event.loadedFromDisk()){
            g.fault="premature, suppressed or duplicate flight "+a.getUUID();return;
        }
        g.flying=a.getUUID();
        log("LANE_RELEASE test="+CASES[g.round]+" archer="+f.getUUID()+" arrow="+a.getUUID()+" draw="+(now-g.redraw));
    }
    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void hit(LivingDamageEvent event){
        var g=active;
        if(g==null||event.isCanceled()||event.getEntity().level()!=g.level||!(event.getAmount()>0)||
                !(event.getSource().getDirectEntity() instanceof Arrow a)||a.getOwner()!=g.shooter)return;
        if(event.getEntity()!=g.owner||!a.getUUID().equals(g.flying)||g.impacts!=g.round){
            g.fault="wrong victim or orphan hit";return;
        }
        log("LANE_HIT test="+CASES[g.round]+" archer="+g.shooter.getUUID()+" arrow="+g.flying+" damage="+event.getAmount());
        g.beforeHit=g.owner.getHealth();g.impacts++;g.flying=null;
    }

    private void move(boolean crossing){
        double z=round>0||clear>=0?2.25:crossing?.5:-1.25;
        var w=traveller;
        if(abs(z-w.getZ())>.18){
            w.setActivity(Wayfarer.Activity.WALK);
            w.getMoveControl().setWantedPosition(28.5,w.getY(),z,.9);
        }else{
            w.setActivity(Wayfarer.Activity.IDLE);
            w.getMoveControl().setWantedPosition(w.getX(),w.getY(),w.getZ(),0);
        }
        double end=round>1||round==1&&clear>=0?-1.25:round==1&&crossing?.5:2.25;
        mate.order(owner,new Vec3(30.5,mate.getY(),end),null,false);
    }
    // Independently witness the body between the shooter and the player's
    // chest. For the wall the actual vanilla eye ray must also be blocked.
    private boolean occupied(){
        boolean sight=shooter.hasLineOfSight(owner);
        if(round==2)return blocks==2&&!sight;
        var actor=round==0?(LivingEntity)traveller:mate;
        var ray=owner.position().add(0,owner.getBbHeight()*.6,0);
        return sight&&actor.onGround()&&actor.getBoundingBox().inflate(.25).clip(shooter.getEyePosition(),ray).isPresent();
    }
    private void trial(long now){
        boolean crossing=first>=0&&now-first>=(round==0?6:4)&&clear<0;
        if(crossing&&round==2&&blocks==0)erect();
        move(crossing);
        boolean contact=crossing&&occupied();
        // The one order is repeated even with a wall or an actor in front.
        // Never stop issuing it in order to produce a quiet interval.
        shooter.order(owner,station,owner,false);
        boolean drawn=shooter.isUsingItem()&&shooter.getUseItem().is(Items.BOW);
        check(shooter.getMainHandItem().is(Items.BOW),"unplanned switch "+CASES[round]);
        if(first<0){
            if(drawn){
                check(shooter.hasLineOfSight(owner),"started behind wall");
                first=now;health=owner.getHealth();
                if(round==0)show=1;
                log("LANE_DRAW test="+CASES[round]+" archer="+shooter.getUUID()+" tick="+now);
            }
        }else if(clear<0){
            check(now-first<35&&fired.size()==round,"late obstruction "+CASES[round]);
            if(contact){
                check(!drawn,"held bow through obstruction");
                if(covered<0){covered=now;show=round+2;}
                if(now-first>=26&&now-covered>=10&&requested>=show){
                    check(covered-first<21&&owner.getHealth()>=health&&traveller.isAlive()&&mate.getHealth()==20,
                            "obstacle arrived too late");
                    log("LANE_HELD test="+CASES[round]+" archer="+shooter.getUUID()+" onset="+(covered-first)+
                            " through="+(now-first)+" blocked="+(now-covered)+" extra=0");
                    clear=now;
                    restore();
                }
            }else check(covered<0,"actor stepped out early "+CASES[round]);
        }else{
            check(now-clear<78,"failed to rearm "+CASES[round]);
            if(drawn&&redraw<0){
                check(!occupied()&&shooter.hasLineOfSight(owner),"drawing before passage");
                redraw=now;
            }else if(!drawn&&fired.size()==round)redraw=-1;
            if(impacts==round+1){
                check(fired.size()==impacts&&owner.getHealth()<beforeHit,"missing actual impact");
                first=clear=redraw=covered=-1;
                if(++round==3)charge=true;
            }
        }
    }
    void sample(ServerPlayer p){
        try{
            check(p==owner&&p.isAlive()&&level.getServer().getPlayerCount()==1&&fault==null,"lane "+fault);
            var pos=p.position();
            double d=pos.subtract(last).horizontalDistance();
            check(!p.isPassenger()&&!p.getAbilities().mayfly&&d<1.1&&abs(pos.y-last.y)<1.15,"lane discontinuity");
            last=pos;metres+=d;
            if(close){winded.sample(p);return;}
            if(!ready)return;
            if(shooter==null)place();
            check(++ticks<650&&level.getEntity(shooter.getUUID())==shooter&&mate.isAlive()&&traveller.isAlive(),
                    "lane interrupted tick="+ticks);
            if(ticks%24==0)log("LANE_STEP t="+ticks+" round="+round+" archer="+shooter.position()+
                    " player="+pos+" walker="+traveller.position()+" ally="+mate.position()+" frame="+show+"/"+requested);
            if(round<3)trial(level.getGameTime());
            else{
                move(false);
                shooter.order(p,station,p,false);
                if(shooter.getMainHandItem().is(Items.STONE_SWORD)&&shooter.distanceTo(p)<4.9)show=5;
                if(saved==5){
                    dispose();show=6;close=true;
                }
            }
        }catch(RuntimeException|AssertionError ex){winded.dispose();dispose();throw ex;}
    }

    private void next(){step++;age=0;}
    private boolean inView(Minecraft mc,int frame){
        if(frame==6)return mc.level.getEntity(bowId)==null&&mc.level.getEntity(allyId)==null&&
                mc.level.getEntity(walkerId)==null&&mc.level.getBlockState(wall).is(Blocks.AIR);
        if(!(mc.level.getEntity(bowId) instanceof RoadFighter f))return false;
        if(frame==1)return f.isUsingItem()&&f.getMainHandItem().is(Items.BOW);
        if(frame==5)return f.getMainHandItem().is(Items.STONE_SWORD);
        if(f.isUsingItem())return false;
        if(frame==4)return mc.level.getBlockState(wall).is(Blocks.CHISELED_STONE_BRICKS);
        var actor=mc.level.getEntity(frame==2?walkerId:allyId);
        return actor!=null&&abs(actor.getZ()-.5)<.6;
    }
    boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.player==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);
        mc.options.keySprint.setDown(false);
        check(++age<1200,"lane timeout step="+step+" frame="+show+"/"+saved+" pos="+mc.player.position());
        switch(step){
            case 0->{if(age>18&&photo.test(mc,FRAMES.get(0)))next();}
            case 1->{if(walk.go(mc,.5,5.5,.3))next();}
            case 2->{if(walk.go(mc,5.5,.5,.3))next();}
            case 3->{if(walk.go(mc,23.5,.5,.3))next();}
            case 4->{if(age>8&&walk.face(mc,35.5,84.25,.5)){ready=true;next();}}
            case 5->{
                var f=mc.level.getEntity(bowId);
                if(f!=null&&charge&&show<5){
                    walk.go(mc,f.getX(),f.getZ(),1.25);
                    mc.options.keySprint.setDown(true);
                }else if(f!=null)walk.face(mc,f.getX(),f.getEyeY()-.2,f.getZ());
                int frame=show;
                if(pending==0&&frame==saved+1&&inView(mc,frame)){pending=frame;requested=frame;}
                if(pending!=0&&photo.test(mc,FRAMES.get(pending))){
                    saved=pending;pending=0;if(saved==6)next();
                }
            }
            case 6->{if(age>7)return winded.drive(mc,walk,photo);}
        }
        return false;
    }
    void verify(ServerPlayer p){
        var b=VoyageBook.get(level);
        check(fault==null&&p==owner&&close&&saved==6&&metres>78&&fired.size()==3&&impacts==3&&
                blocks==0&&level.getBlockState(wall).is(Blocks.AIR)&&level.getBlockState(wall.above()).is(Blocks.AIR)&&
                level.getEntity(bowId)==null&&level.getEntity(allyId)==null&&level.getEntity(walkerId)==null&&
                !b.locked()&&b.coins(p.getUUID())==6&&b.escorts.live(p.getUUID())==null,"lane cleanup "+fault);
        for(var id:fired)check(level.getEntity(id)==null,"arrow survived fixture");
        winded.verify(p);
        active=null;
        log("LANE_RESULT archer="+shooter.getUUID()+" metres="+metres+" releases=3 hits=3 blade=true restored=true silver=6");
    }
}
