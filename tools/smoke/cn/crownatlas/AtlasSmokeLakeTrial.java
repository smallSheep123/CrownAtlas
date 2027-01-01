package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LakeCourse.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** Both public tickets, walk via the rowing slip and jump onto the real
 * collision deck. All commands use the board key on the local client. */
final class AtlasSmokeLakeTrial implements AtlasSmokeRegional {
    private static final List<String> SHOTS=List.of("regional_lake_slip","regional_lake_pier",
            "regional_lake_deck","regional_lake_anchor","regional_lake_rejoin","regional_lake_lights",
            "regional_lake_turn","regional_lake_return","regional_lake_home");
    private enum Step { COACH,CHANGE,WALK,TURN,LIP,POST,STAIRS,PIER,LONG,EDGE,VIEW,BOARD,CAST,
        HOLD,STOP,SAVE,BACK,RESUME,LIGHTS,OUTER,HOME,ARRIVE,RAIL,LAND,VERIFY }
    private final Path save;
    private final String scratch;
    private final long seed;
    private final UUID owner;
    private final List<String> frames;
    private final List<String> shots;
    private final AtlasSmokeLakeWings wings;
    private AtlasSmokeEastCoach coach;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile Step step=Step.COACH;
    private volatile int clicks,tick;
    private volatile boolean changed,started,anchored,restored,resumed,arrived;
    private volatile UUID hull;
    private Vec3 previous;
    private long purse;
    private int stop,passes;
    private double walked,travelled;
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private int age,shot;
    private boolean writing;

