package cn.crownatlas;

import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.CapeConvoy.*;
import static java.lang.Math.*;

/** Real daylight and ship controls. Observe the committed server deck, not
 * a render prediction. The three wings may be absent outside local view. */
final class AtlasSmokeCapeWings implements AtlasSmokeRegional {
    private enum Step { EDGE,PIER,BOARD,SOLO,CAST,APPROACH,WEST,EAST,HOLD,STILL,SAVE,REJOIN,RESUME,
        SPLIT,TURNING,DOCK,RAIL,OFF,LAND }
    private static final double X=DeltaLanding.CAPE_X+.5,Z=DeltaLanding.CAPE_Z+.5;
    private static final int STOP_AT=(FORM+BREAK)/2;
    private final List<String> shots=List.of("pier","choice","approach","west","east","held","rejoin","split","turn","land")
            .stream().map(k->"regional_squad_"+k).toList();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed,start;
    private final UUID owner;
    private final UUID[] ids=new UUID[4];
    private final Vec3[] last=new Vec3[4];
    private final double[] run=new double[4];
    private volatile Step step=Step.EDGE;
    private volatile UUID hull;
    private volatile int keys,tick,crouch,held;
    private volatile boolean started,rejoined,resumed,landed,dry;
    private AtlasSmokeFreeMarchSave reload;
    private Vec3 previous,anchor;
    private int age,shot,still,waiting,samples,parallel,pre,post;
    private double travelled,walked;
    private boolean writing;
    AtlasSmokeCapeWings(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        check(FirstStop.CAPE.feet().equals(p.blockPosition())&&p.getPersistentData().getBoolean(FirstStop.CAPE.seen())
                &&previous.distanceToSqr(X-19,66,Z)<.1,"wrong cape start");
    }
    @Override public List<String> frames(){return shots;}
    private void formation(ServerPlayer p,LakeLaunch trip,int n){
        if(n<START||n>STOP)return;
        var l=p.serverLevel();
        int count=l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(66),w->w.river()).size();
        boolean loading=reload!=null&&reload.done()&&!rejoined;
        if(loading&&count<4&&!trip.sailing()&&waiting++<80)return;
        check(count==4,"missing physical escort at "+n+" count="+count);
        boolean moving=n>tick&&trip.sailing();
        for(int i=0;i<4;i++){
            var e=l.getEntity(ids[i]);
            check(e instanceof Windship,"changed hull "+i);
            var s=(Windship)e;var pose=i==0?at(n):wing(n,i-1);
            double speed=trip.sailing()?pose.speed():0;
            check(s.river()&&s.wingLane()==i-1&&!s.isRemoved()&&!s.shouldBeSaved()&&!s.mooring()
                    &&abs(Mth.wrapDegrees(s.getYRot()-pose.yaw()))<.01&&s.lakeUnderWay()==(speed>0)
                    &&abs(s.sail()-speed/LakeCourse.CRUISE_SPEED)<.00001
                    &&s.position().distanceToSqr(pose.x(),67,pose.z())<1e-6,"wrong sailing pose "+i+" at "+n);
            var floor=s.getParts()[DeckFloor.RADIUS];
            check(floor.canBeCollidedWith()&&abs(floor.getBoundingBox().maxY-67)<.001&&
                    floor.getBoundingBox().contains(s.getX(),66,s.getZ()),"missing physical floor "+i);
            if(last[i]!=null){
                double d=s.position().distanceTo(last[i]);
                check(d<=(moving?.376:.00001),"physical ship jump "+i);
                if(moving&&n>FORM&&n<=BREAK){
                    check(abs(d-speed)<.0001,"asynchronous ships");
                    run[i]+=d;
                    int x=(int)floor(s.getX()),z=(int)floor(s.getZ());
                    check(Relief.coast(x,z)<0&&l.getChunkSource().getChunkNow(x>>4,z>>4)!=null,"not offshore");
                    for(int y=58;y<=63;y++){
                        var water=l.getFluidState(new BlockPos(x,y,z));
                        check(water.is(FluidTags.WATER)&&water.isSource(),"shallow water "+x+","+z);
                        samples++;
                    }
                }
            }
            last[i]=s.position();
        }
        if(!trip.sailing()){
            check(keys>=2&&n>=STOP_AT&&n<=STOP_AT+15&&!resumed&&trip.hasFoot(),"unexpected pause "+n);
            if(held==0){
                anchor=p.position();held=n;
                log("SQUAD_HOLD ship="+hull+" tick="+held+" decks=4 feet="+anchor);
            }
            check(n==held&&abs(anchor.y-p.getY())<.01&&abs(anchor.x-p.getX())<.04&&
                    abs(anchor.z-p.getZ())<.77&&(still<8||anchor.distanceToSqr(p.position())<.04),"lost local feet");
            still++;
            if(loading){
                check(trip.rejoin(owner,p.getX(),p.getY(),p.getZ())!=null&&still>20,"lost cabin position");
                log("SQUAD_BACK ship="+hull+" tick="+held+" decks=4");rejoined=true;
            }
            return;
        }
        if(held!=0&&!resumed){
            check(rejoined&&keys==3&&n<=held+1,"unrequested departure");
            log("SQUAD_RESUME ship="+hull+" tick="+n);resumed=true;
        }
        if(!moving)return;
        if(n==FORM)log("SQUAD_FORM tick="+n+" decks=4");
        if(n>FORM&&n<=BREAK){parallel++;if(resumed)post++;else pre++;}
        if(n==BREAK){
            double shortest=Arrays.stream(run).min().orElseThrow();
            check(parallel==BREAK-FORM&&pre>165&&post>165&&shortest>149&&samples==24*parallel,"incomplete offshore passage");
            log("SQUAD_BREAK tick="+n+" steps="+parallel+" metres="+shortest+" water="+samples+" before="+pre+" after="+post);
        }
        if(n==STOP)log("SQUAD_STOP tick="+n+" anchored=3");
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(phase==Step.SAVE||p.isRemoved())return;
        var l=p.serverLevel();var book=VoyageBook.get(l);
        double stride=p.position().subtract(previous).horizontalDistance();
        check(l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&book.elapsed==0
                &&!book.locked()&&book.coins(owner)==6&&book.onFoot(owner)==0&&book.contract(owner)==null
                &&owner.equals(p.getUUID())&&p.isAlive()&&!p.isPassenger()&&!p.isInWaterOrBubble()&&!p.isInWall()
                &&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&!p.getAbilities().mayfly&&p.getInventory().isEmpty()
                &&stride<(started&&!landed?2.5:1.4)&&abs(previous.y-p.getY())<1.5,"changed passenger or clock");
        if(!started)walked+=stride;previous=p.position();
        if(phase==Step.EDGE)return;
        var t=LakeLaunch.south(l);var actor=l.getEntity(t.ship());
        if(hull==null){
            if(actor==null&&phase==Step.PIER)return;
            check(!t.locked()&&t.atCape()&&t.tick()==0&&walked>18&&p.position().distanceToSqr(X,66,Z)<.7&&
                    DeltaLanding.ready(l,true),"missed cape pier");
            ids[0]=t.ship();for(int i=1;i<4;i++)ids[i]=LakeWings.identity(ids[0],i-1);
            check(Arrays.stream(ids).distinct().count()==4,"duplicate hull");
            hull=ids[0];
            log("SQUAD_PIER ids="+String.join(",",Arrays.stream(ids).map(UUID::toString).toList())+" walked="+walked);
        }
        check(hull.equals(t.ship())&&actor instanceof Windship s&&s.river()&&!s.wing()&&!s.shouldBeSaved(),"missing packet");
        var ship=(Windship)actor;
        if(!started){
            if(t.docked()){
                crouch=ship.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
                return;
            }
            check(keys==1&&t.offshore()&&t.sailing()&&crouch>=5&&p.isShiftKeyDown(),"wrong Shift+B");
            log("SQUAD_CAST ship="+hull+" crouch="+crouch+" silver=6");
            started=true;
        }
        int n=t.docked()?LAST:t.tick();
        var pose=at(n);
        check(n>=tick&&n<=tick+1&&ship.position().distanceToSqr(pose.x(),67,pose.z())<1e-6
                &&ship.mooring()==t.docked()&&ship.lakeUnderWay()==t.sailing(),"wrong course "+tick+" -> "+n);
        if(!landed)check(ship.aboard(p),"lost passenger");
        if(!t.docked())check(t.offshore()&&t.owns(owner)&&!ship.longReach()&&(t.sailing()||
                n>=STOP_AT&&n<=STOP_AT+15&&keys>=2),"wrong mode or blocked sailing "+n);
        formation(p,t,n);
        if(n>tick){
            travelled+=hypot(pose.x()-at(tick).x(),pose.z()-at(tick).z());
            tick=n;
        }
        if(!landed&&t.docked()){
            check(resumed&&t.atCape()&&!t.convoy()&&t.tick()==0&&t.visitor()==null&&
                    t.save(new CompoundTag()).getInt("v")==6&&DeltaLanding.ready(l,true),"wrong return");
            log("SQUAD_DOCK ship="+hull+" tick="+n+" v=6 metres="+travelled);landed=true;
        }
        if(phase==Step.LAND&&!ship.aboard(p)&&p.onGround()&&p.position().distanceToSqr(X,66,Z)<.7)dry=true;
    }
    private void next(){age=0;step=Step.values()[step.ordinal()+1];}
    private boolean move(Minecraft mc,double x){
        boolean near=walk.go(mc,x,Z,.29);
        if(mc.options.keyUp.isDown()&&mc.player.onGround()&&(mc.player.horizontalCollision||
                step==Step.BOARD&&mc.player.getY()<66.5))mc.options.keyJump.setDown(true);
        return near&&mc.player.onGround();
    }
    private boolean ready(Minecraft mc,Windship s,SailOrder key){
        return age>12&&s!=null&&s.lakeToken()>0&&mc.player.onGround()&&SailClient.lakeAction(s,mc.player)==key;
    }
    private void order(SailOrder key){
        log("SQUAD_KEY n="+(++keys)+" order="+key+" ship="+hull+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());next();
    }
    private boolean photo(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean ok){
        if(!writing&&!ok)return false;
        writing=!capture.test(mc,shots.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean fleet(Minecraft mc,boolean moving){
        int mask=0;
        for(var s:mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(70),Windship::river)){
            int i=s.wingLane()+1;
            if(i>=4||!s.getUUID().equals(ids[i])||s.lakeUnderWay()!=moving||
                    (moving?s.sail()<.9||s.air.sheet(1)<.27:s.air.sheet(1)>.04))return false;
            mask|=1<<i;
        }
        return mask==15;
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> capture){
        if(step==Step.SAVE){
            if(reload==null)reload=AtlasSmokeFreeMarchSave.atCapeWings(mc,save,scratch,seed);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.APPROACH&&!started);
        if(++age%500==0)log("SQUAD_WAIT step="+step+" tick="+tick+" feet="+p.position());
        check(age<2100,"cape timeout "+step+" at "+tick);
        Windship lead=null;
        for(var s:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(22)))
            if(s.getUUID().equals(hull)&&s.river()&&!s.wing())lead=s;
        switch(step){
            case EDGE->{if(move(mc,X))next();}
            case PIER->{if(photo(mc,capture,walk.face(mc,X+8,70,Z)&&age>18&&lead!=null&&lead.mooring()))next();}
            case BOARD->{if(move(mc,X+3.3))next();}
            case SOLO->{if(ready(mc,lead,SailOrder.CAST))next();}
            case CAST->{
                if(photo(mc,capture,walk.face(mc,p.getX(),69,Z+70)&&crouch>=5&&ready(mc,lead,SailOrder.DRILL)))
                    order(SailOrder.DRILL);
            }
            case APPROACH->{
                boolean view=walk.face(mc,at(FORM).x()-10,70,wing(0,1).z());
                check(tick<FORM,"missed offshore rendezvous");
                if(photo(mc,capture,tick>=337&&view))next();
            }
            case WEST,EAST->{
                boolean west=step==Step.WEST;
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                boolean view=walk.face(mc,p.getX()+(west?-25:21),p.getEyeY()-1,p.getZ()+(west?11:6));
                check(tick<STOP_AT-10,"missed broadside");
                if(photo(mc,capture,view&&tick>=FORM+(west?26:104)&&fleet(mc,true))){
                    log("SQUAD_PHOTO side="+(west?"west":"east")+" tick="+tick+" hulls=4");next();
                }
            }
            case HOLD->{
                check(tick<=STOP_AT+12,"missed pause");
                if(tick>=STOP_AT&&fleet(mc,true)&&ready(mc,lead,SailOrder.HOLD))order(SailOrder.HOLD);
            }
            case STILL,REJOIN->{
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                boolean view=walk.face(mc,p.getX()-26,p.getEyeY()-1,p.getZ()+9);
                if(photo(mc,capture,view&&age>=24&&still>=20&&(step==Step.STILL||rejoined)
                        &&fleet(mc,false)&&ready(mc,lead,SailOrder.RESUME))){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);next();
                }
            }
            case RESUME->{if(ready(mc,lead,SailOrder.RESUME))order(SailOrder.RESUME);}
            case SPLIT->{
                check(tick<TURN,"missed separation");
                if(photo(mc,capture,tick>=STOP&&walk.face(mc,p.getX()-22,70,p.getZ()-18)))next();
            }
            case TURNING->{
                boolean facing=walk.face(mc,p.getX()-35,70,wing(STOP,1).z());
                if(photo(mc,capture,tick>=TURN+140&&facing))next();
            }
            case DOCK->{walk.face(mc,X,67,Z);if(landed&&ready(mc,lead,SailOrder.CAST))next();}
            case RAIL->{if(move(mc,X+2.9))next();}
            case OFF->{if(move(mc,X))next();}
            case LAND->{return photo(mc,capture,dry&&age>18&&walk.face(mc,X+8,70,Z)&&lead!=null&&!lead.aboard(p));}
        }
        return false;
    }
    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var b=VoyageBook.get(l);var t=LakeLaunch.south(l);
        check(step==Step.LAND&&shot==shots.size()&&keys==3&&dry&&resumed&&rejoined&&t.atCape()&&t.idlePacket()
                &&hull.equals(t.ship())&&p.onGround()&&parallel==BREAK-FORM&&l.getGameTime()-start>=LAST&&
                travelled>952&&l.getEntity(hull) instanceof Windship s&&s.mooring()&&!s.aboard(p),"incomplete drill");
        for(var e:l.getAllEntities())if(e instanceof Windship s&&s.river())
            check(!s.wing()&&hull.equals(e.getUUID()),"duplicate packet or abandoned escort");
        for(var id:ids)check(b.find(id)==null,"extra commercial hull");
        log("REGIONAL_CAPE_WINGS_OK ship="+hull+" controls=3 steps="+parallel+" hulls=1 dry=true silver=6 natural=true");
    }
}
