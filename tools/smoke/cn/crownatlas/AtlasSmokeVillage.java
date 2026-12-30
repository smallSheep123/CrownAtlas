package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** No conversation, movement injection, actor commands or pose changes.
 * Only the disposable observer world's sky clock skips the long waits. */
final class AtlasSmokeVillage implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_village_look","regional_village_walk",
            "regional_village_wheat","regional_village_bake","regional_village_evening",
            "regional_village_bed","regional_village_dawn","regional_village_return");
    private static final BlockPos BED=new BlockPos(23,82,-23);
    private static final double[][] TO_BAKE={{.5,.5},{18.5,.5},{18.5,-18.5}};
    private static final int DUSK=13200,DAWN=25500;
    private enum Step { STREET,LOOK,AWAY,WALKING,WHEAT,ENTER,BAKE,EVENING,NEAR_BED,BEDTIME,DAWNING,RETURN,END }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final HouseholdPlan bakery=new HouseholdPlan(0,SettlementPlan.Use.BAKE);
    private final AtlasSmokeLodgeWitness lodge;
    private final UUID viewer,farmer,baker;
    private final Path save;
    private final String scratch;
    private volatile Step step=Step.STREET;
    private volatile int merchant=-1,worker=-1,clock,looking,farSteps,wheat,work,sleep,home;
    private volatile double outward,inward,rounds;
    private Vec3 feet,stall,inside;
    private boolean asleep,woke;
    private double walked;
    private int notices,nightSteps,morningSteps;
    // Client state. Once requested, finish polling that capture even when a
    // short glance or a passing footstep has already ended.
    private boolean pending;
    private int age,waypoint,retries,aimed;

    AtlasSmokeVillage(ServerPlayer p,Path save,String scratch){
        this.save=save;this.scratch=scratch;viewer=p.getUUID();feet=p.position();
        lodge=new AtlasSmokeLodgeWitness(p);
        farmer=Wayfarer.stableId(p.serverLevel(),EscortMarch.FARM);
        baker=Wayfarer.stableId(p.serverLevel(),HouseholdPlan.BAKER);
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500&&bakery.floor==82,"unexpected village start");
    }
    @Override public List<String> frames(){return SHOTS;}
    private void sky(ServerPlayer p,int time){
        var level=p.serverLevel();var s=level.getServer();
        check(Boolean.getBoolean("atlas.smoke")&&s.isSameThread()&&s.isSingleplayerOwner(p.getGameProfile())&&
                s.getPlayerCount()==1&&level==s.overworld()&&RoadCamp.single(level)&&
                scratch.startsWith("AtlasQA-")&&scratch.equals("AtlasQA-"+UUID.fromString(scratch.substring(8)))&&
                save.getFileName().toString().equals(scratch)&&s.getWorldData().getLevelName().equals(scratch)&&
                s.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save)&&
                (time==DUSK&&clock==0&&work>=6||time==DAWN&&clock==DUSK&&sleep>=24&&asleep),
                "refused observer clock change");
        level.setDayTime(time);
        clock=time;
        log("VILLAGE_CLOCK localQA=true time="+time+" tick="+level.getGameTime()+" worker="+worker);
    }
    private static float error(Wayfarer w,Player p){
        double target=toDegrees(atan2(w.getX()-p.getX(),p.getZ()-w.getZ()));
        return abs(Mth.wrapDegrees((float)target-w.getYHeadRot()));
    }
    private void merchant(ServerPlayer p){
        if(!(p.serverLevel().getEntity(farmer) instanceof Wayfarer w)){
            check(merchant<0,"lost the merchant at his stall");return;
        }
        check((merchant<0||merchant==w.getId())&&w.isAlive()&&!w.busy()&&w.activity()!=TALK&&
                EscortMarch.FARM.equals(w.identity()),"merchant replaced or speaking");
        merchant=w.getId();
        double gap=w.distanceTo(p),move=stall==null?0:stall.distanceTo(w.position());
        check(move<.8,"merchant moved discontinuously "+move);
        stall=w.position();
        boolean noticed=w.isNoticing(p);
        if(noticed&&gap<=5.8&&error(w,p)<=23&&p.hasLineOfSight(w)){
            looking++;notices++;
        }else looking=0;
        if(step.ordinal()>=Step.AWAY.ordinal()&&gap>7&&!noticed&&p.hasLineOfSight(w)){
            if(w.activity()==WALK&&move>.008){rounds+=move;farSteps++;}
            if(w.activity()==WORK&&w.getMainHandItem().is(Items.WHEAT))wheat++;
        }
    }
    private boolean working(Wayfarer w){
        if(w.activity()!=WORK||w.isSleeping()||!(w.getMainHandItem().is(Items.BREAD)||
                w.getMainHandItem().is(Items.WHEAT)))return false;
        for(var at:bakery.circuit)
            if(w.distanceToSqr(at.feet().x(),bakery.floor,at.feet().z())<.35)return true;
        return false;
    }
    private static boolean inBed(Wayfarer w){
        return w.isSleeping()&&w.activity()==REST&&w.getSleepingPos().filter(BED::equals).isPresent();
    }
    private void baker(ServerPlayer p){
        var l=p.serverLevel();
        if(!(l.getEntity(baker) instanceof Wayfarer w)){
            check(worker<0,"baker disappeared in the room");return;
        }
        check((worker<0||worker==w.getId())&&w.isAlive()&&!w.busy()&&w.activity()!=TALK&&
                HouseholdPlan.BAKER.equals(w.identity()),"baker replaced or talking");
        worker=w.getId();
        check(l.hasChunkAt(BED)&&l.hasChunkAt(BED.south()),"unloaded bed");
        var bed=l.getBlockState(BED);var foot=l.getBlockState(BED.south());
        check(bed.is(Blocks.BROWN_BED)&&bed.getValue(BedBlock.PART)==BedPart.HEAD&&
                foot.is(Blocks.BROWN_BED)&&foot.getValue(BedBlock.PART)==BedPart.FOOT,"missing two-part bed "+bed);
        var at=w.position();
        boolean resting=w.isSleeping();
        if(inside!=null){
            double move=at.distanceTo(inside);
            if(resting!=asleep){
                // Vanilla changes the anchor from the bedside to the pillow.
                check(BED.closerToCenterThan(inside,2.6)&&BED.closerToCenterThan(at,2.6),
                        "sleep transition far from bed "+inside+" -> "+at);
            }else{
                check(move<.6,"baker skipped a leg "+inside+" -> "+at);
                if(!resting&&w.activity()==WALK&&move>.008){
                    if(clock==DUSK){outward+=move;nightSteps++;}
                    if(clock==DAWN&&woke){inward+=move;morningSteps++;}
                }
            }
        }
        if(resting){
            check(inBed(w)&&bed.getValue(BedBlock.OCCUPIED)&&clock!=0,"fake sleep or empty pillow");
            if(++sleep==1)log("VILLAGE_SLEEP occupied=true actor="+worker+" bed="+BED+
                    " nightSteps="+nightSteps+" walked="+outward);
        }else{
            if(asleep){
                check(clock==DAWN&&!bed.getValue(BedBlock.OCCUPIED),"bed still occupied after wake");
                woke=true;
            }
            if(working(w)&&p.hasLineOfSight(w)){
                if(clock==0)work++;
                if(woke&&clock==DAWN)home++;
            }
        }
        inside=at;asleep=resting;
        if(step==Step.EVENING&&clock==0)sky(p,DUSK);
        if(step==Step.DAWNING&&clock==DUSK)sky(p,DAWN);
    }
    @Override public void sample(ServerPlayer p){
        check(viewer.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&p.getInventory().isEmpty(),"unsafe village observer "+p.position());
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(stride<1.3,"unexpected observer displacement "+stride);
        walked+=stride;feet=p.position();
        if(step.ordinal()<=Step.WHEAT.ordinal())merchant(p);
        lodge.sample(p);
        if(step.ordinal()>=Step.BAKE.ordinal())baker(p);
    }
    private void next(){age=aimed=0;step=Step.values()[step.ordinal()+1];}
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> capture,int n,boolean ready){
        // Screenshots read the last rendered frame. Settle the camera before
        // drawing evidence of a short glance or a change in the worker's gait.
        if(!pending){
            aimed=ready?aimed+1:0;
            if(aimed<2)return;
        }
        pending=!capture.test(mc,SHOTS.get(n));
        if(!pending)next();
    }
    private boolean face(Minecraft mc,Wayfarer w){
        return w!=null&&walk.face(mc,w.getX(),w.getY()+1.28,w.getZ())&&mc.player.hasLineOfSight(w);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(mc.screen==null,"unexpected village menu "+mc.screen);
        walk.stop(mc);
        var p=mc.player;
        int id=step.ordinal()<Step.ENTER.ordinal()?merchant:worker;
        var w=mc.level.getEntity(id) instanceof Wayfarer npc?npc:null;
        if(++age%250==0){
            String where="phase="+step+" feet="+p.position()+" waypoint="+waypoint+" noticed="+looking+
                    " walk="+farSteps+" wheat="+wheat+" work="+work+" sleep="+sleep+" home="+home+
                    " actor="+(w==null?"none":w.position()+"/"+w.activity()+" yawError="+error(w,p));
            log("VILLAGE_WAIT "+where);check(age<1500,where);
        }
        switch(step){
            case STREET->{if(walk.go(mc,.5,52.5,.3))next();}
            case LOOK->{
                if(w==null)break;
                if(!pending&&age>150){
                    check(++retries<=3,"no visible greeting");age=aimed=0;step=Step.STREET;break;
                }
                if(!pending&&w.distanceToSqr(p)>4*4){aimed=0;walk.go(mc,w.getX(),w.getZ(),3.7);break;}
                boolean ready=face(mc,w)&&looking>=2&&error(w,p)<=23&&w.activity()!=TALK;
                if(ready&&!pending&&aimed==1)log("VILLAGE_GAZE menu=false actor="+id+" gap="+w.distanceTo(p)+
                        " head="+w.getYHeadRot()+" yawError="+error(w,p)+" serverTicks="+looking);
                shot(mc,capture,0,ready);
            }
            case AWAY->{if(walk.go(mc,.5,37.5,.32))next();}
            case WALKING->shot(mc,capture,1,face(mc,w)&&w.distanceToSqr(p)>49&&farSteps>=3&&rounds>.25&&w.activity()==WALK);
            case WHEAT->shot(mc,capture,2,face(mc,w)&&w.distanceToSqr(p)>49&&wheat>=5&&w.activity()==WORK&&
                    w.getMainHandItem().is(Items.WHEAT));
            case ENTER->{
                var point=TO_BAKE[waypoint];
                if(walk.go(mc,point[0],point[1],.32)&&p.onGround()&&++waypoint==TO_BAKE.length)next();
            }
            case BAKE->shot(mc,capture,3,face(mc,w)&&work>=6&&working(w));
            case EVENING->shot(mc,capture,4,face(mc,w)&&clock==DUSK&&outward>1&&w.activity()==WALK&&
                    w.getX()>16&&w.getX()<22.3&&mc.level.getDayTime()>=DUSK);
            case NEAR_BED->{if(walk.go(mc,20.5,-19.5,.3)&&p.onGround())next();}
            case BEDTIME->shot(mc,capture,5,walk.face(mc,23.5,82.75,-22)&&w!=null&&sleep>=24&&lodge.sleeping()&&
                    inBed(w)&&p.hasLineOfSight(w)&&mc.level.getBlockState(BED).getValue(BedBlock.OCCUPIED));
            case DAWNING->shot(mc,capture,6,face(mc,w)&&clock==DAWN&&inward>.7&&!w.isSleeping()&&
                    w.activity()==WALK&&mc.level.getDayTime()>=DAWN);
            case RETURN->{
                if(!walk.go(mc,18.5,-18.5,.32))break;
                shot(mc,capture,7,face(mc,w)&&working(w)&&home>=6&&inward>5&&lodge.returned());
            }
            case END->{return age>=5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var level=p.serverLevel();var book=VoyageBook.get(level);
        check(step==Step.END&&!pending&&clock==DAWN&&walked>92&&notices>=2&&farSteps>=3&&rounds>.25&&
                wheat>=5&&work>=6&&sleep>=24&&woke&&!asleep&&home>=6&&nightSteps>=22&&morningSteps>=22&&
                outward>5&&inward>5&&level.getEntity(baker) instanceof Wayfarer w&&w.getId()==worker&&
                !w.isSleeping()&&!level.getBlockState(BED).getValue(BedBlock.OCCUPIED)&&
                !book.locked()&&book.coins(viewer)==6&&!book.escorts.active(viewer),"incomplete village witness");
        lodge.verify(p);
        log("REGIONAL_VILLAGE_OK notice=true walk=true wheat=true bed=true wake=true back=true same=true menu=false "+
                "merchant="+merchant+" noticed="+notices+" stallMetres="+rounds+" baker="+baker+
                " actor="+worker+" outward="+outward+" sleepTicks="+sleep+" inward="+inward+" walked="+walked);
    }
}
