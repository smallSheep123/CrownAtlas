package cn.crownatlas;

import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.EntityHitResult;
import static cn.crownatlas.AtlasSmoke.*;
import static cn.crownatlas.Wayfarer.Activity.*;

/** Observe one live boarding. The passenger uses only the bound use/attack
 * buttons. The other run faces the very same threat without pressing either. */
final class AtlasSmokeParry {
    private record Round(int tick,int state,int windup,int opening,int parries,int hits,int wounds,long covered){
        int stops(){return parries+(covered>=0?1:0);}
    }
    private final boolean defend,paired;
    private volatile Round latest=new Round(0,1,0,0,0,0,0,-100);
    private RaidFight fight; // Server thread only, including the rejoin health check.
    private float hp;
    private int hurt,raises;
    private int guards,attacks,frames,aimed;
    private int sword,swing,empty,after;
    private boolean shown;
    AtlasSmokeParry(boolean defend,boolean paired){this.defend=defend;this.paired=paired;}
    boolean frame(Wayfarer guard){
        var r=latest;
        if(r.state!=1)return false;
        if(guard.getMainHandItem().is(net.minecraft.world.item.Items.WOODEN_SWORD)){
            if(guard.activity()==GUARD)sword++;
            if(guard.swinging)swing++;
        }else if(r.covered>=0&&guard.activity()==SHELTER&&guard.getMainHandItem().isEmpty())empty++;
        if(r.covered>=0)after++;
        return r.covered<0?r.windup>0:after<=4;
    }

    // The raid tick can run between PlayerTick.START and ServerTick.END.
    // Even there only a recorded wound may account for an HP reduction.
    int damageBudget(){return defend||fight==null?0:3*fight.wounds();}
    void sample(ServerPlayer p,ShipRecord v,Wayfarer actor,UUID id){
        var prior=latest;
        if(fight==null){fight=v.raid.fight();hp=p.getHealth();}
        var f=v.raid.fight();
        var r=new Round(prior.tick+1,v.raidState,f.windup(),f.opening(),f.parries(),f.hits(),f.wounds(),f.covered());
        if(r.covered!=prior.covered){
            check(paired&&prior.covered<0&&r.covered==v.sailingTicks&&prior.windup==1&&
                    r.opening==18&&r.parries==0&&r.hits==0&&r.wounds==0,"unearned cover "+r);
            log("OFFING_INTERCEPT "+r+" hp="+p.getHealth()+" player="+p.position()+" enemy="+actor.position());
        }
        check(p.getInventory().isEmpty()&&p.isAlive()&&!p.isShiftKeyDown(),"equipped or crouching passenger");
        check(r.state!=1||actor!=null&&id.equals(actor.getUUID())&&actor.isAlive(),"lost boarder");
        check(r.parries>=prior.parries&&r.hits>=prior.hits&&r.wounds>=prior.wounds&&
                r.stops()<=3&&r.hits<=r.stops()&&r.wounds<=3&&r.stops()-r.hits<=1&&
                (defend?r.wounds==0:r.parries==0),"unexpected combat "+r);
        boolean raised=r.windup>0&&prior.windup==0;
        if(raised)raises++;
        float loss=hp-p.getHealth();
        if(r.wounds>prior.wounds){
            check(r.wounds==prior.wounds+1&&loss>0&&loss<=3.001,"wound damage "+loss+" "+r);
            hurt++;
        }else check(loss<=0,"unrelated damage "+loss+" "+r);
        hp=p.getHealth();
        if(raised||r.parries!=prior.parries||r.hits!=prior.hits||r.wounds!=prior.wounds||r.state!=prior.state)
            log("OFFING_FIGHT "+r+" hp="+hp+" loss="+loss+" distance="+(actor==null?-1:p.distanceTo(actor)));
        latest=r;
    }

    String client(Minecraft mc,Wayfarer foe){
        var r=latest;
        if(foe==null||r.state!=1)return null;
        var p=mc.player;
        check(mc.screen==null&&p.getInventory().isEmpty()&&!p.isShiftKeyDown(),"passenger not ready");
        boolean raised=foe.activity()==WINDUP&&r.windup>0;
        boolean open=foe.activity()==OPENING&&r.opening>0;
        frames=open?frames+1:0;
        if(paired&&r.covered<0)return null;
        if(paired&&r.hits==0&&after<=4){
            if(swing>0&&after>=2&&open){shown=true;return "intercept";}
            return null;
        }
        if(!(mc.hitResult instanceof EntityHitResult hit)||hit.getEntity()!=foe||
                p.distanceToSqr(foe)>2.95*2.95||!p.hasLineOfSight(foe))return null;
        if(raised)aimed++;
        if(!defend)return raised&&r.windup<=8?"unguarded":null;
        // No held guard and no speculative punches. Wait for visible poses,
        // leaving several ticks for the ordinary integrated-client packets.
        if(raised&&r.windup<=8&&guards==r.parries&&attacks==r.hits&&r.hits==r.stops()){
            KeyMapping.click(mc.options.keyUse.getKey());
            guards++;
            log("OFFING_USE n="+guards+" d="+p.distanceTo(foe)+" key="+mc.options.keyUse.getKey()+" "+r);
        }
        if(!open)return null;
        if(frames>=3&&attacks==r.hits&&guards==r.parries&&r.stops()==r.hits+1){
            KeyMapping.click(mc.options.keyAttack.getKey());
            attacks++;
            log("OFFING_ATTACK n="+attacks+" d="+p.distanceTo(foe)+" key="+mc.options.keyAttack.getKey()+" "+r);
        }
        return !paired&&frames>=2?"opening":null;
    }
    void verify(){
        var r=latest;
        if(paired){
            log("OFFING_BLADE ready="+sword+" swing="+swing+" spent="+empty+" shown="+shown);
            check(r.covered>=0&&shown&&swing>0&&sword>=7&&empty>=12,"missing watch animation");
        }
        check(raises==3&&aimed>=3&&(defend?
                r.state==5&&guards==(paired?2:3)&&attacks==3&&r.parries==guards&&r.hits==3&&hurt==0:
                r.state==4&&guards==0&&attacks==0&&r.wounds==3&&hurt==3),"unproven boarding "+r);
        log("OFFING_FIGHT_OK defend="+defend+" raises="+raises+" aimed="+aimed+
                " uses="+guards+" attacks="+attacks+" hurt="+hurt+" "+r);
    }
}
