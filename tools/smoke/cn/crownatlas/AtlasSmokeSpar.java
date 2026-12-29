package cn.crownatlas;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.EntityHitResult;
import static cn.crownatlas.AtlasSmoke.*;
import static java.lang.Math.*;

/** The server reports drill state. All player actions use the Minecraft
 * crosshair and normal attack/shift bindings. Neither combatant is moved. */
final class AtlasSmokeSpar {
    private record Round(int id,boolean active,boolean won,int windup,int counter,int parries,
                         int blocked,int hits,int wounds){}
    private volatile Round latest=new Round(0,false,false,0,0,0,0,0,0);
    private volatile boolean lost;
    private int lastPunch=-100,attacks,defences;
    private boolean crouched;
    private int number;
    private boolean finished;

    // Server thread. A third enemy hit ends training and clears its scores.
    void sample(ShipRecord v,SailOrder action){
        if(finished)return;
        if(action==SailOrder.DRILL)number++;
        if(number==0)return;
        var prior=latest;
        var r=new Round(number,v.training(),v.drillPassed,v.windup,v.counter,v.parries,
                v.blockedStrikes,v.guardHits,v.hostileHits);
        if(r.id==prior.id&&prior.active&&!r.active&&!r.won&&action!=SailOrder.RETIRE){
            check(prior.wounds==2&&prior.hits==0&&prior.parries==0,"unexpected drill interruption "+prior);
            lost=true;
            log("VOYAGE_DEFEAT round="+number+" enemyHits=3");
        }
        if(!r.equals(prior)&&(r.active!=prior.active||r.won!=prior.won||r.hits!=prior.hits||
                r.wounds!=prior.wounds||r.parries!=prior.parries||r.blocked!=prior.blocked||
                r.windup>prior.windup||r.counter>prior.counter))log("VOYAGE_SPAR "+r);
        latest=r;
        finished=r.won;
    }
    boolean lost(){return lost;}
    boolean charged(){var r=latest;return r.active&&r.wounds>0&&r.windup>1;}
    boolean opened(){var r=latest;return r.active&&r.parries>0&&r.counter>0;}

    void controls(Minecraft mc,Windship ship,int tick,boolean defend){
        var r=latest;
        var p=mc.player;
        boolean press=defend&&r.active&&r.windup>0&&r.windup<=8;
        mc.options.keyShift.setDown(press);
        if(press&&!crouched){
            defences++;
            log("VOYAGE_PARRY_INPUT t="+tick+" windup="+r.windup+" defence="+defences);
        }
        crouched=press;
        if(!r.active)return;
        for(var e:mc.level.entitiesForRendering()){
            if(!(e instanceof Wayfarer foe)||foe.role()!=Wayfarer.Role.RAIDER||!ship.aboard(foe))continue;
            var d=foe.position().add(0,foe.getBbHeight()*.65,0).subtract(p.getEyePosition());
            float yaw=(float)toDegrees(atan2(-d.x,d.z));
            p.setYRot(yaw);p.setYHeadRot(yaw);
            p.setXRot((float)-toDegrees(atan2(d.y,d.horizontalDistance())));
            if(!defend||press||tick-lastPunch<14||p.distanceToSqr(foe)>2.95*2.95||
                    !(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=foe||!p.hasLineOfSight(foe))return;
            // One premature blow must be blocked. After that, strike only
            // inside a counter window, once per successful defence.
            if(r.counter<=0&&(r.blocked>0||r.windup>0))return;
            KeyMapping.click(mc.options.keyAttack.getKey());
            lastPunch=tick;attacks++;
            log("VOYAGE_STRIKE actor="+foe.getUUID()+" t="+tick+" distance="+foe.distanceTo(p)+
                    " counter="+r.counter+" blocked="+r.blocked+" attacks="+attacks);
            return;
        }
    }
    boolean verify(boolean guard){
        var r=latest;
        boolean pass=r.won&&!r.active&&r.wounds==0&&r.hits==3&&r.parries==3&&r.blocked>0&&
                defences==3&&attacks>=4&&(guard?lost&&r.id==3:r.id==1);
        log("VOYAGE_SPAR_END pass="+pass+" loss="+lost+" parryInputs="+defences+
                " attacks="+attacks+" result="+r);
        return pass;
    }
}
