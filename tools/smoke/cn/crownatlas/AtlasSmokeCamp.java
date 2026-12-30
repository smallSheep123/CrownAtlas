package cn.crownatlas;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.EscortLedger.*;

/** Observation only. Track both persistent identities and the three live
 * entity numbers across the fork so a discard/respawn cannot pass. */
final class AtlasSmokeCamp {
    private record Seen(int id,UUID uuid){}
    private volatile List<Seen> early;
    private Set<Seen> distant;
    private boolean partial,near;
    private volatile boolean contact,quiet,photographed;
    private int views,afterViews;
    private boolean cold;

    private static boolean sentry(RoadFighter f,UUID owner,UUID order,int slot){
        return f.isAlive()&&!f.isRemoved()&&f.raider()&&f.slot()==slot&&
                order.equals(f.run())&&owner.equals(f.owner());
    }
    // At the fork the last swordsman stands farther from the traveller than
    // the party's 32 m check. Inspect his own station and all nearby raiders.
    static Set<UUID> picket(ServerPlayer p,Company c){
        var l=p.serverLevel();
        var ids=new HashSet<UUID>();
        check(RoadCamp.state(l)==3,"not a fresh picket");
        for(int i=GUARDS;i<MULE;i++){
            var id=RoadFighter.id(l,c.run,i);
            if(l.getEntity(id)==null)return null;
            var at=RoadWatch.post(i);
            check(l.getEntity(id) instanceof RoadFighter f&&sentry(f,c.owner,c.run,i)&&ids.add(id)&&
                    f.getHealth()==FULL&&f.distanceToSqr(at.x(),at.y(),at.z())<5&&
                    f.getMainHandItem().is(i==BOWMAN?Items.BOW:Items.STONE_SWORD),"wrong sentry "+i);
        }
        var bodies=l.getEntitiesOfClass(RoadFighter.class,new AABB(48,65,-32,138,107,44),RoadFighter::raider);
        check(bodies.size()==ids.size()&&bodies.stream().allMatch(f->ids.contains(f.getUUID())),"duplicate raiders");
        return Set.copyOf(ids);
    }
    // On the unmodified safe walk the same sentries enter a 64 m daytime
    // view one at a time. Compare the server's report with an independent
    // count of real bodies, without sending a synthetic inspection packet.
    private void sampleSight(ServerPlayer p,Company c){
        double x=p.getX();
        boolean far=c.stage==Stage.ROAD&&distant==null&&x>=20.5&&x<25.5;
        boolean middle=c.stage==Stage.ROAD&&!partial&&x>=36&&x<39;
        boolean close=c.stage==Stage.FORK&&!near&&x>=68.3;
        if(!far&&!middle&&!close)return;
        var ids=picket(p,c);
        if(ids==null)return;
        check(SurveyWalk.actorRadius(p)==64,"expected clear daytime sight");
        var level=p.serverLevel();
        var bodies=new HashSet<Seen>();
        int inRange=0,seen=0;
        for(var id:ids){
            var f=(RoadFighter)level.getEntity(id);
            bodies.add(new Seen(f.getId(),id));
            if(p.distanceToSqr(f)>64*64)continue;
            inRange++;
            check(RoadFooting.loaded(level,p.position(),f.position(),0),"incomplete witness ray");
            if(!f.isInvisibleTo(p)&&SurveyMap.known(p,f.getBlockX(),f.getBlockZ())&&p.hasLineOfSight(f))seen++;
        }
        int actual=VoyageBook.get(level).march.scout(p,c.run);
        check(actual==(seen==0?-3:seen),"picket leaked or hid bodies: expected "+seen+" got "+actual+" at "+p.position());
        if(far){
            if(inRange!=0)return;
            distant=Set.copyOf(bodies);
        }else{
            check(bodies.equals(distant),"picket replaced between observations");
            if(middle){
                if(seen==0||inRange==3)return;
                partial=true;
            }else{
                if(seen!=3)return;
                near=true;
            }
        }
        log("PICKET_SIGHT feet="+p.position()+" live="+ids.size()+" inRange="+inRange+" visible="+seen+" reported="+actual);
    }
    void sample(ServerPlayer p,Company c,boolean probeSight){
        if(c==null||!c.active())return;
        var l=p.serverLevel();
        if(probeSight)sampleSight(p,c);
        if(early==null){
            if(c.stage!=Stage.ROAD||p.getX()<36)return;
            var ids=picket(p,c);
            if(ids==null)return;
            early=ids.stream().map(id->new Seen(l.getEntity(id).getId(),id)).toList();
            log("PICKET_EARLY observer="+p.position()+" beforeFork=true live="+early);
        }
        if(c.stage==Stage.FIGHT&&!contact){
            for(var s:early)check(l.getEntity(s.uuid) instanceof RoadFighter f&&f.getId()==s.id&&
                    sentry(f,c.owner,c.run,f.slot())&&c.hp[f.slot()]>0,"ambush replaced an early sentry");
            contact=true;
            log("PICKET_CONTACT sameBodies=true mule="+c.feet[MULE]);
        }
        if(contact&&c.stage==Stage.CLEAR&&!quiet){
            check(RoadCamp.state(l)==0,"cleared road with a live picket");
            var restored=RoadCamp.read(RoadCamp.get(l).save(new net.minecraft.nbt.CompoundTag()));
            check(restored.count()==0,"lost clearance on save");
            quiet=true;
        }
    }
    boolean observe(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo){
        check(early!=null,"no sentries before fork");
        var player=mc.player;
        if(player.getX()<68.3){walk.go(mc,69,2.1,.36);return false;}
        if(!walk.face(mc,96.5,85.95,8.5))return false;
        if(++views<13)return false;
        var fire=RoadCampVisual.FIRE;
        check(RoadCampVisual.burning(),"missing fire at fork "+mc.level.getBlockState(fire.below())+
                " / "+mc.level.getBlockState(fire)+" / "+mc.level.getBlockState(fire.above()));
        int seen=0;
        for(var s:early){
            check(mc.level.getEntity(s.id) instanceof RoadFighter f&&s.uuid.equals(f.getUUID())&&
                    f.isAlive()&&f.raider(),"missing client sentry "+s);
            if(player.hasLineOfSight(mc.level.getEntity(s.id)))seen++;
        }
        var point=Vec3.atCenterOf(fire);
        var sight=mc.level.clip(new ClipContext(player.getEyePosition(),point,ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,player));
        check(seen>0&&sight.getType()==HitResult.Type.MISS,"no visible route warning "+seen+" "+sight);
        if(!photo.test(mc,"rye_watch"))return false;
        log("PICKET_FORK observer="+player.position()+" visible="+seen+" fire=true");
        photographed=true;
        return true;
    }
    boolean afterFight(Minecraft mc,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> photo){
        if(cold)return true;
        if(!walk.face(mc,96.5,85.48,12.5)||++afterViews<22)return false;
        check(!RoadCampVisual.burning(),"fire still burning after a clear");
        for(var s:early)check(mc.level.getEntity(s.id)==null,"sentry still tracked after a clear");
        cold=photo.test(mc,"rye_quiet");
        return cold;
    }
    void verify(ServerPlayer p,boolean woods,UUID order,boolean probeSight){
        var l=p.serverLevel();
        if(probeSight)check(distant!=null&&partial&&near,"missing far, partial or near observation");
        check(photographed&&contact==!woods&&quiet==!woods&&RoadCamp.state(l)==(woods?3:0),
                "wrong picket result");
        for(var s:early){
            var actor=l.getEntity(s.uuid);
            if(woods)check(actor instanceof RoadFighter f&&s.id==f.getId()&&f.getHealth()==FULL&&
                    sentry(f,p.getUUID(),order,f.slot())&&f.arrowsSpent()==0,"detour disturbed sentry");
            else check(actor==null,"cleared sentry still present");
        }
        log("PICKET_RESULT woods="+woods+" remaining="+RoadCamp.state(l)+" quiet="+quiet);
    }
    // A closed contract owns no guards. A live raider left in the world
    // must be the specific survivor recorded by the separate camp save.
    static boolean released(ServerLevel level,UUID owner,UUID order){
        if(order==null||level.getEntity(RoadMule.id(level,order))!=null)return false;
        for(int i=0;i<MULE;i++){
            var actor=level.getEntity(RoadFighter.id(level,order,i));
            if(actor==null)continue;
            if(i<GUARDS||!(actor instanceof RoadFighter f)||!sentry(f,owner,order,i)||
                    RoadCamp.state(level)<=0||RoadCamp.get(level).hp(i)!=f.getHealth())return false;
        }
        return true;
    }
    static void survivors(ServerPlayer player,UUID order){
        var l=player.serverLevel();
        var camp=RoadCamp.get(l);
        var left=l.getEntitiesOfClass(RoadFighter.class,player.getBoundingBox().inflate(48),
                f->f.raider()&&f.isAlive());
        check(camp.count()>0&&left.size()==camp.count(),"retreat dismissed or duplicated a surviving raider");
        for(var f:left)check(sentry(f,player.getUUID(),order,f.slot())&&
                f.getUUID().equals(RoadFighter.id(l,order,f.slot()))&&camp.hp(f.slot())==f.getHealth()&&
                (f.slot()!=BOWMAN||f.arrowsSpent()==camp.arrows()),"retreat changed a survivor "+f.slot());
        log("PICKET_RETREAT run="+order+" left="+left.size()+" arrowsSpent="+camp.arrows());
    }
    static boolean unsigned(ServerPlayer p,Company c){
        if(c==null||c.active()||c.last!=Result.DELIVERED||p.getX()<94||p.getX()>98)return false;
        var l=p.serverLevel();
        var bodies=l.getEntitiesOfClass(RoadFighter.class,p.getBoundingBox().inflate(42),
                f->f.raider()&&f.isAlive());
        check(c.run==null&&p.getZ()<-15&&RoadCamp.state(l)==3&&bodies.size()==3&&
                AtlasSmokeRyeMail.wearing(p,true),"unsafe unsigned woodland passage");
        var group=bodies.get(0).run();
        int slots=0;
        for(var f:bodies){
            check(sentry(f,p.getUUID(),group,f.slot())&&f.getHealth()==FULL&&f.arrowsSpent()==0,
                    "free passage disturbed live picket");
            slots|=1<<f.slot();
        }
        check(slots==0b111000,"wrong roles during free passage");
        log("PICKET_FREE observer="+p.position()+" contract=false remaining=3 arrowsSpent=0");
        return true;
    }
}
