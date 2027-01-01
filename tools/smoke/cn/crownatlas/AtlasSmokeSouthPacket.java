package cn.crownatlas;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** South Bay in a new survival world. The public passenger key is the only
 * input used to navigate. The pedestrian remains free on the collision deck.
 * The return witness disembarks at both ends and reboards the original hull. */
final class AtlasSmokeSouthPacket implements AtlasSmokeRegional {
    private enum Step { ARM,EDGE,VIEW,BOARD,CAST,LIGHTS,HOLD,STOP,SAVE,RESTORED,RESUME,
        BRIDGE,DOCK,RAIL,LAND,PIER,PATH,ROAD,REBOARD,RETURN,ARCH,GATES,HOME,RAIL_BACK,OFF,VERIFY }
    private static final double BAY_X=6556.5,BAY_Z=2316.5,VINE_X=5706.5,VINE_Z=2754.5;
    private static final BlockPos RED=new BlockPos(AtlasSmokeSouthWay.RED,66,2257),GREEN=new BlockPos(AtlasSmokeSouthWay.GREEN,66,2257);
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed,startedAt;
    private final UUID owner;
    private final boolean back;
    private final AtlasSmokeCanvasSpan.Handoff relay;
    private long previousTime;
    static final List<String> THROUGH=List.of("regional_south_deck","regional_south_lights",
            "regional_south_arch","regional_south_land");
    private final List<String> shots;
    private volatile Step step=Step.ARM;
    private volatile AtlasSmokeFreeMarchSave reload;
    private volatile UUID hull;
    private volatile int tick,keys,posts,arches,sailed,docked;
    private volatile boolean stopped,restored,resumed,onPier;
    private Vec3 previous;
    private double walked,miles;
    private int stop,age,shot,point;
    private boolean writing;

