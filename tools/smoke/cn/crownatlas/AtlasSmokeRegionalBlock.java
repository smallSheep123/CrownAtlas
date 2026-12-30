package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatReceivedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** Only the dedicated throwaway survey world receives these three beams.
 * Never changes a ticket, player, vehicle or any existing block. */
@Mod.EventBusSubscriber(modid="crownatlas",value=Dist.CLIENT)
public final class AtlasSmokeRegionalBlock implements AtlasSmokeRegional {
    private static volatile AtlasSmokeRegionalBlock active;
    private final ServerLevel level;
    private final Path save;
    private final String scratch;
    private final CoachMotion.Line road=CoachMotion.route(0,1);
    private final CoachMotion.Stop stop=CoachMotion.station(0,1);
    private final List<BlockPos> beam=new ArrayList<>();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private volatile int stage;
    private volatile boolean clearStand,clearRoad;
    private CoachEntity car;
    private Vec3 hold,landing;
    private double stopped,progress;
    private int temporary,persistent,after,restored;
    private int click,age,refused,receipts,refunds;
    private boolean seenPause;

    AtlasSmokeRegionalBlock(ServerPlayer p,Path save,String scratch){
        level=p.serverLevel();this.save=save;this.scratch=scratch;
        check(authorized()&&road!=null&&stop!=null&&VoyageBook.get(level).coins(p.getUUID())==6,
                "not a fresh regional block world");
        active=this;
    }
    private boolean authorized(){
        var host=level.getServer();
        return Boolean.getBoolean("atlas.smoke")&&scratch.matches("AtlasQA-[a-f0-9-]{36}")&&host.getPlayerCount()==1&&
                host.getWorldData().getLevelName().equals(scratch)&&host.overworld()==level&&
                host.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().equals(save);
    }
    @Override public List<String> frames(){
        return List.of("regional_block_start","regional_block_refused","regional_block_wait","regional_block_refund");
    }
    @SubscribeEvent public static void message(ClientChatReceivedEvent.System event){
        var run=active;
        if(run==null||event.isOverlay()||!(event.getMessage().getContents() instanceof TranslatableContents text))return;
        switch(text.getKey()){
            case "journey.crownatlas.coach.later" -> run.refused++;
            case "journey.crownatlas.coach.receipt" -> run.receipts++;
            case "journey.crownatlas.coach.refund" -> run.refunds++;
            default -> {return;}
        }
        log("COACH_NOTICE key="+text.getKey()+" line="+event.getMessage().getString());
    }
    private void place(double metres){
        check(authorized()&&beam.isEmpty(),"wrong obstruction world");
        var pose=road.at(0,metres);
        var c=Atlas.at((int)floor(pose.x()),(int)floor(pose.z()));
        check(CoachRoadbed.loaded(level,pose,c.y()+1),"unloaded test beam");
        var surface=StreetLifeGround.laden(level,pose.x(),c.y()+1+(c.step()?.5:0),pose.z());
        check(surface!=null,"missing road before barrier");
        var centre=BlockPos.containing(surface).above();
        for(int x=-1;x<=1;x++)for(int y=0;y<=1;y++){
            var pos=centre.offset(x,y,0);
            check(level.getBlockState(pos).is(Blocks.AIR),"occupied fixture "+pos);
            beam.add(pos);
        }
        for(var pos:beam)check(level.setBlock(pos,Blocks.RED_CONCRETE.defaultBlockState(),18),"beam not placed");
        log("COACH_BARRIER metres="+metres+" centre="+centre);
    }
    private void remove(){
        check(authorized()&&beam.size()==6,"wrong beam");
        for(var pos:beam)check(level.getBlockState(pos).is(Blocks.RED_CONCRETE)&&
                level.setBlock(pos,Blocks.AIR.defaultBlockState(),18)&&level.getBlockState(pos).is(Blocks.AIR),
                "unexpected road edit");
        beam.clear();restored++;
    }
    private void stationary(){
        if(hold==null){hold=car.position();stopped=car.travelled();}
        check(hold.distanceToSqr(car.position())<1e-8&&car.travelled()==stopped,
                "coach moved while blocked "+stopped+"->"+car.travelled()+" at "+hold+"->"+car.position());
    }
    @Override public void sample(ServerPlayer p){
        long cash=VoyageBook.get(level).coins(p.getUUID());
        check(p.isAlive()&&!p.isInWall()&&!p.isInWater()&&!p.getAbilities().flying,"unsafe passenger");
        if(stage==0&&p.distanceToSqr(stop.x(),stop.y(),stop.z())<4){
            place(CoachMotion.TEAM);stage=1;
        }
        if(stage<2){
            check(cash==6&&!p.isPassenger(),"obstructed departure charged");
            if(clearStand){
                check(level.getEntitiesOfClass(CoachEntity.class,p.getBoundingBox().inflate(7)).isEmpty(),"unpaid car exists");
                remove();place(22);stage=2;
            }
            return;
        }
        if(p.getVehicle() instanceof CoachEntity current){
            check(stage<5&&cash==4,"fare charged twice");
            if(car==null)car=current;
            check(car==current&&car.from()==0&&car.to()==1&&car.travelled()>=progress&&
                    car.travelled()-progress<=.502,"coach replaced or discontinuous");
            progress=car.travelled();
            if(stage==2&&car.waiting()){
                stationary();temporary++;
                check(progress>12&&progress<22&&temporary<150,"missed first roadblock");
                if(clearRoad&&temporary>=35){
                    remove();hold=null;stage=3;
                }
            }else if(stage==3&&progress>stopped+3){
                check(!car.waiting(),"coach failed to resume");
                log("COACH_RESUME hold="+temporary+" stopped="+stopped+" resumed="+progress);
                place(53);stage=4;
            }else if(stage==4&&car.waiting()){
                stationary();persistent++;
                check(progress>43&&progress<53&&persistent<220,"missed second roadblock");
            }
            return;
        }
        check(!p.isPassenger()&&cash==6,"wrong balance off the coach");
        if(car==null)return;
        if(stage==4){
            check(persistent>=190&&persistent<=205&&hold!=null&&
                    p.position().subtract(hold).horizontalDistance()<.01,"unsafe premature refund");
            remove();landing=p.position();stage=5;
        }
        check(stage>=5&&p.position().subtract(landing).horizontalDistance()<.05&&
                car.isRemoved()&&level.getEntity(car.getUUID())==null,"ghost coach or displaced passenger");
        if(++after==30)stage=6;
    }
    private void next(){click++;age=0;}
    private boolean talk(Minecraft mc){
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer actor)||!Waystation.id(0,1).equals(actor.identity()))continue;
            if(!walk.face(mc,actor.getX(),actor.getY()+1.24,actor.getZ())||
                    !(mc.hitResult instanceof EntityHitResult h)||h.getEntity()!=actor)return false;
            check(mc.gameMode.interact(mc.player,actor,InteractionHand.MAIN_HAND).consumesAction(),"driver unavailable");
            return true;
        }
        return false;
    }
    private boolean press(Minecraft mc){
        if(!(mc.screen instanceof WaystationClient.Desk d)||age<6)return false;
        var b=d.ride();
        check(d.offer.fare()==2&&d.offer.cash()==6&&b!=null&&b.active&&b.visible,"invalid second offer");
        int x=b.getX()+b.getWidth()/2,y=b.getY()+b.getHeight()/2;
        check(d.getChildAt(x,y).orElse(null)==b&&d.mouseClicked(x,y,0),"blocked ticket button");
        d.mouseReleased(x,y,0);
        return true;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(mc.level==null||mc.player==null||mc.getOverlay()!=null)return false;
        var p=mc.player;
        walk.stop(mc);
        if(++age>(click==0?1800:500))throw new IllegalStateException("regional barrier "+stage+"/"+click+
                " refusals="+refused+" receipts="+receipts+" refunds="+refunds+" feet="+p.position());
        switch(click){
            case 0->{if(walk.go(mc,stop.x(),stop.z(),.32)&&p.onGround()&&stage==1)next();}
            case 1->{if(age>8&&photo.test(mc,"regional_block_start"))next();}
            case 2->{if(talk(mc))next();}
            case 3->{if(press(mc))next();}
            case 4->{
                if(refused==1&&mc.screen==null&&age>8&&photo.test(mc,"regional_block_refused")){
                    clearStand=true;next();
                }
            }
            case 5->{if(stage==2&&age>10&&talk(mc))next();}
            case 6->{if(press(mc))next();}
            case 7->{
                if(p.getVehicle() instanceof CoachEntity riding&&riding.waiting()&&receipts==1){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    p.setXRot(24);p.setYRot(riding.heading(1)+45);
                    next();
                }
            }
            case 8->{
                if(age>12&&photo.test(mc,"regional_block_wait")){
                    clearRoad=true;mc.options.setCameraType(CameraType.FIRST_PERSON);
                    p.setXRot(4);p.setYRot(180);next();
                }
            }
            case 9->{
                if(stage==4&&p.getVehicle() instanceof CoachEntity riding&&riding.waiting())seenPause=true;
                if(stage>=5&&!p.isPassenger()&&p.onGround()&&refunds==1)next();
            }
            case 10->{if(stage==6&&photo.test(mc,"regional_block_refund"))return true;}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        active=null;
        check(stage==6&&restored==3&&beam.isEmpty()&&seenPause&&refused==1&&receipts==1&&refunds==1&&
                !p.isPassenger()&&p.onGround()&&VoyageBook.get(level).coins(p.getUUID())==6,"incomplete roadblock test");
        log("REGIONAL_BLOCK_OK refused=1 receipts=1 refunds=1 silver=6 restored=true temporary="+temporary+
                " persistent="+persistent+" landed="+landing+" ghost=false");
    }
}
