package cn.crownatlas;

import java.util.function.BiPredicate;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.AtlasSmoke.*;

/** Optional branch of the actual sword duel. The server observes the
 * retreat, the hit east of the neutral line, and the guard's return.
 * The client doesn't give orders to the guard or adjust either actor. */
final class AtlasSmokeReedReply {
    static final String ANSWER="regional_vault_counter";
    private enum Phase { OPEN, DRAW, BREAK, RETURN, RESUME }
    private volatile Phase phase=Phase.OPEN;
    private volatile boolean picture;
    private boolean answered,passedCorner,invalidHit;
    private boolean quietMeter,reengaged;
    private long start;
    private float wound;
    private int quiet;

    void hit(ServerPlayer p,RoadFighter guard){
        if(phase==Phase.DRAW&&!answered&&p.getX()>743&&guard.getX()>741){
            if(guard.retreating()||!guard.hasLineOfSight(p)||guard.distanceTo(p)>2.35)invalidHit=true;
            log("VAULT_REPLY_HIT x="+p.getX()+" guardX="+guard.getX()+" distance="+guard.distanceTo(p));
            answered=true;
        }
        if(phase==Phase.RETURN)invalidHit=true;
    }

    void sample(ServerPlayer p,RoadFighter guard,int hits,Vec3 post){
        check(!invalidHit,"counter landed without contact or after taking the side passage");
        if(hits==0||phase==Phase.RESUME)return;
        long now=p.level().getGameTime();
        if(phase==Phase.OPEN){
            start=now;
            wound=guard.getHealth();
            check(wound>0&&wound<20,"first hit did not wound");
            phase=Phase.DRAW;
        }
        check(hits==1&&wound==guard.getHealth()&&guard.getZ()>=124,
                "extra hit, regeneration or pursuit out of the chamber");
        check(now-start<330,"failed to draw guard back "+phase+" "+p.position()+" "+guard.position());
        if(phase==Phase.DRAW&&answered&&picture)phase=Phase.BREAK;
        if(phase==Phase.BREAK&&p.getX()>=746&&p.getZ()<124){
            phase=Phase.RETURN;
            log("VAULT_REPLY_LEFT hp="+wound+" player="+p.position()+" sentry="+guard.position());
        }
        if(phase!=Phase.RETURN)return;
        quiet=guard.distanceToSqr(post)<.25?quiet+1:0;
        if(quiet>=12){
            log("VAULT_REPLY_HOME hp="+wound+" quiet="+quiet+" t="+(now-start)+" sentry="+guard.position());
            phase=Phase.RESUME;
        }
    }

    boolean drive(Minecraft mc,RoadFighter guard,AtlasSmokeTrailWalk walk,BiPredicate<Minecraft,String> shot){
        if(phase==Phase.RETURN&&RoadPulse.meter()<0)quietMeter=true;
        if(phase==Phase.RESUME&&quietMeter&&RoadPulse.meter()>=0)reengaged=true;
        switch(phase){
            case OPEN->{return false;}
            case DRAW->{
                if(mc.player.getX()<=743)walk.go(mc,744,126.5,.25);
                else if(walk.face(mc,guard.getX(),guard.getEyeY()-.35,guard.getZ())
                        &&guard.getX()>741&&!picture)picture=shot.test(mc,ANSWER);
            }
            case BREAK->{
                if(!passedCorner)passedCorner=walk.go(mc,746.7,126.5,.3);
                else walk.go(mc,746.7,123,.27);
            }
            case RETURN->walk.go(mc,746.7,123,.27);
            case RESUME->{
                if(passedCorner)passedCorner=!walk.go(mc,746.7,126.5,.3);
                else return false;
            }
        }
        return true;
    }

    void verify(){
        check(answered&&picture&&phase==Phase.RESUME&&quiet>=12,"no response to eastbound attacker");
        check(quietMeter&&reengaged,"combat meter did not hide and reopen after disengagement");
        log("SENTRY_BREAK hidden=true resumed=true");
    }
}
