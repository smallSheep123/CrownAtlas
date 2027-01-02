package cn.crownatlas;

import cn.crownatlas.combat.Duelist.Pose;
import java.util.Arrays;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.*;
import static cn.crownatlas.WestMelee.*;

/** An active company can be observed from the road. A bystander has to
 * ask a captain and make a second, deliberate choice before taking part. */
final class WestOnsite implements View {
    private final WestCampaign c;
    private final WestColumn line;
    private final int[] foes=new int[COUNT];
    private final WeakHashMap<AbstractArrow,UUID> releases=new WeakHashMap<>();
    private boolean live,finished;
    private int seenVolley;
    private final Vec3[] posts=new Vec3[COUNT];
    private ServerPlayer witness;
    private int offer=-1,wingOfficer=-1;
    private long wingUntil;
    private long through;
    private WestArrows.Offer arrows;
    private WestRelic.Offer relic;
    private final WestFlagRescue flags;
    WestOnsite(WestCampaign campaign,WestColumn line){
        this.c=campaign;this.line=line;flags=new WestFlagRescue(c,line);reset();
    }
    void reset(){
        live=finished=false;seenVolley=0;offer=wingOfficer=-1;witness=null;arrows=null;relic=null;
        flags.reset();
        Arrays.fill(posts,null);
        Arrays.fill(foes,NONE);
        releases.clear();
    }
    void inspect(ServerPlayer p,int i,long now){
        var w=c.fight();var who=p.getUUID();
        if(w.ended()!=0){
            if(w.withdrawing()==SandFront.side(i)){
                arrows=null;relic=null;
                var soldier=line.fighter(i);
                if(soldier!=null&&p.distanceToSqr(soldier)<=4.5*4.5&&p.hasLineOfSight(soldier))
                    p.sendSystemMessage(msg("yield",SandColors.name(w.withdrawing()),w.alive(w.withdrawing())));
            }else if(relic!=null||arrows==null&&p.isShiftKeyDown()&&w.relic.present(c,who,i,now)){
                // A bow inquiry starts crouched. A standing inquiry and its
                // confirmation remain exclusively the arrow sale.
                relic=w.relic.inspect(p,c,i,now,relic);
            }else arrows=WestArrows.inspect(p,c,i,now,arrows);
            return;
        }
        if(live&&flags.inspect(p,i,now))return;
        if(!WestColumn.captain(i)){
            if(!WestArrows.quiver(p,c,line.fighter(i)))p.sendSystemMessage(msg("line"));
            return;
        }
        int side=SandFront.side(i);
        c.meet(who);
        if(w.withdrawn(who)){p.sendSystemMessage(msg("quit"));return;}
        if(w.ally(who)!=0){
            if(i==0&&w.ally(who)==1&&c.phase()==Phase.MARCH)discussWing(p,w,now);
            else p.sendSystemMessage(msg("pledged",SandColors.name(w.ally(who))));
            return;
        }
        boolean permitted=!p.isSpectator()&&!p.isCreative()&&p.distanceToSqr(WestRoute.CENTER)<=70*70&&w.canPledge(now);
        if(permitted&&p.isShiftKeyDown()&&offer==i&&now<=through&&w.join(who,side,now)){
            c.setDirty();offer=-1;
            p.sendSystemMessage(msg("sworn",SandColors.name(side)));
            if(w.canSplit(who,now))p.sendSystemMessage(msg("wing.hint"));
            return;
        }
        offer=-1;
        if(c.phase()==Phase.MARCH){
            p.sendSystemMessage(msg("deploy",SandColors.name(side),COUNT/2,Waystation.town(side==1?134:123)));
            p.sendSystemMessage(WestScout.report(p,c,side,now));
        }else p.sendSystemMessage(msg("count",SandColors.name(side),w.alive(side),w.alive(3-side)));
        if(permitted&&!p.isShiftKeyDown()){
            offer=i;through=now+200;p.sendSystemMessage(msg("invite",SandColors.name(side)));
        }
    }
    private void discussWing(ServerPlayer p,WestClash w,long now){
        var officer=line.fighter(0);
        int prior=wingOfficer;wingOfficer=-1;
        if(officer==null||p.isCreative()||p.isSpectator()||!RoadCamp.single(p.serverLevel())||
                p.isSleeping()||p.containerMenu!=p.inventoryMenu||p.serverLevel().getEntity(officer.getUUID())!=officer)return;
        var who=p.getUUID();
        if(w.wing())p.sendSystemMessage(msg("wing.march"));
        else if(!w.canSplit(who,now))p.sendSystemMessage(msg("wing.late"));
        else if(!p.isShiftKeyDown()){
            wingOfficer=officer.getId();wingUntil=now+200;
            p.sendSystemMessage(msg("wing.offer"));
        }else if(prior==officer.getId()&&now<=wingUntil&&w.issueWing(who,now)){
            c.setDirty();p.sendSystemMessage(msg("wing.sent"));
        }else p.sendSystemMessage(msg("wing.hint"));
    }
    boolean attending(){return live;}
    boolean hostile(RoadFighter f,Entity other){
        if(!live||c.phase()!=Phase.WAR||witness==null||!line.belongs(f)||!inside(f.position())||
                !f.isAlive()||!other.isAlive()||!inside(other.position()))return false;
        var w=c.fight();
        if(!w.arrived(f.sandIndex()))return false;
        int side=SandFront.side(f.sandIndex());
        if(other instanceof RoadFighter b)return line.belongs(b)&&w.arrived(b.sandIndex())&&w.hp(b.sandIndex())>0&&
                SandFront.side(b.sandIndex())!=side;
        return other==witness&&!witness.isCreative()&&!witness.isSpectator()&&
                w.ally(witness.getUUID())==3-side&&w.permits(witness.getUUID(),witness.level().getGameTime());
    }
    static void launch(ServerPlayer p,AbstractArrow a){
        if(a.tickCount!=0||a.level()!=p.level()||!p.isAlive()||p.isCreative()||p.isSpectator()||
                !inside(p.position())||!inside(a.position())||
                !(p.serverLevel().getChunkSource().getGenerator() instanceof MapGenerator))return;
        var front=WestCampaign.get(p.serverLevel());
        var here=front.scene.battle;
        if(here.live&&p==here.witness&&front.phase()==Phase.WAR&&front.fight().permits(p.getUUID(),p.level().getGameTime()))
            here.releases.put(a,front.batch());
    }
    boolean released(ServerPlayer p,DamageSource source){
        return source.getDirectEntity() instanceof AbstractArrow a&&a.getOwner()==p&&a.level()==p.level()&&
                c.batch().equals(releases.get(a));
    }
    void report(RoadFighter f){
        if(c.phase()!=Phase.WAR||!line.belongs(f))return;
        var w=c.fight();
        int prior=w.spent(f.sandIndex());
        if(w.updated(f.sandIndex(),f.getHealth(),f.arrowsSpent(),f.position(),f.effort())){
            if(live&&witness!=null&&SandFront.bow(f.sandIndex())&&(f.getHealth()==0||f.arrowsSpent()>prior))
                w.relic.observe(w,witness,f);
            if(live&&prior==0&&f.arrowsSpent()==1&&w.supplied(f.sandIndex())&&w.rounds()==0&&
                    witness!=null&&witness.distanceToSqr(f)<=48*48&&witness.hasLineOfSight(f)&&
                    witness.getLookAngle().dot(f.getEyePosition().subtract(witness.getEyePosition()).normalize())>.6){
                boolean first=true;
                for(int i=0;i<COUNT;i++)if(!w.supplied(i)&&w.spent(i)>0){first=false;break;}
                if(first)seenVolley|=1<<f.sandIndex();
            }
            if(live&&f.getHealth()==0)w.fall(f.sandIndex(),f.position(),f.level().getGameTime());
            c.setDirty();
        }
    }
    private LivingEntity actor(int i){return i==PLAYER?witness:line.fighter(i);}
    @Override public Vec3 feet(int i){
        var a=actor(i);return a!=null&&a.isAlive()?a.position():null;
    }
    @Override public boolean hostile(int i,int j){
        RoadFighter f=line.fighter(i);
        var other=actor(j);
        return other!=null&&f!=null&&hostile(f,other);
    }
    @Override public boolean visible(int i,int j){
        var f=line.fighter(i);
        var b=actor(j);
        return f!=null&&b!=null&&f.hasLineOfSight(b);
    }
    private int striker(RoadFighter f){
        if(f.tickCount-f.getLastHurtByMobTimestamp()>12)return NONE;
        var b=f.getLastHurtByMob();
        if(b==witness)return PLAYER;
        return b instanceof RoadFighter enemy&&line.belongs(enemy)?enemy.sandIndex():NONE;
    }
    void outside(ServerPlayer p){
        var w=c.fight();
        if(w!=null&&p.distanceToSqr(WestRoute.CENTER)>70*70&&w.withdraw(p.getUUID())){
            flags.tick(p,p.level().getGameTime(),false);
            c.setDirty();p.sendSystemMessage(msg("quit"));
        }
    }
    void turn(ServerLevel l,ServerPlayer p,long now,boolean full){
        var w=c.fight();
        long elapsed=now-w.opened();
        witness=p;
        live=full&&w.ended()==0&&elapsed>=0;
        flags.tick(p,now,live);
        for(int i=0;i<COUNT;i++){
            var f=line.fighter(i);
            if(f==null)continue;
            int side=SandFront.side(i);
            if(!w.arrived(i)){
                if(!w.enter(i,f.position())){
                    f.gateEnemy(false);
                    f.order(p,WestRoute.wingGoal(i,(int)(now-c.started()),f.position()),null,false);
                    continue;
                }
                c.setDirty();
                report(f);
                if(w.reunited()&&w.ended()==0)p.sendSystemMessage(msg("wing.arrive"));
            }
            f.gateEnemy(live&&w.ally(p.getUUID())==3-side);
            if(!live){
                f.standDownBow();
                if(w.withdrawing()!=0){
                    var post=posts[i];
                    if(post==null)post=posts[i]=WestRally.post(w,i);
                    double dx=f.getX()-post.x,dz=f.getZ()-post.z;
                    boolean stepping=now-w.ended()>=WestRally.PAUSE&&dx*dx+dz*dz>.45*.45;
                    if((!stepping||(now+i)%5==0)&&w.returned(i,f.position(),f.effort()))c.setDirty();
                    if(stepping){
                        f.order(p,post,null,side==w.withdrawing());
                        continue;
                    }
                }
                f.order(p,f.position(),null,false);
                f.holdSand(side==1?-90:90);
                continue;
            }
            boolean ranged=f.getMainHandItem().is(Items.BOW)&&w.spent(i)<w.limit(i);
            boolean first=w.prepared(i);
            boolean held=f.pose()==Pose.WINDUP||f.pose()==Pose.GUARD||ranged&&f.isUsingItem();
            int next=WestMelee.target(i,elapsed,ranged,foes[i],held,striker(f),this,first);
            foes[i]=next;
            var enemy=next==NONE?null:actor(next);
            f.order(p,goal(i,elapsed,ranged,first),enemy,false);
            if((now+i)%10==0)report(f);
        }
        // Only an actual observed release before the other side opened
        // fire counts. No backlog upon returning or reloading the field.
        if(live&&elapsed==WestClash.INTERVAL-1&&seenVolley!=0)
            p.sendSystemMessage(msg("arrows.volley",SandColors.name(w.supply().side()),Integer.bitCount(seenVolley)));
        if(w.ended()!=0&&!finished){
            finished=true;releases.clear();
            p.sendSystemMessage(c.result());
            if(w.withdrawing()!=0&&now==w.ended())
                p.sendSystemMessage(msg("fall",SandColors.name(w.withdrawing()),w.alive(w.withdrawing())));
            WestArrows.hint(p,c,now);
            if(w.relic.finish(p,c,now))p.sendSystemMessage(msg("relic.hint"));
            WestFreight.hint(p,c,now);
        }
    }
}
