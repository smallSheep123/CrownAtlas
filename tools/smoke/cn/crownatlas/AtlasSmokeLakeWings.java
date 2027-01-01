package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.LakeConvoy.*;
import static java.lang.Math.*;

/** Extra witnesses for the Shift+B voyage. Never spawns a hull, alters a
 * course, moves a rider or retains a world/entity reference across login. */
final class AtlasSmokeLakeWings {
    private final UUID[] ids=new UUID[4];
    private final Vec3[] atRest=new Vec3[4];
    private volatile int crouch,paused;
    private volatile boolean rejoined,portPhoto,starboardPhoto;
    private int waitForDecks,moving;
    private double startX,parallel;
    private CameraType camera;
    private boolean hidden;
    private int fov,steady;

    boolean crouched(Minecraft mc){
        return crouch>=5&&mc.options.keyShift.isDown()&&mc.player.isShiftKeyDown();
    }
    boolean still(){return paused>=20;}
    boolean rejoined(){return rejoined;}

    void sample(ServerPlayer p,VoyageBook book,LakeLaunch trip,Windship lead,int prior,boolean loaded){
        int n=trip.tick();
        if(!trip.convoy()){
            check(n==0&&trip.docked()&&ids[0]==null,"formation not selected");
            crouch=lead.aboard(p)&&p.isShiftKeyDown()?crouch+1:0;
            return;
        }
        if(ids[0]==null){
            check(n<=1&&crouch>=5&&p.isShiftKeyDown(),"departure without held Shift");
            ids[0]=trip.ship();
            for(int k=1;k<4;k++)ids[k]=LakeWings.identity(ids[0],k-1);
            check(Arrays.stream(ids).distinct().count()==4,"duplicate convoy UUID");
            log("WINGS_SHIFT server=true ticks="+crouch+" ids="+Arrays.toString(ids));
        }
        check(ids[0].equals(trip.ship())&&book.onFoot(p.getUUID())==0,"unexpected cargo or captain");
        for(var id:ids)check(book.find(id)==null,"trade vessel hijacked "+id);
        if(n<FORM||n>BREAK)return;
        var level=p.serverLevel();
        boolean sailing=trip.sailing();
        int count=level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(46),w->w.lake()&&!w.span()).size();
        // During login chunks two lanes away may start ticking after the lead.
        // No resume is possible until every real collision deck is back.
        if(count<4&&loaded&&!rejoined&&!sailing&&++waitForDecks<80)return;
        check(count==4,"expected four physical hulls at "+n+", found "+count);
        for(int k=0;k<4;k++){
            var entity=level.getEntity(ids[k]);
            check(entity instanceof Windship,"missing convoy member "+ids[k]);
            var actor=(Windship)entity;
            var pose=k==0?at(n):wing(n,k-1);
            check(actor.lake()&&!actor.span()&&actor.wing()==(k>0)&&actor.wingLane()==k-1&&!actor.shouldBeSaved()&&
                    !actor.isRemoved()&&abs(Mth.wrapDegrees(actor.getYRot()+90))<.01&&
                    actor.position().distanceToSqr(pose.x(),LakeCourse.DECK_Y,pose.z())<1e-6&&
                    abs(actor.getX()-lead.getX())<.001&&actor.lakeUnderWay()==sailing&&
                    (sailing?actor.sail()>.96f&&actor.sail()<=1:actor.sail()==0),"formation drift or sail "+k+" at "+n);
            var deck=actor.getParts()[DeckFloor.RADIUS];
            check(deck.canBeCollidedWith()&&abs(deck.getBoundingBox().maxY-LakeCourse.DECK_Y)<.001&&
                    deck.getBoundingBox().contains(actor.getX(),LakeCourse.DECK_Y-1,actor.getZ()),"missing deck "+k);
            // All are broadside on this leg, so both other extents are world-aligned.
            var body=new PassageClearance.Footprint(actor.frame());
            for(int j=0;j<k;j++){
                var other=level.getEntity(ids[j]);
                check(!body.overlaps(other.getX(),other.getZ(),12.5,4.5,false)&&
                        !body.overlaps(other.getX(),other.getZ(),8,7.25,true),"collision "+k+"/"+j+" at "+n);
            }
            if(!sailing){
                if(atRest[k]==null)atRest[k]=actor.position();
                check(atRest[k].distanceToSqr(actor.position())<1e-8,"anchor drift "+k);
            }
        }
        if(!sailing){
            if(paused++==0)log("WINGS_STOP tick="+n+" hulls=4 feet="+Arrays.toString(atRest));
            if(loaded&&!rejoined){
                check(still(),"short anchor");
                log("WINGS_REJOIN tick="+n+" hulls=4 feet="+Arrays.toString(atRest));
                rejoined=true;
            }
        }
        if(n==prior)return;
        if(n==FORM){
            startX=lead.getX();
            log("WINGS_FORM tick="+n+" hulls=4 sails=4 x="+startX);
        }else if(n==BREAK){
            parallel=lead.getX()-startX;
            check(rejoined&&moving==BREAK-FORM&&parallel>=100,"short formation "+parallel);
            log("WINGS_BREAK tick="+n+" hulls=4 metres="+parallel+" steps="+moving);
        }
        moving++;
    }

    boolean anchorView(Minecraft mc,AtlasSmokeTrailWalk walk){
        var p=mc.player;
        return walk.face(mc,p.getX()+6,71,p.getZ()-20);
    }
    boolean pose(Minecraft mc,AtlasSmokeTrailWalk walk,Windship boat,int tick,boolean port){
        if(tick<FORM+24||boat==null)return false;
        check(tick<BREAK,"missed escort photo");
        if(camera==null){
            camera=mc.options.getCameraType();
            hidden=mc.options.hideGui;
            fov=mc.options.fov().get();
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            mc.options.hideGui=true;
            mc.options.fov().set(port?91:96);
        }
        var p=mc.player;
        boolean facing=walk.face(mc,p.getX()+(port?8:-6),p.getEyeY()-(port?1.8:3),p.getZ()+(port?-24:19));
        var visible=mc.level.getEntitiesOfClass(Windship.class,p.getBoundingBox().inflate(46),w->w.lake()&&!w.span());
        boolean sailing=visible.size()==4&&visible.stream().allMatch(s->s.lakeUnderWay()&&s.sail()>.96f&&s.air.sheet(1)>.74f);
        steady=facing&&sailing?steady+1:0;
        return steady>=15;
    }
    void restore(Minecraft mc,boolean port,int tick){
        check(camera!=null&&mc.options.hideGui&&mc.options.getCameraType()==CameraType.THIRD_PERSON_BACK&&
                tick>=FORM&&tick<BREAK,"unclean escort screenshot");
        log("WINGS_PHOTO side="+(port?"port":"starboard")+" hud=false sails=4 tick="+tick);
        mc.options.setCameraType(camera);
        mc.options.hideGui=hidden;
        mc.options.fov().set(fov);
        camera=null;steady=0;
        if(port)portPhoto=true;else starboardPhoto=true;
    }

    void verify(ServerPlayer p,long cash,double travelled){
        var level=p.serverLevel();
        var trip=LakeLaunch.get(level);
        check(trip.convoy()&&trip.tick()==LAST&&still()&&rejoined&&parallel>=100&&moving==BREAK-FORM+1&&
                portPhoto&&starboardPhoto&&VoyageBook.get(level).onFoot(p.getUUID())==0,"incomplete formation");
        for(var actor:level.getAllEntities())
            check(!(actor instanceof Windship ship&&ship.wing()),"stray escort at harbour");
        for(var id:ids)check(VoyageBook.get(level).find(id)==null,"convoy entered trade book");
        log("REGIONAL_LAKE_WINGS_OK keys=3 lights=2 rejoined=true dry=true hulls=1 silver="+cash+
                " parallel="+parallel+" metres="+travelled+" trade=false saved=4 feet="+p.position());
    }
}
