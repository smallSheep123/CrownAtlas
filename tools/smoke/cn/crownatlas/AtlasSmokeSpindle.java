package cn.crownatlas;

import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;
import static net.minecraft.world.level.block.Blocks.*;

/** One independent survival world per direction. The client walks, looks,
 * jumps the lip and presses the public passenger key once. The end-of-tick
 * witness reads the moving hull and the actual world without loading it. */
final class AtlasSmokeSpindle implements AtlasSmokeRegional {
    private enum Step { EDGE,PIER,BOARD,CHOICE,CAST,RIVER,ARCH1,BEND,ARCH2,QUAY,DOCK,RAIL,OFF,LAND,HIKE,ROAD }
    private static final int MARK_Z=6626;
    private static final Outflow.Channel RIVER=Outflow.channels[1];
    private static final int RED=RIVER.east(MARK_Z,RIVER.lightOffset(MARK_Z));
    private static final int GREEN=RIVER.east(MARK_Z,-RIVER.lightOffset(MARK_Z));
    private static final List<String> SHOTS=List.of("pier","deck","river","arch1","bend","arch2","quay","land","road");
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final AtlasSmokeSpindleWalk slope=new AtlasSmokeSpindleWalk(false);
    private final boolean up;
    private final UUID owner;
    private final long start;
    private final int last;
    private final double fromX,fromZ,toX,toZ;
    private final List<String> frames;
    private volatile Step step=Step.EDGE;
    private volatile UUID hull;
    private volatile int tick,keys,crouch;
    private volatile boolean started,landed,dry;
    private int age,shot,arches;
    private boolean writing,lights;
    private Vec3 previous;
    private long cast;
    private double walked,metres;

