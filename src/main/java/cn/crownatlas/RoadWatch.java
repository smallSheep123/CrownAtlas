package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.EscortLedger.*;
import static cn.crownatlas.EscortTrail.*;
import static java.lang.Math.*;

/** The same three bodies serve on foot and in a convoy fight. Only the
 * server's local single-player world uses the shared picket. Remote camps
 * own neither entities nor chunk tickets. */
final class RoadWatch {
    private static final int NEAR=76,AWAY=96;
    private static final int LOGIN_TICKS=50,SIGHTING_TICKS=80;
    // One authority for both sides. Until a previously posted picket
    // disappears, the distant battle must not inflict a second set of hits.
    static boolean local(double distanceSquared,boolean posted){
        int limit=posted?AWAY:NEAR;
        return distanceSquared<=limit*limit;
    }
    private final RoadFighter[] watch=new RoadFighter[MULE-GUARDS];
    // The line can retire all its bodies before an abandoned run closes.
    // Keep only its world-free meters until the post takes its survivors back.
    private RoadReserve[] fighting,roster;
    private final Vec3[] home=new Vec3[watch.length];
    private final RoadFlankOrders flank=new RoadFlankOrders();
    private final BridgePatrol patrol=new BridgePatrol(this);
    private RoadCamp camp;
    private UUID run,owner,engaged;
    private long alarm,retry,regroupUntil;
    private static final Point FRONT=new Point(89.5,85,5.5,103);
    static Point post(int i){return i==GUARDS?FRONT:slot(i);}
    boolean posted(RoadFighter f){return f.raider()&&watch[f.slot()-GUARDS]==f;}
    RoadFighter tracked(int j){
        var f=watch[j];
        return f!=null&&f.raider()&&f.slot()==GUARDS+j&&f.run().equals(run)?f:null;
    }

