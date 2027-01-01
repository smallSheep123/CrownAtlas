package cn.crownatlas;

import java.util.Arrays;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.EscortLedger.*;

/**
 * Opt-in guard detail, one per private overworld. Temporary bodies follow
 * real footsteps between jobs. Only the existing roster and wounds survive
 * logout. A signed convoy and a free party never own the same hire.
 */
final class FreeMarch {
    private static final int LEASH=32,GATHER=10;
    private final RoadFighter[] guards=new RoadFighter[GUARDS];
    private final RoadFighter[] danger=new RoadFighter[MULE-GUARDS];
    private final FreeMarchRoster.Hire[] keys=new FreeMarchRoster.Hire[GUARDS];
    private final long[] cursors=new long[GUARDS];
    private final FreeMarchTrail trail=new FreeMarchTrail();
    private final SaddleMarch saddle=new SaddleMarch();
    private FreeMarchRoster roster;
    private ServerPlayer leader;
    private long tick,alertUntil;
    private boolean ready;

    boolean travelling(UUID owner){return roster!=null&&roster.company.owner.equals(owner);}
    // Already issued bodies must have a real departure point. A rider can
    // always get back in the saddle to go and find a known straggler.
    boolean canRide(ServerPlayer p){
        if(p!=leader||roster==null)return true;
        for(int i=0;i<GUARDS;i++){
            var hire=roster.hire(i);
            if(hire!=null&&!saddle.known(hire)&&(!nearby(guards[i])||!hire.equals(keys[i])))return false;
        }
        return true;
    }
    boolean separated(ServerPlayer p){return p==leader&&saddle.apart;}
    boolean awayFromFarm(ServerPlayer p,Company company){
        return leader==null&&!SaddleMarch.farm(p.position())&&SaddleMarch.waiting(p.getPersistentData(),company);
    }
    boolean fighting(ServerPlayer p){
        return p==leader&&leader!=null&&p.serverLevel().getGameTime()<alertUntil;
    }
    int present(){
        int n=0;
        for(var f:guards)if(f!=null&&f.isAlive()&&!f.isRemoved())n++;
        return n;
    }
    // A request to travel is not itself a bodyguard. A fighter has to be
    // present and close enough to intervene before solo tactics change.
    boolean accompanied(ServerPlayer p){
        if(!ready||p!=leader||roster==null)return false;
        for(int i=0;i<GUARDS;i++){
            var g=guards[i];
            if(nearby(g)&&g.distanceToSqr(p)<=GATHER*GATHER&&roster.current(keys[i]))return true;
        }
        return false;
    }
    // Query only on a fresh K request. A stale body, an unloaded patch, or
    // a soldier still taking the bend cannot make the party look assembled.
    int gathered(ServerPlayer p){
        if(p==null||p!=leader||roster==null||!eligible(p,p.serverLevel()))return 0;
        int n=0;
        for(int i=0;i<GUARDS;i++){
            var g=guards[i];
            if(nearby(g)&&roster.current(keys[i])&&g.distanceToSqr(p)<=GATHER*GATHER&&
                    p.serverLevel().getEntity(g.getUUID())==g)n++;
        }
        return n;
    }
    private static boolean eligible(ServerPlayer p,ServerLevel l){
        return p!=null&&l.getServer().isSameThread()&&p.level()==l&&l.getEntity(p.getUUID())==p&&
                l.getChunkSource().getGenerator() instanceof MapGenerator&&RoadCamp.single(l)&&
                p.isAlive()&&!p.isRemoved()&&!p.hasDisconnected()&&!p.isSpectator()&&!p.isCreative();
    }
    private static boolean aboard(ServerPlayer p){
        if(p.isPassenger()||p.isSleeping()||p.isFallFlying()||p.getAbilities().flying)return true;
        double height=p.getY()-SailingLane.DECK_Y;
        return height>=-.08&&height<2.85&&!p.serverLevel().getEntitiesOfClass(Windship.class,
                p.getBoundingBox().inflate(16,4,16),s->s.aboard(p)).isEmpty();
    }
    boolean available(ServerPlayer p,VoyageBook book){
        var l=p.serverLevel();
        if(!eligible(p,l)||VoyageBook.get(l)!=book||aboard(p))return false;
        if(leader!=null)return leader==p&&roster.canWalk();
        var c=book.escorts.live(p.getUUID());
        return c!=null&&!awayFromFarm(p,c)&&FreeMarchRoster.start(book,p.getUUID(),c.revision)!=null;
    }
    boolean follow(ServerPlayer p,VoyageBook book,long expected){
        var l=p.serverLevel();
        if(leader!=null||!eligible(p,l)||VoyageBook.get(l)!=book||aboard(p))return false;
        var hires=FreeMarchRoster.start(book,p.getUUID(),expected);
        if(hires==null||awayFromFarm(p,hires.company))return false;
        SaddleMarch.assembled(p.getPersistentData(),hires.company);
        leader=p;roster=hires;
        return true;
    }
    // Merely speaking does not revoke the march. While being chased, or
    // before the detail has caught up, no one can be treated from afar.
    boolean atCounter(ServerPlayer p){
        if(leader==null){
            var c=VoyageBook.get(p.serverLevel()).escorts.live(p.getUUID());
            if(!SaddleMarch.waiting(p.getPersistentData(),c))return true;
            if(!SaddleMarch.farm(p.position())||aboard(p))return false;
            SaddleMarch.assembled(p.getPersistentData(),c);
            return true;
        }
        if(p!=leader||roster==null||!roster.canWalk()||!eligible(p,p.serverLevel())||fighting(p))return false;
        for(int i=0;i<GUARDS;i++){
            var g=guards[i];
            // A fresh hire at the same counter hasn't stepped out yet.
            if(saddle.known(roster.company,i)&&!nearby(g))return false;
            if(g!=null&&g.isAlive()&&g.distanceToSqr(p)>GATHER*GATHER)return false;
        }
        return true;
    }
    boolean dismiss(ServerPlayer p,long expected){
        if(p!=leader||roster==null||roster.company.revision!=expected)return false;
        if(!atCounter(p)){
            if(!saddle.tracked||fighting(p)||!eligible(p,p.serverLevel())||!roster.canWalk())return false;
            saddle.update(p.getPersistentData(),roster.company,true,false);
        }else if(saddle.tracked)SaddleMarch.assembled(p.getPersistentData(),roster.company);
        close();
        return true;
    }
    private void equip(int i,RoadFighter g){
        if(g.getHealth()!=roster.company.hp[i])g.setHealth(roster.company.hp[i]);
        g.equip(roster.company);
    }
    // Mirror a successful HEAL or KIT immediately, before another physical
    // hit in the same tick can overwrite the newly purchased treatment.
    void equip(ServerPlayer p){
        if(p!=leader||roster==null||!roster.canWalk())return;
        for(int i=0;i<GUARDS;i++){
            var g=guards[i];
            if(g!=null&&g.isAlive()&&roster.current(keys[i]))equip(i,g);
        }
    }
    private void retire(int i){
        var old=guards[i];
        guards[i]=null;keys[i]=null;cursors[i]=-1;
        if(old!=null){
            old.enlist(null);
            if(!old.isRemoved())old.discard();
        }
    }
    private void pack(){
        for(int i=0;i<GUARDS;i++)retire(i);
        trail.clear();saddle.clear();Arrays.fill(danger,null);ready=false;
    }
    void close(){
        pack();roster=null;leader=null;alertUntil=0;
    }
    // The authoritative damage hook runs immediately, even if the player
    // quits or starts a job before the next level tick. A discard is not death.
    void hurt(RoadFighter f){
        if(roster==null||f.raider()||f!=guards[f.slot()])return;
        if(roster.damage(keys[f.slot()],f.getHealth())==FreeMarchRoster.Change.DEAD&&
                !leader.hasDisconnected()&&!leader.isRemoved())
            leader.displayClientMessage(Waystation.msg("party.casualty",f.getName()),false);
    }
    void prepare(ServerLevel l){
        if(leader==null)return;
        ready=false;
        Arrays.fill(danger,null);
        if(!eligible(leader,l)||!roster.canWalk()){close();return;}
        var horse=leader.getVehicle() instanceof Horse h&&h.isAlive()&&SaddleYard.owned(leader.getUUID(),h)?h:null;
        if(horse==null&&aboard(leader)){
            if(saddle.apart)close();else pack();
            return;
        }
        if(horse!=null&&!saddle.tracked){
            saddle.tracked=true;
            leader.displayClientMessage(SaddleWire.msg("trail"),true);
        }
        tick=l.getGameTime();
        for(int i=0;i<GUARDS;i++){
            var g=guards[i];
            if(g==null)continue;
            if(g.isDeadOrDying())hurt(g);
            if(g.isRemoved()||!roster.current(keys[i])){retire(i);continue;}
            if(saddle.tracked)saddle.remember(keys[i],g.position(),g.onGround()&&!g.isInWaterOrBubble());
            if(g.distanceToSqr(leader)>LEASH*LEASH){
                // Retain the same live guard while its own chunk is ticking.
                // The guard stops getting orders. No chunk tickets follow it.
                if(saddle.tracked)continue;
                // Never scan a rectangle between far-apart map regions.
                if(tick>=alertUntil&&(!l.isPositionEntityTicking(g.blockPosition())||
                        leader.getLookAngle().dot(g.position().subtract(leader.position()))<0))retire(i);
                continue;
            }
            equip(i,g);
        }
        if(!roster.canWalk()){close();return;}
        if(saddle.tracked){
            boolean outside=false,together=true;
            for(int i=0;i<GUARDS;i++)if(roster.company.hp[i]>0){
                var g=guards[i];
                if(g==null&&!saddle.known(roster.company,i))continue;
                if(g==null||!nearby(g))outside=true;
                if(g==null||g.distanceToSqr(leader)>GATHER*GATHER)together=false;
            }
            if(saddle.update(leader.getPersistentData(),roster.company,outside,together))
                leader.displayClientMessage(Waystation.msg("party.fallback"),true);
        }
        var walker=horse!=null?horse:leader;
        if(!walker.isInWaterOrBubble()&&(walker.onGround()||horse!=null&&supported(l,horse)))
            trail.mark(walker.position());
        ready=true;
    }