    AtlasSmokeSpindle(ServerPlayer p,boolean upstream){
        up=upstream;
        var stop=up?FirstStop.SPINDLE:FirstStop.VINEYARD;
        fromX=(up?SpindleLanding.X:SouthLanding.X)+.5;fromZ=(up?SpindleLanding.Z:SouthLanding.Z)+.5;
        toX=(up?SouthLanding.X:SpindleLanding.X)+.5;toZ=(up?SouthLanding.Z:SpindleLanding.Z)+.5;
        last=SpindleCourse.last(up);
        owner=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        check(p.blockPosition().equals(stop.feet())&&p.getPersistentData().getBoolean(stop.seen())&&
                previous.distanceToSqr(fromX-19,66,fromZ)<.1&&VoyageBook.get(p.serverLevel()).coins(owner)==6,
                "wrong river embarkation "+previous);
        frames=SHOTS.stream().limit(up?8:9).map(s->"regional_spindle_"+(up?"up_":"down_")+s).toList();
    }
    @Override public List<String> frames(){return frames;}
    private static String metres(double d){return String.format(Locale.ROOT,"%.2f",d);}
    private static boolean ready(ServerLevel l,boolean spindle){
        return spindle?SpindleLanding.ready(l):SouthLanding.ready(l);
    }
    private static boolean marks(Level l){
        var w=new BlockPos(GREEN,66,MARK_Z);var e=new BlockPos(RED,66,MARK_Z);
        var c=l.getChunkSource();
        var a=c.getChunkNow(GREEN>>4,MARK_Z>>4);var b=c.getChunkNow(RED>>4,MARK_Z>>4);
        return a!=null&&b!=null&&a.getBlockState(w).is(VERDANT_FROGLIGHT)&&b.getBlockState(e).is(SHROOMLIGHT);
    }
    private static boolean crossing(LakeCourse.Pose a,LakeCourse.Pose b,boolean up){
        return up?a.z()>MARK_Z+.5&&b.z()<=MARK_Z+.5:a.z()<MARK_Z+.5&&b.z()>=MARK_Z+.5;
    }
    private void unique(ServerPlayer p,Windship boat){
        var l=p.serverLevel();int count=0;
        for(var e:l.getAllEntities())if(e instanceof Windship s&&s.river()){
            check(e==boat&&!s.wing()&&hull.equals(e.getUUID()),"duplicate or escort on a solo trip");
            count++;
        }
        check(count==1&&!LakeFerry.waterTraffic(l,boat.frame(),boat,p)&&
                PassageClearance.physical(l,boat.frame())==PassageClearance.Status.CLEAR,
                "river traffic, mast or keel blocked "+boat.position());
    }
    private void bridge(ServerPlayer p,Windship boat,LakeCourse.Pose pose,int n){
        if(arches>=2||n!=SpindleCourse.bridge(up,arches))return;
        var l=p.serverLevel();
        int x=(int)floor(pose.x()),z=(int)floor(pose.z());
        var c=Atlas.at(x,z);
        var chunk=l.getChunkSource().getChunkNow(x>>4,z>>4);
        check(c.span()&&c.road()&&chunk!=null&&lights==(arches==1),"missed the river bridge "+n);
        unique(p,boat);
        for(int y=87;y<=c.y()+1;y++){
            var at=new BlockPos(x,y,z);
            if(chunk.getBlockState(at).getCollisionShape(l,at).isEmpty())continue;
            log("SPINDLE_ARCH ship="+hull+" n="+(++arches)+" up="+up+" tick="+n+
                    " deck="+y+" traffic=clear feet="+p.position());
            return;
        }
        throw new IllegalStateException("no physical span over the passenger at "+x+","+z);
    }
    private void advance(ServerPlayer p,LakeLaunch trip,Windship boat){
        int n=trip.tick();
        var l=p.serverLevel();
        check(n>=tick&&n-tick<=1&&n<=last&&trip.sailing()==boat.lakeUnderWay()&&trip.docked()==boat.mooring()&&
                boat.openSide()==(trip.docked()?-1:0),"lost the route or open rail "+tick+" -> "+n);
        var pose=SpindleCourse.at(up,n);
        check(boat.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6&&
                trip.pose().equals(pose),"wrong ship position at "+n);
        if(!started&&trip.docked()){
            check(n==0&&trip.visitor()==null&&trip.atSpindle()==up&&trip.atVineyard()!=up,"wrong departure bank");
            crouch=boat.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
            return;
        }
        if(!started){
            check(keys==1&&trip.sailing()&&n<=1&&p.isShiftKeyDown()!=up&&(up||crouch>=5),"wrong departure key");
            cast=l.getGameTime()-n;
            log("SPINDLE_CAST ship="+hull+" up="+up+" shift="+p.isShiftKeyDown()+" silver=6 feet="+p.position());
            started=true;
        }
        check(trip.spindle()&&trip.upstream()==up&&trip.length()==last&&l.getGameTime()-cast>=n&&
                (n==last?trip.docked()&&trip.visitor()==null:trip.sailing()&&trip.owns(owner)),
                "stopped, accelerated or diverted at "+n);
        if(!landed)check(boat.aboard(p)&&trip.hasFoot(),"passenger left moving deck "+n);
        if(n>tick){
            var old=SpindleCourse.at(up,tick);
            double d=hypot(boat.getX()-old.x(),boat.getZ()-old.z());
            check(d>0&&d<=LakeCourse.CRUISE_SPEED+.0001,"skipped reach "+n);
            metres+=d;
            if(n%512==0)unique(p,boat);
            if(crossing(old,pose,up)){
                check(!lights&&arches==1&&pose.x()>GREEN&&pose.x()<RED&&marks(l),"missing bend lights");
                log("SPINDLE_MARKS ship="+hull+" up="+up+" tick="+n+" z="+MARK_Z+" sides=2");
                lights=true;
            }
            bridge(p,boat,pose,n);
            tick=n;
        }
        if(!landed&&trip.docked()){
            var save=trip.save(new CompoundTag());
            check(arches==2&&lights&&ready(l,!up)&&trip.atSpindle()!=up&&trip.atVineyard()==up&&
                    save.getInt("v")==5&&"spindle".equals(save.getString("leg"))&&
                    abs(metres-(up?6331.48:6159.73))<.05,"missing arrival or wrong leg");
            unique(p,boat);
            log("SPINDLE_BERTH ship="+hull+" up="+up+" tick="+n+" metres="+metres(metres)+
                    " elapsed="+(l.getGameTime()-cast)+" v=5");
            landed=true;
        }
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        var l=p.serverLevel();var book=VoyageBook.get(l);
        double d=p.position().subtract(previous).horizontalDistance();
        check(p.getUUID().equals(owner)&&p.isAlive()&&!p.isRemoved()&&!p.isPassenger()&&
                p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&
                !p.isInWaterOrBubble()&&!p.isInWall()&&p.getInventory().isEmpty()&&
                l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                !book.locked()&&book.coins(owner)==6&&book.contract(owner)==null&&book.onFoot(owner)==0&&
                d<(started&&!landed?2.5:1.4)&&abs(previous.y-p.getY())<1.5,
                "wrong passenger, clock, cargo or footing "+previous+" -> "+p.position());
        if(!started||landed)walked+=d;
        previous=p.position();
        if(phase==Step.EDGE)return;
        // Reading the trip must never create the boat a player wants to test.
        var trip=LakeLaunch.savedSouth(l);
        if(trip==null&&phase==Step.PIER)return;
        check(trip!=null&&!trip.locked()&&trip.river()&&!trip.convoy(),"not a passenger sailing");
        var actor=l.getEntity(trip.ship());
        if(hull==null){
            if(actor==null&&phase==Step.PIER)return;
            check(trip.docked()&&trip.tick()==0&&walked>18&&p.position().distanceToSqr(fromX,66,fromZ)<.7&&
                    ready(l,up),"missed the starting jetty");
            hull=trip.ship();
            log("SPINDLE_PIER ship="+hull+" up="+up+" walked="+metres(walked)+" feet="+p.position());
        }
        check(hull.equals(trip.ship())&&book.find(hull)==null,"boat replaced or charged as cargo");
        if(phase==Step.HIKE||phase==Step.ROAD){
            check(!up&&dry&&trip.atSpindle()&&trip.tick()==last&&trip.visitor()==null&&
                    !(actor instanceof Windship s&&s.aboard(p)),"lost berth during ascent");
            if(phase==Step.HIKE)slope.sample(p);
            return;
        }
        check(actor instanceof Windship s&&s.river()&&!s.wing()&&!s.shouldBeSaved(),"missing packet");
        var boat=(Windship)actor;
        advance(p,trip,boat);
        if(!dry&&phase==Step.LAND&&p.onGround()&&!boat.aboard(p)&&p.position().distanceToSqr(toX,66,toZ)<.7){
            check(landed&&ready(l,!up)&&!trip.hasFoot(),"failed to leave the travelling deck");
            unique(p,boat);
            log("SPINDLE_OFF ship="+hull+" up="+up+" feet="+p.position());
            dry=true;
        }
    }

    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean reached=walk.go(mc,x,z,.29);var p=mc.player;
        if(mc.options.keyUp.isDown()&&p.onGround()&&(p.horizontalCollision||step==Step.BOARD&&p.getY()<66.5))
            mc.options.keyJump.setDown(true);
        return reached&&p.onGround();
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,frames.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean action(Minecraft mc,Windship boat,SailOrder key){
        return age>14&&boat!=null&&boat.lakeToken()>0&&mc.player.onGround()&&
                SailClient.lakeAction(boat,mc.player)==key;
    }
    private void ahead(Minecraft mc){
        var look=SpindleCourse.at(up,min(tick+134,last));
        walk.face(mc,look.x(),68,look.z());
    }
    private void approach(Minecraft mc,BiPredicate<Minecraft,String> photo,int index,Windship boat){
        int arch=SpindleCourse.bridge(up,index),left=arch-tick;
        if(left>210){ahead(mc);return;}
        var p=SpindleCourse.at(up,arch);
        boolean view=walk.face(mc,p.x(),up==(index==0)?83:89,p.z());
        check(writing||left>12,"missed approaching arch "+index);
        if(snap(mc,photo,view&&left<=140&&boat!=null&&boat.lakeUnderWay()))next();
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(!up&&(step==Step.CAST||step==Step.RIVER&&!started));
        if(++age%2000==0)log("SPINDLE_WAIT step="+step+" tick="+tick+" feet="+p.position());
        check(age<(switch(step){case ARCH1,BEND,ARCH2,QUAY->12000;case HIKE->3000;default->1300;}),
                "spindle timeout "+step+" tick="+tick+" feet="+p.position());
        Windship boat=null;
        if(hull!=null&&step!=Step.HIKE&&step!=Step.ROAD)
            for(var s:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(23)))
                if(hull.equals(s.getUUID())&&s.river()&&!s.wing())boat=s;
        switch(step){
            case EDGE->{if(go(mc,fromX,fromZ))next();}
            case PIER->{
                boolean view=walk.face(mc,fromX+8,70,fromZ);
                if(snap(mc,photo,age>18&&view&&boat!=null&&boat.mooring()&&!boat.aboard(p)))next();
            }
            case BOARD->{if(go(mc,fromX+3.3,fromZ))next();}
            case CHOICE->{if(!p.isShiftKeyDown()&&action(mc,boat,SailOrder.CAST))next();}
            case CAST->{
                var key=up?SailOrder.CAST:SailOrder.DOWNRIVER;
                boolean view=walk.face(mc,fromX+4,68,fromZ+(up?-38:42));
                if(snap(mc,photo,view&&p.isShiftKeyDown()!=up&&(up||crouch>=5)&&action(mc,boat,key))){
                    check(action(mc,boat,key)&&tick==0,"lost departure prompt");
                    log("SPINDLE_KEY n="+(++keys)+" order="+key+" ship="+hull+" tick=0");
                    KeyMapping.click(SailClient.Keys.BOARD.getKey());
                    next();
                }
            }
            case RIVER->{
                ahead(mc);
                if(snap(mc,photo,started&&tick>=490&&boat!=null&&boat.lakeUnderWay()))next();
            }
            case ARCH1->approach(mc,photo,0,boat);
            case BEND->{
                var pose=SpindleCourse.at(up,tick);
                double left=(MARK_Z+.5-pose.z())*(up?-1:1);
                if(left>70){ahead(mc);break;}
                boolean view=walk.face(mc,(up?GREEN:RED)+.5,66.5,MARK_Z+.5);
                check(writing||left> -23,"missed channel marks");
                if(snap(mc,photo,view&&left<=32&&marks(mc.level)))next();
            }
            case ARCH2->approach(mc,photo,1,boat);
            case QUAY->{
                if(tick<last-237){ahead(mc);break;}
                boolean view=walk.face(mc,toX-4,68.5,toZ-6);
                check(writing||tick<last,"missed approach to the pier");
                if(snap(mc,photo,view&&tick>=last-155&&boat!=null&&boat.lakeUnderWay()))next();
            }
            case DOCK->{
                walk.face(mc,toX,67,toZ);
                if(landed&&action(mc,boat,SailOrder.CAST))next();
            }
            case RAIL->{if(go(mc,toX+3.3,toZ))next();}
            case OFF->{if(go(mc,toX,toZ))next();}
            case LAND->{
                boolean view=walk.face(mc,toX+8,70,toZ);
                if(snap(mc,photo,dry&&age>18&&view&&boat!=null&&boat.mooring()&&!boat.aboard(p))){
                    if(up)return true;
                    next();
                }
            }
            case HIKE->{if(slope.drive(mc))next();}
            case ROAD->{
                boolean view=walk.face(mc,SpindleLanding.centre(8276)+3.5,85.5,8275.5);
                return snap(mc,photo,age>18&&view&&p.onGround());
            }
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var trip=LakeLaunch.savedSouth(l);var book=VoyageBook.get(l);
        check(shot==frames.size()&&keys==1&&started&&landed&&dry&&lights&&arches==2&&tick==last&&
                trip!=null&&trip.spindle()&&trip.docked()&&!trip.convoy()&&trip.upstream()==up&&
                trip.atSpindle()!=up&&trip.atVineyard()==up&&trip.tick()==last&&hull.equals(trip.ship())&&
                trip.visitor()==null&&book.find(hull)==null&&book.coins(owner)==6&&p.onGround()&&
                l.getDayTime()==l.getGameTime()&&l.getGameTime()-start>=last&&walked>(up?24:299),
                "incomplete second reach frames="+shot+" keys="+keys+" arches="+arches+" sailed="+tick+
                        " walked="+walked+" feet="+p.position()+" ground="+p.onGround()+" hp="+p.getHealth()+
                        " attacker="+p.getLastHurtByMob()+" silver="+book.coins(owner)+" elapsed="+(l.getGameTime()-start));
        check(p.getHealth()==20&&p.getLastHurtByMob()==null,"attack at landing "+p.getLastHurtByMob());
        log("SPINDLE_SAFE up="+up+" hp="+p.getHealth()+" ground=true attacked=false");
        if(up){
            check(step==Step.LAND&&SouthLanding.ready(l)&&p.position().distanceToSqr(toX,66,toZ)<.7&&
                    l.getEntity(hull) instanceof Windship s&&s.mooring()&&!s.aboard(p),"not ashore at Vineyard");
        }else{
            var c=Atlas.at(SpindleLanding.FORK_X,8269);
            check(step==Step.ROAD&&p.position().distanceToSqr(5338.5,84.5,8269.5)<.7&&c.road()&&!c.span()&&
                    c.route()==Routes.KING,"not on the Spindle highway "+p.position());
        }
        log("REGIONAL_SPINDLE_OK ship="+hull+" up="+up+" keys=1 arches=2 hulls=1 dry=true silver=6 natural=true road="+
                !up+" tick="+tick+" metres="+metres(metres)+" walked="+metres(walked)+" feet="+p.position());
    }

