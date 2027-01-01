package cn.crownatlas;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Per open world. A lesson uses the learner's own steps, never an invented enemy. */
final class FieldSigns {
    private static final String SKILL = "crownatlas:read_tracks";
    private static final DustParticleOptions DUST = new DustParticleOptions(new Vector3f(.64f,.45f,.23f),.8f);
    private final GroundTrail practice = new GroundTrail();
    private final GroundTrail[] trails;
    private final int[] bodies;
    private int observer = -1, guide = -1;
    private UUID owner;
    private boolean greeting;
    private long nextHint;
    private GroundTrail.Print focus;
    private Report report;

    // An observation, not a reservation or a shipment. Only the dispatcher knows the current batch.
    record Report(UUID observer, UUID body, long made, long examined, GroundTrail.Heading heading) {
        static Report observe(Report prior, UUID who, GroundTrail.Print mark, long now) {
            if (!known(who) || mark==null || !known(mark.body()) || who.equals(mark.body())
                    || mark.made()<0 || mark.made()>now || mark.heading()==null) return prior;
            if (prior!=null && (!who.equals(prior.observer) || now<prior.examined || mark.made()<=prior.made))
                return prior;
            return new Report(who,mark.body(),mark.made(),now,mark.heading());
        }
    }

    FieldSigns(int count) {
        trails = new GroundTrail[count];
        bodies = new int[count];
        for (int i=0; i<count; i++) trails[i] = new GroundTrail();
    }

    static boolean learned(CompoundTag root, UUID player) {
        if (root == null || !known(player)) return false;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return false;
        return lesson(player).equals(root.getCompound(Player.PERSISTED_NBT_TAG).get(SKILL));
    }

    private static boolean known(UUID observer) {
        return observer != null && (observer.getMostSignificantBits() | observer.getLeastSignificantBits()) != 0;
    }

    private static CompoundTag lesson(UUID player) {
        var tag = new CompoundTag();
        tag.putInt("version",1);
        tag.putUUID("owner",player);
        return tag;
    }

    static boolean learn(CompoundTag root, UUID player) {
        if (root == null || !known(player)) return false;
        String key = Player.PERSISTED_NBT_TAG;
        if (root.contains(key) && !root.contains(key, Tag.TAG_COMPOUND)) return false;
        var data = root.getCompound(key);
        if (data.contains(SKILL)) return false;
        data.put(SKILL,lesson(player));
        root.put(key,data);
        return true;
    }

    private static boolean student(ServerPlayer p) {
        return p != null && p.isAlive() && !p.isRemoved() && !p.hasDisconnected() && !p.isCreative()
                && !p.isSpectator() && !p.isSleeping();
    }

    void clear() {
        guide = observer = -1;
        owner = null;
        focus = null;
        report = null;
        greeting = false;
        nextHint = 0;
        practice.clear();
        for (var t : trails) t.clear();
    }

    private void bind(ServerPlayer p) {
        if (observer == p.getId() && p.getUUID().equals(owner)) return;
        clear();
        observer = p.getId();
        owner = p.getUUID();
    }

    // Called only by the verified in-person exchange at the hunter's shelter.
    void offer(ServerPlayer p, Wayfarer w) {
        if (!student(p) || !p.hasLineOfSight(w) || learned(p.getPersistentData(),p.getUUID())) return;
        bind(p);
        guide = w.getId();
        greeting = true;
        practice.clear();
    }

    private static GroundTrail.Foot foot(ServerLevel l, LivingEntity e) {
        if (!e.onGround() || e.isPassenger() || e.isInWaterOrBubble() || e.isInLava()
                || e.isFallFlying() || !RoadFooting.finite(e.position())) return null;
        var pos = e.position();
        return supported(l,pos,e) ? new GroundTrail.Foot(pos.x,pos.y,pos.z) : null;
    }

    private static boolean supported(ServerLevel l, Vec3 at, LivingEntity e) {
        var block = BlockPos.containing(at.x,at.y-.025,at.z);
        if (!l.isPositionEntityTicking(block) || !l.getFluidState(block).isEmpty()) return false;
        var hit = l.clip(new ClipContext(at.add(0,.08,0),at.add(0,-.06,0),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,e));
        return hit.getType() == HitResult.Type.BLOCK && Math.abs(hit.getLocation().y-at.y) < .025;
    }

