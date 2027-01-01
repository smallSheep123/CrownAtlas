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
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.SouthConvoy.*;
import static java.lang.Math.*;

/** New South Bay world. Only ordinary foot controls, Shift+B and B. Server
 * positions are sampled after the real four-deck move, never interpolated
 * client positions. Nothing is spawned or loaded by these checks. */
final class AtlasSmokeSouthWings implements AtlasSmokeRegional {
    private enum Step { ARM,EDGE,VIEW,BOARD,CAST,LIGHTS,WEST,EAST,APPROACH,HOLD,
        ANCHOR,SAVE,REJOIN,RESUME,LEAVE,DOCK,RAIL,OFF,LAND }
    private static final int ARCH=SouthCourse.bridge(false);
    private final List<String> shots=List.of("pier","shift","lights","west","east","approach","hold",
            "rejoin","leave","land").stream().map(s->"regional_flotilla_"+s).toList();
    private final AtlasSmokeTrailWalk walk=new AtlasSmokeTrailWalk(false);
    private final Path save;
    private final String scratch;
    private final long seed,start;
    private final UUID owner;
    private final UUID[] ids=new UUID[1+count()];
    private final Vec3[] last=new Vec3[ids.length];
    private final double[] metres=new double[ids.length];
    private final int[] centres=new int[ids.length];
    private volatile Step step=Step.ARM;
    private volatile UUID hull;
    private volatile int keys,crouch,tick,paused,overlap;
    private volatile boolean started,stopped,restored,resumed,landed,dry;
    private AtlasSmokeFreeMarchSave reload;
    private int waitDecks,held,parallel,before,after,age,shot,stable;
    private double walked,travelled;
    private Vec3 previous,anchor;
    private boolean lights,writing;

    AtlasSmokeSouthWings(ServerPlayer p,Path save,String scratch,long seed){
        this.save=save;this.scratch=scratch;this.seed=seed;
        owner=p.getUUID();previous=p.position();start=p.serverLevel().getGameTime();
        check(ids.length==4&&FirstStop.SOUTHBAY.feet().equals(p.blockPosition())&&
                p.getPersistentData().getBoolean(FirstStop.SOUTHBAY.seen())&&
                VoyageBook.get(p.serverLevel()).coins(owner)==6,"not a fresh South Bay passenger");
    }
    @Override public List<String> frames(){return shots;}

