package cn.crownatlas;

import cn.crownatlas.combat.ArcherSpacing;
import cn.crownatlas.combat.ArrowForecast;
import cn.crownatlas.combat.ArrowHandoff;
import cn.crownatlas.combat.Duelist;
import cn.crownatlas.combat.ShotLane;
import java.util.ArrayList;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** One ambusher's transient kit. No independent AI, targeting, ticket or saved projectile. */
final class RoadArcher {
    static final int SLOT=EscortLedger.BOWMAN;
    private static final ArcherSpacing.Profile RANGE=new ArcherSpacing.Profile(6,4.5,6.25,14,16);
    private static final int DRAW=22, QUIVER=EscortLedger.QUIVER;
    private static final float SPEED=1.8f;
    private final RoadFighter body;
    private final ItemStack bow=new ItemStack(Items.BOW), blade;
    private ArcherSpacing spacing=ArcherSpacing.idle();
    private ArrowForecast forecast=ArrowForecast.empty();
    private ArrowHandoff draw;
    private FlightArrow airborne;
    private long weapon,serial,revision;
    private int spent,backed,blocked,limit=QUIVER;

    RoadArcher(RoadFighter body){
        this.body=body;
        blade=body.getMainHandItem();
        equip(bow);
        revision=(long)(body.getId()&Integer.MAX_VALUE)<<32;
    }
    int spent(){return spent;}
    int limit(){return limit;}
    // Unlike roadside resupply these arrows are already in the archer's
    // pack when he marches out. Never treat this as a mid-fight refill.
    void west(int used,int capacity){
        if(capacity!=QUIVER+WestArrows.EXTRA||used<0||used>capacity||spent!=0||limit!=QUIVER||draw!=null)
            throw new IllegalStateException("invalid issued quiver");
        restore(used,capacity);
    }
    // A round simulated while staging has no physical projectile. Keep
    // the original weapon instance, effort and shot sequence of this file.
    void accountRemote(int used){
        if(used<=spent||used>limit)return;
        detach();
        spent=used;
        if(spent==limit)equip(blade);
    }
    void resume(int used){resume(used,0);}
    void resume(int used,int supplied){
        if(!ReedPatrol.validQuiver(used,supplied)||spent!=0||limit!=QUIVER||draw!=null)
            throw new IllegalStateException("invalid quiver");
        restore(used,QUIVER+supplied);
    }
    private void restore(int used,int capacity){
        spent=used;limit=capacity;
        if(used==limit||body.effort().keepBlade())equip(blade);
    }
    // Do not interrupt an existing draw, clear a missile in flight, cancel
    // a weapon change or re-credit recovery time. A reload grants no shot.
    boolean canReceive(ReedPatrol r){
        return r.bow(body.slot())&&spent==r.spent()&&limit==QUIVER+r.supplied()&&
                draw==null&&(airborne==null||airborne.isRemoved())&&!body.isUsingItem()&&!body.swinging&&
                !body.effort().keepBlade()&&!body.effort().recovering()&&body.pose()==Duelist.Pose.OPEN&&
                (body.getMainHandItem()==blade||body.getMainHandItem()==bow);
    }
    boolean receive(ReedPatrol r,java.util.UUID owner,int count){
        if(!canReceive(r)||!r.replenish(body.run(),owner,body.slot(),spent,limit-QUIVER,count))return false;
        limit+=count;
        equip(bow);
        return true;
    }
    private static long life(LivingEntity e){return 1+Integer.toUnsignedLong(e.getId());}
    private ArrowHandoff.Equipment equipment(){return new ArrowHandoff.Equipment(weapon,spent);}
    private void equip(ItemStack item){
        if(body.getMainHandItem()==item)return;
        weapon++;
        body.setItemSlot(EquipmentSlot.MAINHAND,item);
    }
    private void lower(){
        if(draw!=null)draw=draw.cancel(draw.shot());
        if(body.isUsingItem()&&body.getUseItem()==bow)body.stopUsingItem();
        draw=null;
    }
    void interrupt(){
        lower();
        spacing=ArcherSpacing.idle();
        forecast=ArrowForecast.empty();
        blocked=backed=0;
    }
    // A real close blow has crossed the bow's safety margin, even if the
    // shove leaves a larger gap by the time the next spacing order runs.
    // Finish switching once. Do not refresh the draw delay on each wound.
    void struck(boolean close){
        if(close&&body.getMainHandItem()==bow)blade();
        else interrupt();
    }
    // A chunk downgrade calls onRemovedFromWorld while iterating the
    // section's live entity list. Removing our arrow here can invalidate
    // that iterator and interrupt the whole save. Revoke its receipt
    // immediately. FlightArrow cannot hit, never saves, and discards
    // itself on its next tick, even if tracking resumes in between.
    void untrack(){
        interrupt();
        if(airborne!=null)airborne.receipt=null;
        airborne=null;
    }
    void detach(){
        interrupt();
        if(airborne!=null&&!airborne.isRemoved())airborne.discard();
        airborne=null;
    }
    private boolean blade(){
        interrupt();
        if(body.getMainHandItem()!=blade)body.playSound(SoundEvents.ARMOR_EQUIP_IRON,.65f,1.12f);
        equip(blade);
        body.effort().changeWeapon();
        return false;
    }

