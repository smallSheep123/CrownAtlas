package cn.crownatlas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import static cn.crownatlas.WestCampaign.msg;

/** Scene-only gestures. An interrupted crouch has no saved progress.
 * The clash owns the marker, deadlines and single completed handoff. */
final class WestFlagRescue {
    private static final DustParticleOptions WHEAT=new DustParticleOptions(new Vector3f(.94f,.78f,.18f),1.3f);
    private static final DustParticleOptions COPPER=new DustParticleOptions(new Vector3f(.9f,.27f,.12f),1.3f);
    private final WestCampaign c;
    private final WestColumn line;
    private boolean hint,fall,carrying;
    private long started=-1,last=-1;

    WestFlagRescue(WestCampaign c,WestColumn line){this.c=c;this.line=line;}
    void reset(){
        hint=fall=carrying=false;
        started=last=-1;
    }
    private static boolean ready(ServerPlayer p){
        return p.isAlive()&&!p.isRemoved()&&!p.isCreative()&&!p.isSpectator()&&!p.isSleeping()&&
                !p.getAbilities().flying&&p.containerMenu==p.inventoryMenu&&p.getMainHandItem().isEmpty()&&
                WestMelee.inside(p.position())&&RoadCamp.single(p.serverLevel());
    }
    private void taken(ServerPlayer p,int source,long now){
        carrying=true;
        line.refreshRole(source,now);
        c.setDirty();
        p.sendSystemMessage(msg("flag.taken"));
    }
    // WestColumn already checked the actual hand, local actor and sight.
    boolean inspect(ServerPlayer p,int i,long now){
        var w=c.fight();var who=p.getUUID();
        if(!w.permits(who,now)||!ready(p))return false;
        var f=line.fighter(i);
        if(f==null||!w.arrived(i)||f.getHealth()!=w.hp(i)||!WestMelee.inside(f.position())||
                p.serverLevel().getEntity(f.getUUID())!=f)return false;
        if(w.carries(who,now)){
            if(!p.isShiftKeyDown()&&w.pass(who,i,now)){
                carrying=false;
                line.refreshRole(i,now);
                c.setDirty();
                p.sendSystemMessage(msg("flag.raised"));
            }else p.sendSystemMessage(msg("flag.wrong"));
            return true;
        }
        if(p.isShiftKeyDown()&&w.relieve(who,i,now)){
            taken(p,i,now);
            return true;
        }
        return false;
    }
    private static boolean visible(ServerPlayer p,Vec3 point){
        var l=p.serverLevel();
        return p.distanceToSqr(point)<32*32&&l.isPositionEntityTicking(BlockPos.containing(point))&&
                l.clip(new ClipContext(p.getEyePosition(),point.add(0,.5,0),
                        ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    void tick(ServerPlayer p,long now,boolean live){
        var w=c.fight();var who=p.getUUID();
        int side=w.ally(who),source=w.flagSource();
        var flag=w.flag();
        if(flag==null){
            if(hint||!live||!w.permits(who,now)||w.hp(source)>=20)return;
            var f=line.fighter(source);
            if(f!=null&&p.distanceToSqr(f)<32*32&&p.hasLineOfSight(f)){
                hint=true;
                p.sendSystemMessage(msg("flag.hint"));
            }
            return;
        }
        if(flag.raised()!=0)return;
        if(w.carries(who,now)){
            if(!carrying)taken(p,source,now);
            return;
        }
        if(!w.permits(who,now)||!flag.onGround(now)){
            if(carrying||fall){
                if(carrying)line.refreshRole(source,now);
                p.sendSystemMessage(msg("flag.lost"));
                reset();
            }
            return;
        }
        Vec3 pos=flag.drop();
        boolean near=p.distanceToSqr(pos)<=2.25*2.25;
        if(!live||!near&&now%4!=0||!visible(p,pos))return;
        if(!fall){fall=true;p.sendSystemMessage(msg("flag.fall"));}
        if(now%4==0)p.serverLevel().sendParticles(p,side==1?WHEAT:COPPER,false,
                pos.x,pos.y+.4,pos.z,8,.22,.28,.22,0);
        if(!near||!p.isShiftKeyDown()||!p.onGround()||!ready(p))return;
        if(now!=last+1)started=now;
        last=now;
        if(w.recover(who,started,now))taken(p,source,now);
    }
}