    // An uphill vehicle packet has positive dy. Vanilla's onGround tracks
    // a collision moving down, so a horse can stand on successive road
    // steps without reporting a single landing. Check the actual hoofprint,
    // never a rounded block height, a neighbouring mob or an unloaded chunk.
    private static final double PROBE=.001;
    private static boolean supported(ServerLevel level,Horse horse){
        if(!RoadFooting.loaded(level,horse.position(),horse.position(),2))return false;
        var box=horse.getBoundingBox();
        return restingOn(box,level.getBlockCollisions(horse,box.expandTowards(0,-PROBE,0)));
    }
    static boolean restingOn(AABB box,Iterable<VoxelShape> ground){
        return Math.abs(Shapes.collide(Direction.Axis.Y,box,ground,-PROBE))<1e-6;
    }

    // Only the watch's existing sight/alarm decision can start a fight.
    // Passing within a few metres on the forest path is not an attack.
    static boolean intercept(boolean contacted,double guardToPlayer,double enemyToPlayer,double separation){
        return contacted&&guardToPlayer<=GATHER*GATHER&&enemyToPlayer<=9*9&&separation<=11*11;
    }
    private boolean nearby(RoadFighter f){
        return f!=null&&RoadCompany.present(f,f.owner(),leader)&&
                f.distanceToSqr(leader)<=LEASH*LEASH&&leader.serverLevel().isPositionEntityTicking(f.blockPosition());
    }
    // Movement input and acceleration both depend on a mob's speed. A
    // normal sword guard walking at combat pace falls behind a walking
    // player even on a straight street. Adjust only the free march.
    static double stride(int rank,double distance,boolean alarm){
        if(alarm||rank<0||rank>=GUARDS||!Double.isFinite(distance)||distance<0)return 1;
        double lag=distance-(3.5+2*rank);
        return Math.max(1,Math.min(1.34,1.16+lag*.085));
    }
    double stride(RoadFighter guard){
        if(!ready||guard==null||guard.raider()||guards[guard.slot()]!=guard)return 1;
        return stride(roster.rank(guard.slot()),guard.position().subtract(leader.position()).horizontalDistance(),
                tick<alertUntil);
    }
    private boolean sees(RoadFighter g,RoadFighter enemy){
        return intercept(danger[enemy.slot()-GUARDS]==enemy,g.distanceToSqr(leader),enemy.distanceToSqr(leader),g.distanceToSqr(enemy))&&
                RoadFooting.loaded(leader.serverLevel(),g.position(),enemy.position(),1)&&g.hasLineOfSight(enemy);
    }
    LivingEntity target(ServerPlayer p,RoadFighter raider,boolean contacted){
        if(!contacted)return null;
        if(!ready||p!=leader||!raider.raider()||!raider.onWatch()||!nearby(raider))return p;
        danger[raider.slot()-GUARDS]=raider;
        alertUntil=tick+80;
        LivingEntity target=p;
        for(var g:guards)if(nearby(g)&&raider.distanceToSqr(g)<raider.distanceToSqr(target)&&sees(g,raider))
            target=g;
        return target;
    }
    // This is an exception to the different run IDs only for these bodies.
    // The regular damage source, owner, life and world checks still apply.
    boolean opponents(RoadFighter a,RoadFighter b){
        if(!ready||a.raider()==b.raider())return false;
        var g=a.raider()?b:a;
        var r=a.raider()?a:b;
        return guards[g.slot()]==g&&danger[r.slot()-GUARDS]==r&&r.onWatch()&&
                roster.current(keys[g.slot()])&&nearby(g)&&nearby(r);
    }