    AtlasSmokeSouthPacket(ServerPlayer p,Path save,String scratch,long seed,boolean back){
        relay=null;
        this.save=save;this.scratch=scratch;this.seed=seed;this.back=back;
        owner=p.getUUID();previous=p.position();startedAt=p.serverLevel().getGameTime();
        check(p.blockPosition().equals(FirstStop.SOUTHBAY.feet())&&
                p.getPersistentData().getBoolean(FirstStop.SOUTHBAY.seen())&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"not a fresh South Bay traveller");
        var names=new ArrayList<>(List.of("pier","deck","lights"));
        if(!back)names.addAll(List.of("anchor","rejoin"));
        names.addAll(List.of("arch","land"));
        names.addAll(back?List.of("back","arch_back","lights_back","home"):List.of("path","road"));
        shots=names.stream().map(s->"regional_south_"+s).toList();
    }
    /** Already aboard the river packet after crossing the lake. No extra
     * rejoin or anchoring between South Bay and the Vineyard pier. */
    AtlasSmokeSouthPacket(ServerPlayer p,AtlasSmokeCanvasSpan.Handoff relay){
        this.relay=relay;owner=relay.owner();hull=relay.packet();previous=relay.feet();
        save=null;scratch=null;seed=0;back=false;startedAt=previousTime=relay.gameTime();
        step=Step.CAST;shots=THROUGH;
        relay.inTransit(p,0);
        var t=LakeLaunch.savedSouth(p.serverLevel());
        check(t.docked()&&!t.upstream()&&t.tick()==0&&t.hasFoot()&&p.position().equals(previous)&&
                p.serverLevel().getEntity(hull) instanceof Windship s&&s.aboard(p)&&s.mooring(),"lost the packet at transfer");
    }
    @Override public List<String> frames(){return shots;}
    private static boolean loaded(Level l,BlockPos pos){
        return l.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)!=null;
    }
    static boolean lights(Level l){
        return loaded(l,RED)&&loaded(l,GREEN)&&l.getBlockState(RED).is(SHROOMLIGHT)&&
                l.getBlockState(GREEN).is(VERDANT_FROGLIGHT);
    }
    static boolean bay(Level l){
        var floor=new BlockPos(6556,65,2316);
        return loaded(l,floor)&&!l.getBlockState(floor).getCollisionShape(l,floor).isEmpty()&&
                l.getFluidState(floor).isEmpty()&&l.getBlockState(floor.above()).isAir()&&
                l.getBlockState(floor.above(2)).isAir();
    }
    // Require the actual built overhead deck and the full mast clearance.
    // Use loaded columns only. Never ask the generator to fill a missing arch.
    private void passage(ServerPlayer p,Windship s,LakeCourse.Pose pose,boolean up,int n){
        if(arches==sailed||abs(n-SouthCourse.bridge(up))>90||hypot(pose.x()-5718,pose.z()-2637)>27)return;
        var l=p.serverLevel();
        int x=(int)floor(pose.x()),z=(int)floor(pose.z());
        if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null)return;
        var cell=Atlas.at(x,z);
        if(!cell.road()||!cell.span())return;
        for(int y=87;y<=cell.y()+1;y++){
            var at=new BlockPos(x,y,z);
            if(l.getBlockState(at).getCollisionShape(l,at).isEmpty())continue;
            check(s.aboard(p)&&PassageClearance.physical(l,pose.frame())==PassageClearance.Status.CLEAR&&
                    posts==1&&(back||resumed||relay!=null),"blocked or unentered arch");
            arches++;
            log("SOUTH_ARCH n="+arches+" up="+up+" tick="+n+" deck="+y+" feet="+p.position());
            return;
        }
    }
    private void advance(ServerPlayer p,LakeLaunch trip,Windship s){
        boolean up=trip.upstream();
        int n=trip.tick();
        if(trip.sailing()&&docked==sailed){
            check(n<=1&&trip.owns(owner)&&s.aboard(p)&&(up?back&&keys==2&&onPier&&sailed==1:
                    keys==1&&sailed==0),"unrequested direction or departure");
            tick=0;sailed++;
            log("SOUTH_CAST ship="+hull+" n="+sailed+" up="+up+" silver="+VoyageBook.get(p.serverLevel()).coins(owner)+" feet="+p.position());
        }
        check((sailed==2)==up&&n>=tick&&n-tick<=1&&n<=SouthCourse.last(up),"course jumped "+tick+" -> "+n);
        var pose=SouthCourse.at(up,n);
        check(hypot(pose.x()-s.getX(),pose.z()-s.getZ())<.001&&
                trip.docked()==s.mooring()&&s.lakeUnderWay()==trip.sailing(),"hull and crossing diverged");
        if(sailed==0)return;
        if(sailed>docked)check(s.aboard(p)&&(trip.docked()||trip.owns(owner)),"passenger fell overboard "+n);
        if(n>tick){
            var old=SouthCourse.at(up,tick);
            double d=hypot(pose.x()-old.x(),pose.z()-old.z());
            check(d<=LakeCourse.CRUISE_SPEED+.003,"hull skipped river "+d);
            miles+=d;
            if(AtlasSmokeSouthWay.passing(old,pose)){
                check(posts==sailed-1&&lights(p.serverLevel())&&(up?arches==2:arches==0),
                        "lost the two South Bay channel marks");
                log("SOUTH_LIGHTS n="+(++posts)+" up="+up+" tick="+n+" feet="+p.position());
            }
            passage(p,s,pose,up,n);
            tick=n;
        }
        if(trip.state()==LakeLaunch.State.STOPPED){
            check(relay==null&&!back&&!up&&!resumed&&keys>=2&&posts==1&&arches==0&&
                    AtlasSmokeSouthWay.anchor(pose),"unrequested anchorage "+pose);
            if(!stopped){
                stop=n;stopped=true;
                log("SOUTH_HOLD ship="+hull+" tick="+stop+" feet="+p.position());
            }
            check(n==stop&&s.sail()==0,"moving under anchor");
            if(reload!=null&&reload.done())restored=true;
        }else if(stopped&&!resumed){
            check(restored&&keys==3&&trip.sailing()&&n<=stop+1,"resumed without the passenger");
            resumed=true;log("SOUTH_RESUME ship="+hull+" tick="+n+" feet="+p.position());
        }
        if(sailed>docked&&trip.docked()){
            check(n==SouthCourse.last(up)&&trip.visitor()==null&&trip.atVineyard()!=up&&
                    posts==sailed&&arches==sailed&&(back||resumed||relay!=null)&&
                    (up?bay(p.serverLevel()):SouthLanding.ready(p.serverLevel())),"missed landing "+n);
            docked=sailed;
            log("SOUTH_ARRIVE ship="+hull+" n="+docked+" up="+up+" tick="+n+" metres="+miles);
        }
    }
    @Override public void sample(ServerPlayer p){
        var now=step;
        if(p.isRemoved()||now==Step.SAVE)return;
        var l=p.serverLevel();var book=VoyageBook.get(l);
        double stride=p.position().subtract(previous).horizontalDistance();
        if(relay!=null){
            relay.inTransit(p,0);
            check(l.getGameTime()>=previousTime&&l.getGameTime()<=previousTime+1,"missed a South Bay tick");
            previousTime=l.getGameTime();
        }
        check(l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getGameTime()+(relay==null?0:relay.elapsed())==l.getDayTime()&&
                p.getUUID().equals(owner)&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                p.isAlive()&&!p.isInWaterOrBubble()&&!p.isInWall()&&!p.isPassenger()&&!p.getAbilities().mayfly&&
                p.getInventory().isEmpty()&&!book.locked()&&book.contract(owner)==null&&book.coins(owner)==(relay==null?6:3)&&
                stride<(sailed==docked?1.4:2.5)&&abs(previous.y-p.getY())<1.5,
                "unexpected change in clock, footing or money "+previous+" -> "+p.position());
        if(sailed==docked)walked+=stride;
        previous=p.position();
        if(now==Step.ARM||now==Step.EDGE)return;
        var trip=LakeLaunch.south(l);
        check(!trip.locked()&&trip.river()&&!trip.convoy(),"wrong river service");
        var actor=l.getEntity(trip.ship());
        if(hull==null){
            if(actor==null&&now==Step.VIEW)return;
            check(trip.docked()&&trip.tick()==0&&!trip.upstream()&&!trip.atVineyard()&&bay(l)&&walked>14&&
                    p.position().distanceToSqr(BAY_X,66,BAY_Z)<.6,"missed South Bay boarding point");
            hull=trip.ship();log("SOUTH_PIER ship="+hull+" walked="+walked+" feet="+p.position());
        }
        check(hull.equals(trip.ship()),"substitute packet");
        if(now==Step.PATH||now==Step.ROAD){
            check(onPier&&trip.docked()&&trip.atVineyard()&&trip.visitor()==null&&
                    trip.tick()==SouthCourse.last(false)&&!(actor instanceof Windship boat&&boat.aboard(p)),
                    "lost berth while walking the slope");
            return;
        }
        check(actor instanceof Windship ship&&ship.river()&&!ship.wing()&&!ship.shouldBeSaved(),"missing river hull");
        var ship=(Windship)actor;
        advance(p,trip,ship);
        if(!onPier&&now==Step.PIER&&p.onGround()&&!ship.aboard(p)&&
                p.position().distanceToSqr(VINE_X,66,VINE_Z)<.65){
            check(docked==1&&SouthLanding.ready(l)&&
                    l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(40),w->w.lake()&&!w.span()).size()==1,
                    "missing landing or duplicate passenger vessel");
            onPier=true;log("SOUTH_OFF ship="+hull+" feet="+p.position());
        }
    }
    private Windship ship(Minecraft mc){
        if(hull!=null)for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(22)))
            if(s.getUUID().equals(hull)&&s.river()&&!s.wing())return s;
        return null;
    }
    private void go(Step next){age=0;step=next;}
    private boolean walk(Minecraft mc,double x,double z){
        boolean there=walk.go(mc,x,z,.29);
        var p=mc.player;
        if(mc.options.keyUp.isDown()&&p.onGround()&&(p.horizontalCollision||
                (step==Step.BOARD||step==Step.REBOARD)&&p.getY()<LakeCourse.DECK_Y-.5))
            mc.options.keyJump.setDown(true);
        return there&&p.onGround();
    }
    private boolean ready(Minecraft mc,Windship boat,SailOrder action){
        return age>15&&mc.player.onGround()&&SailClient.lakeAction(boat,mc.player)==action;
    }
    private void order(Windship s,SailOrder action,Step next){
        check(s!=null&&s.lakeToken()>0&&hull.equals(s.getUUID()),"no target for the passenger key");
        log("SOUTH_KEY n="+(++keys)+" order="+action+" ship="+hull+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());
        go(next);
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,shots.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean mark(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean up){
        var s=ship(mc);
        boolean aimed=walk.face(mc,6580.5,67,2257.5);
        return snap(mc,photo,aimed&&s!=null&&sailed==(up?2:1)&&
                abs(s.getZ()-2257.5)<43&&abs(s.getX()-6580.5)<20&&lights(mc.level));
    }
    private boolean bridge(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean up){
        int left=SouthCourse.bridge(up)-tick;
        boolean aimed=walk.face(mc,5718.5,84,2637.5);
        return snap(mc,photo,sailed==(up?2:1)&&aimed&&left<=128&&left>12);
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.SOUTH);
            if(reload.rejoin(mc))go(Step.RESTORED);
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        if(++age%400==0)log("SOUTH_WAIT step="+step+" tick="+tick+" feet="+p.position());
        int limit=switch(step){
            case HOLD,BRIDGE,GATES->6500;
            case PATH->2600;
            default->1400;
        };
        check(age<limit,"river timeout "+step+" point="+point+" tick="+tick+" feet="+p.position());
        var boat=ship(mc);
        switch(step){
            case ARM->{if(walk(mc,6553.5,BAY_Z))go(Step.EDGE);}
            case EDGE->{if(walk(mc,BAY_X,BAY_Z))go(Step.VIEW);}
            case VIEW->{
                boolean view=walk.face(mc,6564,69,BAY_Z);
                if(snap(mc,photo,view&&boat!=null&&boat.mooring()&&age>18))go(Step.BOARD);
            }
            case BOARD->{if(walk(mc,BAY_X+3.3,BAY_Z))go(Step.CAST);}
            case CAST->{
                boolean view=walk.face(mc,6580.5,67,2257.5);
                if(snap(mc,photo,view&&ready(mc,boat,SailOrder.CAST)))order(boat,SailOrder.CAST,Step.LIGHTS);
            }
            case LIGHTS->{if(mark(mc,photo,false))go(back||relay!=null?Step.BRIDGE:Step.HOLD);}
            case HOLD->{
                var here=SouthCourse.at(false,tick);
                var ahead=SouthCourse.at(false,min(SouthCourse.last(false),tick+125));
                walk.face(mc,ahead.x(),67,ahead.z());
                if(AtlasSmokeSouthWay.anchor(here)&&ready(mc,boat,SailOrder.HOLD))
                    order(boat,SailOrder.HOLD,Step.STOP);
            }
            case STOP,RESTORED->{
                boolean view=walk.face(mc,5690,66,2468);
                if(snap(mc,photo,view&&stopped&&(step==Step.STOP||restored)&&ready(mc,boat,SailOrder.RESUME)))
                    go(step==Step.STOP?Step.SAVE:Step.RESUME);
            }
            case RESUME->{if(ready(mc,boat,SailOrder.RESUME))order(boat,SailOrder.RESUME,Step.BRIDGE);}
            case BRIDGE->{if(bridge(mc,photo,false))go(Step.DOCK);}
            case DOCK->{
                if(arches==1)walk.face(mc,VINE_X,67,VINE_Z);
                if(docked==1&&ready(mc,boat,SailOrder.CAST))go(Step.RAIL);
            }
            case RAIL->{if(walk(mc,VINE_X+3.3,VINE_Z))go(Step.LAND);}
            case LAND->{if(walk(mc,VINE_X,VINE_Z))go(Step.PIER);}
            case PIER->{
                boolean view=walk.face(mc,5714,70,VINE_Z);
                if(snap(mc,photo,view&&onPier&&age>=20&&boat!=null&&boat.mooring()&&!boat.aboard(p))){
                    if(relay!=null)return true;
                    go(back?Step.REBOARD:Step.PATH);
                }
            }
            case PATH->{
                if(point==1&&shot==shots.size()-2){
                    boolean view=walk.face(mc,5650.5,77,VINE_Z);
                    if(!snap(mc,photo,view))break;
                }
                if(walk(mc,AtlasSmokeSouthWay.x(point)+.5,AtlasSmokeSouthWay.z(point)+.5)){
                    log("SOUTH_WALK n="+(point+1)+" feet="+p.position());
                    if(++point==AtlasSmokeSouthWay.SLOPE.length+2)go(Step.ROAD);
                }
            }
            case ROAD->{
                boolean view=walk.face(mc,5573.5,86.5,2701.5);
                return snap(mc,photo,age>18&&view&&p.onGround());
            }
            case REBOARD->{if(walk(mc,VINE_X+3.3,VINE_Z))go(Step.RETURN);}
            case RETURN->{
                boolean view=walk.face(mc,5718.5,83,2637.5);
                if(snap(mc,photo,view&&ready(mc,boat,SailOrder.CAST)))order(boat,SailOrder.CAST,Step.ARCH);
            }
            case ARCH->{if(bridge(mc,photo,true))go(Step.GATES);}
            case GATES->{if(mark(mc,photo,true))go(Step.HOME);}
            case HOME->{
                walk.face(mc,BAY_X,67,BAY_Z);
                if(docked==2&&ready(mc,boat,SailOrder.CAST))go(Step.RAIL_BACK);
            }
            case RAIL_BACK->{if(walk(mc,BAY_X+3.3,BAY_Z))go(Step.OFF);}
            case OFF->{if(walk(mc,BAY_X,BAY_Z))go(Step.VERIFY);}
            case VERIFY->{
                boolean view=walk.face(mc,6564,69,BAY_Z);
                return snap(mc,photo,age>18&&view&&p.onGround()&&boat!=null&&boat.mooring()&&!boat.aboard(p));
            }
        }
        return false;
    }
    AtlasSmokeCanvasSpan.Handoff vineyard(ServerPlayer p){
        var l=p.serverLevel();var t=LakeLaunch.savedSouth(l);
        check(relay!=null&&step==Step.PIER&&onPier&&!stopped&&reload==null&&keys==1&&sailed==1&&docked==1&&
                posts==1&&arches==1&&shot==THROUGH.size()&&t!=null&&t.atVineyard()&&!t.upstream()&&
                t.tick()==SouthCourse.last(false)&&t.tick()<=l.getGameTime()-startedAt&&
                p.position().distanceToSqr(VINE_X,66,VINE_Z)<.65&&SouthLanding.ready(l),"short trip to Vineyard");
        var next=relay.ashore(p,0);
        log("CANVAS_VINEYARD packet="+hull+" owner="+owner+" tick="+t.tick()+" elapsed="+next.elapsed()+
                " game="+next.gameTime()+" silver=3 grams=4000 feet="+p.position());
        return next;
    }
    @Override public void verify(ServerPlayer p){
        if(relay!=null){vineyard(p);return;}
        var l=p.serverLevel();var trip=LakeLaunch.south(l);
        int count=back?2:1;
        check(sailed==count&&docked==count&&posts==count&&arches==count&&keys==(back?2:3)&&
                shot==shots.size()&&trip.docked()&&trip.visitor()==null&&trip.atVineyard()!=back&&
                trip.upstream()==back&&trip.tick()==SouthCourse.last(back)&&trip.ship().equals(hull)&&
                p.onGround()&&!p.isInWaterOrBubble()&&VoyageBook.get(l).coins(owner)==6&&
                l.getDayTime()==l.getGameTime()&&l.getGameTime()-startedAt>=
                SouthCourse.last(false)+(back?SouthCourse.last(true):0),"short or incomplete crossing");
        if(back){
            check(step==Step.VERIFY&&!stopped&&reload==null&&bay(l)&&
                    p.position().distanceToSqr(BAY_X,66,BAY_Z)<.7&&
                    l.getEntity(hull) instanceof Windship s&&s.mooring()&&!s.aboard(p)&&
                l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(40),w->w.lake()&&!w.span()).size()==1,
                    "not back on the original pier");
        }else{
            var c=Atlas.at(5570,2696);
            check(step==Step.ROAD&&restored&&resumed&&reload.done()&&walked>172&&
                    p.position().distanceToSqr(5570.5,85.5,2696.5)<.6&&c.road()&&!c.span()&&c.route()==Routes.KING&&
                    l.getBlockState(new BlockPos(5573,86,2701)).is(SPRUCE_WALL_SIGN),
                    "missing road, sign or dry ascent "+p.position());
        }
        log("REGIONAL_SOUTH_OK ship="+hull+" return="+back+" keys="+keys+" lights="+posts+" arches="+arches+
                " rejoined="+restored+" road="+!back+" dry=true silver=6 natural=true walked="+walked+
                " metres="+miles+" feet="+p.position());
    }
}
