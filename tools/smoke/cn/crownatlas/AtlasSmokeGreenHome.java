package cn.crownatlas;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;
import static java.lang.Math.*;

/** Follow Jacob on foot from the inn barrels to the east cottage and back
 * outside. Only the disposable world's daylight clock is advanced. */
final class AtlasSmokeGreenHome implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_home_work","regional_home_cross",
            "regional_home_door","regional_home_bed","regional_home_wake","regional_home_return");
    private static final BlockPos DOOR=new BlockPos(11,83,19),BED=new BlockPos(24,83,17);
    private static final int DUSK=13200,DAWN=25500;
    private enum Step { INN,WORKING,CORNER,CROSS,STREET,DOORWAY,ENTER,SIDE,BEDTIME,DAWNING,AISLE,OUTSIDE,RETURN,END }
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final UUID viewer,jacob;
    private final Path save;
    private final String scratch;
    private volatile Step step=Step.INN;
    private volatile int actor=-1,clock,work,sleep;
    private volatile boolean crossed,entered,woke,exited;
    private boolean insideDoor,outsideDoor,asleep;
    private Vec3 feet,last;
    private double walked,homeward,back,maxStep;
    private int age,aimed;
    private boolean pending;

    AtlasSmokeGreenHome(ServerPlayer p,Path save,String scratch){
        this.save=save;this.scratch=scratch;viewer=p.getUUID();feet=p.position();
        jacob=Wayfarer.stableId(p.serverLevel(),GreenWay.GREEN);
        check(p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&p.getInventory().isEmpty()&&
                p.serverLevel().getDayTime()==1500,"unexpected green home start");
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
                "refused green home clock change");
        level.setDayTime(time);clock=time;
        log("HOME_CLOCK localQA=true time="+time+" tick="+level.getGameTime()+" actor="+actor);
    }
    private static boolean working(Wayfarer w){
        return w.activity()==WORK&&w.distanceToSqr(-4.5,82,14.5)<.55;
    }
    private static boolean inBed(Wayfarer w){
        return w.isSleeping()&&w.activity()==REST&&w.getSleepingPos().filter(BED::equals).isPresent();
    }
    private void track(Wayfarer w){
        var here=w.position();
        if(last!=null){
            if(w.isSleeping()!=asleep){
                // Only the vanilla switch between bedside and pillow may
                // displace the body by more than one normal walking step.
                var standing=asleep?here:last;
                check(standing.distanceToSqr(22.5,83,17.5)<.04&&
                        BED.closerToCenterThan(asleep?last:here,1),"bad sleep anchor "+last+" -> "+here);
            }else{
                double stride=here.subtract(last).horizontalDistance();
                check(stride<.45&&abs(here.y-last.y)<.75,"Jacob skipped a step "+last+" -> "+here);
                maxStep=max(maxStep,stride);
                if(w.activity()==WALK){
                    if(clock==DUSK)homeward+=stride;
                    if(clock==DAWN&&woke)back+=stride;
                }
            }
        }
        last=here;
        if(w.activity()!=WALK)return;
        boolean threshold=abs(here.x-11.5)<.42&&abs(here.z-19.5)<.35&&abs(here.y-83)<.2;
        if(clock==DUSK){
            if(!crossed&&abs(here.x-.5)<.5&&abs(here.z-.5)<1.25){
                crossed=true;log("HOME_CROSS actor="+actor+" at="+here);
            }
            if(crossed&&threshold)insideDoor=true;
            if(insideDoor&&!entered&&here.x>=12.5){
                entered=true;log("HOME_DOOR entered=true actor="+actor+" at="+here);
            }
        }else if(woke){
            if(threshold)outsideDoor=true;
            if(outsideDoor&&!exited&&here.x<6.8&&abs(here.z-19.5)<1&&abs(here.y-82)<.6){
                exited=true;log("HOME_DOOR exited=true actor="+actor+" at="+here);
            }
        }
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        check(viewer.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWall()&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&p.getInventory().isEmpty(),"unsafe home observer "+p.position());
        double stride=feet.subtract(p.position()).horizontalDistance();
        check(stride<1.3&&abs(feet.y-p.getY())<1.3,"observer skipped a step "+feet+" -> "+p.position());
        walked+=stride;feet=p.position();
        if(!(l.getEntity(jacob) instanceof Wayfarer w)){
            check(actor<0,"Jacob disappeared on the walk home");return;
        }
        check((actor<0||actor==w.getId())&&GreenWay.GREEN.equals(w.identity())&&w.isAlive()&&
                !w.busy()&&w.activity()!=TALK,"Jacob replaced or speaking");
        actor=w.getId();track(w);
        if(step==Step.INN)return;
        check(l.hasChunkAt(DOOR)&&l.hasChunkAt(BED)&&l.hasChunkAt(BED.west()),"unloaded cottage");
        var door=l.getBlockState(DOOR);var head=l.getBlockState(BED);var foot=l.getBlockState(BED.west());
        check(door.getBlock() instanceof DoorBlock&&door.getValue(DoorBlock.OPEN),"closed or missing front door "+door);
        check(head.is(Blocks.BROWN_BED)&&head.getValue(BedBlock.PART)==BedPart.HEAD&&
                foot.is(Blocks.BROWN_BED)&&foot.getValue(BedBlock.PART)==BedPart.FOOT,"missing bed "+head+" "+foot);
        if(w.isSleeping()){
            check(entered&&inBed(w)&&head.getValue(BedBlock.OCCUPIED)&&!woke,"false sleep at "+last);
            if(++sleep==1)log("HOME_SLEEP occupied=true actor="+actor+" at="+BED+" homeward="+homeward);
        }else{
            check(!head.getValue(BedBlock.OCCUPIED),"bed occupied while Jacob is standing");
            if(asleep){
                check(clock==DAWN,"woke early");woke=true;
                log("HOME_WAKE occupied=false actor="+actor+" at="+last);
            }
            if(clock==0&&working(w)&&p.hasLineOfSight(w))work++;
        }
        asleep=w.isSleeping();
        if(step==Step.CORNER&&clock==0)sky(p,DUSK);
        if(step==Step.DAWNING&&clock==DUSK)sky(p,DAWN);
    }
    private void next(){age=aimed=0;step=Step.values()[step.ordinal()+1];}
    private void shot(Minecraft mc,BiPredicate<Minecraft,String> capture,int n,boolean ready){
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
    // An open door occupies 3/16 of one side. Aim W through the centre of
    // the clear 13/16, including on the way back when inertia is reversed.
    private double clearZ(Minecraft mc){
        var shape=mc.level.getBlockState(DOOR).getCollisionShape(mc.level,DOOR).bounds();
        return DOOR.getZ()+(shape.minZ>0?shape.minZ*.5:(1+shape.maxZ)*.5);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        check(mc.screen==null,"unexpected green home menu "+mc.screen);
        walk.stop(mc);
        var p=mc.player;
        var w=mc.level.getEntity(actor) instanceof Wayfarer npc?npc:null;
        if(++age%250==0){
            String where="phase="+step+" feet="+p.position()+" clock="+clock+" work="+work+" crossed="+crossed+
                    " entered="+entered+" sleep="+sleep+" woke="+woke+" exited="+exited+
                    " actor="+(w==null?"none":w.position()+"/"+w.activity()+" visible="+p.hasLineOfSight(w));
            log("HOME_WAIT "+where);check(age<2250,where);
        }
        switch(step){
            case INN->{if(walk.go(mc,.5,14.5,.30)&&p.onGround())next();}
            case WORKING->{
                if(w==null){walk.face(mc,.5,83.5,30.5);break;}
                shot(mc,capture,0,face(mc,w)&&work>=6&&working(w));
            }
            case CORNER->{if(clock==DUSK&&walk.go(mc,.5,6.5,.30))next();}
            case CROSS->shot(mc,capture,1,face(mc,w)&&crossed&&w.activity()==WALK&&w.getX()>=.5&&
                    w.getZ()<8.5&&mc.level.getDayTime()>=DUSK);
            case STREET->{if(walk.go(mc,.5,19.5,.26)&&p.onGround())next();}
            case DOORWAY->shot(mc,capture,2,face(mc,w)&&w.activity()==WALK&&w.getX()>8&&w.getX()<11.9);
            // Leave the aisle clear until Jacob has passed the open door.
            case ENTER->{
                if(!entered)break;
                if(p.getX()<12.36)walk.go(mc,13,clearZ(mc),.22);
                else if(walk.go(mc,17.5,19.5,.27))next();
            }
            // Stay south of the aisle, with a clear sightline past the
            // divider immediately to the south of the foot of the bed.
            case SIDE->{if(walk.go(mc,17.5,20.8,.27)&&p.onGround())next();}
            case BEDTIME->shot(mc,capture,3,walk.face(mc,23.9,83.75,17.5)&&w!=null&&sleep>=24&&
                    inBed(w)&&p.hasLineOfSight(w)&&mc.level.getBlockState(BED).getValue(BedBlock.OCCUPIED));
            case DAWNING->shot(mc,capture,4,face(mc,w)&&woke&&w.activity()==WALK&&w.getX()<21.9&&
                    !w.isSleeping()&&mc.level.getDayTime()>=DAWN);
            case AISLE->{
                if(w!=null&&w.getX()<10.8){if(walk.go(mc,17.5,19.5,.25))next();}
                else face(mc,w);
            }
            case OUTSIDE->{
                if(p.getX()>10.65)walk.go(mc,10,clearZ(mc),.22);
                else if(walk.go(mc,7.15,19.5,.27)&&p.onGround())next();
            }
            case RETURN->shot(mc,capture,5,face(mc,w)&&exited&&w.activity()==WALK&&w.getZ()<15.5&&w.getZ()>3);
            case END->{return age>=5;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var level=p.serverLevel();var book=VoyageBook.get(level);
        check(step==Step.END&&!pending&&clock==DAWN&&walked>84&&work>=6&&crossed&&entered&&sleep>=24&&
                woke&&!asleep&&exited&&homeward>46&&back>16&&level.getEntity(jacob) instanceof Wayfarer w&&
                w.getId()==actor&&!w.isSleeping()&&!level.getBlockState(BED).getValue(BedBlock.OCCUPIED)&&
                !book.locked()&&book.coins(viewer)==6&&!book.escorts.active(viewer),"incomplete green home walk");
        log("REGIONAL_HOME_OK work=true cross=true entered=true sleep=true wake=true exited=true same=true "+
                "actor="+actor+" uuid="+jacob+" homeward="+homeward+" sleepTicks="+sleep+" back="+back+
                " maxStep="+maxStep+" walked="+walked);
    }
}