    /** False delegates the entire tick to the existing swordsman (including his recovery). */
    boolean order(ServerLevel level,RoadFooting feet,LivingEntity enemy,long now,float yaw){
        var held=body.getMainHandItem();
        if(held!=bow&&held!=blade){interrupt();return false;}
        double distance=body.distanceTo(enemy);
        if(held==blade&&(spent>=limit||distance<RANGE.backTo()||body.effort().keepBlade()||
                body.pose()!=Duelist.Pose.OPEN))return false;
        if(spent>=limit||distance<=2.8)return blade();
        equip(bow);
        if(draw!=null&&(!body.isUsingItem()||body.getUseItem()!=bow))interrupt();

        boolean near=distance<=RANGE.near()||distance<RANGE.backTo()&&
                spacing.track().map(t->t.range()==ArcherSpacing.Range.TOO_CLOSE).orElse(false);
        boolean far=distance>RANGE.far()||distance>RANGE.advanceTo()&&
                spacing.track().map(t->t.range()==ArcherSpacing.Range.TOO_FAR).orElse(false);
        Set<ArcherSpacing.Way> safe=Set.of();
        if(near){
            if(!feet.ways(enemy.position(),false,false,true).contains(Duelist.Way.BACK)||backed>=14)
                return blade();
            safe=Set.of(ArcherSpacing.Way.BACK);
        }else{
            backed=0;
            if(far&&feet.ways(enemy.position(),true,false,false).contains(Duelist.Way.FORWARD))
                safe=Set.of(ArcherSpacing.Way.FORWARD);
        }
        boolean waiting=!body.effort().canDraw()&&!near&&!far;
        ArrowForecast.Flight shot=null;
        if(!near&&!far&&!waiting){
            if(RoadMelee.inArc(enemy.getX()-body.getX(),enemy.getZ()-body.getZ(),body.getYRot(),.87))
                shot=predict(now,enemy);
            if(shot!=null&&!clear(level,enemy,shot,now))shot=null;
            // Let a passing ally through. If the line stays blocked, join the melee on foot.
            blocked=shot==null?blocked+1:0;
            if(blocked>=35)return blade();
        }else blocked=0;
        var target=new ArcherSpacing.Target(enemy.getUUID(),life(enemy));
        var sight=new ArcherSpacing.Sight(target,distance,shot!=null);
        var hands=draw!=null?ArcherSpacing.Hands.DRAWING:
                waiting?ArcherSpacing.Hands.BUSY:ArcherSpacing.Hands.FREE;
        var decision=spacing.observe(now,RANGE,new ArcherSpacing.Frame(Optional.of(sight),hands,true,safe));
        spacing=decision.after();
        switch(decision.intent()){
            case RETREAT -> {backed++;feet.act(Duelist.Intent.RETREAT,yaw);}
            case APPROACH -> feet.act(Duelist.Intent.CLOSE,yaw);
            default -> feet.halt();
        }
        switch(decision.intent()){
            case LOWER -> lower();
            case DRAW -> {
                body.startUsingItem(InteractionHand.MAIN_HAND);
                if(body.isUsingItem()&&body.getUseItem()==bow){
                    var id=new ArrowHandoff.Shot(body.getUUID(),life(body),++serial,"road");
                    draw=ArrowHandoff.arm(id,now+DRAW,equipment());
                    body.playSound(SoundEvents.CROSSBOW_LOADING_START,.6f,1.2f);
                }
            }
            case KEEP_DRAWING -> {
                if(now>=draw.due())release(level,now,shot);
            }
            default -> {}
        }
        return true;
    }