    private void lesson(ServerPlayer p, long tick) {
        if (guide < 0) return;
        var l = p.serverLevel();
        if (!(l.getEntity(guide) instanceof Wayfarer w) || !w.isAlive() || !GreyHunter.ID.equals(w.identity())
                || !w.getUUID().equals(Wayfarer.stableId(l,GreyHunter.ID)) || p.distanceToSqr(w)>25
                || !w.hasLineOfSight(p) || !p.hasLineOfSight(w)) {
            guide = -1;
            practice.clear();
            return;
        }
        if (w.speakingTo(p)) return;
        if (greeting) {
            greeting = false;
            p.displayClientMessage(text("exercise"),true);
        }
        practice.sample(owner,tick,foot(l,p));
    }

    void tick(ServerPlayer p, RoadWatch watch) {
        if (!student(p)) {
            if (owner != null) clear();
            return;
        }
        bind(p);
        var level = p.serverLevel();
        long now = level.getGameTime();
        lesson(p,now);
        boolean any = practice.size()>0;
        for (int j=0; j<trails.length; j++) {
            RoadFighter f = watch.tracked(j);
            GroundTrail t = trails[j];
            if (f == null || f.level()!=level || !p.getUUID().equals(f.owner()) || f.isRemoved()
                    || !f.isAlive() || !level.isPositionEntityTicking(f.blockPosition())) {
                t.clear();
                continue;
            }
            if (bodies[j]!=f.getId()) t.clear();
            bodies[j] = f.getId();
            t.sample(f.getUUID(),now,foot(level,f));
            any |= t.size()>0;
        }
        if (!any || now%4!=0 || p.isPassenger() || p.isUsingItem() || !p.onGround()) return;
        var chosen = facing(p,practice,now);
        if (chosen == null) {
            for (var trail : trails) {
                var found = facing(p,trail,now);
                if (found!=null && (chosen==null || found.made()>chosen.made())) chosen = found;
            }
        }
        if (chosen == null) return;
        var at = chosen.foot();
        level.sendParticles(p,DUST,false,at.x(),at.y()+.055,at.z(),3,.04,.012,.04,0);
        if (!p.isShiftKeyDown()) return;
        if (chosen.equals(focus) && now<nextHint) return;
        nextHint = now + 20;
        focus = chosen;
        if (owner.equals(chosen.body())) {
            if (guide<0 || !learn(p.getPersistentData(),owner)) return;
            guide = -1;
            practice.clear();
            p.displayClientMessage(text("learned",heading(chosen)),true);
        } else if (learned(p.getPersistentData(),owner)) {
            report = Report.observe(report,owner,chosen,now);
            p.displayClientMessage(text("read",heading(chosen),chosen.age(now)/20),true);
        } else p.displayClientMessage(text("seen"),true);
    }

    // Only the sign on the ground is examined. Looking at an actor never updates an old print.
    static boolean aimed(Vec3 eye, Vec3 direction, Vec3 at) {
        if (!RoadFooting.finite(eye) || !RoadFooting.finite(at) || !RoadFooting.finite(direction)
                || direction.y>=0 || Math.abs(direction.lengthSqr()-1)>.001) return false;
        var delta = at.subtract(eye);
        double reach = delta.dot(direction);
        return reach>0 && delta.lengthSqr()<=16 && delta.subtract(direction.scale(reach)).lengthSqr()<=.40*.40;
    }

    private static GroundTrail.Print facing(ServerPlayer p, GroundTrail trail, long now) {
        var eye = p.getEyePosition();
        var direction = p.getLookAngle();
        if (direction.y>=0) return null;
        var l = p.serverLevel();
        for (var mark : trail.prints()) {
            var a = mark.foot();
            var at = new Vec3(a.x(),a.y(),a.z());
            if (mark.age(now)<0 || !aimed(eye,direction,at)
                    || !RoadFooting.loaded(l,eye,at,1) || !supported(l,at,p)) continue;
            var ray = l.clip(new ClipContext(eye,at.add(0,.06,0),
                    ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p));
            if (ray.getType()==HitResult.Type.MISS) return mark;
        }
        return null;
    }

    Report last(UUID who) { return who!=null && who.equals(owner) ? report : null; }

    private static Component heading(GroundTrail.Print mark) {
        return text("dir."+mark.heading().name().toLowerCase(Locale.ROOT));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("journey.crownatlas.tracks."+key,args);
    }
}