    AtlasSmokeLakeTrial(ServerPlayer p,Path save,String scratch,long seed){
        this(p,save,scratch,seed,null);
    }
    AtlasSmokeLakeTrial(ServerPlayer p,Path save,String scratch,long seed,AtlasSmokeLakeWings wings){
        this.save=save;this.scratch=scratch;this.seed=seed;owner=p.getUUID();
        this.wings=wings;
        shots=wings==null?SHOTS:List.of(SHOTS.get(0),SHOTS.get(1),SHOTS.get(2),SHOTS.get(5),
                "regional_wings_port",SHOTS.get(3),SHOTS.get(4),"regional_wings_starboard",
                SHOTS.get(6),SHOTS.get(7),SHOTS.get(8));
        coach=new AtlasSmokeEastCoach(p);
        var order=new ArrayList<>(coach.frames());order.addAll(shots);
        frames=List.copyOf(order);
    }
    @Override public List<String> frames(){return frames;}
    private static boolean marks(Level l){
        return l.getBlockState(new BlockPos(2469,66,15)).is(SHROOMLIGHT)&&
                l.getBlockState(new BlockPos(2469,66,61)).is(VERDANT_FROGLIGHT);
    }
    @Override public void sample(ServerPlayer p){
        var l=p.serverLevel();
        if(!changed){
            coach.sample(p);
            if(step==Step.CHANGE){
                coach.verify(p);coach=null;
                previous=p.position();purse=VoyageBook.get(l).coins(owner);
                check(previous.distanceToSqr(2046.5,71,38.5)<.1&&purse>=1&&purse<=3,"wrong White Sail arrival");
                changed=true;
            }
            return;
        }
        if(p.isRemoved()||step==Step.SAVE&&(reload==null||!reload.done()))return;
        var book=VoyageBook.get(l);
        var now=p.position();
        double stride=now.subtract(previous).horizontalDistance();
        check(owner.equals(p.getUUID())&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !p.getAbilities().mayfly&&!p.isPassenger()&&p.isAlive()&&!p.isInWall()&&!p.isInWaterOrBubble()&&
                p.getInventory().isEmpty()&&!book.locked()&&book.coins(owner)==purse&&book.contract(owner)==null&&
                stride<(started?2.5:1.4)&&abs(now.y-previous.y)<1.5,
                "discontinuous walk, fall or unexpected transaction "+previous+" -> "+now);
        previous=now;
        if(!started)walked+=stride;
        if(step.ordinal()<Step.VIEW.ordinal())return;
        var trip=LakeLaunch.get(l);
        var actor=l.getEntity(trip.ship());
        if(actor==null&&hull==null&&step==Step.VIEW)return;
        check(actor instanceof Windship&&!trip.locked(),"trial unavailable "+step);
        var ship=(Windship)actor;
        if(hull==null){
            check(trip.docked()&&trip.tick()==0&&walked>350&&landing(l)&&
                    now.distanceToSqr(PIER_X+.5,PIER_Y,PIER_Z+.5)<.5,"missing dry approach "+now);
            hull=trip.ship();
            log("LAKE_PIER ship="+hull+" walked="+walked+" feet="+now);
        }
        int n=trip.tick();
        var pose=trip.pose();
        if(wings!=null)wings.sample(p,book,trip,ship,tick,reload!=null&&reload.done());
        else check(!trip.convoy(),"ordinary trial started a formation");
        check(hull.equals(trip.ship())&&ship.lake()&&!ship.span()&&!ship.shouldBeSaved()&&
                hypot(pose.x()-ship.getX(),pose.z()-ship.getZ())<.001&&n>=tick&&n-tick<=1,
                "lost hull or course "+tick+" -> "+n);
        if(trip.sailing()&&!started){
            check(clicks==1&&n<=1&&ship.aboard(p)&&trip.owns(owner),"unexpected departure");
            started=true;log("LAKE_CAST ship="+hull+" silver="+purse+" feet="+now);
        }
        if(!started)return;
        int last=wings==null?LAST:LakeConvoy.LAST;
        if(!arrived)check(ship.aboard(p)&&(!trip.docked()?trip.owns(owner):n==last),"left the deck "+now+" tick="+n);
        if(n!=tick){
            var old=wings==null?at(tick):LakeConvoy.at(tick);
            travelled+=hypot(pose.x()-old.x(),pose.z()-old.z());
            if((pose.x()>=2469.5)!=(old.x()>=2469.5)){
                check((wings!=null&&passes==0?!resumed:resumed)&&marks(l)&&abs(pose.z()-38.5)<.01,"missed a channel lamp");
                log("LAKE_LIGHTS pass="+(++passes)+" tick="+n+" feet="+now);
            }
        }
        tick=n;
        if(trip.state()==LakeLaunch.State.STOPPED){
            check(clicks>=2&&(wings==null?n<LIGHTS:n>=LakeConvoy.FORM&&n<LakeConvoy.BREAK)&&!resumed,"uncommanded stop "+n);
            if(!anchored){
                stop=n;anchored=true;
                log("LAKE_HOLD ship="+hull+" tick="+stop+" feet="+now);
            }
            check(n==stop,"anchor dragged");
            if(reload!=null&&reload.done()&&(wings==null||wings.rejoined()))restored=true;
        }else if(anchored&&!resumed){
            check(restored&&clicks==3&&trip.sailing()&&n<=stop+1,"resumed without an order");
            resumed=true;log("LAKE_RESUME ship="+hull+" tick="+n+" feet="+now);
        }
        if(!arrived&&trip.docked()){
            check(resumed&&passes==2&&n==last&&trip.visitor()==null&&landing(l),"unfinished return");
            arrived=true;log("LAKE_ARRIVE ship="+hull+" tick="+n+" metres="+travelled);
        }
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();
        var trip=LakeLaunch.get(l);
        check(step==Step.VERIFY&&arrived&&passes==2&&clicks==3&&shot==shots.size()&&
                trip.docked()&&trip.tick()==(wings==null?LAST:LakeConvoy.LAST)&&trip.visitor()==null&&trip.ship().equals(hull)&&
                l.getEntity(hull) instanceof Windship ship&&ship.mooring()&&!ship.aboard(p)&&
                l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(45),w->w.lake()&&!w.span()).size()==1&&
                p.onGround()&&p.position().distanceToSqr(PIER_X+.5,PIER_Y,PIER_Z+1.5)<.6&&
                !p.isInWaterOrBubble()&&VoyageBook.get(l).coins(owner)==purse,"wet landing or duplicate vessel");
        if(wings!=null)wings.verify(p,purse,travelled);
        else log("REGIONAL_LAKE_TRIAL_OK keys=3 lights=2 rejoined=true dry=true hulls=1 silver="+purse+
                " walked="+walked+" metres="+travelled+" feet="+p.position());
    }

    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.29);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&
                (mc.player.horizontalCollision||step==Step.BOARD&&mc.player.getY()<DECK_Y-.5))
            mc.options.keyJump.setDown(true);
        return there&&mc.player.onGround();
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean ready){
        if(!ready&&!writing)return false;
        writing=!capture.test(mc,shots.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private Windship ship(Minecraft mc){
        if(hull!=null)for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(18)))
            if(s.getUUID().equals(hull)&&s.lake()&&!s.span())return s;
        return null;
    }
    private boolean ready(Minecraft mc,Windship ship,SailOrder action){
        return age>15&&mc.player.onGround()&&SailClient.lakeAction(ship,mc.player)==action;
    }
    private void boardKey(Windship ship,SailOrder action){
        check(ship!=null&&ship.lakeToken()!=0,"missing lake input target");
        clicks++;
        log("LAKE_KEY order="+action+" token="+ship.lakeToken()+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());
        next();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.COACH){
            if(coach.drive(mc,capture))next();
            return false;
        }
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,
                    wings==null?AtlasSmokeFreeMarchSave.Stop.LAKE:AtlasSmokeFreeMarchSave.Stop.WINGS);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(wings!=null)mc.options.keyShift.setDown(step==Step.CAST||step==Step.HOLD&&!started);
        if(++age%240==0)log("LAKE_WAIT step="+step+" tick="+tick+" feet="+p.position()+" screen="+mc.screen);
        check(age<(step==Step.WALK?2300:wings!=null&&(step==Step.HOME||step==Step.OUTER)?1900:1050),
                "lake timeout "+step+" at "+p.position()+" tick="+tick);
        var boat=ship(mc);
        switch(step){
            case CHANGE->{if(changed)next();}
            case WALK->{if(go(mc,2339.5,38.5))next();}
            case TURN->{if(go(mc,2339.5,53.5))next();}
            case LIP->{if(go(mc,2349.5,53.5))next();}
            case POST->{
                boolean view=walk.face(mc,2356.5,67,55.5);
                if(snap(mc,capture,age>18&&view)){
                    check(abs(p.getY()-64.5)<.1&&mc.level.getBlockState(new BlockPos(2349,66,55)).is(STRIPPED_SPRUCE_LOG),
                            "missing low rowing landing "+p.position());
                    next();
                }
            }
            case STAIRS->{if(go(mc,2339.5,53.5))next();}
            case PIER->{if(go(mc,2339.5,65.5))next();}
            case LONG->{if(go(mc,PIER_X+.5,65.5))next();}
            case EDGE->{if(go(mc,PIER_X+.5,PIER_Z+.5))next();}
            case VIEW->{
                boolean view=walk.face(mc,PIER_X+.5,69,55.5);
                if(snap(mc,capture,boat!=null&&boat.mooring()&&age>18&&view))next();
            }
            case BOARD->{if(go(mc,PIER_X+.5,59.2))next();}
            case CAST->{
                boolean view=walk.face(mc,2435,68,57);
                var order=wings==null?SailOrder.CAST:SailOrder.DRILL;
                if(snap(mc,capture,view&&ready(mc,boat,order)&&(wings==null||wings.crouched(mc))))boardKey(boat,order);
            }
            case HOLD->{
                if(wings==null){
                    if(started&&tick>=125&&ready(mc,boat,SailOrder.HOLD))boardKey(boat,SailOrder.HOLD);
                }else if(shot==3){
                    boolean view=walk.face(mc,2469.5,68,38.5);
                    snap(mc,capture,started&&tick>=LakeConvoy.LIGHTS-95&&marks(mc.level)&&view);
                }else if(shot==4){
                    side(mc,capture,boat,true);
                }else if(tick>=LakeConvoy.FORM+135&&ready(mc,boat,SailOrder.HOLD))boardKey(boat,SailOrder.HOLD);
            }
            case STOP->{
                boolean view=wings==null?walk.face(mc,2469.5,67,38.5):wings.anchorView(mc,walk);
                if(snap(mc,capture,anchored&&view&&ready(mc,boat,SailOrder.RESUME)&&(wings==null||wings.still())))next();
            }
            case BACK->{
                boolean view=wings==null?walk.face(mc,2469.5,67,38.5):wings.anchorView(mc,walk);
                if(snap(mc,capture,restored&&view&&ready(mc,boat,SailOrder.RESUME)))next();
            }
            case RESUME->{if(ready(mc,boat,SailOrder.RESUME))boardKey(boat,SailOrder.RESUME);}
            case LIGHTS->{
                if(wings!=null){
                    if(resumed&&side(mc,capture,boat,false)){
                        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);next();
                    }
                    break;
                }
                boolean view=walk.face(mc,2469.5,68,38.5);
                if(snap(mc,capture,resumed&&tick>=LIGHTS-95&&marks(mc.level)&&view)){
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);next();
                }
            }
            case OUTER->{
                walk.face(mc,2490,56,23);
                if(snap(mc,capture,tick>=(wings==null?LakeCourse.TURN:LakeConvoy.TURN)-20))next();
            }
            case HOME->{
                walk.face(mc,2400,58,38);
                if(snap(mc,capture,tick>=(wings==null?BACKING:LakeConvoy.BACKING)-110)){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);next();
                }
            }
            case ARRIVE->{
                if(arrived&&ready(mc,boat,SailOrder.CAST)&&
                        hypot(boat.getX()-at(0).x(),boat.getZ()-at(0).z())<.02)next();
            }
            case RAIL->{if(go(mc,PIER_X+.5,59.2))next();}
            case LAND->{if(go(mc,PIER_X+.5,PIER_Z+1.5))next();}
            case VERIFY->{
                boolean view=walk.face(mc,PIER_X+.5,70,56);
                return snap(mc,capture,age>20&&view&&boat!=null&&!boat.aboard(p)&&boat.mooring());
            }
        }
        return false;
    }
    private boolean side(Minecraft mc,BiPredicate<Minecraft,String> photo,Windship boat,boolean port){
        if(!writing&&!wings.pose(mc,walk,boat,tick,port))return false;
        if(!snap(mc,photo,true))return false;
        wings.restore(mc,port,tick);
        return true;
    }
}