    private ArrowForecast.Flight predict(long now,LivingEntity enemy){
        var at=new ArrowForecast.Point(body.getX(),body.getEyeY()-.1f,body.getZ());
        var aim=new ArrowForecast.Point(enemy.getX(),enemy.getY()+enemy.getBbHeight()*.6,enemy.getZ());
        var sight=new ArrowForecast.Sight(enemy.getUUID(),life(enemy),aim);
        var step=forecast.sample(now,Optional.of(sight),at,SPEED);
        forecast=step.after();
        return step.forecast().orElse(null);
    }
    private static Vec3 vec(ArrowForecast.Point p){return new Vec3(p.x(),p.y(),p.z());}
    private static ShotLane.Point point(Vec3 p){return new ShotLane.Point(p.x,p.y,p.z);}
    private static ShotLane.Box box(AABB b){
        return new ShotLane.Box(new ShotLane.Point(b.minX,b.minY,b.minZ),new ShotLane.Point(b.maxX,b.maxY,b.maxZ));
    }
    // Gravity curves Y only. The horizontal span of every leg is contained
    // between the endpoints. Include the full possible sweep of each body
    // and slightly more than the .38 margin used by the exact leg screen.
    static boolean crosses(AABB span,AABB box,double dx,double dz,int legs){
        double x=Math.abs(dx)*legs,z=Math.abs(dz)*legs;
        return box.maxX+x>=span.minX&&box.minX-x<=span.maxX&&
                box.maxZ+z>=span.minZ&&box.minZ-z<=span.maxZ;
    }

    /** Short-lived, same-tick observations. Screen the entire proposed arc, not the eye ray. */
    private boolean clear(ServerLevel level,LivingEntity enemy,ArrowForecast.Flight shot,long now){
        var path=shot.path();
        var a=vec(path.get(0));
        var b=vec(path.get(path.size()-1));
        if(!RoadFooting.loaded(level,a,b,1))return false;
        var region=new AABB(a,b).inflate(1+.65*shot.ticks());
        var span=body.sandIndex()>=0?new AABB(a,b).inflate(.39):null;
        var others=level.getEntitiesOfClass(LivingEntity.class,region,
                e->e!=body&&e!=enemy&&e.isAlive()&&!e.isSpectator()&&
                (span==null||crosses(span,e.getBoundingBox(),e.getX()-e.xOld,e.getZ()-e.zOld,path.size()-1)));
        var legs=new ArrayList<ShotLane.Leg>(path.size()-1);
        var launch=point(a);
        for(int n=1;n<path.size();n++){
            var end=vec(path.get(n));
            if(!level.isPositionEntityTicking(BlockPos.containing(end))||
                    level.clip(new ClipContext(a,end,ClipContext.Block.COLLIDER,ClipContext.Fluid.ANY,body))
                            .getType()!=HitResult.Type.MISS)return false;
            var volumes=new ArrayList<ShotLane.Box>(others.size());
            for(var e:others){
                var bounds=e.getBoundingBox().inflate(.38);
                double x=e.getX()-e.xOld,y=e.getY()-e.yOld,z=e.getZ()-e.zOld;
                if(x*x+z*z<=.65*.65)bounds=bounds.expandTowards(x*n,0,z*n);
                if(Math.abs(y)<=1)bounds=bounds.expandTowards(0,y*n,0);
                volumes.add(box(bounds));
            }
            legs.add(new ShotLane.Leg(point(end),true,volumes));
            a=end;
        }
        var frame=new ShotLane.Frame(body.getUUID(),now,++revision);
        return new ShotLane(frame,launch,legs).assess(frame)==ShotLane.Verdict.CLEAR;
    }

    private void release(ServerLevel level,long now,ArrowForecast.Flight shot){
        if(shot==null||!body.effort().canDraw()||body.getTicksUsingItem()<DRAW-1||airborne!=null&&!airborne.isRemoved()){
            interrupt();return;
        }
        var arrow=new FlightArrow(level,body,shot,now,draw.shot());
        var release=new ArrowHandoff.Release(draw.shot(),equipment(),arrow.getUUID(),true);
        var proposed=draw.propose(now,release);
        draw=proposed.after();
        if(!proposed.submit()){lower();return;}
        // Server thread only. Move the one pending action onto this candidate before adding it.
        arrow.receipt=draw;
        draw=null;
        boolean added=level.addFreshEntity(arrow);
        if(added){
            // No payment for an obstructed aim or a rejected entity.
            if(!body.effort().commit(true))arrow.discard();
            spent++;airborne=arrow;
            body.reportPost();
        }
        arrow.receipt=arrow.receipt.confirm(now,arrow.original,arrow.getUUID(),added?
                ArrowHandoff.Evidence.COMMITTED:ArrowHandoff.Evidence.NOT_COMMITTED);
        body.stopUsingItem();
        if(added)body.playSound(SoundEvents.ARROW_SHOOT,1,1);
    }

