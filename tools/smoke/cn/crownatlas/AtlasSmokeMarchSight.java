package cn.crownatlas;

import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import static cn.crownatlas.AtlasSmoke.*;

/** QA only. Count client ticks, independently of frame rate. Compare the
 * game's real crosshair with the same ray ignoring only friendly fighters.
 * A guard standing in the picture is not necessarily in the way of a blow.
 * Nothing here changes collision, target eligibility, reach or health. */
final class AtlasSmokeMarchSight {
    private static final class Span {
        int ticks,blocked,run,peak;
        void note(boolean observed,boolean obstruction){
            if(observed)ticks++;
            if(!observed||!obstruction){run=0;return;}
            blocked++;peak=Math.max(peak,++run);
        }
    }
    private final Span follow=new Span(),view=new Span(),attack=new Span();
    private int guardClicks,foeClicks,near,friendDamage;
    private int settled;
    private RoadFighter quarry;
    private static boolean friendly(Entity e){
        return e instanceof RoadFighter g&&!g.raider()&&g.freelance()&&g.isAlive();
    }

    void follow(Minecraft mc,boolean moving){
        if(!moving||mc.screen!=null){follow.note(false,false);return;}
        mc.gameRenderer.pick(1);
        follow.note(true,mc.hitResult instanceof EntityHitResult h&&friendly(h.getEntity()));
    }
    private void lost(){
        view.note(false,false);attack.note(false,false);
    }
    boolean aim(Minecraft mc,AtlasSmokeTrailWalk walk,List<RoadFighter> enemies,boolean exchanged){
        var p=mc.player;
        if(quarry==null||!enemies.contains(quarry)){
            lost();
            quarry=null;
            for(var enemy:enemies)if(quarry==null||p.distanceToSqr(enemy)<p.distanceToSqr(quarry))quarry=enemy;
        }
        if(quarry==null||!walk.face(mc,quarry.getX(),quarry.getY()+1.17,quarry.getZ())){
            lost();return false;
        }
        // Use the exact client camera and current tick for BOTH queries.
        // Include bystanders, terrain and other enemies in the control ray.
        mc.gameRenderer.pick(1);
        var eye=p.getEyePosition(1);
        var delta=p.getViewVector(1).scale(16);
        var box=p.getBoundingBox().expandTowards(delta).inflate(1);
        var wall=p.pick(16,1,false);
        double limit=wall.getType()==HitResult.Type.MISS?256:eye.distanceToSqr(wall.getLocation());
        var clear=ProjectileUtil.getEntityHitResult(p,eye,eye.add(delta),box,
                e->!e.isSpectator()&&e.isPickable()&&!friendly(e),limit);
        if(clear==null||!(clear.getEntity() instanceof RoadFighter first)||!enemies.contains(first)){
            lost();return false;
        }
        if(first!=quarry){lost();quarry=first;}
        var front=ProjectileUtil.getEntityHitResult(p,eye,eye.add(delta),box,
                e->!e.isSpectator()&&e.isPickable(),limit);
        boolean obscured=front!=null&&friendly(front.getEntity())&&
                eye.distanceToSqr(front.getLocation())<eye.distanceToSqr(clear.getLocation());
        if(obscured&&eye.distanceToSqr(front.getLocation())<=4)near++;
        view.note(true,obscured);
        double reach=p.getEntityReach();
        boolean possible=eye.distanceToSqr(clear.getLocation())<=reach*reach&&p.canReach(quarry,0);
        var picked=mc.hitResult instanceof EntityHitResult h?h.getEntity():null;
        boolean blocked=obscured&&front.getEntity()==picked;
        attack.note(possible,blocked);
        // Once the guard and sentry have both landed a blow, take an actual
        // step into range if needed. Swing at what the game has picked, never
        // at the hypothetical target behind another entity.
        if(exchanged&&!possible&&guardClicks+foeClicks==0)mc.options.keyUp.setDown(true);
        if(possible&&exchanged&&guardClicks+foeClicks==0&&attack.ticks>=4&&
                (blocked||picked==quarry)&&p.getAttackStrengthScale(.5f)>=.95f&&p.canReach(picked,0)){
            mc.gameMode.attack(p,picked);
            p.swing(InteractionHand.MAIN_HAND);
            if(blocked)guardClicks++;else foeClicks++;
            log("FREE_MARCH_SWING target="+quarry.slot()+" actual="+((RoadFighter)picked).slot()+
                    " blocked="+blocked+" reach="+reach+" enemyDistance="+eye.distanceTo(clear.getLocation()));
        }
        if(guardClicks+foeClicks>0)settled++;
        return true;
    }
    boolean complete(){return settled>=5&&view.ticks>=10&&attack.ticks>=4;}

    // Called on the server, before every wound check and for the entire
    // withdrawal. Rejected swings must not turn into player or guard damage.
    void observe(ServerPlayer p,RoadFighter guard){
        if(p.getLastHurtByMob()==guard||guard.getLastHurtByMob()==p||
                guard.getLastHurtByMob() instanceof RoadFighter g&&!g.raider()||
                guard.getLastDamageSource()!=null&&guard.getLastDamageSource().getEntity()==p){
            friendDamage++;
            throw new IllegalStateException("friendly fire involving "+guard.getUUID());
        }
    }
    String combat(){
        return "aimTicks="+view.ticks+" occluded="+view.blocked+" peak="+view.peak+
                " near="+near+" reachTicks="+attack.ticks+" reachBlocked="+attack.blocked+" reachPeak="+attack.peak+
                " guardClicks="+guardClicks+" foeClicks="+foeClicks;
    }
    void verify(ServerPlayer p,int hires){
        double dealt=p.getStats().getValue(Stats.CUSTOM.get(Stats.DAMAGE_DEALT))/10.0;
        log("FREE_MARCH_SIGHT hires="+hires+" followTicks="+follow.ticks+" followBlocked="+follow.blocked+
                " followPeak="+follow.peak+" "+combat()+" friendlyHits="+friendDamage+" playerDealt="+dealt);
        check(complete()&&follow.ticks>200&&guardClicks+foeClicks==1&&friendDamage==0,
                "incomplete foreground measurement");
    }
}