    // The arch is skew to the river. Record each actual centre crossing and
    // also require a moment with real bridge blocks over all four decks.
    private static int deck(ServerLevel l,ShipFrame f,double v){
        int x=(int)floor(f.wx(0,v)),z=(int)floor(f.wz(0,v));
        if(l.getChunkSource().getChunkNow(x>>4,z>>4)==null)return -1;
        var c=Atlas.at(x,z);
        if(!c.span()||!c.road())return -1;
        for(int y=87;y<=c.y()+1;y++){
            var at=new BlockPos(x,y,z);
            if(!l.getBlockState(at).getCollisionShape(l,at).isEmpty())return y;
        }
        return -1;
    }
    private boolean arch(ServerLevel l,Windship actor,int k,int n,boolean moving){
        var frame=actor.frame();
        int y=deck(l,frame,0);
        if(y>=0&&centres[k]==0&&moving){
            check(PassageClearance.physical(l,frame)==PassageClearance.Status.CLEAR,"blocked arch "+k);
            centres[k]=n;
            log("FLOTILLA_SPAN hull="+k+" id="+ids[k]+" tick="+n+" deck="+y);
        }
        if(y>=0)return true;
        for(int i=1;i<=8;i++)if(deck(l,frame,i)>=0||deck(l,frame,-i)>=0)return true;
        return false;
    }
    private void formation(ServerPlayer p,LakeLaunch trip,int n){
        // Both speed ramps must use the same actors and clock as the lead.
        if(n<FORM-RAMP||n>BREAK+RAMP)return;
        var l=p.serverLevel();
        boolean load=reload!=null&&reload.done();
        boolean sailing=trip.sailing(),moving=sailing&&n>tick;
        int found=l.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(66),w->w.lake()&&!w.span()).size();
        if(found<ids.length&&load&&!restored&&!sailing&&++waitDecks<=80)return;
        check(found==ids.length,"fleet size "+found+" at "+n);
        boolean beneath=abs(n-ARCH)<=24&&(moving||!stopped||load&&!restored);
        int under=0;
        for(int k=0;k<ids.length;k++){
            var e=l.getEntity(ids[k]);
            check(e instanceof Windship,"missing vessel "+k+" tick "+n);
            var s=(Windship)e;
            var pose=k==0?SouthCourse.at(false,n):wing(n,k-1);
            double speed=sailing?pose.speed():0;
            check(s.river()&&s.wingLane()==k-1&&!s.isRemoved()&&!s.shouldBeSaved()&&!s.mooring()&&
                    abs(Mth.wrapDegrees(s.getYRot()-pose.yaw()))<.01&&
                    s.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6&&
                    s.lakeUnderWay()==(speed>0)&&abs(s.sail()-speed/LakeCourse.CRUISE_SPEED)<1e-5,
                    "wrong vessel, heading, speed or position "+k+" tick "+n+" at "+s.position());
            var floor=s.getParts()[DeckFloor.RADIUS];
            check(floor.canBeCollidedWith()&&abs(floor.getBoundingBox().maxY-LakeCourse.DECK_Y)<.001&&
                    floor.getBoundingBox().contains(s.getX(),LakeCourse.DECK_Y-1,s.getZ()),"missing physical floor "+k);
            if(last[k]!=null){
                double distance=s.position().distanceTo(last[k]);
                check(distance<=(moving?LakeCourse.CRUISE_SPEED+.003:1e-5),"deck jumped at "+n+" lane "+k);
                if(n>FORM&&n<=BREAK&&moving){
                    check(abs(distance-speed)<.003,"motion not simultaneous at "+n+" lane "+k);
                    metres[k]+=distance;
                }
            }
            last[k]=s.position();
            if(beneath&&arch(l,s,k,n,moving))under++;
        }
        if(!sailing){
            check(keys>=2&&trip.state()==LakeLaunch.State.STOPPED&&n>=ARCH&&n<=ARCH+10&&!resumed,
                    "unexpected stop outside the bridge "+n);
            if(!stopped){
                check(under==ids.length&&before>0,"not under the actual bridge at anchor");
                held=n;anchor=p.position();
                log("FLOTILLA_ANCHOR tick="+held+" hulls=4 under=4 feet="+anchor);
                stopped=true;
            }
            check(held==n&&abs(anchor.y-p.getY())<.01,"deck or ship moved under anchor");
            // DeckMotion gives continuous sailing a two-tick forecast. At
            // HOLD it eases this out at .12 m per client tick. The hull must
            // already be fixed, the residual must be along its keel only and
            // by the ninth sample the original footprint has to be restored.
            var bow=SouthCourse.at(false,n);
            var frame=ShipFrame.of(bow.x(),bow.z(),bow.yaw());
            double du=frame.u(p.getX(),p.getZ())-frame.u(anchor.x,anchor.z);
            double dv=frame.v(p.getX(),p.getZ())-frame.v(anchor.x,anchor.z);
            if(paused<=10)log("DECK_HOLD tick="+held+" sample="+paused+" side="+du+" ahead="+dv);
            check(abs(du)<.04&&abs(dv)<=2*LakeCourse.CRUISE_SPEED+.01&&
                    (paused<8||anchor.distanceToSqr(p.position())<.04),"passenger drift after "+paused+
                    " ticks, side="+du+" ahead="+dv);
            paused++;
            if(load&&!restored){
                check(paused>20&&under==ids.length,"lost a hull at login");
                log("FLOTILLA_REJOIN tick="+held+" hulls=4 under=4 feet="+p.position());
                restored=true;
            }
            return;
        }
        if(stopped&&!resumed){
            check(restored&&keys==3&&n<=held+1,"unrequested restart");
            log("FLOTILLA_RESUME tick="+n+" hulls=4");
            resumed=true;
        }
        if(!moving)return;
        if(n==FORM)log("FLOTILLA_FORM tick="+n+" hulls=4");
        if(n>FORM&&n<=BREAK)parallel++;
        if(under==ids.length){
            overlap++;
            if(resumed)after++;else before++;
        }
        if(n==BREAK){
            double shortest=Arrays.stream(metres).min().orElseThrow();
            check(parallel==BREAK-FORM&&shortest>=100&&before>0&&after>0&&
                    Arrays.stream(centres).allMatch(t->t>0),"incomplete four-ship crossing");
            log("FLOTILLA_BREAK tick="+n+" steps="+parallel+" metres="+shortest+" before="+before+" after="+after);
        }
    }
    @Override public void sample(ServerPlayer p){
        var phase=step;
        if(p.isRemoved()||phase==Step.SAVE)return;
        var l=p.serverLevel();var book=VoyageBook.get(l);
        double stride=p.position().subtract(previous).horizontalDistance();
        check(l.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)&&l.getDayTime()==l.getGameTime()&&
                owner.equals(p.getUUID())&&p.isAlive()&&!p.getAbilities().mayfly&&!p.isPassenger()&&
                !p.isInWall()&&!p.isInWaterOrBubble()&&p.gameMode.getGameModeForPlayer()==GameType.SURVIVAL&&
                !book.locked()&&book.coins(owner)==6&&book.onFoot(owner)==0&&book.contract(owner)==null&&
                p.getInventory().isEmpty()&&stride<(started&&!landed?2.5:1.4)&&abs(previous.y-p.getY())<1.5,
                "unexpected river passenger, clock or cargo "+previous+" -> "+p.position());
        if(!started||landed)walked+=stride;
        previous=p.position();
        if(phase==Step.ARM||phase==Step.EDGE)return;
        var trip=LakeLaunch.south(l);
        check(!trip.locked()&&trip.river()&&!trip.upstream(),"not the outbound southern service");
        var actor=l.getEntity(trip.ship());
        if(hull==null){
            if(actor==null&&phase==Step.VIEW)return;
            check(trip.docked()&&!trip.convoy()&&trip.tick()==0&&!trip.atVineyard()&&walked>14&&
                    p.position().distanceToSqr(6556.5,66,2316.5)<.6&&AtlasSmokeSouthPacket.bay(l),"missed pier");
            ids[0]=trip.ship();
            for(int i=1;i<ids.length;i++)ids[i]=LakeWings.identity(ids[0],i-1);
            check(Arrays.stream(ids).distinct().count()==4,"repeated convoy UUID");
            hull=ids[0];
            log("FLOTILLA_PIER ids="+String.join(",",Arrays.stream(ids).map(UUID::toString).toList())+" walked="+walked);
        }
        check(hull.equals(trip.ship())&&actor instanceof Windship s&&s.river()&&!s.wing()&&!s.shouldBeSaved(),
                "lost the passenger vessel");
        var lead=(Windship)actor;
        int n=trip.tick();
        var pose=SouthCourse.at(false,n);
        check(n>=tick&&n-tick<=1&&lead.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6&&
                lead.mooring()==trip.docked()&&lead.lakeUnderWay()==trip.sailing(),"course discontinuity "+n);
        if(!started){
            if(trip.docked()){
                check(!trip.convoy()&&n==0,"departure changed without input");
                crouch=lead.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
                return;
            }
            check(keys==1&&trip.sailing()&&trip.convoy()&&p.isShiftKeyDown()&&crouch>=5,"Shift+B not seen on deck");
            log("FLOTILLA_CAST ship="+hull+" crouch="+crouch+" silver=6");
            started=true;
        }
        if(!landed)check(lead.aboard(p),"passenger left moving deck at "+n);
        if(!trip.docked())check(trip.convoy()&&trip.owns(owner),"lost passenger or formation");
        formation(p,trip,n);
        if(n>tick){
            var prev=SouthCourse.at(false,tick);
            double d=hypot(pose.x()-prev.x(),pose.z()-prev.z());
            check(d<=LakeCourse.CRUISE_SPEED+.003,"short-circuited the crossing");
            travelled+=d;
            if(AtlasSmokeSouthWay.passing(prev,pose)){
                check(!lights&&AtlasSmokeSouthPacket.lights(l),"missing real channel lights");
                lights=true;log("FLOTILLA_LIGHTS tick="+n);
            }
            tick=n;
        }
        if(!landed&&trip.docked()){
            check(lights&&resumed&&!trip.convoy()&&trip.atVineyard()&&n==SouthCourse.last(false)&&
                    trip.visitor()==null&&trip.save(new CompoundTag()).getInt("v")==3&&SouthLanding.ready(l),
                    "did not return to single service at Vineyard");
            log("FLOTILLA_BERTH ship="+hull+" tick="+n+" v=3 metres="+travelled);
            landed=true;
        }
        if(phase==Step.LAND&&!lead.aboard(p)&&p.onGround()&&p.position().distanceToSqr(5706.5,66,2754.5)<.7)
            dry=true;
    }

    private void next(){age=stable=0;step=Step.values()[step.ordinal()+1];}
    private boolean go(Minecraft mc,double x,double z){
        boolean reached=walk.go(mc,x,z,.29);var p=mc.player;
        if(mc.options.keyUp.isDown()&&p.onGround()&&
                (p.horizontalCollision||step==Step.BOARD&&p.getY()<LakeCourse.DECK_Y-.5))
            mc.options.keyJump.setDown(true);
        return reached&&p.onGround();
    }
    private boolean ready(Minecraft mc,Windship boat,SailOrder action){
        return age>12&&boat!=null&&mc.player.onGround()&&SailClient.lakeAction(boat,mc.player)==action;
    }
    private void order(Minecraft mc,Windship boat,SailOrder action){
        check(ready(mc,boat,action)&&boat.lakeToken()>0&&hull.equals(boat.getUUID()),"lost the deck command");
        log("FLOTILLA_KEY n="+(++keys)+" order="+action+" ship="+hull+" tick="+tick);
        KeyMapping.click(SailClient.Keys.BOARD.getKey());
        next();
    }
    private boolean snap(Minecraft mc,BiPredicate<Minecraft,String> photo,boolean ready){
        if(!writing&&!ready)return false;
        writing=!photo.test(mc,shots.get(shot));
        if(!writing)shot++;
        return !writing;
    }
    private boolean complete(Minecraft mc,boolean sail){
        var hulls=mc.level.getEntitiesOfClass(Windship.class,mc.player.getBoundingBox().inflate(66),w->w.lake()&&!w.span());
        if(hulls.size()!=ids.length)return false;
        int mask=0;
        for(var s:hulls){
            int i=s.wingLane()+1;
            if(i<0||i>=ids.length||!s.getUUID().equals(ids[i])||s.lakeUnderWay()!=sail||
                    (sail?s.sail()<.25f||s.air.sheet(1)<.27f:s.sail()!=0||s.air.sheet(1)>.04f))return false;
            mask|=1<<i;
        }
        return mask==(1<<ids.length)-1;
    }
    private void broadside(Minecraft mc,BiPredicate<Minecraft,String> capture,boolean west){
        int n=tick;
        check(n<ARCH-72,"missed broadside "+step);
        if(n<FORM+(west?18:82))return;
        var p=mc.player;
        boolean facing=walk.face(mc,p.getX()+(west?-25:21),p.getEyeY()-1,p.getZ()+(west?13:6));
        stable=facing&&complete(mc,true)?stable+1:0;
        if(snap(mc,capture,stable>=10)){
            log("FLOTILLA_PHOTO side="+(west?"west":"east")+" hulls=4 moving=true tick="+n);
            next();
        }
    }
    @Override public boolean drive(Minecraft mc,BiPredicate<Minecraft,String> photo){
        if(step==Step.SAVE){
            if(reload==null)reload=new AtlasSmokeFreeMarchSave(mc,save,scratch,seed,AtlasSmokeFreeMarchSave.Stop.SOUTH_WINGS);
            if(reload.rejoin(mc))next();
            return false;
        }
        var p=mc.player;
        if(p==null||mc.level==null||mc.getOverlay()!=null)return false;
        walk.stop(mc);mc.options.keyJump.setDown(false);
        mc.options.keyShift.setDown(step==Step.CAST||step==Step.LIGHTS&&!started);
        if(++age%500==0)log("FLOTILLA_WAIT step="+step+" tick="+tick+" feet="+p.position());
        check(age<(step==Step.WEST?5000:1100),"convoy timeout "+step+" at "+tick);
        Windship boat=null;
        if(hull!=null)for(var s:mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(22)))
            if(s.getUUID().equals(hull)&&s.river()&&!s.wing())boat=s;
        switch(step){
            case ARM->{if(go(mc,6553.5,2316.5))next();}
            case EDGE->{if(go(mc,6556.5,2316.5))next();}
            case VIEW->{
                boolean view=walk.face(mc,6564,69,2316.5);
                if(snap(mc,photo,view&&boat!=null&&boat.mooring()&&age>18))next();
            }
            case BOARD->{if(go(mc,6559.8,2316.5))next();}
            case CAST->{
                boolean view=walk.face(mc,6580.5,67,2257.5);
                if(snap(mc,photo,view&&crouch>=5&&p.isShiftKeyDown()&&ready(mc,boat,SailOrder.DRILL)))
                    order(mc,boat,SailOrder.DRILL);
            }
            case LIGHTS->{
                boolean view=walk.face(mc,6580.5,67,2257.5);
                if(snap(mc,photo,started&&view&&boat!=null&&abs(boat.getZ()-2257.5)<43&&
                        AtlasSmokeSouthPacket.lights(mc.level)))next();
            }
            case WEST->{
                if(tick<FORM+18){
                    var ahead=SouthCourse.at(false,min(SouthCourse.last(false),tick+125));
                    walk.face(mc,ahead.x(),67,ahead.z());
                }else{
                    mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                    broadside(mc,photo,true);
                }
            }
            case EAST->broadside(mc,photo,false);
            case APPROACH->{
                int n=tick;
                check(n<ARCH-12,"missed the moving arch approach");
                boolean view=walk.face(mc,5710,80,2638);
                if(snap(mc,photo,n>=ARCH-78&&view&&complete(mc,true))){
                    log("FLOTILLA_PHOTO side=arch hulls=4 moving=true tick="+n);
                    next();
                }
            }
            case HOLD->{
                walk.face(mc,5700,80,2640);
                check(tick<=ARCH+8,"missed bridge centre");
                if(tick>=ARCH&&overlap>0&&complete(mc,true)&&ready(mc,boat,SailOrder.HOLD))
                    order(mc,boat,SailOrder.HOLD);
            }
            case ANCHOR,REJOIN->{
                // Recreate the same broadside after login, once all four
                // client rigs have physically finished reefing.
                mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
                boolean view=walk.face(mc,5700,80,2640);
                if(snap(mc,photo,age>=21&&view&&stopped&&paused>=20&&(step==Step.ANCHOR||restored)&&
                        complete(mc,false)&&ready(mc,boat,SailOrder.RESUME))){
                    mc.options.setCameraType(CameraType.FIRST_PERSON);
                    next();
                }
            }
            case RESUME->{if(ready(mc,boat,SailOrder.RESUME))order(mc,boat,SailOrder.RESUME);}
            case LEAVE->{
                check(tick<BREAK+68,"missed departure from the arch");
                boolean view=walk.face(mc,p.getX()+20,p.getEyeY()+4,p.getZ()-13);
                if(snap(mc,photo,resumed&&tick>=BREAK&&view&&complete(mc,true))){
                    log("FLOTILLA_PHOTO side=leave hulls=4 moving=true tick="+tick);
                    next();
                }
            }
            case DOCK->{
                walk.face(mc,5706.5,67,2754.5);
                if(landed&&ready(mc,boat,SailOrder.CAST))next();
            }
            case RAIL->{if(go(mc,5709.8,2754.5))next();}
            case OFF->{if(go(mc,5706.5,2754.5))next();}
            case LAND->{
                boolean view=walk.face(mc,5714,70,2754.5);
                return snap(mc,photo,dry&&view&&age>18&&boat!=null&&boat.mooring()&&!boat.aboard(p));
            }
        }
        return false;
    }

    @Override public void verify(ServerPlayer p){
        var l=p.serverLevel();var trip=LakeLaunch.south(l);var b=VoyageBook.get(l);
        check(step==Step.LAND&&shot==shots.size()&&keys==3&&lights&&restored&&resumed&&reload.done()&&
                before>0&&after>0&&parallel==BREAK-FORM&&landed&&dry&&hull.equals(trip.ship())&&
                l.getEntity(hull) instanceof Windship ship&&ship.mooring()&&!ship.aboard(p)&&
                trip.atVineyard()&&!trip.convoy()&&!trip.upstream()&&trip.tick()==SouthCourse.last(false)&&
                b.coins(owner)==6&&p.onGround()&&p.position().distanceToSqr(5706.5,66,2754.5)<.7&&
                l.getDayTime()==l.getGameTime()&&l.getGameTime()-start>=trip.tick()&&travelled>1650,
                "missing dry landing, rejoin, ledger or bridge crossing");
        for(var e:l.getAllEntities())if(e instanceof Windship s&&s.river())
            check(!s.wing()&&hull.equals(s.getUUID()),"left an escort or duplicate at the landing");
        for(var id:ids)check(b.find(id)==null,"passenger hull recorded as trade cargo");
        log("REGIONAL_FLOTILLA_OK ship="+hull+" keys=3 centres=4 sameDeck=true dry=true hulls=1 silver=6 natural=true");
    }
}