    /** Forge 1.20.1 clips against the entry face of an expanded box. A walker can
     * step over the arrow's start between ticks. In that case require intersection
     * with the actual body on the segment already shortened by the first block. */
    static Optional<Vec3> contact(AABB body,Vec3 from,Vec3 end){
        AABB padded=body.inflate(.3F);
        var ordinary=padded.clip(from,end);
        if(ordinary.isPresent()||from.equals(end)||padded.distanceToSqr(from)>0)return ordinary;
        return body.contains(from)?Optional.of(from):body.clip(from,end);
    }

    /** Vanilla entity type and packet. The server only restricts lifetime and legal contacts.
     * There is no reference to a target after launch, and no steering or replacement damage. */
    private static final class FlightArrow extends Arrow {
        private final RoadFighter shooter;
        private final long expires;
        private final ArrowHandoff.Shot original;
        private ArrowHandoff receipt;
        FlightArrow(ServerLevel level,RoadFighter shooter,ArrowForecast.Flight shot,long now,ArrowHandoff.Shot original){
            super(level,shooter);
            this.shooter=shooter;
            this.original=original;
            expires=now+(long)Math.ceil(shot.ticks())+2;
            pickup=Pickup.DISALLOWED;
            setBaseDamage(1.4);
            var v=vec(shot.velocity());
            setYRot((float)Math.toDegrees(Math.atan2(v.x,v.z)));
            setXRot((float)Math.toDegrees(Math.atan2(v.y,v.horizontalDistance())));
            yRotO=getYRot();xRotO=getXRot();
            setDeltaMovement(v);
        }
        @Override public boolean shouldBeSaved(){return false;}
        private boolean active(ServerLevel level){
            return receipt!=null&&receipt.owns(original,getUUID())&&level.getGameTime()<=expires&&
                    level.getEntity(shooter.getUUID())==shooter&&getOwner()==shooter&&
                    level.getEntity(shooter.owner()) instanceof ServerPlayer p&&
                    RoadCompany.present(shooter,shooter.owner(),p);
        }
        @Override public void tick(){
            var l=(ServerLevel)level();
            var from=position();
            var end=from.add(getDeltaMovement());
            if(!active(l)||inGround||!RoadFooting.loaded(l,from,end,1)||
                    !l.isPositionEntityTicking(BlockPos.containing(end))){
                discard();return;
            }
            super.tick();
        }
        @Override protected boolean canHitEntity(Entity entity){
            // Never filter to hostiles here. A bystander entering after release stops the arrow.
            if(entity instanceof LivingEntity actor)return actor!=shooter&&actor.isAlive()&&!actor.isSpectator();
            return super.canHitEntity(entity);
        }
        @Override protected EntityHitResult findHitEntity(Vec3 from,Vec3 end){
            // Same single broad phase and nearest-entry ordering as AbstractArrow.
            // Leave impact events, cancellation and damage to the normal arrow tick.
            var sweep=getBoundingBox().expandTowards(getDeltaMovement()).inflate(1);
            Entity first=null;
            double nearest=Double.POSITIVE_INFINITY;
            for(var entity:level().getEntities(this,sweep,this::canHitEntity)){
                var hit=contact(entity.getBoundingBox(),from,end);
                if(hit.isEmpty())continue;
                double distance=from.distanceToSqr(hit.get());
                if(distance<nearest){first=entity;nearest=distance;}
            }
            return first==null?null:new EntityHitResult(first);
        }
        @Override protected void onHitEntity(EntityHitResult hit){
            if(active((ServerLevel)level())&&RoadCompany.hostile(shooter,hit.getEntity()))super.onHitEntity(hit);
            if(!isRemoved())discard();
        }
        @Override protected void onHitBlock(BlockHitResult hit){discard();}
    }
}
