package cn.crownatlas;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import static cn.crownatlas.WestCampaign.msg;
import static cn.crownatlas.WestPack.*;

/** The physical cartage service. A single non-ownable mule with a real
 * collision body, never a simulated delivery when the guide walks away. */
final class WestFreight {
    private RoadMule mule;
    private Offer offer;
    private long retry,next;
    RoadMule mule(){return mule;}
    void clear(){
        if(mule!=null&&!mule.isRemoved())mule.discard();
        mule=null;offer=null;next=retry=0;
    }

    static void hint(ServerPlayer p,WestCampaign c,long now){
        if(c.fight().ended()==now&&quote(VoyageBook.get(p.serverLevel()),c,p.getUUID(),0,now)!=null)
            p.sendSystemMessage(msg("pack.hint"));
    }
    private static boolean free(ServerPlayer p,VoyageBook b){
        return !p.isSpectator()&&!p.isSleeping()&&p.containerMenu==p.inventoryMenu&&
                !ReedGateDesk.occupied(p,b);
    }
    private static void directions(ServerPlayer p,Leg leg){
        if(leg.arrived())p.sendSystemMessage(msg("pack.ready"));
        else if(leg.route()==null)p.sendSystemMessage(msg("pack.start"));
        else p.sendSystemMessage(msg("pack.lane",
                msg(leg.route()==WestRoute.Plan.PASS?"pack.road":"pack.shelf"),leg.wage()));
    }
    private boolean real(ServerLevel l,ServerPlayer p,WestCampaign c){
        return mule!=null&&RoadCompany.present(mule,mule.owner(),p)&&mule.run().equals(c.batch())&&
                l.getEntity(mule.getUUID())==mule&&l.isPositionEntityTicking(mule.blockPosition());
    }
    void inspect(ServerPlayer p,RoadMule body){
        if(mule==null||body!=mule)return;
        var l=p.serverLevel();var c=WestCampaign.get(l);long now=l.getGameTime();
        if(c.scene.freight!=this||!RoadCamp.single(l)||!real(l,p,c)||now<next||
                !p.onGround()||!mule.onGround()||p.distanceToSqr(body)>4.5*4.5||
                !p.hasLineOfSight(body)||!p.getMainHandItem().isEmpty())return;
        next=now+8;
        var b=VoyageBook.get(l);var who=p.getUUID();var leg=b.westPack.current(c);
        if(!rest(c,now)){p.sendSystemMessage(msg("pack.late"));return;}
        if(!free(p,b)||leg!=null&&!leg.who().equals(who)){
            offer=null;p.sendSystemMessage(msg("pack.again"));return;
        }
        if(leg!=null){
            if(leg.paid()!=0)p.sendSystemMessage(msg("pack.done"));
            else if(!leg.arrived())directions(p,leg);
            else if(pay(b,c,who,now,body.position())){
                FreightWire.sync(p);
                p.sendSystemMessage(msg("pack.paid",leg.wage(),b.coins(who)));
            }else p.sendSystemMessage(msg("pack.again"));
            return;
        }
        long left=c.fight().ended()+WestCampaign.CAMP-now;
        if(left<DISPATCH){
            offer=null;p.sendSystemMessage(msg("pack.late"));return;
        }
        if(!p.isShiftKeyDown()){
            offer=quote(b,c,who,body.getId(),now);
            if(offer==null)p.sendSystemMessage(msg("pack.again"));
            else{
                p.sendSystemMessage(msg(c.fight().winner()==2?"pack.risk":"pack.normal",offer.road(),offer.north()));
                p.sendSystemMessage(msg("pack.take",left/20));
            }
        }else{
            if(body.distanceToSqr(LOAD)<.1&&take(b,c,who,body.getId(),now,offer))directions(p,b.westPack.current(c));
            else p.sendSystemMessage(msg("pack.again"));
            offer=null;
        }
    }

    void update(ServerLevel level,ServerPlayer p,WestCampaign c,long now){
        if(mule!=null&&(!real(level,p,c)||mule.distanceToSqr(p)>WestColumn.LEAVE*WestColumn.LEAVE))clear();
        if(!rest(c,now)){
            // Don't vanish under a traveller when a truce ends.
            if(mule!=null&&p.distanceToSqr(mule)>24*24)clear();
            return;
        }
        if(!WestColumn.near(p.getX(),p.getZ()))return;
        var b=VoyageBook.get(level);var leg=b.westPack.current(c);var who=p.getUUID();
        if(leg==null?!b.westPack.vacant(c):!who.equals(leg.who())||now<leg.sampled()){clear();return;}
        if(mule==null){
            Vec3 feet=leg==null?LOAD:leg.feet();
            if(now<retry||p.distanceToSqr(feet)>WestColumn.ENTER*WestColumn.ENTER)return;
            retry=now+10;
            if(!RoadFooting.loaded(level,feet,feet,2)||!level.isPositionEntityTicking(BlockPos.containing(feet)))return;
            mule=RoadMule.spawn(level,c.batch(),who,feet,-90,RoadMule.HEALTH);
            if(mule==null)return;
            mule.freight(this);mule.setCustomName(msg("pack.name"));mule.setCustomNameVisible(true);
        }
        if(leg==null||leg.paid()!=0||!free(p,b))return;
        var actual=mule.position();
        if(!inLane(actual,leg.route())||!alongside(actual,p.position(),leg.route())||
                !RoadFooting.loaded(level,actual,p.position(),2)||!p.hasLineOfSight(mule))return;
        if(mule.onGround()&&observe(b,c,who,now,actual,p.position())){
            var saved=b.westPack.current(c);
            if(saved.route()!=leg.route()||!leg.arrived()&&saved.arrived())directions(p,saved);
            leg=saved;
        }
        if(!leg.arrived()&&actual.distanceToSqr(leg.feet())<=4*4)
            mule.order(p,goal(leg.route(),actual),false);
    }
}
