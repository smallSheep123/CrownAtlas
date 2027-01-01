package cn.crownatlas;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortTrail.*;
import static cn.crownatlas.EscortWire.*;
import static java.lang.Math.*;

/** Per-level materialisations. There are no chunk tickets or saved mobs.
 * A freight run moves only with its owner. An offline owner keeps exactly
 * the last crew, health, position and fork, with no inferred progress. */
final class EscortMarch {
    private final GreyHunter hunter=new GreyHunter();
    static final String FARM="rye/merchant",INN="rye/keeper";
    static boolean named(String id){return FARM.equals(id)||INN.equals(id);}
    static Place place(Wayfarer w){
        return switch(w.identity()){case FARM->Place.FARM;case INN->Place.SHELTER;default->Place.FIELD;};
    }
    // The lead target and the arrival test must use the same stop. A loaded
    // animal just beyond the trigger walks back instead of waiting ahead.
    static double legEnd(Stage stage,Path path){
        return switch(stage){
            case ROAD->path.fork();
            case DIRECT->path.fork()+12;
            case WOODS->path.merge();
            default->path.length();
        };
    }
    static Point lead(Stage stage,Path path,double metres){
        return path.at(min(legEnd(stage,path),metres+1.65));
    }
    // Loaded escorts and an empty grain train meet under the same low
    // eave. The public mule cannot change lanes on the final bend. Give
    // it the road, then pass the trailing drover on the open south verge.
    // These are steering targets only. decide() still measures real feet.
    static Vec3 passing(Stage stage,Path path,double metres,Vec3 feet,Vec3 empty){
        if(stage!=Stage.CLEAR||path.length()-metres>6.6||feet.x>=135.8||
                empty==null||empty.x<130.4||empty.x>136||abs(empty.z)>.85||abs(feet.y-empty.y)>1)
            return null;
        return empty.x>132.4?new Vec3(132.1,84,2.65):new Vec3(136.35,84,2.65);
    }
    // A hit can leave a saved fighter above the road. In the original
    // column only, accept the dry, unobstructed floor found by footing().
    // This never lifts a body or changes the eight sidestep attempts.
    static Vec3 landing(Vec3 saved,Vec3 floor){
        if(floor==null||saved.x!=floor.x||saved.z!=floor.z)return saved;
        double drop=saved.y-floor.y;
        return drop>.601&&drop<=1.1?floor:saved;
    }
    private static Vec3 point(Point p){return new Vec3(p.x(),p.y(),p.z());}
    private static Vec3 pos(Spot p){return new Vec3(p.x(),p.y(),p.z());}
    private final Map<UUID,Line> live=new HashMap<>();
    private final RoadWatch watch=new RoadWatch();
    final FieldSigns signs=new FieldSigns(MULE-GUARDS);
    private boolean passedEast;
    void ringAlarm(long now){passedEast=true;watch.ring(now);}
    int scout(ServerPlayer p,UUID contract){return watch.scout(p,contract);}
    UUID pressure(ServerPlayer p,RoadFighter contact,boolean opening){
        return watch.pressure(p,contact,opening);
    }
    final FreeMarch free=new FreeMarch();
    private Wayfarer farmer,keeper;
    private static Wayfarer post(ServerLevel l,String id,Point at,Wayfarer w){
        ServerPlayer nearest=null;
        double distance=52*52;
        for(var p:NearbyPlayers.around(l,at.x(),at.z())){
            if(p.isSpectator()||!p.isAlive())continue;
            double d=p.distanceToSqr(at.x(),at.y(),at.z());
            if(d<distance){nearest=p;distance=d;}
        }
        if(nearest==null||!l.isPositionEntityTicking(BlockPos.containing(at.x(),at.y(),at.z()))){
            if(w!=null&&!w.isRemoved())w.discard();
            return null;
        }
        if(w==null||!w.isAlive()||w.isRemoved()){
            if(l.getEntity(Wayfarer.stableId(l,id)) instanceof Wayfarer existing)return existing;
            var foot=StreetLifeGround.footing(l,at.x(),at.y(),at.z());
            if(foot==null)return null;
            w=Wayfarer.create(l,id.equals(FARM)?Wayfarer.Role.PORTER:Wayfarer.Role.HERB,id);
            w.setInvulnerable(true);
            w.moveTo(foot.x,foot.y,foot.z,at.yaw(),0);
            w.setYBodyRot(at.yaw());w.setYHeadRot(at.yaw());
            w.setActivity(Wayfarer.Activity.WORK);
            w.setCustomNameVisible(true);
            if(!l.noCollision(w,w.getBoundingBox())||!l.addFreshEntity(w))return null;
        }
        CounterShift.attend(w,nearest,at.x(),at.y(),at.z(),at.yaw(),-1,-1);
        return w;
    }
    // An approach hint only on the west side, before the first possible
    // contact. Never reveal a missing, hidden or fighting picket by text.
    private void quietApproach(ServerPlayer p,VoyageBook book,long now){
        if(passedEast||p==null)return;
        double x=p.getX(),z=p.getZ();
        if(x>=84&&x<=120&&abs(z)<32){passedEast=true;return;}
        if(x<65||x>81||z< -3||z>6||now%5!=0||!RoadWatch.settled(p.tickCount,now,0)||
                !p.isAlive()||p.isSpectator()||p.isCreative()||!p.onGround()||p.isUsingItem()||
                p.isPassenger()||p.isSprinting()||p.swinging||p.isSleeping()||p.isFallFlying()||
                p.getAbilities().flying||p.isInWaterOrBubble()||p.isInLava()||p.containerMenu!=p.inventoryMenu)return;
        var who=p.getUUID();
        if(book.escorts.active(who)||book.assigned(p)||who.equals(book.packWork.helper())||free.travelling(who))return;
        int radius=SurveyWalk.actorRadius(p);
        boolean seen=false;
        for(int j=0;j<MULE-GUARDS;j++){
            var f=watch.tracked(j);
            if(f==null||!f.onWatch()||!RoadCompany.present(f,f.owner(),p)||f.getHealth()<f.getMaxHealth()||
                    f.isUsingItem()||f.swinging||f.distanceToSqr(point(RoadWatch.post(f.slot())))>4)return;
            if(!seen&&!f.isInvisibleTo(p)&&p.getLookAngle().dot(f.getEyePosition().subtract(p.getEyePosition()).normalize())>.93&&
                    SurveyWalk.surveyed(p,f.position(),radius)&&p.hasLineOfSight(f))seen=true;
        }
        if(seen){
            passedEast=true;
            p.displayClientMessage(Waystation.msg("camp.quiet"),true);
        }
    }
    void tick(ServerLevel l,VoyageBook book){
        if(book.locked()){free.close();signs.clear();WoodlandWatch.tick(l,null);hunter.tick(l,null);return;}
        long tick=l.getGameTime();
        if(tick%5==0){
            farmer=post(l,FARM,HIRER,farmer);
            keeper=post(l,INN,RECEIVER,keeper);
        }
        var it=live.entrySet().iterator();
        while(it.hasNext()){
            var entry=it.next();
            var p=l.getPlayerByUUID(entry.getKey());
            var line=entry.getValue();
            var c=line.c;
            if(p==null||p.isRemoved()||p.isSpectator()||!c.active()||!line.run.equals(c.run)){
                line.retire();it.remove();
            }
        }
        free.prepare(l);
        watch.tick(l,book,free);
        var visitor=RoadCamp.single(l)?l.players().get(0):null;
        WoodlandWatch.tick(l,visitor);
        if(tick%5==0||visitor==null)hunter.tick(l,visitor);
        signs.tick(visitor,watch);
        quietApproach(visitor,book,tick);
        free.march();
        for(ServerPlayer p:l.players()){
            RoadVigor.tick(p,book);
            if(p.isRemoved()||!p.isAlive()||p.isSpectator())continue;
            var who=p.getUUID();
            var c=book.escorts.live(who);
            if(c==null||!c.active()){
                if(tick%10==0&&p.distanceToSqr(HIRER.x(),HIRER.y(),HIRER.z())<32*32&&
                        !p.getPersistentData().getBoolean("crownatlas:grainNotice")){
                    p.getPersistentData().putBoolean("crownatlas:grainNotice",true);
                    p.displayClientMessage(msg("notice",key()),false);
                }
                continue;
            }
            var line=live.computeIfAbsent(who,k->new Line(c,watch));
            if(!line.step(p,book)){
                line.retire();live.remove(who);
            }
        }
    }
    static void death(LivingDeathEvent event){
        if(event.isCanceled()||!(event.getEntity() instanceof ServerPlayer p)||
                !(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        var b=VoyageBook.get(p.serverLevel());
        if(b.march.free.travelling(p.getUUID()))b.march.free.close();
        var c=b.escorts.live(p.getUUID());
        if(c==null||!c.active())return;
        b.march.finish(p,b,c,Result.SLAIN);
    }
    void finish(ServerPlayer p,VoyageBook b,Company c,Result r){
        if(!c.active())return;
        var line=live.remove(p.getUUID());
        if(line!=null)line.snapshot(p);
        boolean moved=c.stage!=Stage.ROAD;
        b.escorts.close(b,c,r,p.serverLevel().getDayTime());
        if(line!=null)line.retire();
        tell(p,switch(r){case SLAIN->"killed";case MULE->"deadMule";default->"abandoned";});
        if(moved)tell(p,"nextHigh");
        EscortWire.stop(p);
    }
    boolean inReach(ServerPlayer p,boolean delivery){
        var line=live.get(p.getUUID());
        if(line==null||!line.run.equals(line.c.run))return false;
        var animal=line.herd[MULE];
        if(animal==null||!animal.isAlive()||p.distanceToSqr(animal)>16*16)return false;
        return !delivery||line.c.stage==Stage.ARRIVED&&animal.distanceToSqr(END.x(),END.y(),END.z())<=9;
    }
    boolean besideMule(ServerPlayer p){
        var line=live.get(p.getUUID());
        if(line==null||!line.run.equals(line.c.run)||!(line.herd[MULE] instanceof RoadMule mule))return false;
        var level=p.serverLevel();
        return mule.owner().equals(p.getUUID())&&line.run.equals(mule.run())&&RoadCompany.present(mule,mule.owner(),p)&&
                mule.distanceToSqr(p)<=36&&level.isPositionEntityTicking(mule.blockPosition())&&
                RoadFooting.loaded(level,p.position(),mule.position(),1)&&p.hasLineOfSight(mule);
    }
    void retire(UUID owner){
        var line=live.remove(owner);
        if(line!=null)line.retire();
    }
    // Outside the convoy, a swordsman may answer the player who just hit
    // him at arm's length. Do not extend normal pursuit or archer range.
    static boolean defends(int slot,int age,double playerGapSq,double fromMuleSq){
        return (slot==GUARDS||slot==MULE-1)&&age>=0&&age<=40&&playerGapSq<=2.6*2.6&&
                fromMuleSq>=15*15&&fromMuleSq<=30*30;
    }
    private static final class Line {
        final Company c;
        final UUID run;
        final RoadWatch watch;
        final LivingEntity[] herd=new LivingEntity[7];
        boolean waiting,lagging;
        long lastHint;
        Line(Company c,RoadWatch watch){this.c=c;run=c.run;this.watch=watch;}
        void retire(){
            if(!c.active())watch.returnSurvivors(run,herd);
            for(int i=0;i<herd.length;i++){
                var m=herd[i];
                if(m!=null&&!m.isRemoved())m.discard();
                herd[i]=null;
            }
        }
        private boolean spawn(ServerPlayer p,int i){
            var l=p.serverLevel();
            var saved=c.feet[i];
            var site=i==MULE?START:slot(i);
            var at=saved==null?point(site):pos(saved);
            float yaw=saved==null?site.yaw():saved.yaw();
            // A player can log out while touching the saddle. Recover on
            // the same patch of ground only, never farther along the road.
            for(int pass=0;pass<=8;pass++){
                double a=pass*.25*PI;
                var spot=pass==0?at:at.add(.59*cos(a),0,.59*sin(a));
                if(i==MULE){
                    var m=RoadMule.spawn(l,run,c.owner,spot,yaw,c.hp[i]);
                    if(m==null)continue;
                    m.setCustomName(msg("mule"));
                    herd[i]=m;
                }else{
                    if(pass==0&&saved!=null&&c.stage==Stage.FIGHT)
                        spot=landing(at,StreetLifeGround.footing(l,at.x,at.y,at.z));
                    var f=RoadFighter.spawn(l,run,c.owner,i,i>=GUARDS,spot,yaw,c.hp[i],c.effort[i]);
                    if(f==null)continue;
                    if(i<GUARDS)f.equip(c);
                    else f.gear(0);
                    if(i==BOWMAN)f.resumeQuiver(c.arrowsSpent);
                    if(i>=GUARDS)watch.resume(f);
                    f.setCustomName(i<GUARDS?msg("name"+c.name(i)):msg("bandit"));
                    herd[i]=f;
                }
                return true;
            }
            return false;
        }
        private boolean snapshot(ServerPlayer p){
            for(int i=0;i<herd.length;i++){
                var a=herd[i];
                if(a==null)continue;
                if(a.isDeadOrDying()){
                    if(c.drop(i)&&i<GUARDS)tell(p,"fallen",msg("name"+c.name(i)));
                    herd[i]=null;
                    continue;
                }
                if(a.isRemoved()){herd[i]=null;continue;}
                c.hp[i]=a.getHealth();
                if(abs(a.getX()-72)>135||abs(a.getZ()-12)>99||a.getY()<40||a.getY()>124)return false;
                c.feet[i]=new Spot(a.getX(),a.getY(),a.getZ(),a.getYRot());
            }
            return true;
        }
        private static boolean available(LivingEntity a){
            return a!=null&&a.isAlive()&&!a.isRemoved();
        }
        private LivingEntity target(RoadFighter f,ServerPlayer p){
            var mule=herd[MULE];
            LivingEntity best=null;
            double score=19*19;
            if(f.raider()){
                double gap=p.distanceToSqr(f),fromMule=p.distanceToSqr(mule);
                if(!p.isCreative()&&gap<score){
                    if(fromMule<15*15&&f.hasLineOfSight(p)){
                        best=p;score=gap;
                    }else if(f.getLastHurtByMob()==p&&
                            defends(f.slot(),f.tickCount-f.getLastHurtByMobTimestamp(),gap,fromMule)&&
                            f.hasLineOfSight(p))return p;
                }
                if(f.distanceToSqr(mule)+9<score&&f.hasLineOfSight(mule)){
                    best=mule;score=f.distanceToSqr(mule)+9;
                }
            }
            for(int i=f.raider()?0:3;i<(f.raider()?3:6);i++){
                var enemy=herd[i];
                if(!available(enemy)||enemy.distanceToSqr(mule)>(!f.raider()&&c.guard?4*4:17*17))continue;
                double d=f.distanceToSqr(enemy);
                if(i<GUARDS&&c.withdrawn(i))d+=9;
                if(d<score&&f.hasLineOfSight(enemy)){best=enemy;score=d;}
            }
            return best;
        }
        private void order(ServerPlayer p,Path path,boolean move,BridgeRoad bridge){
            var mule=(RoadMule)herd[MULE];
            var trip=bridge.journey.trip();
            var pack=bridge.party.mule();
            Vec3 verge=move&&trip!=null&&trip.stage()==BridgeConsignment.Stage.DELIVERED&&available(pack)?
                    passing(c.stage,path,c.metres,mule.position(),pack.position()):null;
            mule.order(p,!move?null:verge!=null?verge:point(lead(c.stage,path,c.metres)),verge!=null);
            for(int i=0;i<MULE&&c.active();i++){
                if(!(herd[i] instanceof RoadFighter f)||!available(f))continue;
                boolean battle=c.stage==Stage.FIGHT;
                if(i<GUARDS&&battle&&!c.withdrawn(i)&&f.getHealth()<=c.retreatHealth()){
                    c.falling|=1<<i;c.change();
                    tell(p,"retreating",msg("name"+c.name(i)));
                }
                boolean retreat=i<GUARDS&&c.withdrawn(i);
                LivingEntity enemy=battle&&!retreat?target(f,p):null;
                // A friendly pair ahead and the third watching the rear.
                // Injured volunteers leave the front even when outnumbered.
                double along=retreat?-5:i==2?-3:2.8;
                double side=i==2?0:i==0?-1.05:1.05;
                if(c.stage==Stage.ARRIVED)along=i==2?-5:-2;
                // Ambushers know the bend in the road. They cannot read the
                // current position of a mule hidden behind cover.
                var goal=i>=GUARDS?point(path.at(legEnd(Stage.DIRECT,path))):point(path.at(c.metres+along,side));
                // The two front guards must leave the unloading space
                // open, including the last right-angle turn under the eave.
                if(i<GUARDS&&path.length()-c.metres<6.6)
                    goal=point(path.at(path.length()-(i==2?10:7.6),i==0?-1.05:1.05));
                // Shield impacts can arrive after a fighter's own order.
                // Keep the live, world-free meter until that body detaches.
                if(battle)c.effort[i]=f.effort();
                f.order(p,goal,enemy,retreat);
                if(i==BOWMAN&&c.active()&&c.hp[i]>0)c.arrowsSpent=f.arrowsSpent();
            }
        }
        private void decide(ServerPlayer p,Path path){
            var m=herd[MULE];
            var foot=path.project(m.getX(),m.getZ(),c.metres);
            // A detour around a walker must rejoin the same leg. Progress
            // comes exclusively from the mule's actual steps on this route.
            double cap=legEnd(c.stage,path);
            if(c.stage!=Stage.FIGHT&&c.stage!=Stage.FORK&&c.stage!=Stage.ARRIVED)
                c.metres=max(c.metres,min(cap,min(c.metres+.5,foot)));
            var goal=path.at(cap);
            boolean last=c.stage==Stage.CLEAR;
            if(c.metres<cap-(last?1.45:1)||m.distanceToSqr(goal.x(),goal.y(),goal.z())>(last?3.65:2.25))return;
            switch(c.stage){
                case ROAD->{c.advance(Stage.FORK);tell(p,"forkHud",key());}
                case DIRECT->{
                    watch.meet(p,c,herd);
                    if(c.stage==Stage.FIGHT)tell(p,"ambush");
                }
                case WOODS->{c.advance(Stage.CLEAR);tell(p,"slipped");}
                case CLEAR->{c.advance(Stage.ARRIVED);tell(p,"ready",msg("receiver"));}
                default->{}
            }
        }
        private boolean step(ServerPlayer p,VoyageBook b){
            long now=p.serverLevel().getGameTime();
            b.setDirty();
            var path=route(c.woods);
            if(!snapshot(p)){b.march.finish(p,b,c,Result.LOST);return false;}
            if(c.hp[MULE]==0){b.march.finish(p,b,c,Result.MULE);return false;}
            var anchor=c.feet[MULE]==null?point(START):pos(c.feet[MULE]);
            double d=p.distanceToSqr(anchor);
            if(d>42*42){
                if(++c.absent>=240){b.march.finish(p,b,c,Result.LOST);return false;}
                if(c.absent==1){retire();tell(p,"regroup");}
                if(now%15==0)status(p,c,true);
                return true;
            }
            c.absent=0;
            boolean ready=true,behind=false;
            for(int i=MULE;i>=0;i--){
                if(c.hp[i]==0)continue;
                if(herd[i]==null){
                    if(now<lastHint||!spawn(p,i)){ready=false;continue;}
                }
                if(i<GUARDS&&herd[i].distanceToSqr(anchor)>11*11)behind=true;
            }
            if(!ready){
                if(lastHint<=now){lastHint=now+5;}
                if(now%15==0)status(p,c,true);
                return true;
            }
            if(c.clearAmbush()){
                p.displayClientMessage(msg("clear").copy().append("  ").append(RoadKit.msg("spoilHint",key())),false);
            }
            if(behind&&!lagging&&c.stage!=Stage.FIGHT)tell(p,"slow");
            lagging=behind;
            boolean tooFar=d>(waiting?9*9:14*14)||p.isPassenger()||p.isFallFlying()||p.getAbilities().flying;
            if(waiting!=tooFar){waiting=tooFar;tell(p,tooFar?"regroup":"rally");}
            boolean walking=!tooFar&&!behind&&!c.paused;
            if(walking)decide(p,path);
            boolean moving=walking&&c.stage!=Stage.FORK&&c.stage!=Stage.FIGHT&&c.stage!=Stage.ARRIVED;
            if(moving){
                int stock=c.food;
                if(c.stepClock())tell(p,stock<c.count()?"hungry":"rest",c.morale);
            }
            order(p,path,moving,b.bridge);
            if(!c.active())return false;
            // A strike can land during this very order, before the next
            // entity tick or a save-and-quit. Do not revive its victim.
            if(!snapshot(p)||c.hp[MULE]==0){b.march.finish(p,b,c,c.hp[MULE]==0?Result.MULE:Result.LOST);return false;}
            if(now%10==0)status(p,c,waiting||lagging&&c.stage!=Stage.FIGHT);
            return true;
        }
    }
}