    private static final int UNKNOWN=-3;
    private static final BlockPos FIRE=new BlockPos(96,85,12);
    static int reportCount(int state,int visible,boolean sawColdFire){
        if(state<0)return state;
        if(visible>0&&visible<=state)return visible;
        return state==0&&visible==0&&sawColdFire?0:UNKNOWN;
    }
    // The empty camp has no actor to raycast. Confirm the actual, known
    // firepit is in sight on a suitable site, just as RoadCampVisual would.
    private static boolean seesFire(ServerPlayer p,int radius){
        var l=p.serverLevel();
        var centre=Vec3.atCenterOf(FIRE);
        if(!SurveyWalk.surveyed(p,centre,radius))return false;
        var soil=l.getBlockState(FIRE.below());
        return (soil.is(BlockTags.DIRT)||soil.is(Blocks.PACKED_MUD)||soil.is(Blocks.GRAVEL))&&
                l.getBlockState(FIRE).isAir()&&l.getBlockState(FIRE.above()).isAir()&&l.canSeeSky(FIRE)&&
                l.clip(new ClipContext(p.getEyePosition(),centre,ClipContext.Block.COLLIDER,
                        ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    // Only a fresh fork menu asks for this observation. Do not materialise
    // missing sentries or infer their location from the durable camp ledger.
    int scout(ServerPlayer p,UUID contract){
        var l=p.serverLevel();
        int state=RoadCamp.state(l);
        if(state<0)return state;
        int radius=SurveyWalk.actorRadius(p);
        if(radius==0||contract==null)return UNKNOWN;
        if(state==0)return reportCount(0,0,seesFire(p,radius));
        if(!contract.equals(run)||!p.getUUID().equals(owner))return UNKNOWN;
        int seen=0;
        for(var f:watch){
            if(f==null||!f.onWatch()||!contract.equals(f.run())||!owner.equals(f.owner())||
                    !RoadCompany.present(f,owner,p)||l.getEntity(f.getId())!=f||f.isInvisibleTo(p)||
                    !SurveyWalk.surveyed(p,f.position(),radius)||!p.hasLineOfSight(f))continue;
            seen++;
        }
        return reportCount(state,seen,false);
    }

    /** The northern trail approaches to within nine blocks of the bow.
     * Nearness alone is not an order to shoot someone taking the detour. */
    static boolean exposed(double x,double z){
        return x>=84&&x<=113&&z>=(x>102.5?3:-1.5)&&z<=21;
    }
    // Only first contact changes. A nearer sentry can alert the next one
    // in this very tick. Cover and sight are checked against the real bodies.
    static boolean notices(double x,double z,double rangeSq,boolean escort,boolean quiet,boolean alerted){
        double reach=quiet&&!alerted?12:RoadMelee.PURSUIT;
        return rangeSq>=0&&rangeSq<=reach*reach&&(alerted||!escort&&exposed(x,z));
    }
    // Keep the original contact range during the login window in materialise
    // and while surviving combatants return from an interrupted escort.
    static boolean settled(int playerTicks,long now,long regroupUntil){
        return playerTicks>LOGIN_TICKS&&now>=regroupUntil;
    }
    private static boolean quietOnFoot(ServerPlayer p,VoyageBook book,FreeMarch free){
        if(!p.isShiftKeyDown()||!p.isCrouching()||!p.onGround()||p.isPassenger()||
                p.isSprinting()||p.isUsingItem()||p.swinging||p.isSleeping()||p.isFallFlying()||
                p.getAbilities().flying||p.isInWaterOrBubble()||p.isInLava())return false;
        var owner=p.getUUID();
        return !book.locked()&&!book.assigned(p)&&!owner.equals(book.packWork.helper())&&!free.travelling(owner);
    }
    void ring(long now){if(run!=null)alarm=Math.max(alarm,now+100);}
    // A sighting, a fight between NPCs or a quiet detour isn't player
    // combat. A first shot can retain the identity of a loaded picket, but
    // it doesn't open a meter or spend anything until it actually connects.
    UUID pressure(ServerPlayer p,RoadFighter contact,boolean opening){
        if(run==null||!p.getUUID().equals(owner)||engaged!=null)return null;
        if(contact!=null)return contact.gateSide()==0&&posted(contact)&&run.equals(contact.run())?run:null;
        if(!opening&&p.serverLevel().getGameTime()>=alarm)return null;
        for(var f:watch)if(f!=null&&f.isAlive()&&!f.isRemoved()&&
                (opening||p.distanceToSqr(f)<=24*24))return run;
        return null;
    }
    private void engage(Company c){
        engaged=c.run;
        roster=c.effort;
        fighting=java.util.Arrays.copyOfRange(roster,GUARDS,MULE);
    }
    private void disengage(){engaged=null;fighting=null;roster=null;}
    private void rememberFight(){
        for(int j=0;j<fighting.length;j++)camp.remember(GUARDS+j,fighting[j],engaged);
    }
    private void retire(){
        flank.reset();
        for(int j=0;j<watch.length;j++){
            var body=watch[j];watch[j]=null;home[j]=null;
            if(body!=null&&!body.isRemoved())body.discard();
        }
        owner=run=null;alarm=retry=regroupUntil=0;
    }
    void tick(ServerLevel l,VoyageBook book,FreeMarch free){
        var p=RoadCamp.single(l)?l.players().get(0):null;
        var c=p==null?null:book.escorts.live(p.getUUID());
        // Returning offline must not bind the public convoy to the private
        // patrol or post, even after combat while a delivery is still open.
        if(p==null||c!=null&&c.publicFight){
            patrol.retire();retire();disengage();camp=null;
            return;
        }
        boolean active=c!=null&&c.active();
        long now=l.getGameTime();
        if(camp==null)camp=RoadCamp.get(l);
        boolean observer=p.isAlive()&&!p.isRemoved()&&!p.isSpectator()&&!p.hasDisconnected();
        double x=p.getX()-96,z=p.getZ()-5,d=x*x+z*z;
        boolean scene=observer&&local(d,run!=null);
        if(!observer)retire();
        patrol.prepare(p,book.bridge.journey,camp,active&&c.stage==Stage.FIGHT,scene,now,watch);
        if(!observer)return;
        if(active&&c.stage==Stage.FIGHT){
            if(!c.run.equals(engaged)){
                camp.resume(c,now);
                engage(c);
            }
            rememberFight();
            retire();return; // EscortMarch owns all combatants from this point.
        }
        disengage();
        if(active&&(c.stage==Stage.CLEAR||c.stage==Stage.ARRIVED))camp.resume(c,now);
        if(d>AWAY*AWAY){
            retire();
            camp.returnIfAway(now,true,active);
            return;
        }
        if(camp.count()<=0){retire();return;}
        if(!scene)return;
        if(!p.getUUID().equals(owner)||active&&!c.run.equals(run)){
            retire();
            owner=p.getUUID();run=active?c.run:UUID.randomUUID();
        }
        boolean tryPosts=now>=retry;
        boolean quiet=!active&&settled(p.tickCount,now,regroupUntil)&&quietOnFoot(p,book,free);
        int visible=0;
        for(int j=0;j<watch.length;j++){
            int i=GUARDS+j;
            var f=watch[j];
            if(f!=null&&(f.isDeadOrDying()||f.isRemoved())){
                if(f.isDeadOrDying())report(f);
                watch[j]=f=null;
            }
            if(camp.hp(i)<=0)continue;
            if(f==null&&tryPosts)watch[j]=f=materialise(p,i);
            if(f==null)continue;
            double range=f.distanceToSqr(p);
            boolean hostile=!p.isCreative()&&notices(p.getX(),p.getZ(),range,active,quiet,now<alarm)&&
                    p.distanceToSqr(home[j])<=24*24&&
                    RoadFooting.loaded(l,f.position(),p.position(),1)&&f.hasLineOfSight(p);
            if(hostile)alarm=now+SIGHTING_TICKS;
            var target=free.target(p,f,hostile);
            if(target==null)target=patrol.challenge(f,now);
            f.order(p,home[j],target,false);
            camp.remember(i,f.effort());
            // A swordsman fencing a guard should finish his movement toward
            // that guard. Do not overwrite it with a flank around the player.
            if(target==p&&!active)visible|=1<<j;
        }
        flank.tick(now,p,watch,visible);
        if(tryPosts)retry=now+10;
    }
    private RoadFighter materialise(ServerPlayer p,int slot){
        var l=p.serverLevel();
        var post=post(slot);
        for(int pass=0;pass<=8;pass++){
            double a=pass*PI*.25,x=post.x()+(pass==0?0:cos(a)),z=post.z()+(pass==0?0:sin(a));
            if(!l.isPositionEntityTicking(BlockPos.containing(x,post.y(),z)))continue;
            var feet=StreetLifeGround.footing(l,x,post.y(),z);
            if(feet==null)continue;
            // Reconstruct previously present residents on login; never
            // materialise a new man beside a traveller looking down the road.
            if(p.distanceToSqr(feet)<25||p.tickCount>LOGIN_TICKS&&p.distanceToSqr(feet)<24*24&&
                    StreetLifeGround.visible(l,feet))continue;
            var f=RoadFighter.spawn(l,run,owner,slot,true,feet,post.yaw(),camp.hp(slot),camp.effort(run,slot));
            if(f==null)continue;
            home[slot-GUARDS]=feet;
            f.atPost(this);
            f.setCustomName(EscortWire.msg("bandit"));
            if(slot==BOWMAN)f.resumeQuiver(camp.arrows());
            return f;
        }
        return null;
    }
    // No entity creation here. An obstructed or quiet post is passed without
    // battle, XP or a fabricated victory. A vacant slot never becomes a kill.
    void meet(ServerPlayer p,Company c,LivingEntity[] herd){
        if(camp==null){
            c.publicFight=true;
            c.advance(Stage.FIGHT);
            for(int i=GUARDS;i<=BOWMAN;i++)c.hp[i]=FULL;
            return;
        }
        boolean ready=c.run.equals(run);
        for(int j=0;j<watch.length;j++){
            if(camp.hp(GUARDS+j)==0)continue;
            var f=watch[j];
            if(f==null||!f.isAlive()||f.isRemoved()||!c.run.equals(f.run())||
                    !RoadCompany.present(f,c.owner,p)||!p.serverLevel().isPositionEntityTicking(f.blockPosition())||
                    abs(f.getX()-72)>135||abs(f.getZ()-12)>99||f.getY()<40||f.getY()>124){
                ready=false;break;
            }
        }
        if(!camp.deploy(c,ready))return;
        for(int j=0;j<watch.length;j++){
            var f=watch[j];
            if(f==null||camp.hp(GUARDS+j)==0)continue;
            int i=GUARDS+j;
            herd[i]=f;watch[j]=null;
            c.effort[i]=f.effort();
            c.feet[i]=new Spot(f.getX(),f.getY(),f.getZ(),f.getYRot());
        }
        engage(c);
        retire();
    }
    void resume(RoadFighter f){
        if(camp!=null&&f.run().equals(engaged)){
            // A hit can change weapons while another slot is still waiting
            // for clear footing, before the first order of the rebuilt line.
            roster[f.slot()]=f.effort();
            fighting[f.slot()-GUARDS]=f.effort();
            f.atPost(this);
        }
    }
    // A cancelled contract retires its escorts but cannot dismiss a living
    // enemy from under the player's nose. Keep those bodies under the original
    // identity until they have gone out of range.
    void returnSurvivors(UUID old,LivingEntity[] herd){
        if(camp==null||!old.equals(engaged))return;
        rememberFight();
        for(int j=0;j<watch.length;j++){
            if(!(herd[GUARDS+j] instanceof RoadFighter f)||!f.isAlive()||f.isRemoved()||
                    !old.equals(f.run())||camp.hp(f.slot())==0)continue;
            var at=post(f.slot());
            watch[j]=f;home[j]=new Vec3(at.x(),at.y(),at.z());
            owner=f.owner();run=old;herd[GUARDS+j]=null;
            // Use one sighting interval without raising an alarm outside the lane.
            regroupUntil=f.level().getGameTime()+SIGHTING_TICKS;
        }
        disengage();
    }
    void report(RoadFighter f){reportBlow(f,false,null,0);}
    // Only hurt() supplies a positive 'before' for a verified player or
    // ally. A passive report, a reloaded roster or a missing body cannot.
    void reportBlow(RoadFighter f,boolean guardBlow,ServerPlayer attacker,float before){
        if(camp==null||!f.raider())return;
        if(!posted(f)&&!f.run().equals(engaged))return;
        long now=f.level().getGameTime();
        boolean clearing=posted(f)&&engaged==null&&camp.count()==1&&camp.hp(f.slot())>0&&f.isDeadOrDying();
        float previous=camp.hp(f.slot());
        boolean playerBlow=!guardBlow&&f.getHealth()<previous;
        camp.report(f.slot(),f.getHealth(),f.arrowsSpent(),now);
        camp.remember(f.slot(),f.effort(),engaged);
        if(before==previous&&before>f.getHealth()&&(attacker!=null||clearing)&&posted(f)&&engaged==null&&
                f.run().equals(run)&&f.level() instanceof ServerLevel l&&RoadCamp.single(l)){
            var player=l.players().get(0);
            if((attacker==null||attacker==player)&&player.isAlive()&&!player.isSpectator()&&
                    RoadResale.trading(player)&&player.getUUID().equals(f.owner())&&player.getUUID().equals(owner))
                GreenBounty.witness(VoyageBook.get(l),camp,owner,f.slot(),previous,f.getHealth(),attacker!=null,now);
        }
        if(clearing&&!guardBlow&&camp.count()==0&&f.level() instanceof ServerLevel level&&RoadCamp.single(level)){
            var p=level.players().get(0);
            if(p.isAlive()&&!p.isSpectator()&&RoadResale.trading(p)&&p.getUUID().equals(f.owner())&&
                    !VoyageBook.get(level).escorts.active(p.getUUID())&&camp.leaveFind(p.getUUID(),f.run()))
                p.displayClientMessage(Waystation.msg("picket.found",EscortWire.key()),false);
        }
        // A sentry drawing on a watchman must not turn on a bystander
        // just for hearing the shot. Retain genuine player aggro.
        if(playerBlow)alarm=now+SIGHTING_TICKS;
    }
}