    /** Validate all short-lived photo and beacon windows before opening a client. */
    public static void main(String...args){
        var lights=Outflow.lights();
        for(boolean up:new boolean[]{false,true}){
            int a=SpindleCourse.bridge(up,0),b=SpindleCourse.bridge(up,1),last=SpindleCourse.last(up);
            int index=0,passed=0;
            for(int i=1;i<=last;i++){
                var p=SpindleCourse.at(up,i);
                if(crossing(SpindleCourse.at(up,i-1),p,up)){index=i;passed++;}
                if(i==a||i==b){
                    int x=(int)p.x(),z=(int)p.z();
                    var c=Atlas.at(x,z);
                    if(!c.road()||!c.span()||RiverSpan.air(x,z,c)<23)throw new AssertionError("arch "+i);
                }
            }
            if(a<=730||index<=a+230||index>=b-300||b+250>=last||passed!=1||
                    lights.stream().noneMatch(s->s.x()==RED&&s.z()==MARK_Z&&s.kind()==0)||
                    lights.stream().noneMatch(s->s.x()==GREEN&&s.z()==MARK_Z&&s.kind()==1))
                throw new AssertionError("unreachable capture plan");
            System.out.printf(Locale.ROOT,"SPINDLE_PLAN up=%s arch=%d/%d marks=%d (%d/%d) last=%d%n",
                    up,a,b,index,GREEN,RED,last);
        }
    }
}