    private boolean clear(Vec3 at){
        var l=leader.serverLevel();
        var eye=leader.getEyePosition();
        if(!FreeMarchTrail.rear(leader.position(),leader.getLookAngle(),at)||
                !l.isPositionEntityTicking(BlockPos.containing(at))||
                !RoadFooting.loaded(l,leader.position(),at,1))return false;
        var feet=StreetLifeGround.footing(l,at.x,at.y,at.z);
        if(feet==null||Math.abs(feet.y-at.y)>.1||!l.getWorldBorder().isWithinBounds(BlockPos.containing(feet)))return false;
        for(var g:guards)if(g!=null&&!FreeMarchTrail.apart(g.position(),feet))return false;
        // A previous footprint behind a closed gate is not a spawn point.
        return l.clip(new ClipContext(eye,feet.add(0,1.4,0),ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE,leader)).getType()==HitResult.Type.MISS;
    }
    private RoadFighter join(int slot,int rank){
        if(tick<alertUntil||(tick+slot)%5!=0)return null;
        var hire=roster.hire(slot);
        if(hire==null)return null;
        FreeMarchTrail.Mark spot;
        if(saddle.known(hire)){
            var here=saddle.returnPoint(hire,leader.position(),LEASH);
            var level=leader.serverLevel();
            if(here==null||!level.isPositionEntityTicking(BlockPos.containing(here))||
                    !RoadFooting.loaded(level,here,here,1)||!level.getWorldBorder().isWithinBounds(BlockPos.containing(here)))return null;
            var ground=StreetLifeGround.footing(level,here.x,here.y,here.z);
            if(ground==null||Math.abs(ground.y-here.y)>.1)return null;
            spot=new FreeMarchTrail.Mark(-1,here,0);
        }else spot=trail.join(rank,this::clear);
        if(spot==null)return null;
        // RoadCompany checks exact body collision with all other actors as
        // well as occupancy by this UUID before adding anything to the level.
        var g=RoadFighter.spawn(leader.serverLevel(),hire.walkId(),hire.owner(),slot,false,
                spot.feet(),leader.getYRot(),roster.company.hp[slot]);
        if(g==null)return null;
        g.enlist(this);
        keys[slot]=hire;cursors[slot]=spot.sequence();
        saddle.remember(hire,spot.feet(),true);
        g.setCustomName(EscortWire.msg("name"+roster.company.name(slot)));
        g.equip(roster.company);
        return guards[slot]=g;
    }
    void march(){
        if(!ready)return;
        if(!leader.isAlive()||!roster.canWalk()){close();return;}
        for(int i=0;i<GUARDS;i++){
            if(roster.company.hp[i]<=0)continue;
            int rank=roster.rank(i);
            var g=guards[i]==null?join(i,rank):guards[i];
            if(!nearby(g))continue;
            boolean retreat=g.getHealth()<=roster.company.retreatHealth();
            RoadFighter foe=null;
            if(!retreat)for(var r:danger)if(nearby(r)&&opponents(g,r)&&sees(g,r)&&
                    (foe==null||g.distanceToSqr(r)<g.distanceToSqr(foe)))foe=r;
            var target=trail.lead(rank,cursors[i],g.position());
            if(target!=null)cursors[i]=target.sequence();
            Vec3 goal=target==null?g.position():target.feet();
            g.order(leader,goal,foe,retreat);
        }
    }
}
